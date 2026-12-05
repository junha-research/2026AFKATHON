import { readFile } from 'node:fs/promises';
import { rubricConfig, slotConfig } from './contracts.mjs';

const sectionIds = new Map([['P', 'problem'], ['S1', 'solution'], ['S2', 'scaleUp'], ['T', 'team']]);
const version = (source) => `v${source.$schema_version.replaceAll('.', '-')}`;

function adaptSlots(source) {
  return slotConfig.parse({ version: version(source), slots: source.sections.flatMap((section) => section.slots.map((slot) => ({
    id: slot.id, sectionId: sectionIds.get(section.id), label: slot.title, completeWhen: slot.writing_pattern.join('\n'),
    research: slot.researchable ? { hint: slot.title, domains: [] } : null,
  }))) });
}

function adaptRubric(source, slots) {
  const slotSections = new Map(slots.slots.map(({ id, sectionId }) => [id, sectionId]));
  const anchors = source.rating_scale_anchors.toSorted((a, b) => a.ratio - b.ratio);
  const criteria = source.categories.flatMap((category) => category.criteria.map((criterion) => ({
    id: criterion.id, label: criterion.name, maxPoints: criterion.max_score,
    description: `관련 슬롯: ${criterion.mapped_slots.join(', ')}\n평가 기준:\n${criterion.checkpoints.join('\n')}\n감점 기준:\n${criterion.common_deduction_patterns.join('\n')}`,
    sectionIds: [...new Set(criterion.mapped_slots.map((id) => slotSections.get(id)))],
    anchors: [{ points: 0, description: '평가할 내용이나 근거가 없음' }, ...anchors.map(({ ratio, description }) => ({
      points: Math.round(ratio * criterion.max_score), description,
    }))],
  })));
  if (criteria.reduce((sum, criterion) => sum + criterion.maxPoints, 0) !== source.total_score) throw new Error('Invalid rubric total');
  return rubricConfig.parse({ version: version(source), criteria });
}

async function loadConfig(path, name, adapt) {
  try {
    return adapt(JSON.parse(await readFile(path, 'utf8')));
  } catch (cause) {
    throw new Error(`${name}: cannot read or validate the approved JSON schema.`, { cause });
  }
}

export async function loadDomainConfig({ PSST_SLOTS_PATH, PSST_RUBRIC_PATH } = {}) {
  const slots = await loadConfig(PSST_SLOTS_PATH || new URL('../schemas/psst-slots.json', import.meta.url), 'PSST_SLOTS_PATH', adaptSlots);
  const rubric = await loadConfig(PSST_RUBRIC_PATH || new URL('../schemas/evaluation-rubric.json', import.meta.url), 'PSST_RUBRIC_PATH',
    (source) => adaptRubric(source, slots));
  return { slots, rubric };
}
