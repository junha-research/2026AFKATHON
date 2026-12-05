package com.afkathon.psst.fe.service;

import com.afkathon.psst.config.AppProperties;
import com.afkathon.psst.exception.ApiException;
import com.afkathon.psst.fe.dto.ParsePdfResponse;
import com.afkathon.psst.service.ai.AiEngineRouter;
import com.afkathon.psst.service.ai.GeminiApiClient;
import com.fasterxml.jackson.databind.JsonNode;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.encryption.InvalidPasswordException;
import org.apache.pdfbox.text.PDFTextStripper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;

/**
 * BE_API_SPEC 4.1: POST /api/parse-pdf
 * - 서버 DB/디스크에 파일을 저장하지 않고 인메모리에서만 PDF 텍스트·요약을 추출한다 (NFR-005).
 */
@Service
public class PdfParseService {

    private static final Logger log = LoggerFactory.getLogger(PdfParseService.class);
    private static final long MAX_PDF_BYTES = 20L * 1024L * 1024L;
    private static final int MIN_READABLE_TEXT_LENGTH = 20;
    private static final int MAX_SUMMARY_CHARS = 1500;
    private static final int MAX_PROMPT_TEXT_CHARS = 16000;
    private static final byte[] PDF_MAGIC = "%PDF-".getBytes(StandardCharsets.US_ASCII);

    private final AiEngineRouter aiEngineRouter;
    private final GeminiApiClient geminiApiClient;
    private final AppProperties appProperties;

    public PdfParseService(
            AiEngineRouter aiEngineRouter,
            GeminiApiClient geminiApiClient,
            AppProperties appProperties
    ) {
        this.aiEngineRouter = aiEngineRouter;
        this.geminiApiClient = geminiApiClient;
        this.appProperties = appProperties;
    }

