package com.kaede.portfoliobackend.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.HexFormat;
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;

/**
 * Lightweight zero-dependency Tencent Cloud COS XML API v5 client (PutObject / DeleteObject).
 */
@Service
public class CosStorageService {
    private static final Logger log = LoggerFactory.getLogger(CosStorageService.class);
    private static final HexFormat HEX = HexFormat.of();

    public record UploadedObject(String key, String url) {}
    public record StorageStatus(boolean cosConfigured, String bucket, String region) {}
    public record PresignedUpload(
            boolean directUpload,
            String uploadUrl,
            String authorization,
            String key,
            String publicUrl,
            String contentType,
            String cacheControl
    ) {}

    private final String secretId;
    private final String secretKey;
    private final String bucket;
    private final String region;
    private final String baseUrl;
    private final String photoPrefix;
    private final HttpClient httpClient;

    public CosStorageService(
            @Value("${cos.secret-id:}") String secretId,
            @Value("${cos.secret-key:}") String secretKey,
            @Value("${cos.bucket:}") String bucket,
            @Value("${cos.region:}") String region,
            @Value("${cos.base-url:}") String baseUrl,
            @Value("${cos.photo-prefix:photos}") String photoPrefix
    ) {
        this.secretId = trim(secretId);
        this.secretKey = trim(secretKey);
        this.bucket = trim(bucket);
        this.region = trim(region);
        this.baseUrl = trim(baseUrl).replaceAll("/+$", "");
        String cleanedPrefix = trim(photoPrefix).replaceAll("^/+|/+$", "");
        this.photoPrefix = cleanedPrefix.isEmpty() ? "photos" : cleanedPrefix;
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(15))
                .build();
    }

    public boolean isConfigured() {
        return !secretId.isEmpty() && !secretKey.isEmpty() && !bucket.isEmpty() && !region.isEmpty();
    }

    public StorageStatus status() {
        return new StorageStatus(isConfigured(), bucket, region);
    }

    public String cosHost() {
        return bucket + ".cos." + region + ".myqcloud.com";
    }

    public String publicUrlForKey(String key) {
        String normalizedKey = key.startsWith("/") ? key.substring(1) : key;
        if (!baseUrl.isEmpty()) {
            return baseUrl + "/" + normalizedKey;
        }
        return "https://" + cosHost() + "/" + normalizedKey;
    }

    public UploadedObject uploadPhotoBytes(byte[] bytes, String contentType, String subFolder, String extension) {
        return uploadBytes(photoPrefix + "/" + subFolder, bytes, contentType, extension);
    }

    public UploadedObject uploadBytes(String folderPrefix, byte[] bytes, String contentType, String extension) {
        requireConfigured();
        String key = buildObjectKey(folderPrefix, extension);
        sendPutRequest(key, contentType, HttpRequest.BodyPublishers.ofByteArray(bytes), Duration.ofSeconds(60));
        return new UploadedObject(key, publicUrlForKey(key));
    }

    /**
     * Generates a short-lived (15 min) single-object PUT authorization token so the
     * browser can upload directly to Tencent COS without proxying large files through the app server.
     */
    public PresignedUpload createPresignedPut(String folderPrefix, String extension, String contentType) {
        if (!isConfigured()) {
            return new PresignedUpload(false, "", "", "", "", "", "");
        }
        String key = buildObjectKey(folderPrefix, extension);
        String host = cosHost();
        long start = Instant.now().getEpochSecond() - 60;
        long end = start + 900;
        String authorization = buildAuthorization(secretId, secretKey, "PUT", "/" + key, host, start, end);
        String uploadUrl = "https://" + host + "/" + key;
        String resolvedType = (contentType == null || contentType.isBlank())
                ? "application/octet-stream"
                : contentType.trim();
        return new PresignedUpload(
                true,
                uploadUrl,
                authorization,
                key,
                publicUrlForKey(key),
                resolvedType,
                "public, max-age=31536000, immutable"
        );
    }

    public UploadedObject uploadMultipartFile(MultipartFile file, String folderPrefix, String extension, String contentType) {
        requireConfigured();
        String key = buildObjectKey(folderPrefix, extension);
        Path tempFile = null;
        try {
            tempFile = Files.createTempFile("cos-upload-", ".tmp");
            file.transferTo(tempFile);
            sendPutRequest(key, contentType, HttpRequest.BodyPublishers.ofFile(tempFile), Duration.ofMinutes(5));
            return new UploadedObject(key, publicUrlForKey(key));
        } catch (IOException ex) {
            log.error("Failed to stage multipart file for COS upload", ex);
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "读取上传文件失败，请稍后重试");
        } finally {
            if (tempFile != null) {
                try { Files.deleteIfExists(tempFile); } catch (IOException ignored) { /* best-effort cleanup */ }
            }
        }
    }

    public void deleteObjectQuietly(String key) {
        deleteObjectQuietly(key, photoPrefix + "/");
    }

    public void deleteObjectQuietly(String key, String... allowedPrefixes) {
        String normalized = trim(key).replaceAll("^/+", "");
        if (!isConfigured() || normalized.isEmpty() || normalized.contains("..")) {
            return;
        }
        if (!matchesAnyPrefix(normalized, allowedPrefixes)) {
            return;
        }
        String uriPath = "/" + normalized;
        String host = cosHost();
        long start = Instant.now().getEpochSecond() - 60;
        long end = start + 300;
        String authorization = buildAuthorization(secretId, secretKey, "DELETE", uriPath, host, start, end);

        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create("https://" + host + uriPath))
                .timeout(Duration.ofSeconds(20))
                .header("Authorization", authorization)
                .DELETE()
                .build();

        try {
            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            if (response.statusCode() >= 300 && response.statusCode() != 404) {
                log.warn("COS DeleteObject returned status={} for key={}: {}", response.statusCode(), normalized, response.body());
            }
        } catch (IOException | InterruptedException ex) {
            if (ex instanceof InterruptedException) Thread.currentThread().interrupt();
            log.warn("COS DeleteObject failed for key={}: {}", normalized, ex.getMessage());
        }
    }

    /**
     * Extracts the COS object key from a public URL only if it belongs to this bucket
     * and starts with one of the allowed managed prefixes.
     */
    public String extractManagedKey(String url, String... allowedPrefixes) {
        String trimmed = trim(url);
        if (trimmed.isEmpty()) return null;
        try {
            URI uri = URI.create(trimmed);
            if (!"https".equalsIgnoreCase(uri.getScheme()) && !"http".equalsIgnoreCase(uri.getScheme())) {
                return null;
            }
            String key = null;
            if (!baseUrl.isEmpty() && trimmed.startsWith(baseUrl + "/")) {
                String rest = trimmed.substring(baseUrl.length() + 1);
                int q = rest.indexOf('?');
                int h = rest.indexOf('#');
                int cut = (q >= 0 && h >= 0) ? Math.min(q, h) : Math.max(q, h);
                key = cut >= 0 ? rest.substring(0, cut) : rest;
            } else if (!bucket.isEmpty() && !region.isEmpty() && cosHost().equalsIgnoreCase(uri.getHost())) {
                String path = Objects.requireNonNullElse(uri.getPath(), "");
                key = path.startsWith("/") ? path.substring(1) : path;
            }
            if (key == null || key.isEmpty() || key.contains("..")) return null;
            return matchesAnyPrefix(key, allowedPrefixes) ? key : null;
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }

    public void deleteManagedUrlQuietly(String url, String... allowedPrefixes) {
        String key = extractManagedKey(url, allowedPrefixes);
        if (key != null) {
            deleteObjectQuietly(key, allowedPrefixes);
        }
    }

    /**
     * Defers COS object deletion until the surrounding Spring DB transaction commits,
     * so rolled-back transactions (or @Transactional tests) never delete real COS files.
     * Executes immediately if no transaction is active.
     */
    public void deleteObjectAfterCommit(String key) {
        deleteObjectAfterCommit(key, photoPrefix + "/");
    }

    public void deleteObjectAfterCommit(String key, String... allowedPrefixes) {
        runAfterCommit(() -> deleteObjectQuietly(key, allowedPrefixes));
    }

    public void deleteManagedUrlAfterCommit(String url, String... allowedPrefixes) {
        runAfterCommit(() -> deleteManagedUrlQuietly(url, allowedPrefixes));
    }

    private static void runAfterCommit(Runnable action) {
        if (TransactionSynchronizationManager.isActualTransactionActive()
                && TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    action.run();
                }
            });
        } else {
            action.run();
        }
    }

    private void requireConfigured() {
        if (!isConfigured()) {
            throw new ResponseStatusException(
                    HttpStatus.SERVICE_UNAVAILABLE,
                    "腾讯云 COS 尚未配置密钥，请先在后端 application.yml 中填写 cos.secret-id 与 cos.secret-key 后重启服务"
            );
        }
    }

    private String buildObjectKey(String folderPrefix, String extension) {
        LocalDate now = LocalDate.now();
        String cleanedFolder = trim(folderPrefix).replaceAll("^/+|/+$", "");
        String cleanExt = trim(extension).toLowerCase(Locale.ROOT);
        if (!cleanExt.isEmpty() && !cleanExt.startsWith(".")) cleanExt = "." + cleanExt;
        return String.format(
                "%s/%04d/%02d/%s%s",
                cleanedFolder,
                now.getYear(),
                now.getMonthValue(),
                UUID.randomUUID(),
                cleanExt
        );
    }

    private void sendPutRequest(String key, String contentType, HttpRequest.BodyPublisher body, Duration timeout) {
        String uriPath = "/" + key;
        String host = cosHost();
        long start = Instant.now().getEpochSecond() - 60;
        long end = start + 600;
        String authorization = buildAuthorization(secretId, secretKey, "PUT", uriPath, host, start, end);

        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create("https://" + host + uriPath))
                .timeout(timeout)
                .header("Authorization", authorization)
                .header("Content-Type", contentType == null || contentType.isBlank() ? "application/octet-stream" : contentType)
                .header("Cache-Control", "public, max-age=31536000, immutable")
                .PUT(body)
                .build();

        try {
            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                log.error("COS PutObject failed (status={}): {}", response.statusCode(), response.body());
                throw new ResponseStatusException(
                        HttpStatus.BAD_GATEWAY,
                        "上传到腾讯云 COS 失败（状态码 " + response.statusCode() + "），请检查密钥与存储桶配置"
                );
            }
        } catch (IOException | InterruptedException ex) {
            if (ex instanceof InterruptedException) Thread.currentThread().interrupt();
            log.error("COS PutObject network error", ex);
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "连接腾讯云 COS 超时或失败，请稍后重试");
        }
    }

    private static boolean matchesAnyPrefix(String key, String... allowedPrefixes) {
        if (allowedPrefixes == null || allowedPrefixes.length == 0) return false;
        for (String prefix : allowedPrefixes) {
            if (prefix != null && !prefix.isEmpty() && key.startsWith(prefix)) return true;
        }
        return false;
    }

    /**
     * Computes Tencent Cloud COS XML API v5 Authorization header signing the Host header.
     */
    public static String buildAuthorization(
            String secretId,
            String secretKey,
            String method,
            String uriPath,
            String host,
            long startEpochSec,
            long endEpochSec
    ) {
        String keyTime = startEpochSec + ";" + endEpochSec;
        String signKey = hmacSha1Hex(secretKey, keyTime);
        String encodedHost = rfc3986Encode(host.toLowerCase(Locale.ROOT));
        String httpString = method.toLowerCase(Locale.ROOT) + "\n"
                + uriPath + "\n"
                + "\n"
                + "host=" + encodedHost + "\n";
        String stringToSign = "sha1\n" + keyTime + "\n" + sha1Hex(httpString) + "\n";
        String signature = hmacSha1Hex(signKey, stringToSign);
        return "q-sign-algorithm=sha1"
                + "&q-ak=" + secretId
                + "&q-sign-time=" + keyTime
                + "&q-key-time=" + keyTime
                + "&q-header-list=host"
                + "&q-url-param-list="
                + "&q-signature=" + signature;
    }

    private static String sha1Hex(String value) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-1");
            return HEX.formatHex(md.digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception ex) {
            throw new IllegalStateException("SHA-1 unavailable", ex);
        }
    }

    private static String hmacSha1Hex(String key, String message) {
        try {
            Mac mac = Mac.getInstance("HmacSHA1");
            mac.init(new SecretKeySpec(key.getBytes(StandardCharsets.UTF_8), "HmacSHA1"));
            return HEX.formatHex(mac.doFinal(message.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception ex) {
            throw new IllegalStateException("HmacSHA1 unavailable", ex);
        }
    }

    private static String rfc3986Encode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8)
                .replace("+", "%20")
                .replace("*", "%2A")
                .replace("%7E", "~");
    }

    private static String trim(String value) {
        return Objects.requireNonNullElse(value, "").trim();
    }
}
