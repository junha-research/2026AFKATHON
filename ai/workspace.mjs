// Browser module: no API key, framework, or server session. Render returned Korean strings as text.
import { isValidIdea } from './document.mjs';

const storageKey = 'psst.workspace.v1';
const empty = (idea = '') => ({ idea, slotsVersion: null, slots: [], evidence: [], chat: [], document: null, grades: [], beforeRevision: null });
const staleMessage = '작업 내용이 변경되어 결과를 반영하지 않았습니다. 다시 실행해 주세요.';

export function applySectionPatch(document, patch) {
  if (!document || document.revision !== patch.baseRevision || !document.sections.some(({ id }) => id === patch.section.id)) return null;
  return { ...document, revision: patch.revision,
    sections: document.sections.map((section) => section.id === patch.section.id ? patch.section : section) };
}

export function compareGrades(before, after) {
  if (!before || !after || before.revision === after.revision || before.rubricVersion !== after.rubricVersion || before.scorer !== after.scorer ||
      before.criteria.length !== after.criteria.length) return null;
  const previous = new Map(before.criteria.map((criterion) => [criterion.id, criterion]));
  const criteria = [];
  for (const criterion of after.criteria) {
    const baseline = previous.get(criterion.id);
    if (!baseline || baseline.maxPoints !== criterion.maxPoints) return null;
    criteria.push({ id: criterion.id, label: criterion.label, before: baseline.points, after: criterion.points, delta: criterion.points - baseline.points });
  }
  return { before: before.total, after: after.total, delta: after.total - before.total, criteria };
}

export function slotStatus(definition, slot) {
  return slot?.value ? 'filled' : definition.research ? 'research' : 'ask_user';
}