    public ParsePdfResponse parsePdf(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "EMPTY_PDF_FILE",
                    "업로드된 PDF 파일이 비어 있습니다.",
                    false,
                    List.of("유효한 .pdf 파일을 선택해 다시 업로드해 주세요.")
            );
        }

        if (file.getSize() > MAX_PDF_BYTES) {
            throw new ApiException(
                    HttpStatus.PAYLOAD_TOO_LARGE,
                    "PAYLOAD_TOO_LARGE",
                    "PDF 파일 용량이 최대 허용 한도(20MB)를 초과했습니다.",
                    false,
                    List.of("20MB 이하의 PDF 파일을 업로드해 주세요.")
            );
        }

        byte[] bytes;
        try {
            bytes = file.getBytes();
        } catch (IOException e) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "PDF_READ_FAILED",
                    "업로드된 PDF 파일을 읽지 못했습니다.",
                    false,
                    List.of("손상되지 않은 PDF 파일인지 확인해 주세요.")
            );
        }

        if (bytes.length > MAX_PDF_BYTES) {
            throw new ApiException(
                    HttpStatus.PAYLOAD_TOO_LARGE,
                    "PAYLOAD_TOO_LARGE",
                    "PDF 파일 용량이 최대 허용 한도(20MB)를 초과했습니다.",
                    false,
                    List.of("20MB 이하의 PDF 파일을 업로드해 주세요.")
            );
        }

        String originalName = file.getOriginalFilename();
        String safeFileName = (originalName != null && !originalName.isBlank()) ? originalName.trim() : "uploaded.pdf";
        boolean hasPdfExtension = safeFileName.toLowerCase(Locale.ROOT).endsWith(".pdf");
        boolean hasPdfMagic = startsWithPdfMagic(bytes);
        if (!hasPdfExtension && !hasPdfMagic) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "INVALID_FILE_TYPE",
                    "PDF 형식(.pdf)의 파일만 업로드할 수 있습니다.",
                    false,
                    List.of("확장자가 .pdf인 파일을 선택해 주세요.")
            );
        }

        int pageCount;
        String extractedText;
        try (PDDocument document = Loader.loadPDF(bytes)) {
            pageCount = Math.max(1, document.getNumberOfPages());
            PDFTextStripper stripper = new PDFTextStripper();
            stripper.setSortByPosition(true);
            extractedText = normalizeExtractedText(stripper.getText(document));
        } catch (InvalidPasswordException e) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "PDF_ENCRYPTED",
                    "비밀번호로 보호된 PDF는 분석할 수 없습니다. 암호 해제 후 다시 업로드해 주세요.",
                    false,
                    List.of("암호가 제거된 PDF 파일을 사용하거나 아이디어를 직접 입력해 주세요.")
            );
        } catch (IOException e) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "INVALID_PDF_FILE",
                    "유효한 PDF 파일이 아니거나 파일이 손상되었습니다.",
                    false,
                    List.of("정상적으로 열리는 PDF 파일인지 확인해 주세요.")
            );
        }

        boolean geminiActive = "gemini".equals(aiEngineRouter.activeMode());
        String summaryIdea = null;

        if (extractedText.length() < MIN_READABLE_TEXT_LENGTH) {
            if (geminiActive) {
                try {
                    GeminiPdfExtraction multimodal = extractIdeaFromScannedPdfWithGemini(bytes);
                    if (multimodal != null && hasText(multimodal.summaryIdea())) {
                        extractedText = hasText(multimodal.extractedText())
                                ? multimodal.extractedText().trim()
                                : multimodal.summaryIdea().trim();
                        summaryIdea = truncateSummary(multimodal.summaryIdea());
                    }
                } catch (Exception ex) {
                    log.warn("Multimodal PDF extraction via Gemini failed: {}", ex.getMessage());
                }
            }
            if (!hasText(summaryIdea) && extractedText.length() < MIN_READABLE_TEXT_LENGTH) {
                throw new ApiException(
                        HttpStatus.BAD_REQUEST,
                        "PDF_TEXT_UNREADABLE",
                        "스캔된 이미지 PDF이거나 추출 가능한 텍스트가 없습니다. 텍스트 기반 PDF를 올리거나 아이디어를 직접 입력해 주세요.",
                        false,
                        List.of("텍스트 복사가 가능한 PDF 파일을 올리거나 입력창에 사업 아이디어를 직접 작성해 주세요.")
                );
            }
        }

        if (!hasText(summaryIdea)) {
            if (geminiActive) {
                summaryIdea = summarizeWithGeminiOrFallback(extractedText);
            } else {
                summaryIdea = buildLocalSummaryIdea(extractedText);
            }
        }

        return new ParsePdfResponse(safeFileName, pageCount, extractedText, summaryIdea);
    }

    private GeminiPdfExtraction extractIdeaFromScannedPdfWithGemini(byte[] pdfBytes) {
        String model = appProperties.getAi().getGemini().getModel();
        String systemPrompt = """
                당신은 한국 정부지원사업(PSST) 사업계획서 코파일럿의 문서 분석가입니다.
                첨부된 PDF(스캔 문서 포함)에서 사업 아이디어와 핵심 수치·고객·해결방식·팀·수익모델 내용을 추출하세요.
                반드시 아래 JSON 형식으로만 응답하세요.
                {
                  "extractedText": "문서에서 읽은 핵심 본문 텍스트 (한국어)",
                  "summaryIdea": "PSST 슬롯 분석에 바로 투입할 수 있도록 핵심 수치와 맥락을 보존한 3~5문장 한국어 사업 아이디어 요약"
                }
                """;
        String userPrompt = "첨부된 PDF 문서에서 사업계획 아이디어 본문을 추출하고 3~5문장으로 요약해 주세요.";
        JsonNode root = geminiApiClient.generateJsonWithPdf(model, systemPrompt, userPrompt, pdfBytes, 0.2);
        String text = root.path("extractedText").asText("").trim();
        String summary = root.path("summaryIdea").asText("").trim();
        return new GeminiPdfExtraction(text, summary);
    }

    private String summarizeWithGeminiOrFallback(String extractedText) {
        try {
            String model = appProperties.getAi().getGemini().getModel();
            String clipped = extractedText.length() <= MAX_PROMPT_TEXT_CHARS
                    ? extractedText
                    : extractedText.substring(0, MAX_PROMPT_TEXT_CHARS);
            String systemPrompt = """
                    당신은 한국 정부지원사업 PSST 사업계획서 분석가입니다.
                    PDF에서 추출한 원문을 바탕으로 타겟 고객, 핵심 문제, 해결 솔루션, 차별화/수치·근거가 잘 드러나도록 3~5문장(1,500자 이내)으로 핵심 사업 아이디어를 요약하세요.
                    문서에 없는 수치는 절대 지어내지 마세요.
                    JSON 형식으로만 응답하세요: {"summaryIdea": "..."}
                    """;
            String userPrompt = "다음 PDF 추출 본문을 PSST 슬롯 분석용 핵심 아이디어로 요약해 주세요:\n\n" + clipped;
            JsonNode root = geminiApiClient.generateJson(model, systemPrompt, userPrompt, 0.2);
            String summary = root.path("summaryIdea").asText("").trim();
            if (hasText(summary)) {
                return truncateSummary(summary);
            }
        } catch (Exception ex) {
            log.warn("Gemini summary distillation failed, falling back to local summary: {}", ex.getMessage());
        }
        return buildLocalSummaryIdea(extractedText);
    }

    String buildLocalSummaryIdea(String extractedText) {
        if (!hasText(extractedText)) {
            return "";
        }
        String singleSpaced = extractedText
                .replaceAll("\\r?\\n+", " ")
                .replaceAll("\\s+", " ")
                .trim();
        return truncateSummary(singleSpaced);
    }

    private String truncateSummary(String text) {
        if (!hasText(text)) {
            return "";
        }
        String trimmed = text.trim();
        if (trimmed.length() <= MAX_SUMMARY_CHARS) {
            return trimmed;
        }
        int cut = trimmed.lastIndexOf('.', MAX_SUMMARY_CHARS - 1);
        if (cut >= MAX_SUMMARY_CHARS / 2) {
            return trimmed.substring(0, cut + 1).trim();
        }
        return trimmed.substring(0, MAX_SUMMARY_CHARS - 3).trim() + "...";
    }

    private String normalizeExtractedText(String raw) {
        if (raw == null) {
            return "";
        }
        return raw.replace("\u0000", "")
                .replaceAll("[ \\t\\x0B\\f]+", " ")
                .replaceAll(" *\\r?\\n *", "\n")
                .replaceAll("\\n{3,}", "\n\n")
                .trim();
    }

    private boolean startsWithPdfMagic(byte[] bytes) {
        if (bytes == null || bytes.length < PDF_MAGIC.length) {
            return false;
        }
        // 일부 PDF는 앞에 공백/BOM이 있을 수 있어 앞부분 16바이트 내에서 %PDF- 확인
        int scanLimit = Math.min(bytes.length - PDF_MAGIC.length, 16);
        for (int offset = 0; offset <= scanLimit; offset++) {
            boolean match = true;
            for (int i = 0; i < PDF_MAGIC.length; i++) {
                if (bytes[offset + i] != PDF_MAGIC[i]) {
                    match = false;
                    break;
                }
            }
            if (match) {
                return true;
            }
        }
        return false;
    }

    private boolean hasText(String s) {
        return s != null && !s.isBlank();
    }

    private record GeminiPdfExtraction(String extractedText, String summaryIdea) {}
}
