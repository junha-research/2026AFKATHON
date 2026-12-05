package com.afkathon.psst.service.export;

import com.afkathon.psst.config.AppProperties;
import com.afkathon.psst.dto.SavedFileInfo;
import com.afkathon.psst.exception.ApiException;
import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Base64;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.stream.Stream;

@Service
public class ProjectFileStorageService {

    private static final Logger log = LoggerFactory.getLogger(ProjectFileStorageService.class);
    private static final DateTimeFormatter FILE_TS_FORMAT =
            DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss").withZone(ZoneId.of("Asia/Seoul"));
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    private final AppProperties.Storage storageConfig;
    private final Path exportRoot;
    private final Cache<String, String> accessTokens;

    public ProjectFileStorageService(AppProperties appProperties) {
        this.storageConfig = appProperties.getStorage();
        String configuredDir = (storageConfig.getExportDir() == null || storageConfig.getExportDir().isBlank())
                ? "./storage/exports"
                : storageConfig.getExportDir().trim();
        this.exportRoot = Path.of(configuredDir).toAbsolutePath().normalize();
        this.accessTokens = Caffeine.newBuilder()
                .expireAfterWrite(Duration.ofHours(2))
                .maximumSize(5_000)
                .build();
    }

    @PostConstruct
    public void init() {
        if (storageConfig.isSaveExportsLocally()) {
            ensureExportDir();
        }
    }

    public boolean isSaveExportsLocally() {
        return storageConfig.isSaveExportsLocally();
    }

    public SavedExportResult saveExportFileWithToken(String baseName, String extension, byte[] bytes) {
        SavedFileInfo info = saveExportFile(baseName, extension, bytes);
        String token = generateAccessToken();
        if (storageConfig.isSaveExportsLocally()) {
            accessTokens.put(info.fileName(), token);
        }
        return new SavedExportResult(info, token);
    }

    public void verifyAccessToken(String fileName, String providedToken) {
        // 경로 조작 입력은 토큰 검증보다 먼저 400으로 거부
        resolveSafeChild(fileName);
        if (providedToken == null || providedToken.isBlank()) {
            throw new ApiException(
                    HttpStatus.FORBIDDEN,
                    "EXPORT_ACCESS_DENIED",
                    "내보내기 파일 접근 토큰(X-Export-Access-Token)이 필요합니다.",
                    false,
                    List.of("내보내기 응답 헤더의 X-Export-Access-Token 값을 함께 전달해 주세요.")
            );
        }
        String expected = accessTokens.getIfPresent(fileName);
        if (expected == null || !MessageDigest.isEqual(
                expected.getBytes(StandardCharsets.UTF_8),
                providedToken.trim().getBytes(StandardCharsets.UTF_8)
        )) {
            throw new ApiException(
                    HttpStatus.FORBIDDEN,
                    "EXPORT_ACCESS_DENIED",
                    "내보내기 파일 접근 토큰이 유효하지 않거나 만료되었습니다.",
                    false,
                    List.of("본인이 생성한 내보내기 파일의 최신 토큰으로 다시 요청해 주세요.")
            );
        }
    }

    public boolean isPublicListingAllowed() {
        return storageConfig.isAllowPublicListing();
    }

    private String generateAccessToken() {
        byte[] random = new byte[24];
        SECURE_RANDOM.nextBytes(random);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(random);
    }