export function createWorkspace({ storage, base = '/api/psst', fetcher = globalThis.fetch } = {}) {
  let state = empty();
  let operation = null;
  let retryAction = null;
  let storageError = null;
  let active = null;
  const listeners = new Set();
  try {
    storage ??= globalThis.localStorage;
    const raw = storage?.getItem(storageKey);
    if (raw) {
      const saved = JSON.parse(raw);
      if (typeof saved.idea !== 'string' || !Array.isArray(saved.slots) || !Array.isArray(saved.evidence) ||
          !Array.isArray(saved.chat) || !Array.isArray(saved.grades)) throw new Error('Invalid workspace');
      state = saved;
    }
  } catch {
    storageError = '저장된 작업을 복원하지 못했습니다.';
  }

  function snapshot() {
    return { state, operation, storageError, comparison: compareGrades(
      state.grades.find(({ revision }) => revision === state.beforeRevision),
      state.grades.find(({ revision }) => revision === state.document?.revision),
    ) };
  }

  function notify() {
    if (listeners.size) {
      const current = snapshot();
      for (const listener of listeners) listener(current);
    }
  }

  function update(next) {
    state = next;
    try {
      storage?.setItem(storageKey, JSON.stringify(state));
      storageError = null;
    } catch {
      storageError = '이 브라우저에 작업을 저장하지 못했습니다.';
    }
  }

  async function request(stage, body, signal) {
    const res = await fetcher(`${base}/${stage}`, body === undefined ? { signal } : {
      method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify(body), signal,
    });
    const result = await res.json();
    if (!res.ok) throw Object.assign(new Error(result.error?.message ?? '요청을 처리하지 못했습니다.'), {
      code: result.error?.code, retryable: result.error?.retryable ?? res.status >= 500,
    });
    return result;
  }

  async function run(stage, body, accept, retry) {
    if (active) return null;
    const startedWith = state;
    const controller = new AbortController();
    active = controller;
    retryAction = null;
    operation = { stage, status: 'loading' };
    notify();
    try {
      const result = await request(stage, body, controller.signal);
      if (active !== controller) return null;
      if (startedWith !== state) {
        operation = { stage, status: 'stale', message: staleMessage };
        return null;
      }
      if (result.status === 'needs_input') {
        retryAction = retry;
        operation = { stage, status: 'needs_input', ...result };
      } else {
        accept(result);
        operation = { stage, status: 'done' };
      }
      return result;
    } catch (error) {
      if (active !== controller) return null;
      const retryable = error.retryable ?? true;
      if (retryable) retryAction = retry;
      operation = { stage, status: 'error', retryable, code: error.code ?? 'connection',
        message: error.code ? error.message : '연결을 확인한 후 다시 시도해 주세요.' };
      return null;
    } finally {
      if (active === controller) {
        active = null;
        notify();
      }
    }
  }

  function setSlot(id, value, evidence = state.evidence) {
    update({ ...state, evidence, slots: state.slots.map((slot) => slot.id === id ? { ...slot, value, question: null } : slot) });
  }

  const api = {
    snapshot,
    subscribe(listener) {
      listeners.add(listener);
      return () => listeners.delete(listener);
    },
    config: () => request('config'),
    setIdea(idea) {
      if (state.idea === idea) return;
      update({ ...state, idea });
      notify();
    },
    reset() {
      active?.abort();
      active = null;
      operation = retryAction = null;
      state = empty();
      try {
        storage?.removeItem(storageKey);
        storageError = null;
      } catch {
        storageError = '이 브라우저에서 저장 데이터를 삭제하지 못했습니다.';
      }
      notify();
    },
    retry: () => retryAction?.(),
    analyze(idea = state.idea) {
      if (active) return null;
      api.setIdea(idea);
      if (!isValidIdea(idea)) {
        retryAction = null;
        operation = { stage: 'analyze', status: 'error', code: 'invalid_idea', retryable: false,
          message: '사업 아이디어를 8자 이상, 4,500자 이내로 입력해 주세요.' };
        notify();
        return null;
      }
      return run('analyze', { idea }, (result) => update({ ...empty(idea), ...result }), () => api.analyze());
    },
    answer(slotId, answer) {
      const slot = state.slots.find(({ id }) => id === slotId);
      const text = answer.trim();
      if (!slot || !text || text.length > 2500) return false;
      const slots = state.slots.map((item) => item.id === slotId ? { ...item, value: { kind: 'answer', text }, question: null } : item);
      update({ ...state, slots, chat: [...state.chat, { slotId, question: slot.question, answer: text }] });
      notify();
      return true;
    },
    estimate(slotId, text, assumptions, sourceIds) {
      const evidenceIds = [...new Set(sourceIds)];
      text = text.trim();
      assumptions = assumptions.trim();
      if (!state.slots.some(({ id }) => id === slotId) || !text || text.length > 300 || !assumptions || assumptions.length > 2500 ||
          !evidenceIds.length || evidenceIds.length > 5 || evidenceIds.some((id) => !state.evidence.some((source) => source.id === id))) return false;
      setSlot(slotId, { kind: 'estimate', text, assumptions, evidenceIds });
      notify();
      return true;
    },
    research(slotId, topic) {
      if (!state.slots.some(({ id }) => id === slotId)) return null;
      return run('research', { slotId, topic }, ({ evidence }) => {
        const used = new Set(state.slots.flatMap((slot) => slot.id !== slotId ? (slot.value?.evidenceIds ?? []) : []));
        const records = state.evidence.filter((item) => item.slotId !== slotId || used.has(item.id));
        setSlot(slotId, { kind: 'research', evidenceIds: evidence.map(({ id }) => id) }, [...records, ...evidence]);
      }, () => api.research(slotId, topic));
    },
    draft() {
      if (!state.slotsVersion) return null;
      const { slotsVersion, slots, evidence } = state;
      return run('draft', { slotsVersion, slots, evidence }, ({ document }) => update({ ...state, document, beforeRevision: null }), () => api.draft());
    },
    grade() {
      if (!state.document) return null;
      return run('grade', { document: state.document }, ({ grade }) => update({ ...state,
        grades: [...state.grades.filter(({ revision }) => revision !== grade.revision), grade] }), () => api.grade());
    },
    revise(sectionId, instruction, expectedRevision = state.document?.revision) {
      if (!state.document || state.document.revision !== expectedRevision) return null;
      return run('revise', { document: state.document, sectionId, instruction }, (patch) => {
        const document = applySectionPatch(state.document, patch);
        if (!document) throw Object.assign(new Error(staleMessage), { code: 'stale_revision', retryable: false });
        const beforeRevision = state.grades.some(({ revision }) => revision === patch.baseRevision) ? patch.baseRevision : state.beforeRevision;
        update({ ...state, document, beforeRevision });
      }, () => api.revise(sectionId, instruction, expectedRevision));
    },
    applySuggestion(grade, criterionId) {
      const deduction = grade.criteria.find(({ id }) => id === criterionId)?.deduction;
      return deduction ? api.revise(deduction.sectionId, deduction.suggestion, grade.revision) : null;
    },
  };
  return api;
}
