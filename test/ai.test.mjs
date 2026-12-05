import assert from 'node:assert/strict';
import { once } from 'node:events';
import { createServer } from 'node:http';
import test from 'node:test';
import { rubricConfig, slotConfig } from '../ai/contracts.mjs';
import { MISSING, renderDocument, VERIFIED } from '../ai/document.mjs';
import { loadDomainConfig } from '../ai/domain.mjs';
import { collectEvidence } from '../ai/research.mjs';
import { createApiHandler } from '../ai/server.mjs';
import { createWorkflow } from '../ai/workflow.mjs';
import { applySectionPatch, createWorkspace } from '../ai/workspace.mjs';

const slots = slotConfig.parse({ version: 'test-slots', slots: [
  { id: 'customers', sectionId: 'problem', label: '고객', completeWhen: '대상 고객 명시', research: null },
  { id: 'prototype', sectionId: 'solution', label: '시제품', completeWhen: '현재 제품의 기능 명시', research: null },
  { id: 'market', sectionId: 'scaleUp', label: '시장 근거', completeWhen: '관련 사업체 수', research: { domains: ['example.org'], hint: '국내 사업체 수' } },
  { id: 'capacity', sectionId: 'team', label: '담당 역량', completeWhen: '담당자의 역량 명시', research: null },
] });
const rubric = rubricConfig.parse({ version: 'test-rubric', criteria: [
  { id: 'customers', label: '고객 정의', description: '대상 고객 근거', sectionIds: ['problem'], maxPoints: 10,
    anchors: [{ points: 0, description: '대상 없음' }, { points: 10, description: '대상과 수요 근거가 명확함' }] },
] });
const idea = '동네 식당의 재고 관리를 돕는 도구를 만들고 싶습니다.';
const quote = '2025년 대한민국의 조사 대상 사업체는 총 5,123개로 집계되었습니다.';
const citation = (content, url = 'https://statistics.example.org/report') => ({ type: 'url_citation', url_citation: { content, url, title: '공개 통계' } });
const section = (id, value) => ({ id, blocks: [{ style: 'paragraph', parts: [{ kind: 'text', value }] }] });
const problem = '식당의 재고 기록을 개선하는 방안을 제안합니다.';
const generate = () => ({ sections: [section('problem', problem), section('solution', '재고 기록 도구를 제안합니다.'),
  section('scaleUp', '초기 고객층에 서비스를 알릴 계획입니다.'), section('team', '역량을 확인할 필요가 있습니다.')] });
const grade = (points, originalQuote) => ({ results: [{ criterionId: 'customers', points, deduction: {
  sectionId: 'problem', quote: originalQuote, missingSlotId: null, reason: '고객의 구체적인 상황이 부족합니다.', suggestion: '초기 사용자의 업무 맥락을 더 구체화하세요.',
} }] });

function fixtureWorkflow(overrides = {}) {
  return createWorkflow({ slots, rubric, evidenceSecret: 'test-only evidence signer', router: {
    configured: true,
    async complete(request) {
      const defaults = {
        idea_slots: () => ({ slots: [
          { id: 'customers', quote: '동네 식당', question: null },
          { id: 'prototype', quote: null, question: '시제품에서 어떤 기능을 제공하나요?' },
          { id: 'market', quote: null, question: null },
          { id: 'capacity', quote: null, question: '팀원의 관련 경험은 무엇인가요?' },
        ] }),
        slot_research: () => ({ quotes: [quote] }), psst_draft: generate,
        rubric_grade: ({ sections }) => grade(sections.problem.includes(problem) ? 7 : 5, sections.problem.split('\n')[0]),
        section_revision: () => ({ section: section('problem', '식당에서 재고를 점검하는 업무에 초점을 맞춥니다.') }),
      };
      return { value: request.schema.parse((overrides[request.name] ?? defaults[request.name])(request.data)),
        annotations: [citation(quote)], scorer: 'test-scorer' };
    },
  } });
}

test('analysis keeps literal quotes and isolates extra questions or unverified quotes to their slots', async () => {
  const workflow = fixtureWorkflow({ idea_slots: () => ({ slots: [
    { id: 'customers', quote: '동네 식당', question: '대상 고객은 누구인가요?' },
    { id: 'prototype', quote: '식당 재고를 자동으로 조사합니다.', question: '시제품의 기능은 무엇인가요?' },
    { id: 'market', quote: null, question: '어느 시장을 조사할까요?' },
    { id: 'capacity', quote: null, question: null },
  ] }) });
  const result = await workflow.analyze({ idea });
  assert.deepEqual(result.slots, [
    { id: 'customers', value: { kind: 'idea', text: '동네 식당' }, question: null },
    { id: 'prototype', value: null, question: '시제품의 기능은 무엇인가요?' },
    { id: 'market', value: null, question: null },
    { id: 'capacity', value: null, question: '담당 역량에 추가할 내용을 알려 주세요.' },
  ]);
});

