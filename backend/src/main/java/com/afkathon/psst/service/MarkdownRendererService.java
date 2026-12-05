package com.afkathon.psst.service;

import com.afkathon.psst.model.ConfidenceBadge;
import com.afkathon.psst.model.DocumentTable;
import com.afkathon.psst.model.ExecutiveSummaryItem;
import com.afkathon.psst.model.PsstDocument;
import com.afkathon.psst.model.PsstSection;
import com.afkathon.psst.model.PsstSubsection;
import com.afkathon.psst.model.SourceCitation;
import org.springframework.stereotype.Service;

import java.net.URI;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

@Service
public class MarkdownRendererService {

    private static final Pattern MD_LINK_PATTERN = Pattern.compile("\\[([^\\]]+)\\]\\(([^)]+)\\)");
    private static final Pattern MD_BOLD_PATTERN = Pattern.compile("\\*\\*(.+?)\\*\\*");
    private static final Pattern MD_CODE_PATTERN = Pattern.compile("`([^`]+)`");

    public String renderSectionMarkdown(PsstSection section) {
        if (section == null) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        String sectionTitle = nonBlank(section.sectionTitle(),
                section.sectionCode() != null ? section.sectionCode().getDefaultTitle() : "PSST 섹션");
        sb.append("## ").append(sectionTitle).append("\n\n");

        if (hasText(section.summary())) {
            for (String line : section.summary().trim().split("\\r?\\n")) {
                sb.append("> ").append(line.trim()).append("\n");
            }
            sb.append("\n");
        }

        if (section.subsections() != null) {
            for (PsstSubsection sub : section.subsections()) {
                if (sub == null) {
                    continue;
                }
                sb.append("### ").append(nonBlank(sub.title(), sub.subsectionId())).append("\n\n");

                if (sub.confidenceBadges() != null && !sub.confidenceBadges().isEmpty()) {
                    String badgesLine = sub.confidenceBadges().stream()
                            .map(ConfidenceBadge::getLabel)
                            .distinct()
                            .collect(Collectors.joining(" "));
                    sb.append("**신뢰도 배지**: ").append(badgesLine).append("\n\n");
                }

                if (sub.paragraphs() != null) {
                    for (String p : sub.paragraphs()) {
                        if (hasText(p)) {
                            sb.append(p.trim()).append("\n\n");
                        }
                    }
                }

                if (sub.bullets() != null && !sub.bullets().isEmpty()) {
                    boolean wroteBullet = false;
                    for (String b : sub.bullets()) {
                        if (hasText(b)) {
                            sb.append("- ").append(b.trim()).append("\n");
                            wroteBullet = true;
                        }
                    }
                    if (wroteBullet) {
                        sb.append("\n");
                    }
                }

                if (sub.tables() != null) {
                    for (DocumentTable table : sub.tables()) {
                        appendMarkdownTable(sb, table);
                    }
                }

                if (sub.citations() != null && !sub.citations().isEmpty()) {
                    sb.append("**인용 출처**:\n");
                    for (SourceCitation c : sub.citations()) {
                        if (c == null) {
                            continue;
                        }
                        String badgeLabel = resolveBadgeLabel(c);
                        String title = nonBlank(c.title(), nonBlank(c.domain(), "출처 자료"));
                        if (hasText(c.url())) {
                            sb.append("- ").append(badgeLabel).append(" [")
                                    .append(escapeMarkdownLinkText(title)).append("](").append(c.url().trim()).append(")\n");
                        } else {
                            sb.append("- ").append(badgeLabel).append(" ").append(title).append("\n");
                        }
                    }
                    sb.append("\n");
                }
            }
        }

        return sb.toString().trim() + "\n";
    }

