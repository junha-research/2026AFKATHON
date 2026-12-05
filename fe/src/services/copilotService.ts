import { DEFAULT_EXAMPLE_IDEA } from '../data/psstSchema';
import type { GradingReport, ImprovementSuggestion, PsstCategoryKey, PsstDocument, PsstSlot, UploadedPdfMeta } from '../types/psst';
import type { ApiConfig, ApiDocument, ApiDraftSource, ApiGrade, ApiPatch, ApiResearch } from '../types/psstApi';
import { API_SECTION_IDS, overview, replaceDocumentSection, toDocumentView, toResearchSource, UI_CATEGORY_KEYS } from './documentView';
import { extractTextFromPdfLocally, PdfValidationError } from './pdfParser';

export class CopilotServiceError extends Error {
  constructor(message: string, readonly retryable = true) {
    super(message);
    this.name = 'CopilotServiceError';
  }
}

export type ProgressCallback = (label: string, percent: number) => void;

async function request<T>(stage: string, body?: unknown): Promise<T> {
  const signal = AbortSignal.timeout(28_000);
  try {
    const response = await fetch(`/api/psst/${stage}`, {
      signal,
      ...(body !== undefined && {
        method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify(body),
      }),
    });
    if (!response.ok) {
      const data = await response.json().catch(() => null);
      throw new CopilotServiceError(
        data?.error?.message ?? `PSST AI 서버 요청에 실패했습니다. (HTTP ${response.status})`,
        data?.error?.retryable ?? (response.status >= 500 || response.status === 429),
      );
    }
    if (!response.headers.get('content-type')?.includes('application/json')) {
      throw new CopilotServiceError('PSST AI 서버에 연결하지 못했습니다. API 연결 설정을 확인해 주세요.');
    }
    return await response.json();
  } catch (err) {
    if (err instanceof CopilotServiceError) throw err;
    throw new CopilotServiceError(signal.aborted
      ? '응답 시간이 초과되었습니다. 다시 시도해 주세요.'
      : 'PSST AI 서버에 연결하지 못했습니다. 잠시 후 다시 시도해 주세요.');
  }
}

export async function parseIdeaPdf(file: File, onProgress?: ProgressCallback): Promise<{ extractedText: string; meta: UploadedPdfMeta }> {
  try {
    const parsed = await extractTextFromPdfLocally(file, onProgress);
    return {
      extractedText: parsed.extractedText,
      meta: {
        fileName: parsed.fileName, fileSize: parsed.fileSize,
        pageCount: parsed.pageCount, extractedLength: parsed.extractedText.length,
      },
    };
  } catch (err) {
    throw new CopilotServiceError(err instanceof PdfValidationError ? err.message
      : 'PDF 파일을 읽는 중 오류가 발생했습니다. 손상되지 않은 PDF 파일인지 확인해 주세요.', false);
  }
}

export async function analyzeIdea(idea: string, onProgress?: ProgressCallback) {
  onProgress?.('서버에서 PSST 슬롯을 분석하는 중...', 35);
  const config = (await request<ApiConfig>('config')).slots;
  if (!config) throw new CopilotServiceError('서버에 승인된 PSST 슬롯 정의가 없습니다.', false);
  const analysis = await request<ApiDraftSource>('analyze', { idea });
  if (analysis.slotsVersion !== config.version) {
    throw new CopilotServiceError('슬롯 정의가 변경되었습니다. 아이디어 분석을 다시 시도해 주세요.');
  }
  const selections = new Map(analysis.slots.map((slot) => [slot.id, slot]));
  const slots: PsstSlot[] = config.slots.map((definition) => {
    const slot = selections.get(definition.id);
    if (!slot) throw new CopilotServiceError('서버 분석에서 PSST 슬롯이 누락되었습니다.');
    const value = slot.value;
    return {
      id: definition.id, category: UI_CATEGORY_KEYS[definition.sectionId], label: definition.label,
      description: definition.completeWhen, questionPrompt: slot.question ?? undefined,
      researchQuery: definition.research?.hint, sources: [], evidence: [], apiValue: value,
      value: value && 'text' in value ? value.text : '',
      status: value ? 'filled' : definition.research ? 'needs_research' : 'needs_question',
    };
  });
  const projectTitle = idea === DEFAULT_EXAMPLE_IDEA.prompt ? DEFAULT_EXAMPLE_IDEA.title : overview(idea).slice(0, 60);
  return { slotsVersion: config.version, projectTitle, slots };
}

export function updateSlotAnswer(slot: PsstSlot, value: string): PsstSlot {
  if (value === slot.value) return slot;
  const text = value.trim();
  return {
    ...slot, value, status: text ? 'filled' : slot.researchQuery ? 'needs_research' : 'needs_question',
    apiValue: text ? { kind: 'answer', text } : null, evidence: [], sources: [],
    reliability: undefined, researchError: undefined,
  };
}

