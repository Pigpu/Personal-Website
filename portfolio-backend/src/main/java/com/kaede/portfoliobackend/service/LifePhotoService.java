package com.kaede.portfoliobackend.service;

import com.kaede.portfoliobackend.entity.LifePhoto;
import com.kaede.portfoliobackend.repository.LifePhotoRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.net.URI;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.*;
import java.util.regex.Pattern;

@Service
@Transactional(readOnly = true)
public class LifePhotoService {
    public record CreateLinkInput(
            String imageUrl,
            String thumbUrl,
            String caption,
            String location,
            String tag,
            String takenDate,
            Boolean pinned,
            Integer width,
            Integer height
    ) {}

    public record UpdateInput(
            String caption,
            String location,
            String tag,
            String takenDate,
            Boolean pinned
    ) {}

    private static final long MAX_IMAGE_BYTES = 20L * 1024 * 1024;
    private static final Pattern UNSAFE_URL_CHARS = Pattern.compile("[\\u0000-\\u001f\\u007f\\\\]");
    private static final Map<String, String> MIME_TO_EXT = Map.of(
            "image/webp", ".webp",
            "image/jpeg", ".jpg",
            "image/jpg", ".jpg",
            "image/png", ".png",
            "image/gif", ".gif",
            "image/avif", ".avif"
    );
    private static final Map<String, String> EXT_TO_MIME = Map.of(
            ".webp", "image/webp",
            ".jpg", "image/jpeg",
            ".jpeg", "image/jpeg",
            ".png", "image/png",
            ".gif", "image/gif",
            ".avif", "image/avif"
    );

    private final LifePhotoRepository repository;
    private final CosStorageService cosStorage;

    public LifePhotoService(LifePhotoRepository repository, CosStorageService cosStorage) {
        this.repository = repository;
        this.cosStorage = cosStorage;
    }

    public List<LifePhoto> listPhotos() {
        return repository.findAllByOrderByPinnedDescTakenDateDescCreatedAtDescIdDesc();
    }

    public CosStorageService.StorageStatus storageStatus() {
        return cosStorage.status();
    }

    @Transactional
    public LifePhoto uploadPhoto(
            MultipartFile image,
            MultipartFile thumb,
            String caption,
            String location,
            String tag,
            String takenDate,
            boolean pinned,
            Integer width,
            Integer height
    ) {
        if (image == null || image.isEmpty()) {
            throw badRequest("请选择要上传的图片文件");
        }
        if (image.getSize() > MAX_IMAGE_BYTES) {
            throw badRequest("图片体积不能超过 20MB");
        }
        ImageMeta fullMeta = resolveImageMeta(image);
        byte[] fullBytes = readBytes(image);

        CosStorageService.UploadedObject uploadedFull = cosStorage.uploadPhotoBytes(
                fullBytes, fullMeta.contentType(), "full", fullMeta.extension()
        );
        CosStorageService.UploadedObject uploadedThumb = null;
        try {
            if (thumb != null && !thumb.isEmpty()) {
                if (thumb.getSize() > MAX_IMAGE_BYTES) {
                    throw badRequest("缩略图体积过大");
                }
                ImageMeta thumbMeta = resolveImageMeta(thumb);
                uploadedThumb = cosStorage.uploadPhotoBytes(
                        readBytes(thumb), thumbMeta.contentType(), "thumb", thumbMeta.extension()
                );
            }

            LifePhoto entity = new LifePhoto();
            entity.setImageUrl(uploadedFull.url());
            entity.setCosKey(uploadedFull.key());
            entity.setThumbUrl(uploadedThumb != null ? uploadedThumb.url() : uploadedFull.url());
            entity.setThumbCosKey(uploadedThumb != null ? uploadedThumb.key() : "");
            entity.setCaption(text(caption, 500));
            entity.setLocation(text(location, 120));
            entity.setTag(text(tag, 60));
            entity.setTakenDate(parseTakenDate(takenDate, LocalDate.now()));
            entity.setPinned(pinned);
            entity.setWidth(validDimension(width));
            entity.setHeight(validDimension(height));
            return repository.save(entity);
        } catch (RuntimeException ex) {
            cosStorage.deleteObjectQuietly(uploadedFull.key());
            if (uploadedThumb != null) cosStorage.deleteObjectQuietly(uploadedThumb.key());
            throw ex;
        }
    }

    @Transactional
    public LifePhoto createFromLink(CreateLinkInput input) {
        if (input == null) throw badRequest("请填写照片信息");
        String imageUrl = normalizePhotoUrl(input.imageUrl());
        String thumbUrl = (input.thumbUrl() == null || input.thumbUrl().isBlank())
                ? imageUrl
                : normalizePhotoUrl(input.thumbUrl());

        LifePhoto entity = new LifePhoto();
        entity.setImageUrl(imageUrl);
        entity.setThumbUrl(thumbUrl);
        entity.setCosKey("");
        entity.setThumbCosKey("");
        entity.setCaption(text(input.caption(), 500));
        entity.setLocation(text(input.location(), 120));
        entity.setTag(text(input.tag(), 60));
        entity.setTakenDate(parseTakenDate(input.takenDate(), LocalDate.now()));
        entity.setPinned(Boolean.TRUE.equals(input.pinned()));
        entity.setWidth(validDimension(input.width()));
        entity.setHeight(validDimension(input.height()));
        return repository.save(entity);
    }