    public SavedFileInfo saveExportFile(String baseName, String extension, byte[] bytes) {
        if (bytes == null) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "EMPTY_EXPORT_CONTENT",
                    "저장할 파일 내용이 비어 있습니다.",
                    false,
                    List.of()
            );
        }

        String sanitizedBase = sanitizeBaseName(baseName);
        String cleanExt = sanitizeExtension(extension);
        Instant now = Instant.now();
        String timestamp = FILE_TS_FORMAT.format(now);
        String shortUuid = UUID.randomUUID().toString().replace("-", "").substring(0, 6);
        String fileName = sanitizedBase + "_" + timestamp + "_" + shortUuid + "." + cleanExt;

        if (!storageConfig.isSaveExportsLocally()) {
            return new SavedFileInfo(fileName, cleanExt, bytes.length, null, null, now.toString());
        }

        ensureExportDir();
        Path target = resolveSafeChild(fileName);
        try {
            Files.write(target, bytes);
        } catch (IOException e) {
            log.error("Failed to write export file {}: {}", target, e.getMessage());
            throw new ApiException(
                    HttpStatus.INTERNAL_SERVER_ERROR,
                    "EXPORT_SAVE_FAILED",
                    "내보내기 파일 저장 중 오류가 발생했습니다.",
                    true,
                    List.of("잠시 후 다시 시도해 주세요.")
            );
        }

        String relativePath = buildRelativePath(fileName);
        return new SavedFileInfo(
                fileName,
                cleanExt,
                bytes.length,
                relativePath,
                "/api/v1/export/files/" + fileName,
                now.toString()
        );
    }

    public List<SavedFileInfo> listExportFiles() {
        if (!storageConfig.isSaveExportsLocally() || !Files.exists(exportRoot)) {
            return List.of();
        }

        try (Stream<Path> stream = Files.list(exportRoot)) {
            return stream
                    .filter(Files::isRegularFile)
                    .filter(p -> !p.getFileName().toString().startsWith("."))
                    .sorted(Comparator.comparing(this::getModifiedTime).reversed())
                    .map(this::toSavedFileInfo)
                    .toList();
        } catch (IOException e) {
            log.error("Failed to list export files in {}: {}", exportRoot, e.getMessage());
            throw new ApiException(
                    HttpStatus.INTERNAL_SERVER_ERROR,
                    "EXPORT_LIST_FAILED",
                    "저장된 내보내기 파일 목록을 조회할 수 없습니다.",
                    true,
                    List.of()
            );
        }
    }

    public StoredFile loadExportFile(String fileName) {
        Path target = resolveSafeChild(fileName);
        if (!Files.exists(target) || !Files.isRegularFile(target)) {
            throw new ApiException(
                    HttpStatus.NOT_FOUND,
                    "FILE_NOT_FOUND",
                    "요청한 내보내기 파일을 찾을 수 없습니다: " + fileName,
                    false,
                    List.of("저장된 파일 목록을 다시 확인해 주세요.")
            );
        }

        try {
            byte[] bytes = Files.readAllBytes(target);
            String cleanName = target.getFileName().toString();
            return new StoredFile(cleanName, resolveContentType(cleanName), bytes);
        } catch (IOException e) {
            log.error("Failed to read export file {}: {}", target, e.getMessage());
            throw new ApiException(
                    HttpStatus.INTERNAL_SERVER_ERROR,
                    "FILE_READ_FAILED",
                    "내보내기 파일을 읽는 중 오류가 발생했습니다.",
                    true,
                    List.of()
            );
        }
    }

    public boolean deleteExportFile(String fileName) {
        Path target = resolveSafeChild(fileName);
        try {
            boolean deleted = Files.deleteIfExists(target);
            if (deleted) {
                accessTokens.invalidate(fileName);
            }
            return deleted;
        } catch (IOException e) {
            log.error("Failed to delete export file {}: {}", target, e.getMessage());
            throw new ApiException(
                    HttpStatus.INTERNAL_SERVER_ERROR,
                    "FILE_DELETE_FAILED",
                    "내보내기 파일을 삭제하는 중 오류가 발생했습니다.",
                    true,
                    List.of()
            );
        }
    }

    private void ensureExportDir() {
        try {
            Files.createDirectories(exportRoot);
        } catch (IOException e) {
            throw new IllegalStateException("Failed to create export storage directory: " + exportRoot, e);
        }
    }

    private Path resolveSafeChild(String fileName) {
        if (fileName == null || fileName.isBlank()
                || fileName.contains("/")
                || fileName.contains("\\")
                || fileName.contains("..")
                || fileName.indexOf('\0') >= 0) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "INVALID_FILE_NAME",
                    "유효하지 않은 파일 이름입니다.",
                    false,
                    List.of("경로 구분자나 상위 경로(..)를 포함할 수 없습니다.")
            );
        }

        Path resolved = exportRoot.resolve(fileName).normalize();
        if (!resolved.startsWith(exportRoot) || resolved.equals(exportRoot)) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "INVALID_FILE_NAME",
                    "허용되지 않는 파일 경로입니다.",
                    false,
                    List.of()
            );
        }
        return resolved;
    }

    private SavedFileInfo toSavedFileInfo(Path path) {
        String name = path.getFileName().toString();
        String format = extractExtension(name);
        long size = 0L;
        Instant createdAt = Instant.EPOCH;
        try {
            BasicFileAttributes attrs = Files.readAttributes(path, BasicFileAttributes.class);
            size = attrs.size();
            createdAt = attrs.lastModifiedTime().toInstant();
        } catch (IOException ignored) {
        }
        return new SavedFileInfo(
                name,
                format,
                size,
                buildRelativePath(name),
                "/api/v1/export/files/" + name,
                createdAt.toString()
        );
    }

    private Instant getModifiedTime(Path path) {
        try {
            return Files.getLastModifiedTime(path).toInstant();
        } catch (IOException e) {
            return Instant.EPOCH;
        }
    }

    private String buildRelativePath(String fileName) {
        String baseDir = (storageConfig.getExportDir() == null || storageConfig.getExportDir().isBlank())
                ? "./storage/exports"
                : storageConfig.getExportDir().trim();
        return Path.of(baseDir).normalize().resolve(fileName).toString().replace('\\', '/');
    }

    private String sanitizeBaseName(String raw) {
        if (raw == null || raw.isBlank()) {
            return "psst_plan";
        }
        // HTTP 응답 헤더(X-Saved-File-Name), URL 경로, Docker/macOS(NFD/NFC) 호환성을 위해
        // 내부 저장 파일명은 ASCII 안전 슬러그로 유지한다. (브라우저 다운로드 파일명은 Content-Disposition UTF-8로 한글 유지)
        String sanitized = raw.trim()
                .replaceAll("\\s+", "_")
                .replaceAll("[^a-zA-Z0-9_-]", "")
                .replaceAll("_+", "_")
                .replaceAll("-+", "-")
                .replaceAll("^[-_]+|[-_]+$", "");
        if (sanitized.isBlank() || sanitized.length() < 2) {
            return "psst_plan";
        }
        return sanitized.length() > 40 ? sanitized.substring(0, 40) : sanitized;
    }

    private String sanitizeExtension(String rawExt) {
        if (rawExt == null || rawExt.isBlank()) {
            return "bin";
        }
        String cleaned = rawExt.trim().toLowerCase(Locale.ROOT).replaceAll("^\\.+", "").replaceAll("[^a-z0-9]", "");
        return cleaned.isBlank() ? "bin" : cleaned;
    }

    private String extractExtension(String fileName) {
        int idx = fileName.lastIndexOf('.');
        if (idx < 0 || idx == fileName.length() - 1) {
            return "";
        }
        return fileName.substring(idx + 1).toLowerCase(Locale.ROOT);
    }

    private String resolveContentType(String fileName) {
        String ext = extractExtension(fileName);
        return switch (ext) {
            case "docx" -> "application/vnd.openxmlformats-officedocument.wordprocessingml.document";
            case "md" -> "text/markdown; charset=UTF-8";
            case "html", "htm" -> "text/html; charset=UTF-8";
            case "txt" -> "text/plain; charset=UTF-8";
            case "json" -> "application/json; charset=UTF-8";
            default -> "application/octet-stream";
        };
    }

    public record StoredFile(
            String fileName,
            String contentType,
            byte[] bytes
    ) {}

    public record SavedExportResult(
            SavedFileInfo info,
            String accessToken
    ) {}
}