    public String renderSectionPlainText(PsstSection section) {
        if (section == null) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        String sectionTitle = nonBlank(section.sectionTitle(),
                section.sectionCode() != null ? section.sectionCode().getDefaultTitle() : "PSST 섹션");
        sb.append(stripMarkdownNoise(sectionTitle)).append("\n");

        if (hasText(section.summary())) {
            sb.append(stripMarkdownNoise(section.summary())).append("\n");
        }
        sb.append("\n");

        if (section.subsections() != null) {
            for (PsstSubsection sub : section.subsections()) {
                if (sub == null) {
                    continue;
                }
                sb.append(stripMarkdownNoise(nonBlank(sub.title(), sub.subsectionId()))).append("\n");

                if (sub.confidenceBadges() != null && !sub.confidenceBadges().isEmpty()) {
                    String badgesLine = sub.confidenceBadges().stream()
                            .map(ConfidenceBadge::getLabel)
                            .distinct()
                            .collect(Collectors.joining(" "));
                    sb.append("신뢰도: ").append(badgesLine).append("\n");
                }

                if (sub.paragraphs() != null) {
                    for (String p : sub.paragraphs()) {
                        if (hasText(p)) {
                            sb.append(stripMarkdownNoise(p)).append("\n");
                        }
                    }
                }

                if (sub.bullets() != null) {
                    for (String b : sub.bullets()) {
                        if (hasText(b)) {
                            sb.append("• ").append(stripMarkdownNoise(b)).append("\n");
                        }
                    }
                }

                if (sub.tables() != null) {
                    for (DocumentTable table : sub.tables()) {
                        if (table == null) {
                            continue;
                        }
                        if (hasText(table.caption())) {
                            sb.append("[표] ").append(stripMarkdownNoise(table.caption())).append("\n");
                        }
                        if (table.headers() != null && !table.headers().isEmpty()) {
                            sb.append(table.headers().stream()
                                    .map(this::stripMarkdownNoise)
                                    .collect(Collectors.joining("\t"))).append("\n");
                        }
                        if (table.rows() != null) {
                            for (List<String> row : table.rows()) {
                                if (row != null && !row.isEmpty()) {
                                    sb.append(row.stream()
                                            .map(this::stripMarkdownNoise)
                                            .collect(Collectors.joining("\t"))).append("\n");
                                }
                            }
                        }
                    }
                }

                if (sub.citations() != null && !sub.citations().isEmpty()) {
                    for (SourceCitation c : sub.citations()) {
                        if (c == null) {
                            continue;
                        }
                        String badgeLabel = resolveBadgeLabel(c);
                        String title = nonBlank(c.title(), nonBlank(c.domain(), "출처"));
                        sb.append("참고 출처: ").append(badgeLabel).append(" ").append(stripMarkdownNoise(title));
                        if (hasText(c.url())) {
                            sb.append(" - ").append(c.url().trim());
                        }
                        sb.append("\n");
                    }
                }
                sb.append("\n");
            }
        }

        return sb.toString().trim() + "\n";
    }

    public String renderFullMarkdown(PsstDocument doc) {
        if (doc == null) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        sb.append("# ").append(nonBlank(doc.projectTitle(), "PSST 사업계획서")).append("\n\n");
        sb.append("- **지원 목표 사업**: ").append(nonBlank(doc.targetProgram(), "정부지원사업 공통 PSST")).append("\n");
        sb.append("- **문서 버전**: v").append(Math.max(1, doc.version())).append("\n");
        if (hasText(doc.generatedAt())) {
            sb.append("- **생성 일시**: ").append(doc.generatedAt().trim()).append("\n");
        }
        sb.append("\n");

        if (doc.executiveSummary() != null && !doc.executiveSummary().isEmpty()) {
            sb.append("## 사업 요약 (Executive Summary)\n\n");
            sb.append("| 항목 | 내용 |\n");
            sb.append("| --- | --- |\n");
            for (ExecutiveSummaryItem item : doc.executiveSummary()) {
                if (item == null) {
                    continue;
                }
                sb.append("| ").append(escapeTableCell(nonBlank(item.label(), "-")))
                        .append(" | ").append(escapeTableCell(nonBlank(item.value(), "-")))
                        .append(" |\n");
            }
            sb.append("\n");
        }

        if (doc.tableOfContents() != null && !doc.tableOfContents().isEmpty()) {
            sb.append("## 목차\n\n");
            for (String entry : doc.tableOfContents()) {
                if (hasText(entry)) {
                    sb.append("- ").append(entry.trim()).append("\n");
                }
            }
            sb.append("\n---\n\n");
        }

        if (doc.sections() != null) {
            for (PsstSection section : doc.sections()) {
                if (section == null) {
                    continue;
                }
                sb.append(renderSectionMarkdown(section)).append("\n");
            }
        }

        sb.append(renderReferencesMarkdown(doc.references()));
        return sb.toString().trim() + "\n";
    }

