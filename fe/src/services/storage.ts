import type { WorkspaceState } from '../types/psst';

export const STORAGE_KEY = 'psst_copilot_workspace_v1';
export const CURRENT_STATE_VERSION = 2;

export function createInitialWorkspaceState(): WorkspaceState {
  return {
    version: CURRENT_STATE_VERSION,
    step: 1,
    ideaInput: '',
    uploadedPdf: null,
    projectTitle: '',
    slotsVersion: null,
    slots: [],
    activeSlotId: null,
    chatMessages: [],
    document: null,
    previousGrading: null,
    currentGrading: null,
    gradingHistory: [],
    undoStack: [],
    lastSavedAt: null,
  };
}

export function loadWorkspaceState(): WorkspaceState {
  try {
    const raw = window.localStorage.getItem(STORAGE_KEY);
    if (!raw) return createInitialWorkspaceState();
    const parsed = JSON.parse(raw) as Partial<WorkspaceState>;
    if (parsed.version !== CURRENT_STATE_VERSION) {
      const initial = createInitialWorkspaceState();
      return parsed.version === 1 && typeof parsed.ideaInput === 'string'
        ? { ...initial, ideaInput: parsed.ideaInput, uploadedPdf: parsed.uploadedPdf ?? null }
        : initial;
    }
    return {
      ...createInitialWorkspaceState(),
      ...parsed,
    };
  } catch {
    return createInitialWorkspaceState();
  }
}

export function saveWorkspaceState(state: WorkspaceState): WorkspaceState {
  const next: WorkspaceState = {
    ...state,
    lastSavedAt: new Date().toISOString(),
  };
  try {
    window.localStorage.setItem(STORAGE_KEY, JSON.stringify(next));
  } catch {
    // localStorage 용량 초과 또는 비활성화 환경에서도 앱 흐름은 유지한다.
  }
  return next;
}

export function clearWorkspaceState(): WorkspaceState {
  try {
    window.localStorage.removeItem(STORAGE_KEY);
  } catch {
    // ignore storage errors
  }
  return createInitialWorkspaceState();
}
