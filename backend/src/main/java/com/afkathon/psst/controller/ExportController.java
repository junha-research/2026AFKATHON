package com.afkathon.psst.controller;

import com.afkathon.psst.config.AppProperties;
import com.afkathon.psst.dto.ExportDocumentRequest;
import com.afkathon.psst.dto.SavedFileInfo;
import com.afkathon.psst.dto.SectionCopyResponse;
import com.afkathon.psst.exception.ApiException;
import com.afkathon.psst.model.PsstDocument;
import com.afkathon.psst.model.PsstSection;
import com.afkathon.psst.service.MarkdownRendererService;
import com.afkathon.psst.service.export.DocxExportService;
import com.afkathon.psst.service.export.ProjectFileStorageService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.nio.charset.StandardCharsets;
import java.util.List;

@RestController
@RequestMapping("/api/v1/export")
@Tag(name = "5. Export")
public class ExportController {

    private static final MediaType DOCX_MEDIA_TYPE = MediaType.parseMediaType(
            "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
    );
    private static final MediaType MARKDOWN_MEDIA_TYPE = new MediaType("text", "markdown", StandardCharsets.UTF_8);
    private static final MediaType HTML_UTF8_MEDIA_TYPE = new MediaType("text", "html", StandardCharsets.UTF_8);
    private static final String DEFAULT_BASE_NAME = "psst-business-plan";

    private final DocxExportService docxExportService;
    private final MarkdownRendererService markdownRendererService;
    private final ProjectFileStorageService projectFileStorageService;
    private final AppProperties appProperties;

    public ExportController(
            DocxExportService docxExportService,
            MarkdownRendererService markdownRendererService,
            ProjectFileStorageService projectFileStorageService,
            AppProperties appProperties
    ) {
        this.docxExportService = docxExportService;
        this.markdownRendererService = markdownRendererService;
        this.projectFileStorageService = projectFileStorageService;
        this.appProperties = appProperties;
    }

    @PostMapping("/docx")
    @Operation(summary = "PSST 사업계획서 DOCX 다운로드", description = "FR-007: 정부지원사업 PSST 양식 DOCX 바이너리를 생성하고 설정에 따라 프로젝트 내부 저장소(./storage/exports)에도 저장합니다.")
    public ResponseEntity<byte[]> exportDocx(@Valid @RequestBody ExportDocumentRequest request) {
        String baseName = resolveBaseName(request);
        byte[] bytes = docxExportService.generateDocx(request.document());
        return buildFileResponse(baseName, "docx", DOCX_MEDIA_TYPE, bytes, true);
    }

    @PostMapping("/markdown")
    @Operation(summary = "PSST 사업계획서 Markdown 다운로드", description = "FR-007: 전체 PSST 문서와 출처 참고 목록을 포함한 Markdown(.md) 파일을 반환합니다.")
    public ResponseEntity<byte[]> exportMarkdown(@Valid @RequestBody ExportDocumentRequest request) {
        String baseName = resolveBaseName(request);
        String markdown = markdownRendererService.renderFullMarkdown(request.document());
        byte[] bytes = markdown.getBytes(StandardCharsets.UTF_8);
        return buildFileResponse(baseName, "md", MARKDOWN_MEDIA_TYPE, bytes, true);
    }

    @PostMapping("/print-html")
    @Operation(summary = "PDF 인쇄용 HTML 렌더링", description = "FR-007: 브라우저 인쇄(PDF 저장)에 최적화된 스타일이 적용된 HTML을 반환합니다.")
    public ResponseEntity<byte[]> exportPrintHtml(@Valid @RequestBody ExportDocumentRequest request) {
        String baseName = resolveBaseName(request);
        String html = markdownRendererService.renderPrintHtml(request.document());
        byte[] bytes = html.getBytes(StandardCharsets.UTF_8);
        return buildFileResponse(baseName, "html", HTML_UTF8_MEDIA_TYPE, bytes, false);
    }

    @PostMapping("/sections")
    @Operation(summary = "섹션별 원클릭 복사 데이터 생성", description = "FR-007: P·S1·S2·T 각 섹션별 Markdown/PlainText와 전체 Markdown, 참고문헌 목록을 반환합니다.")
    public SectionCopyResponse exportSections(@Valid @RequestBody ExportDocumentRequest request) {
        PsstDocument doc = request.document();
        List<SectionCopyResponse.SectionCopyItem> sectionItems = doc.sections().stream()
                .map(sec -> toSectionCopyItem(sec))
                .toList();
        String fullMarkdown = markdownRendererService.renderFullMarkdown(doc);
        String referencesMarkdown = markdownRendererService.renderReferencesMarkdown(doc.references());
        String projectTitle = (doc.projectTitle() == null || doc.projectTitle().isBlank())
                ? "PSST 사업계획서"
                : doc.projectTitle();
        return new SectionCopyResponse(projectTitle, sectionItems, fullMarkdown, referencesMarkdown);
    }