    public String renderReferencesMarkdown(List<SourceCitation> references) {
        StringBuilder sb = new StringBuilder();
        sb.append("## 참고 출처 목록\n\n");
        if (references == null || references.isEmpty()) {
            sb.append("- 확인된 외부 URL 출처가 아직 없습니다. 필요한 객관적 통계는 실시간 웹 조사 또는 직접 입력으로 보완해 주세요.\n");
            return sb.toString();
        }
        int idx = 1;
        for (SourceCitation ref : references) {
            if (ref == null) {
                continue;
            }
            String badgeLabel = resolveBadgeLabel(ref);
            String title = nonBlank(ref.title(), nonBlank(ref.domain(), "참고 자료"));
            sb.append(idx++).append(". ").append(badgeLabel).append(" ");
            if (hasText(ref.url())) {
                sb.append("[").append(escapeMarkdownLinkText(title)).append("](").append(ref.url().trim()).append(")");
                sb.append(" (`").append(ref.url().trim()).append("`)");
            } else {
                sb.append(title);
            }
            if (hasText(ref.snippet())) {
                sb.append(" — ").append(ref.snippet().trim().replaceAll("\\r?\\n", " "));
            }
            sb.append("\n");
        }
        return sb.toString();
    }

    public String renderPrintHtml(PsstDocument doc) {
        if (doc == null) {
            return "<!DOCTYPE html><html lang=\"ko\"><head><meta charset=\"UTF-8\"></head><body></body></html>";
        }
        String title = nonBlank(doc.projectTitle(), "PSST 사업계획서");
        StringBuilder html = new StringBuilder();
        html.append("""
                <!DOCTYPE html>
                <html lang="ko">
                <head>
                <meta charset="UTF-8">
                <meta name="viewport" content="width=device-width, initial-scale=1.0">
                <title>""").append(escapeHtml(title)).append("""
                </title>
                <style>
                  @page {
                    size: A4;
                    margin: 18mm 16mm;
                  }
                  * { box-sizing: border-box; }
                  body {
                    font-family: 'Malgun Gothic', 'Apple SD Gothic Neo', 'Noto Sans KR', sans-serif;
                    color: #111827;
                    background: #ffffff;
                    line-height: 1.65;
                    font-size: 10.5pt;
                    margin: 0;
                    padding: 24px;
                  }
                  .doc-container {
                    max-width: 820px;
                    margin: 0 auto;
                  }
                  .doc-header {
                    border-bottom: 2.5px solid #1e3a8a;
                    padding-bottom: 14px;
                    margin-bottom: 20px;
                  }
                  .doc-title {
                    font-size: 20pt;
                    font-weight: 700;
                    color: #0f172a;
                    margin: 0 0 8px 0;
                  }
                  .doc-meta {
                    font-size: 9.5pt;
                    color: #475569;
                    display: flex;
                    flex-wrap: wrap;
                    gap: 14px;
                  }
                  h2 {
                    font-size: 14pt;
                    color: #1e3a8a;
                    border-left: 4px solid #2563eb;
                    padding-left: 10px;
                    margin: 26px 0 12px 0;
                    page-break-after: avoid;
                    break-after: avoid;
                  }
                  h3 {
                    font-size: 11.5pt;
                    color: #1e293b;
                    margin: 16px 0 8px 0;
                    page-break-after: avoid;
                    break-after: avoid;
                  }
                  .section-summary {
                    background: #f8fafc;
                    border: 1px solid #e2e8f0;
                    border-left: 3px solid #64748b;
                    padding: 10px 12px;
                    margin: 8px 0 14px 0;
                    color: #334155;
                    font-size: 10pt;
                  }
                  .badges-row {
                    margin: 6px 0 10px 0;
                    display: flex;
                    flex-wrap: wrap;
                    gap: 6px;
                  }
                  .badge-pill {
                    display: inline-block;
                    padding: 2px 8px;
                    border-radius: 9999px;
                    font-size: 8.5pt;
                    font-weight: 600;
                  }
                  .badge-verified { background: #ccfbf1; color: #0f766e; border: 1px solid #99f6e4; }
                  .badge-estimated { background: #fef3c7; color: #b45309; border: 1px solid #fde68a; }
                  .badge-user { background: #e0e7ff; color: #3730a3; border: 1px solid #c7d2fe; }
                  .missing-highlight {
                    display: inline-block;
                    background: #fee2e2;
                    color: #b91c1c;
                    border: 1px solid #fca5a5;
                    font-weight: 700;
                    padding: 0 5px;
                    border-radius: 4px;
                  }
                  p { margin: 6px 0 10px 0; }
                  ul { margin: 6px 0 12px 20px; padding: 0; }
                  li { margin: 4px 0; }
                  .table-caption {
                    font-size: 9.5pt;
                    font-weight: 700;
                    color: #334155;
                    margin: 12px 0 4px 0;
                    page-break-after: avoid;
                    break-after: avoid;
                  }
                  table {
                    width: 100%;
                    border-collapse: collapse;
                    margin: 6px 0 14px 0;
                    font-size: 9.5pt;
                    page-break-inside: avoid;
                    break-inside: avoid;
                  }
                  tr {
                    page-break-inside: avoid;
                    break-inside: avoid;
                  }
                  th, td {
                    border: 1px solid #cbd5e1;
                    padding: 7px 9px;
                    text-align: left;
                    vertical-align: top;
                  }
                  th {
                    background: #eff6ff;
                    color: #1e3a8a;
                    font-weight: 700;
                  }
                  .toc-box {
                    background: #f8fafc;
                    border: 1px solid #e2e8f0;
                    padding: 12px 16px;
                    margin: 14px 0 20px 0;
                    page-break-inside: avoid;
                    break-inside: avoid;
                  }
                  .citations-box {
                    font-size: 9pt;
                    color: #475569;
                    margin-top: 6px;
                  }
                  .references-list li {
                    margin: 6px 0;
                    word-break: break-all;
                  }
                  a { color: #1d4ed8; text-decoration: underline; }
                  @media print {
                    body { padding: 0; }
                    .doc-container { max-width: 100%; }
                  }
                </style>
                </head>
                <body>
                <div class="doc-container">
                """);

        html.append("<header class=\"doc-header\">");
        html.append("<h1 class=\"doc-title\">").append(formatEscapedTextWithBadges(title)).append("</h1>");
        html.append("<div class=\"doc-meta\">");
        html.append("<span><strong>지원사업 트랙:</strong> ")
                .append(escapeHtml(nonBlank(doc.targetProgram(), "정부지원사업 공통 PSST"))).append("</span>");
        html.append("<span><strong>버전:</strong> v").append(Math.max(1, doc.version())).append("</span>");
        if (hasText(doc.generatedAt())) {
            html.append("<span><strong>생성 일시:</strong> ").append(escapeHtml(doc.generatedAt().trim())).append("</span>");
        }
        html.append("</div></header>");

        if (doc.executiveSummary() != null && !doc.executiveSummary().isEmpty()) {
            html.append("<h2>사업 요약 (Executive Summary)</h2>");
            html.append("<table><thead><tr><th style=\"width:28%;\">항목</th><th>내용</th></tr></thead><tbody>");
            for (ExecutiveSummaryItem item : doc.executiveSummary()) {
                if (item == null) {
                    continue;
                }
                html.append("<tr><td><strong>").append(formatEscapedTextWithBadges(nonBlank(item.label(), "-")))
                        .append("</strong></td><td>").append(formatEscapedTextWithBadges(nonBlank(item.value(), "-")))
                        .append("</td></tr>");
            }
            html.append("</tbody></table>");
        }

        if (doc.tableOfContents() != null && !doc.tableOfContents().isEmpty()) {
            html.append("<div class=\"toc-box\"><strong>목차</strong><ul>");
            for (String tocItem : doc.tableOfContents()) {
                if (hasText(tocItem)) {
                    html.append("<li>").append(escapeHtml(tocItem.trim())).append("</li>");
                }
            }
            html.append("</ul></div>");
        }

        if (doc.sections() != null) {
            for (PsstSection section : doc.sections()) {
                if (section == null) {
                    continue;
                }
                String secTitle = nonBlank(section.sectionTitle(),
                        section.sectionCode() != null ? section.sectionCode().getDefaultTitle() : "PSST 섹션");
                html.append("<section>");
                html.append("<h2>").append(formatEscapedTextWithBadges(secTitle)).append("</h2>");
                if (hasText(section.summary())) {
                    html.append("<div class=\"section-summary\">")
                            .append(formatEscapedTextWithBadges(section.summary().trim()).replace("\n", "<br>"))
                            .append("</div>");
                }
                if (section.subsections() != null) {
                    for (PsstSubsection sub : section.subsections()) {
                        if (sub == null) {
                            continue;
                        }
                        html.append("<h3>").append(formatEscapedTextWithBadges(nonBlank(sub.title(), sub.subsectionId()))).append("</h3>");
                        if (sub.confidenceBadges() != null && !sub.confidenceBadges().isEmpty()) {
                            html.append("<div class=\"badges-row\">");
                            for (ConfidenceBadge badge : sub.confidenceBadges()) {
                                if (badge != null) {
                                    html.append(renderBadgePillHtml(badge));
                                }
                            }
                            html.append("</div>");
                        }
                        if (sub.paragraphs() != null) {
                            for (String p : sub.paragraphs()) {
                                if (hasText(p)) {
                                    html.append("<p>").append(formatEscapedTextWithBadges(p.trim())).append("</p>");
                                }
                            }
                        }
                        if (sub.bullets() != null && !sub.bullets().isEmpty()) {
                            html.append("<ul>");
                            for (String b : sub.bullets()) {
                                if (hasText(b)) {
                                    html.append("<li>").append(formatEscapedTextWithBadges(b.trim())).append("</li>");
                                }
                            }
                            html.append("</ul>");
                        }
                        if (sub.tables() != null) {
                            for (DocumentTable table : sub.tables()) {
                                appendHtmlTable(html, table);
                            }
                        }
                        if (sub.citations() != null && !sub.citations().isEmpty()) {
                            html.append("<div class=\"citations-box\"><strong>인용 출처:</strong><ul>");
                            for (SourceCitation c : sub.citations()) {
                                if (c != null) {
                                    appendHtmlCitationItem(html, c);
                                }
                            }
                            html.append("</ul></div>");
                        }
                    }
                }
                html.append("</section>");
            }
        }

        html.append("<section>");
        html.append("<h2>참고 출처 목록</h2>");
        if (doc.references() == null || doc.references().isEmpty()) {
            html.append("<p>확인된 외부 URL 출처가 아직 없습니다.</p>");
        } else {
            html.append("<ol class=\"references-list\">");
            for (SourceCitation ref : doc.references()) {
                if (ref != null) {
                    appendHtmlCitationItem(html, ref);
                }
            }
            html.append("</ol>");
        }
        html.append("</section>");

        html.append("</div></body></html>");
        return html.toString();
    }

