import { describe, expect, it } from 'vitest';
import { DEFAULT_EXAMPLE_IDEA, PSST_CATEGORY_ORDER } from '../data/psstSchema';
import { buildMarkdownDocument, formatSectionForClipboard, generateDocxBlob } from '../services/exporters';
import {
  analyzeIdeaLocally,
  applyChatReplyLocally,
  applyImprovementToDocumentLocally,
  applySectionChatEditLocally,
  generatePsstDocumentLocally,
  gradePsstDocumentLocally,
  researchSlotLocally,
} from '../services/mockCopilotEngine';
import { MAX_PDF_SIZE_BYTES, PdfValidationError, validatePdfFile } from '../services/pdfParser';

describe('PSST Copilot Engine & Exporters', () => {
  it('extracts P·S·S·T slots and distinguishes filled vs pending slots (FR-002)', () => {
    const analyzed = analyzeIdeaLocally(DEFAULT_EXAMPLE_IDEA.prompt);
    expect(analyzed.slots.length).toBeGreaterThanOrEqual(10);
    expect(analyzed.slots.some((s) => s.status === 'filled')).toBe(true);
    expect(analyzed.slots.some((s) => s.status === 'needs_research')).toBe(true);
    expect(analyzed.slots.some((s) => s.status === 'needs_question')).toBe(true);
  });

  it('adds source URLs and reliability badges on research, and guards on failure (FR-003, NFR-002)', () => {
    const analyzed = analyzeIdeaLocally(DEFAULT_EXAMPLE_IDEA.prompt);
    const marketSlot = analyzed.slots.find((s) => s.id === 'p-market')!;

    const successSlot = researchSlotLocally(marketSlot, DEFAULT_EXAMPLE_IDEA.prompt);
    expect(successSlot.status).toBe('filled');
    expect(successSlot.sources.length).toBeGreaterThanOrEqual(1);
    expect(successSlot.sources[0].url).toMatch(/^https?:\/\//);
    expect(successSlot.reliability).toBe('출처 확인됨');

    const failedSlot = researchSlotLocally(marketSlot, DEFAULT_EXAMPLE_IDEA.prompt, {
      simulateFailure: true,
    });
    expect(failedSlot.status).toBe('needs_user_input');
    expect(failedSlot.reliability).toBe('사용자 입력 필요');
    expect(failedSlot.researchError).toBeTruthy();
  });

  it('applies chat reply to target slot and advances to next question (FR-003)', () => {
    const analyzed = analyzeIdeaLocally(DEFAULT_EXAMPLE_IDEA.prompt);
    const firstId = analyzed.firstActiveSlotId!;
    const reply = applyChatReplyLocally(
      '협약 3개월 내 수도권 카페 10곳에서 파일럿 검증을 진행할 계획입니다.',
      firstId,
      analyzed.slots,
    );
    const updated = reply.updatedSlots.find((s) => s.id === firstId)!;
    expect(updated.status).toBe('filled');
    expect(updated.value).toContain('파일럿 검증');
    expect(reply.nextActiveSlotId).not.toBe(firstId);
  });

  it('generates PSST doc with [사용자 입력 필요] preserved and modifies only target section on one-click apply (FR-004, FR-005, FR-006)', () => {
    const analyzed = analyzeIdeaLocally(DEFAULT_EXAMPLE_IDEA.prompt);
    const doc = generatePsstDocumentLocally(
      analyzed.projectTitle,
      DEFAULT_EXAMPLE_IDEA.prompt,
      analyzed.slots,
    );

    PSST_CATEGORY_ORDER.forEach((cat) => {
      expect(doc.sections[cat].bullets.length).toBeGreaterThan(0);
      expect(doc.sections[cat].table.rows.length).toBeGreaterThan(0);
    });
    expect(doc.sections.T.bullets.join(' ')).toContain('[사용자 입력 필요]');

    const initialReport = gradePsstDocumentLocally(doc);
    expect(initialReport.totalScore).toBeGreaterThan(0);
    expect(initialReport.criteria.every((c) => c.quotedEvidence.length > 0)).toBe(true);

    const scaleupSug = initialReport.criteria.find((c) => c.id === 'crit-scaleup')!
      .suggestions[0];
    const improvedDoc = applyImprovementToDocumentLocally(doc, scaleupSug);

    // 대상 섹션(S2)은 수정되고 다른 섹션(P, S1, T)은 유지된다
    expect(improvedDoc.sections.S2).not.toEqual(doc.sections.S2);
    expect(improvedDoc.sections.P).toEqual(doc.sections.P);
    expect(improvedDoc.sections.S1).toEqual(doc.sections.S1);
    expect(improvedDoc.sections.T).toEqual(doc.sections.T);

    const regradedReport = gradePsstDocumentLocally(improvedDoc, [scaleupSug.id]);
    expect(regradedReport.totalScore).toBeGreaterThan(initialReport.totalScore);

    const chatEditedDoc = applySectionChatEditLocally(
      improvedDoc,
      'T',
      '공동창업자 CTO 10년 경력 추가',
    );
    expect(chatEditedDoc.sections.T.bullets.at(-1)).toContain('CTO 10년 경력');
    expect(chatEditedDoc.sections.P).toEqual(improvedDoc.sections.P);
  });

  it('builds non-empty Markdown, clipboard text, and DOCX binary with verified references (FR-007)', async () => {
    const analyzed = analyzeIdeaLocally(DEFAULT_EXAMPLE_IDEA.prompt);
    const researchedSlots = analyzed.slots.map((s) =>
      s.id === 'p-market' ? researchSlotLocally(s, DEFAULT_EXAMPLE_IDEA.prompt) : s,
    );
    const doc = generatePsstDocumentLocally(
      analyzed.projectTitle,
      DEFAULT_EXAMPLE_IDEA.prompt,
      researchedSlots,
    );

    const md = buildMarkdownDocument(doc);
    expect(md).toContain('1. 문제인식 (Problem)');
    expect(md).toContain('참고 출처 부록');
    expect(md).toContain('https://kostat.go.kr');

    const clip = formatSectionForClipboard(doc.sections.P);
    expect(clip).toContain('[1. 문제인식 (Problem)]');

    const docxBlob = await generateDocxBlob(doc);
    expect(docxBlob.size).toBeGreaterThan(1000);
  });

  it('validates uploaded PDF extension, empty file, and size limit', () => {
    const validFile = new File(['%PDF-1.4 content'], 'idea.pdf', {
      type: 'application/pdf',
    });
    expect(() => validatePdfFile(validFile)).not.toThrow();

    const nonPdf = new File(['hello'], 'idea.txt', { type: 'text/plain' });
    expect(() => validatePdfFile(nonPdf)).toThrow(PdfValidationError);

    const emptyPdf = new File([], 'empty.pdf', { type: 'application/pdf' });
    expect(() => validatePdfFile(emptyPdf)).toThrow(PdfValidationError);

    const hugeFile = new File(['x'], 'huge.pdf', { type: 'application/pdf' });
    Object.defineProperty(hugeFile, 'size', { value: MAX_PDF_SIZE_BYTES + 1 });
    expect(() => validatePdfFile(hugeFile)).toThrow(PdfValidationError);
  });
});