    @GetMapping("/files")
    @Operation(summary = "로컬 내보내기 파일 목록 조회", description = "NFR-005 프라이버시 보호를 위해 기본 비활성화(403)이며 STORAGE_ALLOW_PUBLIC_LISTING=true일 때만 허용됩니다.")
    public List<SavedFileInfo> listExportFiles() {
        if (!projectFileStorageService.isPublicListingAllowed()) {
            throw new ApiException(
                    HttpStatus.FORBIDDEN,
                    "EXPORT_LISTING_DISABLED",
                    "타 사용자의 사업계획서 보호(NFR-005)를 위해 전체 내보내기 파일 목록 조회는 비활성화되어 있습니다.",
                    false,
                    List.of("내보내기 시 발급된 X-Saved-File-Name 및 X-Export-Access-Token으로 개별 파일만 조회할 수 있습니다.")
            );
        }
        return projectFileStorageService.listExportFiles();
    }

    @GetMapping("/files/{fileName}")
    @Operation(summary = "로컬 내보내기 파일 다운로드", description = "내보내기 시 발급된 1회성 접근 토큰(X-Export-Access-Token 또는 token 쿼리)으로 본인 파일만 다운로드합니다.")
    public ResponseEntity<byte[]> downloadExportFile(
            @PathVariable String fileName,
            @RequestHeader(value = "X-Export-Access-Token", required = false) String headerToken,
            @RequestParam(value = "token", required = false) String queryToken
    ) {
        String effectiveToken = (headerToken != null && !headerToken.isBlank()) ? headerToken : queryToken;
        projectFileStorageService.verifyAccessToken(fileName, effectiveToken);
        ProjectFileStorageService.StoredFile stored = projectFileStorageService.loadExportFile(fileName);
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.parseMediaType(stored.contentType()));
        headers.setContentDisposition(
                ContentDisposition.attachment().filename(stored.fileName(), StandardCharsets.UTF_8).build()
        );
        return ResponseEntity.ok()
                .headers(headers)
                .body(stored.bytes());
    }

    @DeleteMapping("/files/{fileName}")
    @Operation(summary = "로컬 내보내기 파일 삭제", description = "내보내기 시 발급된 접근 토큰(X-Export-Access-Token 또는 token 쿼리)으로 본인 파일만 삭제합니다.")
    public ResponseEntity<Void> deleteExportFile(
            @PathVariable String fileName,
            @RequestHeader(value = "X-Export-Access-Token", required = false) String headerToken,
            @RequestParam(value = "token", required = false) String queryToken
    ) {
        String effectiveToken = (headerToken != null && !headerToken.isBlank()) ? headerToken : queryToken;
        projectFileStorageService.verifyAccessToken(fileName, effectiveToken);
        boolean deleted = projectFileStorageService.deleteExportFile(fileName);
        return deleted ? ResponseEntity.noContent().build() : ResponseEntity.notFound().build();
    }

    private SectionCopyResponse.SectionCopyItem toSectionCopyItem(PsstSection section) {
        String markdown = markdownRendererService.renderSectionMarkdown(section);
        String plainText = markdownRendererService.renderSectionPlainText(section);
        return new SectionCopyResponse.SectionCopyItem(
                section.sectionCode(),
                section.sectionTitle(),
                markdown,
                plainText
        );
    }

    private ResponseEntity<byte[]> buildFileResponse(
            String baseName,
            String extension,
            MediaType mediaType,
            byte[] bytes,
            boolean attachment
    ) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(mediaType);
        String downloadFileName = baseName + "." + extension;
        ContentDisposition disposition = (attachment ? ContentDisposition.attachment() : ContentDisposition.inline())
                .filename(downloadFileName, StandardCharsets.UTF_8)
                .build();
        headers.setContentDisposition(disposition);

        if (appProperties.getStorage().isSaveExportsLocally()) {
            ProjectFileStorageService.SavedExportResult saved = projectFileStorageService.saveExportFileWithToken(baseName, extension, bytes);
            headers.set("X-Saved-File-Name", saved.info().fileName());
            headers.set("X-Export-Access-Token", saved.accessToken());
        }

        return ResponseEntity.ok()
                .headers(headers)
                .body(bytes);
    }

    private String resolveBaseName(ExportDocumentRequest request) {
        String raw = request.customFileName();
        if (raw == null || raw.isBlank()) {
            raw = request.document().projectTitle();
        }
        if (raw == null || raw.isBlank()) {
            return DEFAULT_BASE_NAME;
        }
        String sanitized = raw.replaceAll("[\\\\/:*?\"<>|\\r\\n]+", "_")
                .replaceAll("\\s+", "-")
                .trim();
        if (sanitized.length() > 80) {
            sanitized = sanitized.substring(0, 80);
        }
        return sanitized.isBlank() ? DEFAULT_BASE_NAME : sanitized;
    }
}