export async function researchSlot(slot: PsstSlot, topic: string, onProgress?: ProgressCallback): Promise<PsstSlot> {
  onProgress?.(`'${slot.label}' 실시간 웹 검색 중...`, 40);
  const result = await request<ApiResearch>('research', { slotId: slot.id, topic: topic.trim() });
  if (result.status === 'needs_input') {
    return slot.apiValue
      ? { ...slot, researchError: '이번 검색에서 근거를 확인하지 못했습니다. 기존 내용은 유지했습니다.' }
      : { ...slot, status: 'needs_user_input', reliability: '사용자 입력 필요',
          researchError: `${result.message} 신뢰할 수 있는 출처를 찾지 못했습니다.` };
  }
  return {
    ...slot, status: 'filled', value: result.evidence.map(({ quote }) => quote).join('\n'),
    apiValue: { kind: 'research', evidenceIds: result.evidence.map(({ id }) => id) },
    evidence: result.evidence, sources: result.evidence.map(toResearchSource),
    reliability: '출처 확인됨', researchError: undefined,
  };
}

export async function generatePsstDocument(
  projectTitle: string, idea: string, slotsVersion: string, slots: PsstSlot[], onProgress?: ProgressCallback,
): Promise<PsstDocument> {
  onProgress?.('PSST 사업계획서를 작성하는 중...', 40);
  const body: ApiDraftSource = {
    slotsVersion,
    slots: slots.map(({ id, apiValue, questionPrompt }) => ({ id, value: apiValue, question: apiValue ? null : questionPrompt ?? null })),
    evidence: slots.flatMap((slot) => slot.evidence),
  };
  const { document } = await request<{ document: ApiDocument }>('draft', body);
  const definitions = slots.map(({ id, category, label }) => ({ id, sectionId: API_SECTION_IDS[category], label }));
  return toDocumentView(document, definitions, {
    projectTitle: projectTitle.trim() || 'PSST 사업계획서', oneLineSummary: overview(idea), generatedAt: new Date().toISOString(),
  });
}

export async function gradePsstDocument(doc: PsstDocument, onProgress?: ProgressCallback): Promise<GradingReport> {
  onProgress?.('강원창경 심사 기준으로 채점 중...', 40);
  const { grade } = await request<{ grade: ApiGrade }>('grade', { document: doc.apiDocument });
  if (grade.revision !== doc.apiDocument.revision) {
    throw new CopilotServiceError('채점 결과가 현재 문서 버전과 일치하지 않습니다.');
  }
  const labels = new Map(doc.slotDefinitions.map(({ id, label }) => [id, label]));
  return {
    revision: grade.revision, rubricVersion: grade.rubricVersion, scorer: grade.scorer,
    totalScore: grade.total, maxTotalScore: grade.maxTotal,
    criteria: grade.criteria.map(({ id, label, points, maxPoints, deduction }) => {
      const category = deduction ? UI_CATEGORY_KEYS[deduction.sectionId] : undefined;
      return {
        id, name: label, score: points, maxScore: maxPoints, category,
        deductionReason: deduction?.reason, quotedEvidence: deduction?.quote ?? undefined,
        missingSlotLabel: deduction?.missingSlotId ? labels.get(deduction.missingSlotId) : undefined,
        suggestions: deduction && category ? [{
          id: `${grade.revision}:${id}`, revision: grade.revision, targetSection: category,
          instruction: deduction.suggestion, applied: false,
        }] : [],
      };
    }),
  };
}

export async function applySectionChatEdit(
  doc: PsstDocument, target: PsstCategoryKey, instruction: string, onProgress?: ProgressCallback,
): Promise<PsstDocument> {
  onProgress?.('선택한 PSST 섹션만 수정하는 중...', 40);
  const sectionId = API_SECTION_IDS[target];
  const patch = await request<ApiPatch>('revise', { document: doc.apiDocument, sectionId, instruction });
  if (patch.baseRevision !== doc.apiDocument.revision || patch.section.id !== sectionId) {
    throw new CopilotServiceError('수정 결과가 현재 문서 또는 선택한 섹션과 일치하지 않습니다.');
  }
  return replaceDocumentSection(doc, patch.section, patch.revision);
}

export function applyImprovementSuggestion(
  doc: PsstDocument, suggestion: ImprovementSuggestion, onProgress?: ProgressCallback,
): Promise<PsstDocument> {
  if (suggestion.revision !== doc.apiDocument.revision) {
    throw new CopilotServiceError('이 제안은 이전 문서에 대한 것입니다. 재채점 후 다시 시도해 주세요.', false);
  }
  return applySectionChatEdit(doc, suggestion.targetSection, suggestion.instruction, onProgress);
}
