import { renderDocument } from '../../../ai/document.mjs';
import { PSST_CATEGORIES } from '../data/psstSchema';
import type { PsstCategoryKey, PsstDocument, PsstPreview, PsstSectionDoc, PsstSlot, ResearchSource } from '../types/psst';
import type { ApiDocument, ApiEvidence, ApiSection, ApiSectionId, ApiSummarySlot, RenderedPart } from '../types/psstApi';

export const API_SECTION_IDS: Record<PsstCategoryKey, ApiSectionId> = { P: 'problem', S1: 'solution', S2: 'scaleUp', T: 'team' };
export const UI_CATEGORY_KEYS: Record<ApiSectionId, PsstCategoryKey> = { problem: 'P', solution: 'S1', scaleUp: 'S2', team: 'T' };

export function toResearchSource({ id, title, url, quote }: ApiEvidence): ResearchSource {
  return { id, title, url, snippet: quote, badge: '출처 확인됨' };
}

export function overview(idea: string): string {
  return idea.trim().split(/\n|(?<=[.!?])\s/u, 1)[0].slice(0, 240);
}

function withCategories<T>(build: (key: PsstCategoryKey) => T): Record<PsstCategoryKey, T> {
  return { P: build('P'), S1: build('S1'), S2: build('S2'), T: build('T') };
}

export function previewSlots(projectTitle: string, idea: string, slots: PsstSlot[]): PsstPreview {
  return {
    projectTitle,
    oneLineSummary: overview(idea),
    sections: withCategories((key) => {
      const selected = slots.filter((slot) => slot.category === key);
      return {
        title: PSST_CATEGORIES[key].title,
        bullets: selected.filter((slot) => slot.value.trim()).map((slot) => `${slot.label}: ${slot.value}`),
        missingSlotLabels: selected.filter((slot) => !slot.value.trim()).map((slot) => slot.label),
      };
    }),
  };
}

const textOf = ({ text, badge }: RenderedPart) => badge && text !== badge ? `${text} ${badge}` : text;

export function toDocumentView(
  document: ApiDocument,
  slotDefinitions: ApiSummarySlot[],
  meta: Pick<PsstDocument, 'projectTitle' | 'oneLineSummary' | 'generatedAt'>,
): PsstDocument {
  const rendered = renderDocument(document, { version: document.slotsVersion, slots: slotDefinitions });
  const sections = withCategories<PsstSectionDoc>((key) => {
    const id = API_SECTION_IDS[key];
    const blocks = rendered.sections.find((section) => section.id === id)!.blocks;
    const rows = rendered.summary.filter((row) => row.sectionId === id);
    const sources = new Map<string, ResearchSource>();
    for (const part of [...blocks, ...rows].flatMap(({ parts }) => parts)) {
      for (const evidence of part.sources) sources.set(evidence.url, toResearchSource(evidence));
    }
    return {
      key, code: PSST_CATEGORIES[key].code, title: PSST_CATEGORIES[key].title,
      summary: blocks.filter((block) => block.style === 'paragraph').map(({ parts }) => parts.map(textOf).join(' ')).join('\n'),
      bullets: blocks.filter((block) => block.style === 'bullet').map(({ parts }) => parts.map(textOf).join(' ')),
      table: {
        caption: `${PSST_CATEGORIES[key].title} 주요 항목`, headers: ['항목', '핵심 내용', '근거 상태'],
        rows: rows.map(({ label, parts }) => [label, parts.map(textOf).join(' / '), [...new Set(parts.flatMap(({ badge }) => badge ?? []))].join(', ') || '직접 입력']),
      },
      missingSlotLabels: rows.filter(({ parts }) => parts.every(({ badge }) => badge === '[사용자 입력 필요]')).map(({ label }) => label),
      sources: [...sources.values()],
    };
  });
  const { projectTitle, oneLineSummary, generatedAt } = meta;
  return { projectTitle, oneLineSummary, generatedAt, sections, references: rendered.sources.map(toResearchSource), apiDocument: document, slotDefinitions };
}

export function replaceDocumentSection(
  doc: PsstDocument,
  section: ApiSection,
  revision: string,
  options?: { highlightChanges?: boolean },
): PsstDocument {
  const apiDocument = {
    ...doc.apiDocument,
    revision,
    sections: doc.apiDocument.sections.map((current) => current.id === section.id ? section : current),
  };
  const nextDoc = toDocumentView(apiDocument, doc.slotDefinitions, doc);
  const changedKey = UI_CATEGORY_KEYS[section.id];
  if (options?.highlightChanges !== false && changedKey) {
    const prevBullets = new Set(doc.sections[changedKey].bullets);
    const addedOrModified = nextDoc.sections[changedKey].bullets.filter(
      (b) => !prevBullets.has(b),
    );
    nextDoc.sections[changedKey] = {
      ...nextDoc.sections[changedKey],
      highlightedBullets: addedOrModified,
    };
  }
  return nextDoc;
}