    private void appendMarkdownTable(StringBuilder sb, DocumentTable table) {
        if (table == null) {
            return;
        }
        List<String> headers = table.headers() != null ? table.headers() : List.of();
        List<List<String>> rows = table.rows() != null ? table.rows() : List.of();
        int cols = headers.size();
        for (List<String> row : rows) {
            if (row != null) {
                cols = Math.max(cols, row.size());
            }
        }
        if (cols == 0) {
            return;
        }
        if (hasText(table.caption())) {
            sb.append("**표: ").append(table.caption().trim()).append("**\n\n");
        }
        sb.append("|");
        for (int i = 0; i < cols; i++) {
            String h = i < headers.size() ? headers.get(i) : "항목 " + (i + 1);
            sb.append(" ").append(escapeTableCell(h)).append(" |");
        }
        sb.append("\n|");
        for (int i = 0; i < cols; i++) {
            sb.append(" --- |");
        }
        sb.append("\n");
        for (List<String> row : rows) {
            sb.append("|");
            for (int i = 0; i < cols; i++) {
                String cell = (row != null && i < row.size()) ? row.get(i) : "";
                sb.append(" ").append(escapeTableCell(cell)).append(" |");
            }
            sb.append("\n");
        }
        sb.append("\n");
    }

    private void appendHtmlTable(StringBuilder html, DocumentTable table) {
        if (table == null) {
            return;
        }
        List<String> headers = table.headers() != null ? table.headers() : List.of();
        List<List<String>> rows = table.rows() != null ? table.rows() : List.of();
        int cols = headers.size();
        for (List<String> row : rows) {
            if (row != null) {
                cols = Math.max(cols, row.size());
            }
        }
        if (cols == 0) {
            return;
        }
        if (hasText(table.caption())) {
            html.append("<div class=\"table-caption\">표: ")
                    .append(formatEscapedTextWithBadges(table.caption().trim()))
                    .append("</div>");
        }
        html.append("<table>");
        if (!headers.isEmpty()) {
            html.append("<thead><tr>");
            for (int i = 0; i < cols; i++) {
                String h = i < headers.size() ? headers.get(i) : "";
                html.append("<th>").append(formatEscapedTextWithBadges(h)).append("</th>");
            }
            html.append("</tr></thead>");
        }
        html.append("<tbody>");
        for (List<String> row : rows) {
            html.append("<tr>");
            for (int i = 0; i < cols; i++) {
                String cell = (row != null && i < row.size()) ? row.get(i) : "";
                html.append("<td>").append(formatEscapedTextWithBadges(cell)).append("</td>");
            }
            html.append("</tr>");
        }
        html.append("</tbody></table>");
    }

