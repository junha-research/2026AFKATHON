import { describe, expect, it } from 'vitest';
import { toDocumentView } from '../services/documentView';
import { buildMarkdownDocument, formatSectionForClipboard, generateDocxBlob } from '../services/exporters';
import { MAX_PDF_SIZE_BYTES, PdfValidationError, validatePdfFile } from '../services/pdfParser';
import { config, draftDocument, evidence } from './apiFixture';

describe('PSST exports and PDF input', () => {
  it('builds non-empty Markdown, clipboard text, and DOCX binary with verified references (FR-007)', async () => {
    const draft = draftDocument();
    const doc = toDocumentView({
      ...draft, evidence: [evidence],
      slots: draft.slots.map((slot) => slot.id === evidence.slotId
        ? { ...slot, value: { kind: 'research', evidenceIds: [evidence.id] } }
        : slot),
    }, config.slots!.slots, {
      projectTitle: '재고 관리 도구', oneLineSummary: '소형 식당용 재고 기록 서비스', generatedAt: '2026-01-01T00:00:00Z',
    });

    const md = buildMarkdownDocument(doc);
    expect(md).toContain('1. 문제인식 (Problem)');
    expect(md).toContain('참고 출처 부록');
    expect(md).toContain(evidence.url);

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
