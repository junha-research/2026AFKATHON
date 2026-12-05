import type {
  ChatMessage,
  GradingReport,
  ImprovementSuggestion,
  PsstCategoryKey,
  PsstDocument,
  PsstSlot,
  UploadedPdfMeta,
} from '../types/psst';
import {
  analyzeIdeaLocally,
  applyChatReplyLocally,
  applyImprovementToDocumentLocally,
  applySectionChatEditLocally,
  generatePsstDocumentLocally,
  gradePsstDocumentLocally,
  researchSlotLocally,
} from './mockCopilotEngine';
import {
  extractTextFromPdfLocally,
  PdfValidationError,
  validatePdfFile,
} from './pdfParser';

const API_BASE_URL = (import.meta.env.VITE_API_BASE_URL ?? '').trim().replace(/\/$/, '');

export const isRemoteApiConfigured = Boolean(API_BASE_URL);

export class CopilotServiceError extends Error {
  status?: number;
  isRateLimited: boolean;

  constructor(message: string, status?: number) {
    super(message);
    this.name = 'CopilotServiceError';
    this.status = status;
    this.isRateLimited = status === 429;
  }
}

export type ProgressCallback = (label: string, percent: number) => void;

async function delay(ms: number): Promise<void> {
  return new Promise((resolve) => setTimeout(resolve, ms));
}

async function postJson<T>(path: string, body: unknown): Promise<T> {
  const controller = new AbortController();
  const timeout = window.setTimeout(() => controller.abort(), 24000);
  try {
    const res = await fetch(`${API_BASE_URL}${path}`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify(body),
      signal: controller.signal,
    });
    if (res.status === 429) {
      throw new CopilotServiceError(
        '요청 횟수 제한(Rate Limit)을 초과했습니다. 잠시 후 다시 시도해 주세요.',
        429,
      );
    }
    if (!res.ok) {
      throw new CopilotServiceError(
        `서버 응답 오류가 발생했습니다. (HTTP ${res.status})`,
        res.status,
      );
    }
    return (await res.json()) as T;
  } catch (err) {
    if (err instanceof CopilotServiceError) throw err;
    if (err instanceof DOMException && err.name === 'AbortError') {
      throw new CopilotServiceError('응답 시간이 초과되었습니다. 다시 시도해 주세요.');
    }
    throw new CopilotServiceError('네트워크 연결에 실패했습니다. 잠시 후 다시 시도해 주세요.');
  } finally {
    window.clearTimeout(timeout);
  }
}

export async function parseIdeaPdf(
  file: File,
  onProgress?: ProgressCallback,
): Promise<{
  extractedText: string;
  meta: UploadedPdfMeta;
}> {
  try {
    validatePdfFile(file);
  } catch (err) {
    if (err instanceof PdfValidationError) {
      throw new CopilotServiceError(err.message);
    }
    throw err;
  }

  if (isRemoteApiConfigured) {
    onProgress?.('서버로 PDF를 전송해 사업 아이디어를 추출하는 중...', 45);
    const controller = new AbortController();
    const timeout = window.setTimeout(() => controller.abort(), 30000);
    try {
      const formData = new FormData();
      formData.append('file', file);
      const res = await fetch(`${API_BASE_URL}/api/parse-pdf`, {
        method: 'POST',
        body: formData,
        signal: controller.signal,
      });
      if (res.status === 429) {
        throw new CopilotServiceError(
          '요청 횟수 제한(Rate Limit)을 초과했습니다. 잠시 후 다시 시도해 주세요.',
          429,
        );
      }
      if (res.status === 413) {
        throw new CopilotServiceError(
          'PDF 파일 용량이 서버 허용 한도를 초과했습니다.',
          413,
        );
      }
      if (!res.ok) {
        throw new CopilotServiceError(
          `PDF 분석 요청 중 오류가 발생했습니다. (HTTP ${res.status})`,
          res.status,
        );
      }
      const data = (await res.json()) as {
        extractedText?: string;
        summaryIdea?: string;
        fileName?: string;
        pageCount?: number;
      };
      const text = (data.summaryIdea ?? data.extractedText ?? '').trim();
      if (!text) {
        throw new CopilotServiceError(
          'PDF에서 사업 아이디어 텍스트를 추출하지 못했습니다.',
        );
      }
      onProgress?.('PDF 분석 완료', 100);
      return {
        extractedText: text,
        meta: {
          fileName: data.fileName ?? file.name,
          fileSize: file.size,
          pageCount: data.pageCount ?? 1,
          extractedLength: text.length,
        },
      };
    } catch (err) {
      if (err instanceof CopilotServiceError) throw err;
      if (err instanceof DOMException && err.name === 'AbortError') {
        throw new CopilotServiceError('PDF 분석 시간이 초과되었습니다. 다시 시도해 주세요.');
      }
      throw new CopilotServiceError('PDF 업로드 중 네트워크 오류가 발생했습니다.');
    } finally {
      window.clearTimeout(timeout);
    }
  }

  try {
    const parsed = await extractTextFromPdfLocally(file, onProgress);
    return {
      extractedText: parsed.extractedText,
      meta: {
        fileName: parsed.fileName,
        fileSize: parsed.fileSize,
        pageCount: parsed.pageCount,
        extractedLength: parsed.extractedText.length,
      },
    };
  } catch (err) {
    if (err instanceof PdfValidationError) {
      throw new CopilotServiceError(err.message);
    }
    throw new CopilotServiceError(
      'PDF 파일을 읽는 중 오류가 발생했습니다. 손상되지 않은 PDF 파일인지 확인해 주세요.',
    );
  }
}