    private void appendHtmlCitationItem(StringBuilder html, SourceCitation c) {
        String badgeLabel = resolveBadgeLabel(c);
        String title = nonBlank(c.title(), nonBlank(c.domain(), "출처 자료"));
        String safeUrl = sanitizeHttpUrl(c.url());
        html.append("<li>").append(formatEscapedTextWithBadges(badgeLabel)).append(" ");
        if (safeUrl != null) {
            html.append("<a href=\"").append(escapeHtml(safeUrl))
                    .append("\" target=\"_blank\" rel=\"noopener noreferrer\">")
                    .append(escapeHtml(title)).append("</a>")
                    .append(" <span style=\"color:#64748b;\">(").append(escapeHtml(safeUrl)).append(")</span>");
        } else {
            html.append(escapeHtml(title));
        }
        if (hasText(c.snippet())) {
            html.append(" — ").append(formatEscapedTextWithBadges(c.snippet().trim()));
        }
        html.append("</li>");
    }

    private String renderBadgePillHtml(ConfidenceBadge badge) {
        return switch (badge) {
            case VERIFIED_SOURCE -> "<span class=\"badge-pill badge-verified\">" + escapeHtml(badge.getLabel()) + "</span>";
            case ESTIMATED -> "<span class=\"badge-pill badge-estimated\">" + escapeHtml(badge.getLabel()) + "</span>";
            case USER_INPUT_REQUIRED -> "<span class=\"missing-highlight\">" + escapeHtml(badge.getLabel()) + "</span>";
            case USER_PROVIDED -> "<span class=\"badge-pill badge-user\">" + escapeHtml(badge.getLabel()) + "</span>";
        };
    }

