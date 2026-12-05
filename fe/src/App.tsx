import { useCallback, useEffect, useRef, useState } from 'react';
import { AsyncProgressBanner } from './components/AsyncProgressBanner';
import { HeaderBar } from './components/HeaderBar';
import { Step1IdeaInput } from './components/Step1IdeaInput';
import { Step2Workspace } from './components/Step2Workspace';
import { Step3ReviewAndExport } from './components/Step3ReviewAndExport';
import { DEFAULT_EXAMPLE_IDEA } from './data/psstSchema';
import {
  analyzeIdea,
  applyImprovementSuggestion,
  applySectionChatEdit,
  CopilotServiceError,
  generatePsstDocument,
  gradePsstDocument,
  parseIdeaPdf,
  researchSlot,
  updateSlotAnswer,
} from './services/copilotService';
import { API_SECTION_IDS, replaceDocumentSection } from './services/documentView';
import {
  clearWorkspaceState,
  loadWorkspaceState,
  saveWorkspaceState,
} from './services/storage';
import type {
  AsyncStage,
  ChatMessage,
  ImprovementSuggestion,
  PsstCategoryKey,
  PsstSlot,
  WorkspaceState,
  WorkspaceStep,
} from './types/psst';

function slotMessage(slot: PsstSlot, content: string): ChatMessage {
  return { id: crypto.randomUUID(), role: 'assistant', content, slotId: slot.id, sectionKey: slot.category,
    createdAt: new Date().toISOString() };
}

function recordResearch(workspace: WorkspaceState, slot: PsstSlot): WorkspaceState {
  return {
    ...workspace,
    slots: workspace.slots.map((current) => current.id === slot.id ? slot : current),
    chatMessages: [...workspace.chatMessages, slotMessage(slot,
      `[${slot.label}] ${slot.researchError ?? `발췌문 ${slot.sources.length}건과 출처를 반영했습니다.`}`)],
  };
}

