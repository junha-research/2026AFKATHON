package com.afkathon.psst.service.export;

import com.afkathon.psst.exception.ApiException;
import com.afkathon.psst.model.ConfidenceBadge;
import com.afkathon.psst.model.DocumentTable;
import com.afkathon.psst.model.ExecutiveSummaryItem;
import com.afkathon.psst.model.PsstDocument;
import com.afkathon.psst.model.PsstSection;
import com.afkathon.psst.model.PsstSubsection;
import com.afkathon.psst.model.SourceCitation;
import com.afkathon.psst.service.HallucinationGuardService;
import org.apache.poi.xwpf.usermodel.Borders;
import org.apache.poi.xwpf.usermodel.ParagraphAlignment;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.apache.poi.xwpf.usermodel.XWPFParagraph;
import org.apache.poi.xwpf.usermodel.XWPFRun;
import org.apache.poi.xwpf.usermodel.XWPFTable;
import org.apache.poi.xwpf.usermodel.XWPFTableCell;
import org.apache.poi.xwpf.usermodel.XWPFTableRow;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

@Service
public class DocxExportService {

    private static final String KOREAN_FONT = "맑은 고딕";
    private static final String COLOR_PRIMARY = "1E3A8A";
    private static final String COLOR_DARK = "111827";
    private static final String COLOR_MUTED = "475569";
    private static final String COLOR_MISSING_RED = "DC2626";
    private static final String COLOR_VERIFIED_TEAL = "0F766E";
    private static final String COLOR_ESTIMATED_AMBER = "B45309";
    private static final String COLOR_HEADER_BG = "1E3A8A";
    private static final String COLOR_ALT_ROW_BG = "F8FAFC";
    private static final String COLOR_BORDER = "CBD5E1";

