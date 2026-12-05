// Shared by the server and browser. Render these as text, never as model-supplied HTML.
export const SECTIONS = Object.freeze({ problem: '문제인식', solution: '실현가능성', scaleUp: '성장전략', team: '팀구성' });
export const MISSING = '[사용자 입력 필요]';
export const VERIFIED = '[출처 확인됨]';
export const ESTIMATE = '[추정치]';

export function isValidIdea(idea) {
  const text = idea.trim();
  return text.length >= 8 && text.length <= 4500 && /\p{L}/u.test(text);
}

export function renderDocument(document, slotConfig) {
  if (document.slotsVersion !== slotConfig.version) throw new Error('Slot definitions do not match this document.');
  const evidence = new Map(document.evidence.map((item) => [item.id, item]));
  const slots = new Map(document.slots.map((slot) => [slot.id, slot]));
  const renderEvidence = (id) => {
    const source = evidence.get(id);
    return { text: source.quote, badge: VERIFIED, sources: [source] };
  };
  const summary = slotConfig.slots.map((definition) => {
    const value = slots.get(definition.id).value;
    let parts;
    if (!value) parts = [{ text: MISSING, badge: MISSING, sources: [] }];
    else if (value.kind === 'research') parts = value.evidenceIds.map(renderEvidence);
    else if (value.kind === 'estimate') parts = [{ text: `${value.text} (가정: ${value.assumptions})`, badge: ESTIMATE,
      sources: value.evidenceIds.map((id) => evidence.get(id)) }];
    else parts = [{ text: value.text, badge: null, sources: [] }];
    return { id: definition.id, label: definition.label, sectionId: definition.sectionId, parts };
  });
  const summaryById = new Map(summary.map((row) => [row.id, row]));
  const sections = document.sections.map((section) => ({
    id: section.id, title: SECTIONS[section.id], blocks: section.blocks.map((block) => ({
      style: block.style,
      parts: block.parts.flatMap((part) => {
        if (part.kind === 'slot') return summaryById.get(part.value).parts;
        if (part.kind === 'evidence') return [renderEvidence(part.value)];
        return [{ text: part.value, badge: null, sources: [] }];
      }),
    })),
  }));
  const sources = new Map();
  for (const { parts } of [...summary, ...sections.flatMap((section) => section.blocks)]) {
    for (const part of parts) for (const source of part.sources) sources.set(source.url, source);
  }
  return { sections, summary, sources: [...sources.values()] };
}

function partText(part) {
  return part.badge && part.badge !== part.text ? `${part.text} ${part.badge}` : part.text;
}

// Grade the same section text the user sees, including slot values and missing markers.
export function sectionTexts(view) {
  return new Map(view.sections.map((section) => {
    const rows = view.summary.filter((row) => row.sectionId === section.id);
    const lines = section.blocks.map((block) => `${block.style === 'bullet' ? '- ' : ''}${block.parts.map(partText).join(' ')}`);
    for (const row of rows) lines.push(`${row.label}: ${row.parts.map(partText).join(' / ')}`);
    return [section.id, lines.join('\n')];
  }));
}