    private String formatEscapedTextWithBadges(String raw) {
        String escaped = escapeHtml(raw == null ? "" : raw);
        escaped = escaped.replace(
                ConfidenceBadge.USER_INPUT_REQUIRED.getLabel(),
                "<span class=\"missing-highlight\">" + ConfidenceBadge.USER_INPUT_REQUIRED.getLabel() + "</span>"
        );
        escaped = escaped.replace(
                ConfidenceBadge.VERIFIED_SOURCE.getLabel(),
                "<span class=\"badge-pill badge-verified\">" + ConfidenceBadge.VERIFIED_SOURCE.getLabel() + "</span>"
        );
        escaped = escaped.replace(
                ConfidenceBadge.ESTIMATED.getLabel(),
                "<span class=\"badge-pill badge-estimated\">" + ConfidenceBadge.ESTIMATED.getLabel() + "</span>"
        );
        return escaped;
    }

    private String escapeHtml(String input) {
        if (input == null || input.isEmpty()) {
            return "";
        }
        StringBuilder out = new StringBuilder(input.length() + 16);
        for (int i = 0; i < input.length(); i++) {
            char ch = input.charAt(i);
            switch (ch) {
                case '&' -> out.append("&amp;");
                case '<' -> out.append("&lt;");
                case '>' -> out.append("&gt;");
                case '"' -> out.append("&quot;");
                case '\'' -> out.append("&#x27;");
                default -> out.append(ch);
            }
        }
        return out.toString();
    }