test('research needs the same number and quote in an allowed upstream excerpt', async () => {
  assert.deepEqual(collectEvidence([quote], [citation(null), citation(quote, 'https://example.org.evil.test/report'),
    citation(quote.replace('5,123', '15,123')), citation(quote, 'not a URL')], 'market', ['example.org']), []);
  assert.deepEqual(collectEvidence([quote], [citation(quote, 'javascript:alert(1)')], 'market', []), []);
  const workflow = fixtureWorkflow({ slot_research: () => ({ quotes: [quote.replace('5,123', '5,124')] }) });
  const result = await workflow.research({ slotId: 'market', topic: '전국 사업체 현황' });
  assert.equal(result.message, MISSING);
  assert.equal(result.retryable, true);
});

test('draft rejects tampered citations and marks invented figures as missing without losing the draft', async () => {
  const workflow = fixtureWorkflow({ psst_draft: () => {
    const draft = generate();
    draft.sections[0].blocks[0].parts[0].value = '목표 시장은 5,000개사입니다.';
    draft.sections[2].blocks.push(...section('scaleUp', '이미 확보한 고객이 5,123개입니다.').blocks);
    return draft;
  } });
  const initial = await workflow.analyze({ idea });
  const { evidence } = await workflow.research({ slotId: 'market', topic: '전국 사업체 현황' });
  await assert.rejects(workflow.draft({ ...initial, evidence: [{ ...evidence[0], quote: quote.replace('5,123', '9,999') }] }), { code: 'invalid_input' });
  const { document } = await workflow.draft({ ...initial, evidence });
  const [problem, solution, scaleUp] = renderDocument(document, slots).sections;
  assert.deepEqual(problem.blocks[0].parts.map(({ text }) => text), [MISSING]);
  assert.equal(solution.blocks[0].parts[0].text, '재고 기록 도구를 제안합니다.');
  assert.deepEqual(scaleUp.blocks[1].parts.map(({ text, badge }) => [text, badge]), [[quote, VERIFIED]]);
});

test('draft and section revisions render copied quantities from their original inputs, not the model framing', async () => {
  const workTime = '주간 수기 작업 시간은 10시간입니다.';
  const monthlyPrice = '월 구독료는 49,000원입니다.';
  const workflow = fixtureWorkflow({
    psst_draft: () => {
      const draft = generate();
      draft.sections[1].blocks.push(...section('solution', '매일 10시간을 절감합니다.').blocks);
      draft.sections[2].blocks.push(...section('scaleUp', '시장 규모는 49000 원입니다. 시장 고객은 49,000명입니다.').blocks);
      return draft;
    },
    section_revision: () => ({ section: section('scaleUp', '확보한 자금은 49,000원이고 운영 시간은 10시간입니다.') }),
  });
  const initial = await workflow.analyze({ idea });
  const values = { prototype: workTime, market: monthlyPrice };
  const answers = initial.slots.map((slot) => Object.hasOwn(values, slot.id)
    ? { ...slot, value: { kind: 'answer', text: values[slot.id] }, question: null }
    : slot);
  const { document } = await workflow.draft({ ...initial, slots: answers });
  const [, solution, scaleUp] = renderDocument(document, slots).sections;
  const texts = (block) => block.parts.map(({ text }) => text).join(' ');
  assert.ok(texts(solution.blocks[1]).includes(workTime));
  assert.doesNotMatch(texts(solution.blocks[1]), /매일|절감/u);
  assert.ok(texts(scaleUp.blocks[1]).includes(monthlyPrice));
  assert.ok(texts(scaleUp.blocks[1]).includes(MISSING));
  assert.doesNotMatch(texts(scaleUp.blocks[1]), /시장 규모|49,000명/u);

  const patch = await workflow.revise({ document, sectionId: 'scaleUp', instruction: '수익 모델을 더 명확하게 정리해 주세요.' });
  const updated = applySectionPatch(document, patch);
  const revised = renderDocument(updated, slots).sections;
  assert.deepEqual(revised[1], solution);
  assert.ok(texts(revised[2].blocks[0]).includes(monthlyPrice));
  assert.ok(texts(revised[2].blocks[0]).includes(MISSING));
  assert.doesNotMatch(texts(revised[2].blocks[0]), /확보한 자금|10시간/u);
  const { grade: currentGrade } = await workflow.grade({ document: updated });
  assert.equal(currentGrade.revision, updated.revision);
});

test('grading rejects made-up quotes and scores outside the rubric', async () => {
  const { document } = await fixtureWorkflow().draft(await fixtureWorkflow().analyze({ idea }));
  for (const answer of [grade(7, '이 문구는 초안에 없습니다.'), grade(11, problem)]) {
    await assert.rejects(fixtureWorkflow({ rubric_grade: () => answer }).grade({ document }), { code: 'invalid_ai_output' });
  }
});

