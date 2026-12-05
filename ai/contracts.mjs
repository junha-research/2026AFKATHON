import { z } from 'zod';
import { invalidInput } from './errors.mjs';
import { isValidIdea, SECTIONS } from './document.mjs';

export const sectionId = z.enum(Object.keys(SECTIONS));
export const MAX_PARTS_PER_BLOCK = 12;
const obj = z.strictObject;
const key = z.string().regex(/^[a-zA-Z][a-zA-Z0-9_-]{0,63}$/);
const short = z.string().trim().min(1).max(300);
const content = z.string().trim().min(1).max(2500);
const domain = z.string().regex(/^(?:[a-z0-9](?:[a-z0-9-]*[a-z0-9])?\.)+[a-z0-9-]+$/);
export const httpsSource = z.url({ protocol: /^https?$/ }).max(2048).refine((value) => {
  try {
    const { username, password } = new URL(value);
    return !username && !password;
  } catch {
    return false;
  }
});
const evidenceIds = z.array(z.uuid()).min(1).max(5);
const evidenceRecord = obj({
  id: z.uuid(), slotId: key, quote: content, url: httpsSource, title: short,
  proof: z.string().regex(/^[A-Za-z0-9_-]{43}$/),
});
const slotValue = z.discriminatedUnion('kind', [
  obj({ kind: z.literal('idea'), text: content }),
  obj({ kind: z.literal('answer'), text: content }),
  obj({ kind: z.literal('research'), evidenceIds }),
  obj({ kind: z.literal('estimate'), text: short, assumptions: content, evidenceIds }),
]);
const slot = obj({ id: key, value: slotValue.nullable(), question: short.nullable() });
const stageSource = obj({ slotsVersion: key, slots: z.array(slot).min(1).max(32), evidence: z.array(evidenceRecord).max(160) });

export const slotConfig = obj({
  version: key,
  slots: z.array(obj({
    id: key, sectionId, label: short, completeWhen: content,
    research: obj({ hint: short, domains: z.array(domain).max(10) }).nullable(),
  })).min(4).max(32),
}).refine(({ slots }) => new Set(slots.map(({ id }) => id)).size === slots.length &&
  new Set(slots.map((slot) => slot.sectionId)).size === Object.keys(SECTIONS).length,
'Each slot ID must be unique and all four sections must be represented.');

export const rubricConfig = obj({
  version: key,
  criteria: z.array(obj({
    id: key, label: short, description: content,
    maxPoints: z.number().int().min(1).max(100),
    sectionIds: z.array(sectionId).min(1).max(4),
    anchors: z.array(obj({ points: z.number().int().nonnegative(), description: short })).min(2).max(12),
  })).min(1).max(24),
}).refine(({ criteria }) => new Set(criteria.map(({ id }) => id)).size === criteria.length && criteria.every((criterion) => {
  const points = criterion.anchors.map((anchor) => anchor.points);
  return new Set(criterion.sectionIds).size === criterion.sectionIds.length && points[0] === 0 &&
    points.at(-1) === criterion.maxPoints && points.every((point, i) => i === 0 || point > points[i - 1]);
}), 'Use unique criteria and sections, and increasing anchors from zero to maxPoints.');

// Keep provider-facing schemas structural. Domain rules and bounds are enforced on receipt.
const str = z.string();
const part = obj({ kind: z.enum(['text', 'slot', 'evidence']), value: str });
const block = obj({ style: z.enum(['paragraph', 'bullet']), parts: z.array(part) });
const section = obj({ id: sectionId, blocks: z.array(block) });
export const analysisOutput = obj({ slots: z.array(obj({ id: str, quote: str.nullable(), question: str.nullable() })) });
export const researchOutput = obj({ quotes: z.array(str) });
export const draftOutput = obj({ sections: z.array(section) });
export const revisionOutput = obj({ section });
export const gradeOutput = obj({ results: z.array(obj({
  criterionId: str, points: z.number().int(), deduction: obj({
    sectionId, quote: str.nullable(), missingSlotId: str.nullable(), reason: str, suggestion: str,
  }).nullable(),
})) });

const boundedSection = obj({
  id: sectionId,
  blocks: z.array(obj({
    style: block.shape.style,
    parts: z.array(obj({ kind: part.shape.kind, value: content })).min(1).max(MAX_PARTS_PER_BLOCK),
  })).min(1).max(12),
});
export const documentSchema = stageSource.extend({ revision: z.uuid(), sections: z.array(boundedSection).length(4) });

export const inputs = Object.freeze({
  analyze: obj({ idea: z.string().trim().refine(isValidIdea) }),
  research: obj({ slotId: key, topic: short }),
  draft: stageSource,
  grade: obj({ document: documentSchema }),
  revise: obj({ document: documentSchema, sectionId, instruction: content }),
});

export function parseInput(schema, value) {
  const result = schema.safeParse(value);
  if (!result.success) throw invalidInput();
  return result.data;
}