export async function analyzeIdea(
  idea: string,
  onProgress?: ProgressCallback,
): Promise<{
  projectTitle: string;
  slots: PsstSlot[];
  initialMessages: ChatMessage[];
  firstActiveSlotId: string | null;
}> {
  if (isRemoteApiConfigured) {
    onProgress?.('서버에서 PSST 슬롯 구조를 분석하는 중...', 40);
    return postJson('/api/analyze-idea', { idea });
  }
  onProgress?.('아이디어 핵심 문맥 파악 중...', 30);
  await delay(180);
  onProgress?.('PSST 4대 영역 슬롯 추출 중...', 75);
  await delay(180);
  const result = analyzeIdeaLocally(idea);
  onProgress?.('슬롯 분석 완료', 100);
  return result;
}

export async function researchSlot(
  slot: PsstSlot,
  idea: string,
  options?: { simulateFailure?: boolean },
  onProgress?: ProgressCallback,
): Promise<PsstSlot> {
  if (isRemoteApiConfigured && !options?.simulateFailure) {
    onProgress?.(`'${slot.label}' 실시간 웹 검색 중...`, 50);
    return postJson('/api/research-slot', { slot, idea });
  }
  onProgress?.(`'${slot.label}' 관련 공공·시장 자료 검색 중...`, 40);
  await delay(220);
  onProgress?.('출처 URL 및 신뢰도 검증 중...', 85);
  await delay(160);
  const updated = researchSlotLocally(slot, idea, options);
  onProgress?.('조사 완료', 100);
  return updated;
}

export async function sendSlotChatReply(
  userText: string,
  activeSlotId: string | null,
  slots: PsstSlot[],
): Promise<{
  updatedSlots: PsstSlot[];
  targetSlot: PsstSlot | null;
  nextActiveSlotId: string | null;
  assistantMessage: ChatMessage;
}> {
  if (isRemoteApiConfigured) {
    return postJson('/api/chat-slot', { userText, activeSlotId, slots });
  }
  await delay(160);
  return applyChatReplyLocally(userText, activeSlotId, slots);
}

export async function generatePsstDocument(
  projectTitle: string,
  ideaInput: string,
  slots: PsstSlot[],
  onProgress?: ProgressCallback,
): Promise<PsstDocument> {
  if (isRemoteApiConfigured) {
    onProgress?.('PSST 표준 서식으로 사업계획서를 생성하는 중...', 50);
    return postJson('/api/generate-psst', { projectTitle, ideaInput, slots });
  }
  onProgress?.('P·S·S·T 목차 및 요약 표 구성 중...', 35);
  await delay(180);
  onProgress?.('출처 인용 및 미입력 항목 검증 중...', 80);
  await delay(180);
  const doc = generatePsstDocumentLocally(projectTitle, ideaInput, slots);
  onProgress?.('PSST 초안 생성 완료', 100);
  return doc;
}

export async function gradePsstDocument(
  doc: PsstDocument,
  appliedSuggestionIds: string[],
  onProgress?: ProgressCallback,
): Promise<GradingReport> {
  if (isRemoteApiConfigured) {
    onProgress?.('강원창경 심사 기준으로 채점 중...', 50);
    return postJson('/api/grade-psst', { document: doc, appliedSuggestionIds });
  }
  onProgress?.('5개 심사 항목별 근거 문장 대조 중...', 45);
  await delay(200);
  onProgress?.('감점 사유 및 개선 제안 카드 생성 중...', 85);
  await delay(180);
  const report = gradePsstDocumentLocally(doc, appliedSuggestionIds);
  onProgress?.('채점 완료', 100);
  return report;
}

export async function applyImprovementSuggestion(
  doc: PsstDocument,
  suggestion: ImprovementSuggestion,
  onProgress?: ProgressCallback,
): Promise<PsstDocument> {
  if (isRemoteApiConfigured) {
    onProgress?.('선택한 섹션에 개선 제안을 반영하는 중...', 50);
    return postJson('/api/apply-improvement', { document: doc, suggestion });
  }
  onProgress?.(`'${suggestion.targetSection}' 섹션 문안 보강 중...`, 60);
  await delay(180);
  const updated = applyImprovementToDocumentLocally(doc, suggestion);
  onProgress?.('개선 반영 완료', 100);
  return updated;
}

export async function applySectionChatEdit(
  doc: PsstDocument,
  targetSection: PsstCategoryKey,
  instruction: string,
): Promise<PsstDocument> {
  if (isRemoteApiConfigured) {
    return postJson('/api/edit-section', { document: doc, targetSection, instruction });
  }
  await delay(160);
  return applySectionChatEditLocally(doc, targetSection, instruction);
}
