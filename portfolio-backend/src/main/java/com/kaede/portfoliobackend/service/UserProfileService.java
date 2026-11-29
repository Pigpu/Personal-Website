package com.kaede.portfoliobackend.service;

import com.kaede.portfoliobackend.entity.User;
import com.kaede.portfoliobackend.repository.UserRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.time.LocalDateTime;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

@Service
@Transactional(readOnly = true)
public class UserProfileService {
    public record UserProfileResponse(
            Long id,
            String username,
            String role,
            String avatarUrl,
            LocalDateTime createdAt
    ) {}

    private static final long MAX_AVATAR_BYTES = 5L * 1024 * 1024;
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

    private final UserRepository userRepository;
    private final CosStorageService cosStorage;

    public UserProfileService(UserRepository userRepository, CosStorageService cosStorage) {
        this.userRepository = userRepository;
        this.cosStorage = cosStorage;
    }

    public UserProfileResponse getProfile(String username) {
        User user = requireUser(username);
        return toResponse(user);
    }

    @Transactional
    public UserProfileResponse uploadAvatar(String username, MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw badRequest("请选择要上传的头像图片");
        }
        if (file.getSize() > MAX_AVATAR_BYTES) {
            throw badRequest("头像文件不能超过 5MB");
        }
        User user = requireUser(username);
        ImageMeta meta = resolveImageMeta(file);
        byte[] bytes = readBytes(file);

        String previousAvatarUrl = user.getAvatarUrl();
        CosStorageService.UploadedObject uploaded = cosStorage.uploadBytes(
                "avatars",
                bytes,
                meta.contentType(),
                meta.extension()
        );
        try {
            user.setAvatarUrl(uploaded.url());
            User saved = userRepository.save(user);
            if (previousAvatarUrl != null && !previousAvatarUrl.isBlank() && !previousAvatarUrl.equals(uploaded.url())) {
                cosStorage.deleteManagedUrlAfterCommit(previousAvatarUrl, "avatars/");
            }
            return toResponse(saved);
        } catch (RuntimeException ex) {
            cosStorage.deleteObjectQuietly(uploaded.key(), "avatars/");
            throw ex;
        }
    }

    @Transactional
    public UserProfileResponse resetAvatar(String username) {
        User user = requireUser(username);
        String previousAvatarUrl = user.getAvatarUrl();
        user.setAvatarUrl(null);
        User saved = userRepository.save(user);
        if (previousAvatarUrl != null && !previousAvatarUrl.isBlank()) {
            cosStorage.deleteManagedUrlAfterCommit(previousAvatarUrl, "avatars/");
        }
        return toResponse(saved);
    }

    private User requireUser(String username) {
        if (username == null || username.isBlank() || "anonymousUser".equals(username)) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "请先登录");
        }
        return userRepository.findByUsername(username)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "用户不存在"));
    }

    private static UserProfileResponse toResponse(User user) {
        return new UserProfileResponse(
                user.getId(),
                user.getUsername(),
                user.getRole(),
                user.getAvatarUrl() == null ? "" : user.getAvatarUrl(),
                user.getCreatedAt()
        );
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
                return new ImageMeta(EXT_TO_MIME.get(ext), ".jpeg".equals(ext) ? ".jpg" : ext);
            }
        }
        throw badRequest("头像仅支持 WebP / JPG / PNG / GIF / AVIF 图片格式");
    }

    private static byte[] readBytes(MultipartFile file) {
        try {
            return file.getBytes();
        } catch (IOException ex) {
            throw badRequest("读取头像文件失败");
        }
    }

    private static ResponseStatusException badRequest(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }
}