    private String sanitizeHttpUrl(String rawUrl) {
        if (!hasText(rawUrl)) {
            return null;
        }
        try {
            URI uri = URI.create(rawUrl.trim());
            String scheme = uri.getScheme();
            if (scheme != null && (scheme.equalsIgnoreCase("http") || scheme.equalsIgnoreCase("https"))
                    && hasText(uri.getHost())) {
                return uri.toString();
            }
        } catch (IllegalArgumentException ignored) {
        }
        return null;
    }

    private String stripMarkdownNoise(String raw) {
        if (raw == null) {
            return "";
        }
        String text = raw.trim();
        text = text.replaceFirst("^#{1,6}\\s+", "");
        text = text.replaceFirst("^>\\s*", "");
        Matcher linkMatcher = MD_LINK_PATTERN.matcher(text);
        text = linkMatcher.replaceAll("$1 ($2)");
        text = MD_BOLD_PATTERN.matcher(text).replaceAll("$1");
        text = MD_CODE_PATTERN.matcher(text).replaceAll("$1");
        return text.trim();
    }

    private String escapeTableCell(String cell) {
        if (cell == null) {
            return "";
        }
        return cell.trim()
                .replace("|", "\\|")
                .replaceAll("\\r?\\n", " ");
    }

    private String escapeMarkdownLinkText(String text) {
        return text.replace("[", "\\[").replace("]", "\\]");
    }

    private String resolveBadgeLabel(SourceCitation c) {
        if (hasText(c.badgeLabel())) {
            return c.badgeLabel().trim();
        }
        if (c.badge() != null) {
            return c.badge().getLabel();
        }
        return ConfidenceBadge.VERIFIED_SOURCE.getLabel();
    }

    private boolean hasText(String s) {
        return s != null && !s.isBlank();
    }

    private String nonBlank(String s, String fallback) {
        return hasText(s) ? s.trim() : fallback;
    }
}
