import type { ProgressCallback } from './copilotService';

export const MAX_PDF_SIZE_BYTES = 20 * 1024 * 1024;
const MAX_LOCAL_PAGES = 25;
const MAX_IDEA_TEXT_CHARS = 4500;

export class PdfValidationError extends Error {
  constructor(message: string) {
    super(message);
    this.name = 'PdfValidationError';
  }
}

export function validatePdfFile(file: File): void {
  const isPdfExtension = file.name.toLowerCase().endsWith('.pdf');
  const isPdfMime =
    file.type === 'application/pdf' || file.type === 'application/x-pdf' || file.type === '';

  if (!isPdfExtension && file.type !== 'application/pdf') {
    throw new PdfValidationError('PDF(.pdf) 파일만 업로드할 수 있습니다.');
  }
  if (!isPdfMime && !isPdfExtension) {
    throw new PdfValidationError('올바른 PDF 파일 형식이 아닙니다.');
  }
  if (file.size === 0) {
    throw new PdfValidationError('비어 있는 PDF 파일입니다. 내용을 포함한 파일을 올려 주세요.');
  }
  if (file.size > MAX_PDF_SIZE_BYTES) {
    throw new PdfValidationError('PDF 파일 크기는 20MB 이하만 업로드할 수 있습니다.');
  }
}

export async function extractTextFromPdfLocally(
  file: File,
  onProgress?: ProgressCallback,
): Promise<{
  fileName: string;
  fileSize: number;
  pageCount: number;
  extractedText: string;
}> {
  validatePdfFile(file);

  onProgress?.('PDF 문서를 불러오는 중...', 20);
  const [pdfjsLib, workerModule] = await Promise.all([
    import('pdfjs-dist'),
    import('pdfjs-dist/build/pdf.worker.min.mjs?url'),
  ]);
  pdfjsLib.GlobalWorkerOptions.workerSrc = workerModule.default;

  const buffer =
    typeof file.arrayBuffer === 'function'
      ? await file.arrayBuffer()
      : await new Response(file).arrayBuffer();

  const loadingTask = pdfjsLib.getDocument({ data: new Uint8Array(buffer) });
  const pdf = await loadingTask.promise;

  const pagesToRead = Math.min(pdf.numPages, MAX_LOCAL_PAGES);
  const pageTexts: string[] = [];

  for (let pageNum = 1; pageNum <= pagesToRead; pageNum += 1) {
    const page = await pdf.getPage(pageNum);
    const content = await page.getTextContent();
    const lines = content.items
      .map((item) => ('str' in item ? item.str : ''))
      .filter(Boolean)
      .join(' ')
      .replace(/\s+/g, ' ')
      .trim();

    if (lines) {
      pageTexts.push(lines);
    }

    onProgress?.(
      `PDF 페이지 텍스트 추출 중 (${pageNum}/${pagesToRead})...`,
      20 + Math.round((pageNum / pagesToRead) * 70),
    );
  }

  const combined = pageTexts.join('\n\n').trim();
  if (combined.length < 10) {
    throw new PdfValidationError(
      'PDF에서 읽을 수 있는 텍스트를 찾지 못했습니다. 이미지 스캔본이라면 텍스트가 포함된 PDF를 올리거나 아래 입력창에 직접 작성해 주세요.',
    );
  }

  const truncated =
    combined.length > MAX_IDEA_TEXT_CHARS
      ? `${combined.slice(0, MAX_IDEA_TEXT_CHARS - 1).trim()}…`
      : combined;

  onProgress?.('PDF 텍스트 추출 완료', 100);

  return {
    fileName: file.name,
    fileSize: file.size,
    pageCount: pdf.numPages,
    extractedText: truncated,
  };
}
