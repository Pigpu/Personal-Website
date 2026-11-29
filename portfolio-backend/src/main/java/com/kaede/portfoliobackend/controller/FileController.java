package com.kaede.portfoliobackend.controller;

import com.kaede.portfoliobackend.service.CosStorageService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;
import java.io.File;
import java.io.IOException;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import org.springframework.core.io.Resource;
import org.springframework.core.io.UrlResource;
import org.springframework.http.HttpHeaders;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.net.URL;

@RestController
@RequestMapping("/api")
public class FileController {

    // 基础路径：保持你原来的设置不变
    @Value("${upload.path}")
    private String BASE_UPLOAD_PATH;
    // 基础 URL：用于拼接返回给前端的访问地址
    @Value("${upload.base-url}")
    private String BASE_URL;

    @Autowired(required = false)
    private CosStorageService cosStorage;

    private static final Set<String> AUDIO_EXTENSIONS = Set.of(
            ".mp3", ".flac", ".m4a", ".wav", ".ogg", ".aac", ".opus", ".webm"
    );

    public record CosPresignRequest(String scope, String filename, String contentType) {}

    /**
     * 管理员专用：签发 15 分钟有效的单文件腾讯云 COS PUT 预签名凭证，供浏览器直传大文件（绕过服务器带宽与网关超时）。
     */
    @PostMapping("/upload/cos-presign")
    public ResponseEntity<CosStorageService.PresignedUpload> presignCosUpload(
            @RequestBody(required = false) CosPresignRequest request
    ) {
        if (request == null || request.scope() == null || request.scope().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "缺少上传作用域");
        }
        String scope = request.scope().trim().toLowerCase(Locale.ROOT);
        String cosFolder = switch (scope) {
            case "listening" -> "listening";
            case "cover" -> "projects/covers";
            case "media" -> "projects/media";
            case "attachment" -> "projects/files";
            case "premium" -> "premium";
            case "article" -> "articles";
            default -> throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "不支持的上传类型: " + scope);
        };

        String filename = Objects.requireNonNullElse(request.filename(), "").trim();
        String ext = "";
        int dot = filename.lastIndexOf('.');
        if (dot >= 0) {
            String candidate = filename.substring(dot).toLowerCase(Locale.ROOT);
            if (candidate.matches("^\\.[a-z0-9]{1,10}$")) {
                ext = candidate;
            }
        }
        String rawType = Objects.requireNonNullElse(request.contentType(), "").trim().toLowerCase(Locale.ROOT);
        if (ext.isEmpty()) {
            ext = inferExtensionFromMime(rawType, scope);
        }
        if ("listening".equals(scope) && !AUDIO_EXTENSIONS.contains(ext)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "仅支持 MP3 / FLAC / M4A / WAV / OGG / AAC 音频格式");
        }
        String resolvedType = !rawType.isEmpty() ? rawType : inferMimeFromExtension(ext);

        if (cosStorage == null || !cosStorage.isConfigured()) {
            return ResponseEntity.ok()
                    .cacheControl(CacheControl.noStore())
                    .body(new CosStorageService.PresignedUpload(false, "", "", "", "", "", ""));
        }
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(cosStorage.createPresignedPut(cosFolder, ext, resolvedType));
    }

    private static String inferExtensionFromMime(String mime, String scope) {
        return switch (mime) {
            case "audio/mpeg", "audio/mp3" -> ".mp3";
            case "audio/flac" -> ".flac";
            case "audio/mp4", "audio/x-m4a" -> ".m4a";
            case "audio/wav", "audio/x-wav" -> ".wav";
            case "audio/ogg" -> ".ogg";
            case "audio/aac" -> ".aac";
            case "video/mp4" -> ".mp4";
            case "video/webm" -> ".webm";
            case "image/webp" -> ".webp";
            case "image/jpeg", "image/jpg" -> ".jpg";
            case "image/png" -> ".png";
            case "image/gif" -> ".gif";
            case "image/avif" -> ".avif";
            default -> "article".equals(scope) ? ".webp" : "";
        };
    }

    private static String inferMimeFromExtension(String ext) {
        return switch (ext) {
            case ".mp3" -> "audio/mpeg";
            case ".flac" -> "audio/flac";
            case ".m4a" -> "audio/mp4";
            case ".wav" -> "audio/wav";
            case ".ogg" -> "audio/ogg";
            case ".aac" -> "audio/aac";
            case ".opus" -> "audio/opus";
            case ".mp4" -> "video/mp4";
            case ".webm" -> "video/webm";
            case ".webp" -> "image/webp";
            case ".jpg", ".jpeg" -> "image/jpeg";
            case ".png" -> "image/png";
            case ".gif" -> "image/gif";
            case ".avif" -> "image/avif";
            case ".pdf" -> "application/pdf";
            case ".zip" -> "application/zip";
            default -> "application/octet-stream";
        };
    }

    /**
     * 原有接口：保持不变 (供文章编辑器使用)
     * 路径: POST /api/upload
     * 参数: image (文件)
     * 返回: 纯字符串 URL
     */
    @PostMapping("/upload")
    public String upload(@RequestParam("image") MultipartFile file) {
        if (file.isEmpty()) return "上传失败";
        if (cosStorage != null && cosStorage.isConfigured()) {
            String originalFilename = file.getOriginalFilename();
            String suffix = ".webp";
            if (originalFilename != null && originalFilename.contains(".")) {
                suffix = originalFilename.substring(originalFilename.lastIndexOf(".")).toLowerCase(Locale.ROOT);
            }
            String contentType = file.getContentType();
            if (contentType == null || contentType.isBlank()) {
                contentType = switch (suffix) {
                    case ".webp" -> "image/webp";
                    case ".jpg", ".jpeg" -> "image/jpeg";
                    case ".png" -> "image/png";
                    case ".gif" -> "image/gif";
                    case ".avif" -> "image/avif";
                    default -> "application/octet-stream";
                };
            }
            CosStorageService.UploadedObject uploaded = cosStorage.uploadMultipartFile(file, "articles", suffix, contentType);
            return uploaded.url();
        }
        try {
            // 未配置 COS 时兼容老接口，文件继续存在 uploads 根目录下
            String fileName = saveFile(file, "");
            return BASE_URL + fileName;
        } catch (IOException e) {
            e.printStackTrace();
            return "上传出错";
        }
    }

    /**
     * 新增接口：适配作品板块 (Project)
     * 路径: POST /api/upload/project
     * 参数: file (文件), type (类型字符串: cover, media, attachment)
     * 返回: JSON 格式的 URL (更规范)
     */
    @PostMapping("/upload/project")
    public ResponseEntity<?> uploadProjectFile(
            @RequestParam("file") MultipartFile file,
            @RequestParam("type") String type) {

        if (file.isEmpty()) return ResponseEntity.badRequest().body("文件不能为空");

        // 优先直传腾讯云 COS（已配置密钥时），未配置时自动降级到本地 uploads/
        if (cosStorage != null && cosStorage.isConfigured()) {
            String cosFolder = switch (type) {
                case "cover" -> "projects/covers";
                case "media" -> "projects/media";
                case "attachment" -> "projects/files";
                case "premium" -> "premium";
                default -> "projects/others";
            };
            String originalFilename = file.getOriginalFilename();
            String suffix = "";
            if (originalFilename != null && originalFilename.contains(".")) {
                suffix = originalFilename.substring(originalFilename.lastIndexOf(".")).toLowerCase(Locale.ROOT);
            }
            String contentType = file.getContentType();
            if (contentType == null || contentType.isBlank()) {
                contentType = switch (suffix) {
                    case ".mp3" -> "audio/mpeg";
                    case ".flac" -> "audio/flac";
                    case ".m4a" -> "audio/mp4";
                    case ".wav" -> "audio/wav";
                    case ".ogg" -> "audio/ogg";
                    case ".mp4" -> "video/mp4";
                    case ".webm" -> "video/webm";
                    case ".webp" -> "image/webp";
                    case ".jpg", ".jpeg" -> "image/jpeg";
                    case ".png" -> "image/png";
                    default -> "application/octet-stream";
                };
            }
            CosStorageService.UploadedObject uploaded = cosStorage.uploadMultipartFile(file, cosFolder, suffix, contentType);
            return ResponseEntity.ok(uploaded.url());
        }

        try {
            // 根据类型决定存放到哪个子文件夹
            // 结果会变成: uploads/covers/, uploads/media/, uploads/files/
            String subDir = switch (type) {
                case "cover" -> "covers/";
                case "media" -> "media/";      // 视频或音频
                case "attachment" -> "files/"; // 附件
                default -> "others/";
            };

            String fileName = saveFile(file, subDir);

            // 返回完整访问 URL
            return ResponseEntity.ok(BASE_URL + subDir + fileName);

        } catch (IOException e) {
            e.printStackTrace();
            return ResponseEntity.internalServerError().body("上传失败: " + e.getMessage());
        }
    }

    /**
     * 提取出的通用保存逻辑
     * @param file 文件对象
     * @param subDir 子目录 (例如 "media/")，如果是根目录传 ""
     * @return 最终保存的文件名
     */
    private String saveFile(MultipartFile file, String subDir) throws IOException {
        // 1. 生成唯一文件名
        String originalFilename = file.getOriginalFilename();
        String suffix = "";
        if (originalFilename != null && originalFilename.contains(".")) {
            suffix = originalFilename.substring(originalFilename.lastIndexOf("."));
        }
        String fileName = UUID.randomUUID() + suffix;

        // 2. 确保存储目录存在
        File dir = new File(BASE_UPLOAD_PATH + subDir);
        if (!dir.exists()) {
            dir.mkdirs(); // 自动创建多级目录
        }

        // 3. 保存文件
        File dest = new File(BASE_UPLOAD_PATH + subDir + fileName);
        file.transferTo(dest);

        return fileName;
    }

    @GetMapping("/download")
    public ResponseEntity<Resource> downloadFile(@RequestParam String fileUrl) {
        try {
            // 兼容绝对路径和相对路径
            String urlStr = fileUrl.startsWith("http") ? fileUrl : "http://localhost:8080" + fileUrl;
            URL url = new URL(urlStr);
            String path = url.getPath();

            // 提取出 uploads 后面的相对路径，比如 files/xxx.pdf
            String relativePath = path.substring(path.indexOf("/uploads/") + 9);

            // 拼接服务器本地路径
            Path filePath = Paths.get(BASE_UPLOAD_PATH, relativePath).normalize();
            Resource resource = new UrlResource(filePath.toUri());

            if (resource.exists()) {
                return ResponseEntity.ok()
                        // 🌟 核心：强制触发浏览器下载行为
                        .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + resource.getFilename() + "\"")
                        .body(resource);
            } else {
                return ResponseEntity.notFound().build();
            }
        } catch (Exception e) {
            e.printStackTrace();
            return ResponseEntity.internalServerError().build();
        }
    }
}