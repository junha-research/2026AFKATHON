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
  title: string;
  url: string;
  snippet: string;
  badge: ReliabilityBadge;
  retrievedAt: string;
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
  table: PsstTable;
  missingSlotLabels: string[];
  sources: ResearchSource[];
}

export interface PsstDocument {
  projectTitle: string;
  oneLineSummary: string;
  generatedAt: string;
  sections: Record<PsstCategoryKey, PsstSectionDoc>;
  references: ResearchSource[];
}

export interface ImprovementSuggestion {
  id: string;
  criterionId: string;
  targetSection: PsstCategoryKey;
  title: string;
  rationale: string;
  expectedGain: number;
  proposedBullets: string[];
  proposedSummaryNote: string;
  applied: boolean;
}

export interface GradingCriterion {
  id: string;
  category: PsstCategoryKey;
  name: string;
  description: string;
  maxScore: number;
  score: number;
  deductionReason: string;
  quotedEvidence: string;
  suggestions: ImprovementSuggestion[];
}

export interface GradingReport {
  id: string;
  gradedAt: string;
  totalScore: number;
  maxTotalScore: number;
  summaryFeedback: string;
  criteria: GradingCriterion[];
}

export interface SectionSnapshot {
  sectionKey: PsstCategoryKey;
  previousSection: PsstSectionDoc;
  suggestionId: string;
  appliedAt: string;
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
  slots: PsstSlot[];
  activeSlotId: string | null;
  chatMessages: ChatMessage[];
  document: PsstDocument | null;
  previousGrading: GradingReport | null;
  currentGrading: GradingReport | null;
  undoStack: SectionSnapshot[];
  lastSavedAt: string | null;
}

export type AsyncStage =
  | 'idle'
  | 'parsing_pdf'
  | 'analyzing'
  | 'researching'
  | 'chatting'
  | 'generating'
  | 'grading'
  | 'improving';