    @Transactional
    public LifePhoto updatePhoto(Long id, UpdateInput input) {
        if (input == null) throw badRequest("请填写照片信息");
        LifePhoto entity = repository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "照片不存在"));
        entity.setCaption(text(input.caption(), 500));
        entity.setLocation(text(input.location(), 120));
        entity.setTag(text(input.tag(), 60));
        entity.setTakenDate(parseTakenDate(input.takenDate(), entity.getTakenDate()));
        if (input.pinned() != null) entity.setPinned(input.pinned());
        return repository.save(entity);
    }

    @Transactional
    public void deletePhoto(Long id) {
        LifePhoto entity = repository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "照片不存在"));
        String fullKey = entity.getCosKey();
        String thumbKey = entity.getThumbCosKey();
        repository.delete(entity);
        cosStorage.deleteObjectAfterCommit(fullKey);
        if (thumbKey != null && !thumbKey.isBlank() && !thumbKey.equals(fullKey)) {
            cosStorage.deleteObjectAfterCommit(thumbKey);
        }
    }

    public static String normalizePhotoUrl(String value) {
        String trimmed = Objects.requireNonNullElse(value, "").trim();
        if (trimmed.isEmpty() || trimmed.length() > 2000 || UNSAFE_URL_CHARS.matcher(trimmed).find()) {
            throw badRequest("请填写有效的 HTTPS 图片链接");
        }
        if (trimmed.startsWith("/uploads/")) {
            if (trimmed.length() <= "/uploads/".length() || trimmed.contains("..") || trimmed.contains("//")) {
                throw badRequest("请填写有效的 HTTPS 图片链接");
            }
            return trimmed;
        }
        try {
            URI uri = URI.create(trimmed);
            String path = uri.getRawPath();
            if (!"https".equalsIgnoreCase(uri.getScheme())
                    || uri.getUserInfo() != null
                    || uri.getHost() == null || uri.getHost().isBlank()
                    || (uri.getPort() != -1 && uri.getPort() != 443)
                    || path == null || path.length() <= 1 || !path.startsWith("/")) {
                throw new IllegalArgumentException();
            }
            return trimmed;
        } catch (IllegalArgumentException ex) {
            throw badRequest("请填写有效的 HTTPS 图片链接");
        }
    }

    public static LocalDate parseTakenDate(String value, LocalDate fallback) {
        if (value == null || value.isBlank()) return fallback;
        String trimmed = value.trim();
        if (!trimmed.matches("[0-9]{4}-[0-9]{2}-[0-9]{2}")) {
            throw badRequest("拍摄日期格式需为 YYYY-MM-DD");
        }
        try {
            LocalDate parsed = LocalDate.parse(trimmed);
            if (parsed.getYear() < 1900 || parsed.getYear() > 2100) {
                throw new DateTimeParseException("Out of range", trimmed, 0);
            }
            return parsed;
        } catch (DateTimeParseException ex) {
            throw badRequest("拍摄日期无效，请填写正确的 YYYY-MM-DD");
        }
    }

    private record ImageMeta(String contentType, String extension) {}

    private static ImageMeta resolveImageMeta(MultipartFile file) {
        String contentType = Objects.requireNonNullElse(file.getContentType(), "").toLowerCase(Locale.ROOT).trim();
        if (MIME_TO_EXT.containsKey(contentType)) {
            String ext = MIME_TO_EXT.get(contentType);
            return new ImageMeta(EXT_TO_MIME.get(ext), ext);
        }
        String name = Objects.requireNonNullElse(file.getOriginalFilename(), "").toLowerCase(Locale.ROOT).trim();
        int dot = name.lastIndexOf('.');
        if (dot >= 0) {
            String ext = name.substring(dot);
            if (EXT_TO_MIME.containsKey(ext)) {
                return new ImageMeta(EXT_TO_MIME.get(ext), ext.equals(".jpeg") ? ".jpg" : ext);
            }
        }
        throw badRequest("仅支持 WebP / JPG / PNG / GIF / AVIF 图片格式");
    }

    private static byte[] readBytes(MultipartFile file) {
        try {
            return file.getBytes();
        } catch (IOException ex) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "读取上传图片失败");
        }
    }

    private static Integer validDimension(Integer value) {
        if (value == null) return null;
        return (value > 0 && value <= 20000) ? value : null;
    }

    private static String text(String value, int maxLength) {
        String result = Objects.requireNonNullElse(value, "").trim();
        if (result.length() > maxLength) throw badRequest("内容超过长度限制：" + maxLength);
        return result;
    }

    private static ResponseStatusException badRequest(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }
}
