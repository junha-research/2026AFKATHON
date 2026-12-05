import type { ApiDocument, ApiEvidence, ApiSection, ApiSlotValue, ApiSummarySlot } from './psstApi';

export type WorkspaceStep = 1 | 2 | 3;

export type PsstCategoryKey = 'P' | 'S1' | 'S2' | 'T';

export type SlotStatus =
  | 'filled'
  | 'needs_question'
  | 'needs_research'
  | 'needs_user_input';

export type ReliabilityBadge =
  | '출처 확인됨'
  | '추정치'
  | '사용자 입력 필요';

export interface ResearchSource {
  id: string;
  title: string;
  url: string;
  snippet: string;
  badge: ReliabilityBadge;
}

export interface PsstSlot {
  id: string;
  category: PsstCategoryKey;
  label: string;
  description: string;
  value: string;
  status: SlotStatus;
  questionPrompt?: string;
  researchQuery?: string;
  sources: ResearchSource[];
  apiValue: ApiSlotValue | null;
  evidence: ApiEvidence[];
  reliability?: ReliabilityBadge;
  researchError?: string;
}

export interface ChatMessage {
  id: string;
  role: 'assistant' | 'user' | 'system';
  content: string;
  slotId?: string;
  sectionKey?: PsstCategoryKey;
  createdAt: string;
  sources?: ResearchSource[];
}

export interface PsstTable {
  caption: string;
  headers: string[];
  rows: string[][];
}

export interface PsstSectionDoc {
  key: PsstCategoryKey;
  code: string;
  title: string;
  summary: string;
  bullets: string[];
  highlightedBullets?: string[];
  table: PsstTable;
  missingSlotLabels: string[];
  sources: ResearchSource[];
}

export interface PsstPreview {
  projectTitle: string;
  oneLineSummary: string;
  sections: Record<PsstCategoryKey, Pick<PsstSectionDoc, 'title' | 'bullets' | 'missingSlotLabels'>>;
}

export interface PsstDocument extends PsstPreview {
  generatedAt: string;
  sections: Record<PsstCategoryKey, PsstSectionDoc>;
  references: ResearchSource[];
  apiDocument: ApiDocument;
  slotDefinitions: ApiSummarySlot[];
}

export interface ImprovementSuggestion {
  id: string;
  revision: string;
  targetSection: PsstCategoryKey;
  instruction: string;
  applied: boolean;
}

export interface GradingCriterion {
  id: string;
  category?: PsstCategoryKey;
  name: string;
  maxScore: number;
  score: number;
  deductionReason?: string;
  quotedEvidence?: string;
  missingSlotLabel?: string;
  suggestions: ImprovementSuggestion[];
}

export interface GradingReport {
  revision: string;
  rubricVersion: string;
  scorer: string;
  totalScore: number;
  maxTotalScore: number;
  criteria: GradingCriterion[];
}

export interface SectionSnapshot {
  sectionKey: PsstCategoryKey;
  previousSection: ApiSection;
  suggestionId: string;
}

export interface UploadedPdfMeta {
  fileName: string;
  fileSize: number;
  pageCount: number;
  extractedLength: number;
}

export interface WorkspaceState {
  version: number;
  step: WorkspaceStep;
  ideaInput: string;
  uploadedPdf: UploadedPdfMeta | null;
  projectTitle: string;
  slotsVersion: string | null;
  slots: PsstSlot[];
  activeSlotId: string | null;
  chatMessages: ChatMessage[];
  document: PsstDocument | null;
  previousGrading: GradingReport | null;
  currentGrading: GradingReport | null;
  gradingHistory: GradingReport[];
  undoStack: SectionSnapshot[];
  lastSavedAt: string | null;
}

export type AsyncStage =
  | 'idle'
  | 'parsing_pdf'
  | 'analyzing'
  | 'researching'
  | 'generating'
  | 'grading'
  | 'improving';