export function App() {
  const [workspace, setWorkspace] = useState<WorkspaceState>(() =>
    loadWorkspaceState(),
  );
  const [stage, setStage] = useState<AsyncStage>('idle');
  const [progressLabel, setProgressLabel] = useState('');
  const [progressPercent, setProgressPercent] = useState(0);
  const [errorMessage, setErrorMessage] = useState<string | null>(null);
  const [retryAction, setRetryAction] = useState<(() => void) | null>(null);
  const pendingRequest = useRef(false);

  const updateWorkspace = useCallback(
    (updater: (prev: WorkspaceState) => WorkspaceState) => {
      setErrorMessage(null);
      setRetryAction(null);
      setWorkspace((prev) => saveWorkspaceState(updater(prev)));
    },
    [],
  );

  // 탭 간 동기화 또는 초기 복원 후 상태 일관성 유지
  useEffect(() => {
    if (workspace.step === 2 && workspace.slots.length === 0) {
      updateWorkspace((prev) => ({ ...prev, step: 1 }));
    }
    if (workspace.step === 3 && !workspace.document) {
      updateWorkspace((prev) => ({
        ...prev,
        step: prev.slots.length > 0 ? 2 : 1,
      }));
    }
  }, [workspace.step, workspace.slots.length, workspace.document, updateWorkspace]);

  const runAsync = useCallback(
    async (nextStage: AsyncStage, task: () => Promise<void>) => {
      if (pendingRequest.current) return;
      pendingRequest.current = true;
      setRetryAction(null);
      setErrorMessage(null);
      setStage(nextStage);
      setProgressPercent(15);
      try {
        await task();
        setRetryAction(null);
      } catch (err) {
        const msg =
          err instanceof CopilotServiceError
            ? err.message
            : '요청 처리 중 예기치 않은 오류가 발생했습니다. 다시 시도해 주세요.';
        if (!(err instanceof CopilotServiceError) || err.retryable) {
          setRetryAction(() => () => { void runAsync(nextStage, task); });
        }
        setErrorMessage(msg);
      } finally {
        pendingRequest.current = false;
        setStage('idle');
        setProgressLabel('');
        setProgressPercent(0);
      }
    },
    [],
  );

  const handleProgress = useCallback((label: string, percent: number) => {
    setProgressLabel(label);
    setProgressPercent(percent);
  }, []);

  const handleAnalyzeIdea = useCallback(
    (ideaText: string) => {
      void runAsync('analyzing', async () => {
        const result = await analyzeIdea(ideaText, handleProgress);
        const first = result.slots.find((slot) => slot.status === 'needs_question');
        updateWorkspace((prev) => ({
          ...prev,
          step: 2,
          ideaInput: ideaText,
          projectTitle: result.projectTitle,
          slots: result.slots,
          slotsVersion: result.slotsVersion,
          activeSlotId: first?.id ?? null,
          chatMessages: first?.questionPrompt ? [slotMessage(first, first.questionPrompt)] : [],
          document: null,
          previousGrading: null,
          currentGrading: null,
          gradingHistory: [],
          undoStack: [],
        }));
      });
    },
    [runAsync, handleProgress, updateWorkspace],
  );

  const handleTryExample = useCallback(() => {
    const exampleText = DEFAULT_EXAMPLE_IDEA.prompt;
    updateWorkspace((prev) => ({
      ...prev,
      ideaInput: exampleText,
      uploadedPdf: null,
    }));
    handleAnalyzeIdea(exampleText);
  }, [updateWorkspace, handleAnalyzeIdea]);

  const handleUploadPdf = useCallback(
    (file: File) => {
      void runAsync('parsing_pdf', async () => {
        const result = await parseIdeaPdf(file, handleProgress);
        updateWorkspace((prev) => ({
          ...prev,
          ideaInput: result.extractedText,
          uploadedPdf: result.meta,
        }));
      });
    },
    [runAsync, handleProgress, updateWorkspace],
  );

  const handleClearPdf = useCallback(() => {
    updateWorkspace((prev) => ({
      ...prev,
      uploadedPdf: null,
    }));
  }, [updateWorkspace]);

  const handleResearchSlot = useCallback(
    (slotId: string, topic: string) => {
      const target = workspace.slots.find((s) => s.id === slotId);
      if (!target) return;

      void runAsync('researching', async () => {
        const updatedSlot = await researchSlot(target, topic, handleProgress);
        updateWorkspace((prev) => recordResearch(prev, updatedSlot));
      });
    },
    [workspace.slots, runAsync, handleProgress, updateWorkspace],
  );

  const handleResearchAllPending = useCallback((topic: string) => {
    const pending = workspace.slots.filter((s) => s.status === 'needs_research');
    let index = 0;
    if (!pending.length) return;
    void runAsync('researching', async () => {
      for (; index < pending.length; index += 1) {
        const updated = await researchSlot(pending[index], topic, (label) =>
          handleProgress(`(${index + 1}/${pending.length}) ${label}`, index / pending.length * 100));
        updateWorkspace((prev) => recordResearch(prev, updated));
      }
    });
  }, [workspace.slots, runAsync, handleProgress, updateWorkspace]);

  const handleSendChat = useCallback((message: string) => {
    updateWorkspace((prev) => {
      const target = prev.slots.find((slot) => slot.id === prev.activeSlotId);
      if (!target) return prev;
      const slots = prev.slots.map((slot) => slot.id === target.id ? updateSlotAnswer(slot, message) : slot);
      const next = slots.find((slot) => slot.status === 'needs_question');
      const chatMessages: ChatMessage[] = [
        ...prev.chatMessages,
        { id: crypto.randomUUID(), role: 'user', content: message, slotId: target.id, createdAt: new Date().toISOString() },
        slotMessage(target, `[${target.label}] 슬롯에 답변을 반영했습니다.`),
      ];
      if (next?.questionPrompt) chatMessages.push(slotMessage(next, next.questionPrompt));
      return { ...prev, slots, chatMessages, activeSlotId: next?.id ?? null };
    });
  }, [updateWorkspace]);

  const handleGenerateDocument = useCallback(() => {
    const slotsVersion = workspace.slotsVersion;
    if (!slotsVersion) return;
    void runAsync('generating', async () => {
      const doc = await generatePsstDocument(
        workspace.projectTitle,
        workspace.ideaInput,
        slotsVersion,
        workspace.slots,
        handleProgress,
      );
      updateWorkspace((prev) => ({
        ...prev,
        step: 3,
        document: doc,
        previousGrading: null,
        currentGrading: null,
        gradingHistory: [],
        undoStack: [],
      }));
    });
  }, [
    workspace.projectTitle,
    workspace.ideaInput,
    workspace.slotsVersion,
    workspace.slots,
    runAsync,
    handleProgress,
    updateWorkspace,
  ]);

  const handleRunGrading = useCallback(() => {
    if (!workspace.document) return;
    const docSnapshot = workspace.document;

    void runAsync('grading', async () => {
      const report = await gradePsstDocument(docSnapshot, handleProgress);
      updateWorkspace((prev) => {
        const prior = prev.currentGrading;
        const baseline = prior?.revision === report.revision ? prev.previousGrading : prior;
        const comparable = baseline?.scorer === report.scorer && baseline.rubricVersion === report.rubricVersion;
        const existingHistory = prev.gradingHistory ?? [];
        const nextHistory =
          comparable || existingHistory.length === 0
            ? prior?.revision === report.revision
              ? existingHistory
              : [...existingHistory, report]
            : [report];
        return {
          ...prev,
          previousGrading: comparable ? baseline : null,
          currentGrading: report,
          gradingHistory: nextHistory,
        };
      });
    });
  }, [
    workspace.document,
    runAsync,
    handleProgress,
    updateWorkspace,
  ]);

  const handleApplySuggestion = useCallback(
    (suggestion: ImprovementSuggestion) => {
      if (!workspace.document) return;
      const docSnapshot = workspace.document;
      const previousSection = docSnapshot.apiDocument.sections.find(({ id }) => id === API_SECTION_IDS[suggestion.targetSection]);
      if (!previousSection) return;

      void runAsync('improving', async () => {
        const updatedDoc = await applyImprovementSuggestion(
          docSnapshot,
          suggestion,
          handleProgress,
        );
        updateWorkspace((prev) => {
          if (!prev.document) return prev;
          const nextGrading = prev.currentGrading
            ? {
                ...prev.currentGrading,
                criteria: prev.currentGrading.criteria.map((c) => ({
                  ...c,
                  suggestions: c.suggestions.map((s) =>
                    s.id === suggestion.id ? { ...s, applied: true } : s,
                  ),
                })),
              }
            : null;

          return {
            ...prev,
            document: updatedDoc,
            currentGrading: nextGrading,
            undoStack: [
              ...prev.undoStack.filter(({ sectionKey }) => sectionKey !== suggestion.targetSection),
              {
                sectionKey: suggestion.targetSection,
                previousSection,
                suggestionId: suggestion.id,
              },
            ],
          };
        });
      });
    },
    [workspace.document, runAsync, handleProgress, updateWorkspace],
  );

  const handleUndoSuggestion = useCallback(
    (suggestionId: string) => {
      updateWorkspace((prev) => {
        if (!prev.document) return prev;
        const snapshot = prev.undoStack.find(
          (u) => u.suggestionId === suggestionId,
        );
        if (!snapshot) return prev;

        const nextGrading = prev.currentGrading
          ? {
              ...prev.currentGrading,
              criteria: prev.currentGrading.criteria.map((c) => ({
                ...c,
                suggestions: c.suggestions.map((s) =>
                  s.id === suggestionId ? { ...s, applied: false } : s,
                ),
              })),
            }
          : null;

        return {
          ...prev,
          document: replaceDocumentSection(
            prev.document,
            snapshot.previousSection,
            crypto.randomUUID(),
            { highlightChanges: false },
          ),
          currentGrading: nextGrading,
          undoStack: prev.undoStack.filter(
            (u) => u.suggestionId !== suggestionId,
          ),
        };
      });
    },
    [updateWorkspace],
  );

  const handleApplySectionChatEdit = useCallback(
    (sectionKey: PsstCategoryKey, instruction: string) => {
      if (!workspace.document) return;
      const docSnapshot = workspace.document;

      void runAsync('improving', async () => {
        const updatedDoc = await applySectionChatEdit(
          docSnapshot,
          sectionKey,
          instruction,
          handleProgress,
        );
        updateWorkspace((prev) => ({
          ...prev,
          document: updatedDoc,
          undoStack: prev.undoStack.filter((snapshot) => snapshot.sectionKey !== sectionKey),
        }));
      });
    },
    [workspace.document, runAsync, updateWorkspace, handleProgress],
  );

  const handleResetWorkspace = useCallback(() => {
    setErrorMessage(null);
    setRetryAction(null);
    setWorkspace(clearWorkspaceState());
  }, []);

  const handleSelectStep = useCallback(
    (nextStep: WorkspaceStep) => {
      updateWorkspace((prev) => ({ ...prev, step: nextStep }));
    },
    [updateWorkspace],
  );

  const isLoading = stage !== 'idle';
  const hasUnscoredEdits = Boolean(workspace.currentGrading && workspace.document &&
    workspace.currentGrading.revision !== workspace.document.apiDocument.revision);
  const hasAnyData = Boolean(
    workspace.ideaInput.trim() ||
      workspace.uploadedPdf ||
      workspace.slots.length > 0 ||
      workspace.document,
  );

  return (
    <div className="min-h-screen bg-slate-50 text-slate-900">
      <HeaderBar
        currentStep={workspace.step}
        canAccessStep2={workspace.slots.length > 0}
        canAccessStep3={Boolean(workspace.document)}
        lastSavedAt={workspace.lastSavedAt}
        hasData={hasAnyData}
        isLoading={isLoading}
        onSelectStep={handleSelectStep}
        onResetWorkspace={handleResetWorkspace}
      />

      <AsyncProgressBanner
        isLoading={isLoading}
        progressLabel={progressLabel}
        progressPercent={progressPercent}
        errorMessage={errorMessage}
        onRetry={retryAction ?? undefined}
        onDismissError={() => {
          setErrorMessage(null);
          setRetryAction(null);
        }}
      />

      {workspace.step === 1 && (
        <Step1IdeaInput
          ideaInput={workspace.ideaInput}
          uploadedPdf={workspace.uploadedPdf}
          isLoading={isLoading}
          onChangeIdea={(value) =>
            updateWorkspace((prev) => ({ ...prev, ideaInput: value }))
          }
          onUploadPdf={handleUploadPdf}
          onClearPdf={handleClearPdf}
          onSubmitIdea={handleAnalyzeIdea}
          onTryExample={handleTryExample}
        />
      )}

      {workspace.step === 2 && (
        <Step2Workspace
          projectTitle={workspace.projectTitle}
          ideaInput={workspace.ideaInput}
          slots={workspace.slots}
          activeSlotId={workspace.activeSlotId}
          chatMessages={workspace.chatMessages}
          isLoading={isLoading}
          onChangeProjectTitle={(title) =>
            updateWorkspace((prev) => ({ ...prev, projectTitle: title }))
          }
          onUpdateSlotValue={(slotId, value) =>
            updateWorkspace((prev) => ({
              ...prev,
              slots: prev.slots.map((s) =>
                s.id === slotId ? updateSlotAnswer(s, value) : s,
              ),
            }))
          }
          onSelectActiveSlot={(slotId) =>
            updateWorkspace((prev) => ({ ...prev, activeSlotId: slotId }))
          }
          onResearchSlot={handleResearchSlot}
          onResearchAllPending={handleResearchAllPending}
          onSendChat={handleSendChat}
          onGenerateDocument={handleGenerateDocument}
        />
      )}

      {workspace.step === 3 && workspace.document && (
        <Step3ReviewAndExport
          document={workspace.document}
          previousGrading={workspace.previousGrading}
          currentGrading={workspace.currentGrading}
          gradingHistory={workspace.gradingHistory ?? []}
          undoStack={workspace.undoStack}
          hasUnscoredEdits={hasUnscoredEdits}
          isLoading={isLoading}
          onBackToStep2={() => handleSelectStep(2)}
          onRunGrading={handleRunGrading}
          onApplySuggestion={handleApplySuggestion}
          onUndoSuggestion={handleUndoSuggestion}
          onApplySectionChatEdit={handleApplySectionChatEdit}
        />
      )}
    </div>
  );
}

export default App;
