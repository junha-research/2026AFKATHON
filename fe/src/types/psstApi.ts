export type ApiSectionId = 'problem' | 'solution' | 'scaleUp' | 'team';

export interface ApiEvidence {
  id: string;
  slotId: string;
  quote: string;
  url: string;
  title: string;
  proof: string;
}

export type ApiSlotValue =
  | { kind: 'idea' | 'answer'; text: string }
  | { kind: 'research'; evidenceIds: string[] }
  | { kind: 'estimate'; text: string; assumptions: string; evidenceIds: string[] };

export interface ApiSlot {
  id: string;
  value: ApiSlotValue | null;
  question: string | null;
}

export interface ApiDraftSource {
  slotsVersion: string;
  slots: ApiSlot[];
  evidence: ApiEvidence[];
}

export interface ApiSummarySlot {
  id: string;
  sectionId: ApiSectionId;
  label: string;
}

export interface ApiConfig {
  slots: {
    version: string;
    slots: (ApiSummarySlot & { completeWhen: string; research: { hint: string } | null })[];
  } | null;
}

export interface ApiSection {
  id: ApiSectionId;
  blocks: {
    style: 'paragraph' | 'bullet';
    parts: { kind: 'text' | 'slot' | 'evidence'; value: string }[];
  }[];
}

export interface ApiDocument extends ApiDraftSource {
  revision: string;
  sections: ApiSection[];
}

export type ApiResearch =
  | { status: 'found'; evidence: ApiEvidence[] }
  | { status: 'needs_input'; message: string };

export interface ApiGrade {
  revision: string;
  rubricVersion: string;
  scorer: string;
  total: number;
  maxTotal: number;
  criteria: {
    id: string;
    label: string;
    points: number;
    maxPoints: number;
    deduction: {
      sectionId: ApiSectionId;
      quote: string | null;
      missingSlotId: string | null;
      reason: string;
      suggestion: string;
    } | null;
  }[];
}

export interface ApiPatch {
  baseRevision: string;
  revision: string;
  section: ApiSection;
}

export interface RenderedPart {
  text: string;
  badge: string | null;
  sources: ApiEvidence[];
}

export interface RenderedDocument {
  sections: {
    id: ApiSectionId;
    blocks: { style: 'paragraph' | 'bullet'; parts: RenderedPart[] }[];
  }[];
  summary: (ApiSummarySlot & { parts: RenderedPart[] })[];
  sources: ApiEvidence[];
}