    public byte[] generateDocx(PsstDocument doc) {
        if (doc == null) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "EMPTY_DOCUMENT",
                    "DOCX로 내보낼 PSST 사업계획서 문서가 없습니다.",
                    false,
                    List.of()
            );
        }

        try (XWPFDocument document = new XWPFDocument();
             ByteArrayOutputStream out = new ByteArrayOutputStream()) {

            renderTitleHeader(document, doc);
            renderExecutiveSummary(document, doc.executiveSummary());
            renderTableOfContents(document, doc.tableOfContents());
            renderSections(document, doc.sections());
            renderReferencesSection(document, doc.references());

            document.write(out);
            return out.toByteArray();
        } catch (IOException e) {
            throw new ApiException(
                    HttpStatus.INTERNAL_SERVER_ERROR,
                    "DOCX_GENERATION_FAILED",
                    "DOCX 파일 생성 중 오류가 발생했습니다.",
                    true,
                    List.of("잠시 후 다시 시도해 주세요.")
            );
        }
    }

    private void renderTitleHeader(XWPFDocument document, PsstDocument doc) {
        XWPFParagraph titlePara = document.createParagraph();
        titlePara.setAlignment(ParagraphAlignment.LEFT);
        titlePara.setSpacingBefore(60);
        titlePara.setSpacingAfter(100);
        titlePara.setBorderBottom(Borders.SINGLE);

        String title = nonBlank(doc.projectTitle(), "PSST 사업계획서");
        addStyledTextRuns(titlePara, title, 20, true, COLOR_DARK);

        XWPFParagraph metaPara = document.createParagraph();
        metaPara.setSpacingBefore(40);
        metaPara.setSpacingAfter(220);
        String meta = "지원 목표 사업: " + nonBlank(doc.targetProgram(), "정부지원사업 공통 PSST")
                + "   |   문서 버전: v" + Math.max(1, doc.version())
                + (hasText(doc.generatedAt()) ? "   |   생성 일시: " + doc.generatedAt().trim() : "");
        addRun(metaPara, meta, 9.5, false, COLOR_MUTED);
    }

    private void renderExecutiveSummary(XWPFDocument document, List<ExecutiveSummaryItem> summaryItems) {
        if (summaryItems == null || summaryItems.isEmpty()) {
            return;
        }
        renderSectionHeading(document, "사업 요약 (Executive Summary)");

        List<String> headers = List.of("구분", "핵심 요약 내용");
        List<List<String>> rows = new ArrayList<>();
        for (ExecutiveSummaryItem item : summaryItems) {
            if (item == null) {
                continue;
            }
            rows.add(List.of(nonBlank(item.label(), "-"), nonBlank(item.value(), "-")));
        }
        if (!rows.isEmpty()) {
            renderStyledTable(document, null, headers, rows);
        }
    }

    private void renderTableOfContents(XWPFDocument document, List<String> tocItems) {
        if (tocItems == null || tocItems.isEmpty()) {
            return;
        }
        renderSectionHeading(document, "목차 (Table of Contents)");

        for (String item : tocItems) {
            if (!hasText(item)) {
                continue;
            }
            XWPFParagraph p = document.createParagraph();
            p.setSpacingBefore(20);
            p.setSpacingAfter(40);
            p.setIndentationLeft(240);
            addRun(p, "• " + item.trim(), 10, false, COLOR_DARK);
        }
    }

    private void renderSections(XWPFDocument document, List<PsstSection> sections) {
        if (sections == null || sections.isEmpty()) {
            return;
        }
        for (PsstSection section : sections) {
            if (section == null) {
                continue;
            }
            String secTitle = nonBlank(section.sectionTitle(),
                    section.sectionCode() != null ? section.sectionCode().getDefaultTitle() : "PSST 섹션");
            renderSectionHeading(document, secTitle);

            if (hasText(section.summary())) {
                renderSummaryCallout(document, section.summary().trim());
            }

            if (section.subsections() != null) {
                for (PsstSubsection sub : section.subsections()) {
                    if (sub == null) {
                        continue;
                    }
                    renderSubsection(document, sub);
                }
            }
        }
    }

    private void renderSubsection(XWPFDocument document, PsstSubsection sub) {
        XWPFParagraph subHeading = document.createParagraph();
        subHeading.setSpacingBefore(180);
        subHeading.setSpacingAfter(80);
        subHeading.setKeepNext(true);
        addStyledTextRuns(subHeading, nonBlank(sub.title(), sub.subsectionId()), 12, true, COLOR_DARK);

        if (sub.confidenceBadges() != null && !sub.confidenceBadges().isEmpty()) {
            String badges = sub.confidenceBadges().stream()
                    .map(ConfidenceBadge::getLabel)
                    .distinct()
                    .collect(Collectors.joining("  "));
            XWPFParagraph badgePara = document.createParagraph();
            badgePara.setSpacingBefore(0);
            badgePara.setSpacingAfter(80);
            addRun(badgePara, "신뢰도 구분: ", 9, true, COLOR_MUTED);
            addStyledTextRuns(badgePara, badges, 9, true, COLOR_MUTED);
        }

        if (sub.paragraphs() != null) {
            for (String text : sub.paragraphs()) {
                if (!hasText(text)) {
                    continue;
                }
                XWPFParagraph p = document.createParagraph();
                p.setSpacingBefore(40);
                p.setSpacingAfter(90);
                addStyledTextRuns(p, text.trim(), 10, false, COLOR_DARK);
            }
        }

        if (sub.bullets() != null) {
            for (String bullet : sub.bullets()) {
                if (!hasText(bullet)) {
                    continue;
                }
                XWPFParagraph p = document.createParagraph();
                p.setSpacingBefore(20);
                p.setSpacingAfter(50);
                p.setIndentationLeft(280);
                addRun(p, "• ", 10, true, COLOR_PRIMARY);
                addStyledTextRuns(p, bullet.trim(), 10, false, COLOR_DARK);
            }
        }

        if (sub.tables() != null) {
            for (DocumentTable table : sub.tables()) {
                if (table != null) {
                    renderStyledTable(document, table.caption(), table.headers(), table.rows());
                }
            }
        }

        if (sub.citations() != null && !sub.citations().isEmpty()) {
            XWPFParagraph citHeader = document.createParagraph();
            citHeader.setSpacingBefore(80);
            citHeader.setSpacingAfter(30);
            addRun(citHeader, "인용 출처:", 9, true, COLOR_MUTED);

            for (SourceCitation c : sub.citations()) {
                if (c == null) {
                    continue;
                }
                XWPFParagraph cp = document.createParagraph();
                cp.setSpacingBefore(10);
                cp.setSpacingAfter(30);
                cp.setIndentationLeft(240);
                String line = formatCitationLine(c);
                addStyledTextRuns(cp, line, 9, false, COLOR_MUTED);
            }
        }
    }

    private void renderReferencesSection(XWPFDocument document, List<SourceCitation> references) {
        renderSectionHeading(document, "참고 출처 목록");

        if (references == null || references.isEmpty()) {
            XWPFParagraph p = document.createParagraph();
            p.setSpacingBefore(60);
            p.setSpacingAfter(100);
            addRun(p, "확인된 외부 URL 출처가 아직 등록되지 않았습니다. 필요한 객관적 통계는 실시간 웹 조사 또는 직접 입력으로 보완해 주세요.", 10, false, COLOR_MUTED);
            return;
        }

        int idx = 1;
        for (SourceCitation ref : references) {
            if (ref == null) {
                continue;
            }
            XWPFParagraph p = document.createParagraph();
            p.setSpacingBefore(30);
            p.setSpacingAfter(60);
            p.setIndentationLeft(200);
            addRun(p, (idx++) + ". ", 9.5, true, COLOR_PRIMARY);
            addStyledTextRuns(p, formatCitationLine(ref), 9.5, false, COLOR_DARK);
        }
    }

    private void renderSectionHeading(XWPFDocument document, String title) {
        XWPFParagraph p = document.createParagraph();
        p.setSpacingBefore(280);
        p.setSpacingAfter(100);
        p.setKeepNext(true);
        p.setBorderBottom(Borders.SINGLE);
        addStyledTextRuns(p, title, 14, true, COLOR_PRIMARY);
    }

    private void renderSummaryCallout(XWPFDocument document, String summary) {
        XWPFTable callout = document.createTable(1, 1);
        callout.setWidth("100%");
        callout.setCellMargins(100, 160, 100, 160);
        callout.setTopBorder(XWPFTable.XWPFBorderType.SINGLE, 4, 0, "E2E8F0");
        callout.setBottomBorder(XWPFTable.XWPFBorderType.SINGLE, 4, 0, "E2E8F0");
        callout.setRightBorder(XWPFTable.XWPFBorderType.SINGLE, 4, 0, "E2E8F0");
        callout.setLeftBorder(XWPFTable.XWPFBorderType.SINGLE, 18, 0, "2563EB");

        XWPFTableCell cell = callout.getRow(0).getCell(0);
        cell.setColor(COLOR_ALT_ROW_BG);
        XWPFParagraph p = cell.getParagraphArray(0);
        p.setSpacingBefore(20);
        p.setSpacingAfter(20);
        addStyledTextRuns(p, summary, 10, false, COLOR_DARK);

        XWPFParagraph spacer = document.createParagraph();
        spacer.setSpacingBefore(0);
        spacer.setSpacingAfter(60);
    }

    private void renderStyledTable(
            XWPFDocument document,
            String caption,
            List<String> headers,
            List<List<String>> rows
    ) {
        List<String> safeHeaders = headers != null ? headers : List.of();
        List<List<String>> safeRows = rows != null ? rows : List.of();

        int colCount = safeHeaders.size();
        for (List<String> row : safeRows) {
            if (row != null) {
                colCount = Math.max(colCount, row.size());
            }
        }
        if (colCount == 0) {
            return;
        }

        if (hasText(caption)) {
            XWPFParagraph capPara = document.createParagraph();
            capPara.setSpacingBefore(120);
            capPara.setSpacingAfter(40);
            capPara.setKeepNext(true);
            addStyledTextRuns(capPara, "표: " + caption.trim(), 9.5, true, COLOR_MUTED);
        }

        boolean hasHeader = !safeHeaders.isEmpty();
        int totalRows = (hasHeader ? 1 : 0) + safeRows.size();
        if (totalRows == 0) {
            return;
        }

        XWPFTable table = document.createTable(totalRows, colCount);
        table.setWidth("100%");
        table.setCellMargins(90, 120, 90, 120);
        table.setTopBorder(XWPFTable.XWPFBorderType.SINGLE, 6, 0, COLOR_BORDER);
        table.setBottomBorder(XWPFTable.XWPFBorderType.SINGLE, 6, 0, COLOR_BORDER);
        table.setLeftBorder(XWPFTable.XWPFBorderType.SINGLE, 6, 0, COLOR_BORDER);
        table.setRightBorder(XWPFTable.XWPFBorderType.SINGLE, 6, 0, COLOR_BORDER);
        table.setInsideHBorder(XWPFTable.XWPFBorderType.SINGLE, 4, 0, COLOR_BORDER);
        table.setInsideVBorder(XWPFTable.XWPFBorderType.SINGLE, 4, 0, COLOR_BORDER);

        int rowIdx = 0;
        if (hasHeader) {
            XWPFTableRow headerRow = table.getRow(rowIdx++);
            headerRow.setRepeatHeader(true);
            headerRow.setCantSplitRow(true);
            for (int c = 0; c < colCount; c++) {
                XWPFTableCell cell = headerRow.getCell(c);
                cell.setColor(COLOR_HEADER_BG);
                cell.setVerticalAlignment(XWPFTableCell.XWPFVertAlign.CENTER);
                XWPFParagraph cp = cell.getParagraphArray(0);
                cp.setSpacingBefore(20);
                cp.setSpacingAfter(20);
                String hText = c < safeHeaders.size() ? safeHeaders.get(c) : "";
                addRun(cp, nonBlank(hText, ""), 9.5, true, "FFFFFF");
            }
        }

        for (int r = 0; r < safeRows.size(); r++) {
            List<String> dataRow = safeRows.get(r);
            XWPFTableRow tableRow = table.getRow(rowIdx++);
            tableRow.setCantSplitRow(true);
            boolean shaded = (r % 2 == 1);
            for (int c = 0; c < colCount; c++) {
                XWPFTableCell cell = tableRow.getCell(c);
                if (shaded) {
                    cell.setColor(COLOR_ALT_ROW_BG);
                }
                cell.setVerticalAlignment(XWPFTableCell.XWPFVertAlign.CENTER);
                XWPFParagraph cp = cell.getParagraphArray(0);
                cp.setSpacingBefore(20);
                cp.setSpacingAfter(20);
                String cellText = (dataRow != null && c < dataRow.size()) ? nonBlank(dataRow.get(c), "") : "";
                addStyledTextRuns(cp, cellText, 9.5, false, COLOR_DARK);
            }
        }

        XWPFParagraph afterTable = document.createParagraph();
        afterTable.setSpacingBefore(0);
        afterTable.setSpacingAfter(80);
    }

    /**
     * 텍스트 내 [사용자 입력 필요]는 빨간색 굵은 글씨로, [출처 확인됨]/[추정치]는 구분 색상으로 강조한다.
     */
    private void addStyledTextRuns(
            XWPFParagraph paragraph,
            String text,
            double fontSize,
            boolean defaultBold,
            String defaultColor
    ) {
        if (text == null || text.isEmpty()) {
            return;
        }
        String missingToken = HallucinationGuardService.USER_INPUT_PLACEHOLDER;
        String verifiedToken = ConfidenceBadge.VERIFIED_SOURCE.getLabel();
        String estimatedToken = ConfidenceBadge.ESTIMATED.getLabel();

        int idx = 0;
        while (idx < text.length()) {
            int nextMissing = text.indexOf(missingToken, idx);
            int nextVerified = text.indexOf(verifiedToken, idx);
            int nextEstimated = text.indexOf(estimatedToken, idx);

            int nextPos = minPositive(nextMissing, nextVerified, nextEstimated);
            if (nextPos < 0) {
                addRun(paragraph, text.substring(idx), fontSize, defaultBold, defaultColor);
                break;
            }
            if (nextPos > idx) {
                addRun(paragraph, text.substring(idx, nextPos), fontSize, defaultBold, defaultColor);
            }
            if (nextPos == nextMissing) {
                addRun(paragraph, missingToken, fontSize, true, COLOR_MISSING_RED);
                idx = nextPos + missingToken.length();
            } else if (nextPos == nextVerified) {
                addRun(paragraph, verifiedToken, fontSize, true, COLOR_VERIFIED_TEAL);
                idx = nextPos + verifiedToken.length();
            } else {
                addRun(paragraph, estimatedToken, fontSize, true, COLOR_ESTIMATED_AMBER);
                idx = nextPos + estimatedToken.length();
            }
        }
    }

    private int minPositive(int a, int b, int c) {
        int min = Integer.MAX_VALUE;
        if (a >= 0) min = Math.min(min, a);
        if (b >= 0) min = Math.min(min, b);
        if (c >= 0) min = Math.min(min, c);
        return min == Integer.MAX_VALUE ? -1 : min;
    }

    private void addRun(XWPFParagraph paragraph, String text, double fontSize, boolean bold, String hexColor) {
        if (text == null || text.isEmpty()) {
            return;
        }
        String[] lines = text.split("\\r?\\n", -1);
        for (int i = 0; i < lines.length; i++) {
            XWPFRun run = paragraph.createRun();
            run.setFontFamily(KOREAN_FONT, XWPFRun.FontCharRange.eastAsia);
            run.setFontFamily(KOREAN_FONT, XWPFRun.FontCharRange.ascii);
            run.setFontFamily(KOREAN_FONT, XWPFRun.FontCharRange.hAnsi);
            run.setFontSize(fontSize);
            run.setBold(bold);
            if (hasText(hexColor)) {
                run.setColor(hexColor);
            }
            run.setText(lines[i]);
            if (i < lines.length - 1) {
                run.addBreak();
            }
        }
    }

    private String formatCitationLine(SourceCitation c) {
        String badgeLabel = hasText(c.badgeLabel())
                ? c.badgeLabel().trim()
                : (c.badge() != null ? c.badge().getLabel() : ConfidenceBadge.VERIFIED_SOURCE.getLabel());
        String title = nonBlank(c.title(), nonBlank(c.domain(), "참고 출처"));
        StringBuilder sb = new StringBuilder();
        sb.append(badgeLabel).append(" ").append(title);
        if (hasText(c.url())) {
            sb.append(" — ").append(c.url().trim());
        }
        if (hasText(c.snippet())) {
            sb.append(" (").append(c.snippet().trim().replaceAll("\\r?\\n", " ")).append(")");
        }
        return sb.toString();
    }

    private boolean hasText(String s) {
        return s != null && !s.isBlank();
    }

    private String nonBlank(String s, String fallback) {
        return hasText(s) ? s.trim() : fallback;
    }
}