test('grading normalizes deductions when model supplies both quote and missingSlotId', async () => {
  const initial = await fixtureWorkflow({ idea_slots: () => ({ slots: [
    { id: 'customers', quote: null, question: '대상 고객은 누구인가요?' },
    { id: 'prototype', quote: null, question: '시제품 기능은 무엇인가요?' },
    { id: 'market', quote: null, question: null },
    { id: 'capacity', quote: null, question: '팀 역량은 무엇인가요?' },
  ] }) }).analyze({ idea });
  const { document } = await fixtureWorkflow().draft(initial);

  // Both valid missingSlotId and valid quote -> prefers valid missingSlotId and clears quote
  const { grade: missingPreferred } = await fixtureWorkflow({
    rubric_grade: () => ({ results: [{ criterionId: 'customers', points: 4, deduction: {
      sectionId: 'problem', quote: problem, missingSlotId: 'customers', reason: '대상 고객이 누락되었습니다.', suggestion: '고객 정보를 입력하세요.',
    } }] }),
  }).grade({ document });
  assert.equal(missingPreferred.criteria[0].deduction.missingSlotId, 'customers');
  assert.equal(missingPreferred.criteria[0].deduction.quote, null);

  // Invalid missingSlotId + valid quote -> falls back to valid quote and clears missingSlotId
  const { grade: quoteFallback } = await fixtureWorkflow({
    rubric_grade: () => ({ results: [{ criterionId: 'customers', points: 6, deduction: {
      sectionId: 'problem', quote: problem, missingSlotId: 'prototype', reason: '구체적 근거가 부족합니다.', suggestion: '근거를 보강하세요.',
    } }] }),
  }).grade({ document });
  assert.equal(quoteFallback.criteria[0].deduction.quote, problem);
  assert.equal(quoteFallback.criteria[0].deduction.missingSlotId, null);

  // Both invalid -> still rejected
  await assert.rejects(fixtureWorkflow({
    rubric_grade: () => ({ results: [{ criterionId: 'customers', points: 4, deduction: {
      sectionId: 'problem', quote: '없는 문장입니다.', missingSlotId: 'prototype', reason: '근거 부족', suggestion: '보강 필요',
    } }] }),
  }).grade({ document }), { code: 'invalid_ai_output' });
});

test('default domain config uses the approved slot IDs, section mapping, and 100-point rubric', async () => {
  const { slots, rubric } = await loadDomainConfig();
  assert.equal(slots.slots.length, 9);
  assert.ok(slots.slots.find((slot) => slot.id === 'P-1-2' && slot.sectionId === 'problem')?.research);
  assert.equal(rubric.criteria.length, 8);
  assert.equal(rubric.criteria.reduce((total, criterion) => total + criterion.maxPoints, 0), 100);
  const businessModel = rubric.criteria.find(({ id }) => id === 'E-02');
  assert.deepEqual(businessModel.sectionIds, ['solution', 'scaleUp']);
  assert.deepEqual(businessModel.anchors.map(({ points }) => points), [0, 3, 6, 9, 12, 15]);
});

test('HTTP workflow preserves other sections, persists the draft, and shows a negative regrade', async (t) => {
  const server = createServer(createApiHandler(fixtureWorkflow(), { perMinute: 6 }));
  t.after(() => new Promise((resolve) => server.close(resolve)));
  server.listen(0, '127.0.0.1');
  await once(server, 'listening');
  const base = `http://127.0.0.1:${server.address().port}/api/psst`;
  const values = new Map();
  const storage = { getItem: (key) => values.get(key), setItem: (key, value) => values.set(key, value), removeItem: (key) => values.delete(key) };
  const work = createWorkspace({ base, storage });
  assert.equal(work.analyze('   '), null);
  assert.equal(work.snapshot().operation.code, 'invalid_idea');
  await work.analyze(idea);
  assert.equal(work.answer('prototype', '입고 시 재고 수량을 기록합니다.'), true);
  await work.research('market', '전국 사업체 현황');
  await work.draft();
  const before = work.snapshot().state.document;
  const view = renderDocument(before, slots);
  assert.deepEqual(view.summary.find((row) => row.id === 'market').parts.map((part) => [part.badge, part.text]), [[VERIFIED, quote]]);
  assert.equal(view.summary.find((row) => row.id === 'capacity').parts[0].text, MISSING);
  const first = await work.grade();
  const patch = await work.applySuggestion(first.grade, 'customers');
  const after = work.snapshot().state.document;
  assert.deepEqual(after.sections.slice(1), before.sections.slice(1));
  assert.equal(applySectionPatch(after, patch), null);
  assert.equal(await work.applySuggestion(first.grade, 'customers'), null);
  await work.grade();
  const restored = createWorkspace({ base, storage });
  assert.equal(restored.snapshot().state.document.revision, after.revision);
  assert.deepEqual({ ...restored.snapshot().comparison, criteria: undefined }, { before: 7, after: 5, delta: -2, criteria: undefined });
  assert.equal(await work.grade(), null);
  assert.equal(work.snapshot().operation.code, 'rate_limit');
  assert.equal(work.snapshot().state.document.revision, after.revision);
  restored.reset();
  assert.equal(createWorkspace({ base, storage }).snapshot().state.document, null);
});
