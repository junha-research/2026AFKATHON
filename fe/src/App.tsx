import { useCallback, useEffect, useState } from 'react';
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
  sendSlotChatReply,
} from './services/copilotService';
import {
  clearWorkspaceState,
  loadWorkspaceState,
  saveWorkspaceState,
} from './services/storage';
import type {
  AsyncStage,
  ImprovementSuggestion,
  PsstCategoryKey,
  WorkspaceState,
  WorkspaceStep,
} from './types/psst';

export function App() {
  const [workspace, setWorkspace] = useState<WorkspaceState>(() =>
    loadWorkspaceState(),
  );
  const [stage, setStage] = useState<AsyncStage>('idle');
  const [progressLabel, setProgressLabel] = useState('');
  const [progressPercent, setProgressPercent] = useState(0);
  const [errorMessage, setErrorMessage] = useState<string | null>(null);
  const [retryAction, setRetryAction] = useState<(() => void) | null>(null);
  const [hasUnscoredEdits, setHasUnscoredEdits] = useState(false);

  const updateWorkspace = useCallback(
    (updater: (prev: WorkspaceState) => WorkspaceState) => {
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
      setRetryAction(() => () => {
        void runAsync(nextStage, task);
      });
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
        setErrorMessage(msg);
      } finally {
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
        setHasUnscoredEdits(false);
        updateWorkspace((prev) => ({
          ...prev,
          step: 2,
          ideaInput: ideaText,
          projectTitle: result.projectTitle,
          slots: result.slots,
          activeSlotId: result.firstActiveSlotId,
          chatMessages: result.initialMessages,
          document: null,
          previousGrading: null,
          currentGrading: null,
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
    (slotId: string, options?: { simulateFailure?: boolean }) => {
      const target = workspace.slots.find((s) => s.id === slotId);
      if (!target) return;

      void runAsync('researching', async () => {
        const updatedSlot = await researchSlot(
          target,
          workspace.ideaInput,
          options,
          handleProgress,
        );
        updateWorkspace((prev) => ({
          ...prev,
          slots: prev.slots.map((s) => (s.id === slotId ? updatedSlot : s)),
          chatMessages: [
            ...prev.chatMessages,
            {
              id: `msg-res-${Date.now()}`,
              role: 'assistant',
              content: updatedSlot.researchError
                ? `[${updatedSlot.label}] 웹 조사에서 신뢰 가능한 출처를 찾지 못해 [사용자 입력 필요]로 표시했습니다.`
                : `[${updatedSlot.label}] 웹 조사를 완료해 ${updatedSlot.sources.length}건의 출처를 반영했습니다.`,
              slotId: updatedSlot.id,
              sectionKey: updatedSlot.category,
              createdAt: new Date().toISOString(),
              sources: updatedSlot.sources,
            },
          ],
        }));
      });
    },
    [workspace.slots, workspace.ideaInput, runAsync, handleProgress, updateWorkspace],
  );

  const handleResearchAllPending = useCallback(() => {
    const pending = workspace.slots.filter((s) => s.status === 'needs_research');
    if (pending.length === 0) return;

    void runAsync('researching', async () => {
      let updatedSlots = [...workspace.slots];
      for (let i = 0; i < pending.length; i += 1) {
        const slot = pending[i];
        const res = await researchSlot(slot, workspace.ideaInput, undefined, (label) =>
          handleProgress(
            `(${i + 1}/${pending.length}) ${label}`,
            Math.round(((i + 0.7) / pending.length) * 100),
          ),
        );
        updatedSlots = updatedSlots.map((s) => (s.id === slot.id ? res : s));
      }

      updateWorkspace((prev) => ({
        ...prev,
        slots: updatedSlots,
        chatMessages: [
          ...prev.chatMessages,
          {
            id: `msg-res-all-${Date.now()}`,
            role: 'assistant',
            content: `웹 조사 가능 항목 ${pending.length}건의 출처 조사를 완료했습니다. 이제 'PSST 사업계획서 생성'을 눌러 초안을 확인해 보세요.`,
            createdAt: new Date().toISOString(),
          },
        ],
      }));
    });
  }, [workspace.slots, workspace.ideaInput, runAsync, handleProgress, updateWorkspace]);

  const handleSendChat = useCallback(
    (message: string) => {
      const userMsg = {
        id: `msg-user-${Date.now()}`,
        role: 'user' as const,
        content: message,
        slotId: workspace.activeSlotId ?? undefined,
        createdAt: new Date().toISOString(),
      };

      updateWorkspace((prev) => ({
        ...prev,
        chatMessages: [...prev.chatMessages, userMsg],
      }));

      void runAsync('chatting', async () => {
        const result = await sendSlotChatReply(
          message,
          workspace.activeSlotId,
          workspace.slots,
        );
        updateWorkspace((prev) => ({
          ...prev,
          slots: result.updatedSlots,
          activeSlotId: result.nextActiveSlotId,
          chatMessages: [...prev.chatMessages, result.assistantMessage],
        }));
      });
    },
    [workspace.activeSlotId, workspace.slots, runAsync, updateWorkspace],
  );

  const handleGenerateDocument = useCallback(() => {
    void runAsync('generating', async () => {
      const doc = await generatePsstDocument(
        workspace.projectTitle,
        workspace.ideaInput,
        workspace.slots,
        handleProgress,
      );
      setHasUnscoredEdits(false);
      updateWorkspace((prev) => ({
        ...prev,
        step: 3,
        document: doc,
        undoStack: [],
      }));
    });
  }, [
    workspace.projectTitle,
    workspace.ideaInput,
    workspace.slots,
    runAsync,
    handleProgress,
    updateWorkspace,
  ]);

  const handleRunGrading = useCallback(() => {
    if (!workspace.document) return;
    const docSnapshot = workspace.document;
    const appliedIds =
      workspace.currentGrading?.criteria.flatMap((c) =>
        c.suggestions.filter((s) => s.applied).map((s) => s.id),
      ) ?? [];

    void runAsync('grading', async () => {
      const report = await gradePsstDocument(
        docSnapshot,
        appliedIds,
        handleProgress,
      );
      setHasUnscoredEdits(false);
      updateWorkspace((prev) => ({
        ...prev,
        previousGrading: prev.currentGrading ?? prev.previousGrading,
        currentGrading: report,
      }));
    });
  }, [
    workspace.document,
    workspace.currentGrading,
    runAsync,
    handleProgress,
    updateWorkspace,
  ]);

  const handleApplySuggestion = useCallback(
    (suggestion: ImprovementSuggestion) => {
      if (!workspace.document) return;
      const docSnapshot = workspace.document;

      void runAsync('improving', async () => {
        const updatedDoc = await applyImprovementSuggestion(
          docSnapshot,
          suggestion,
          handleProgress,
        );
        setHasUnscoredEdits(true);
        updateWorkspace((prev) => {
          if (!prev.document) return prev;
          const prevSection = prev.document.sections[suggestion.targetSection];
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
              ...prev.undoStack,
              {
                sectionKey: suggestion.targetSection,
                previousSection: prevSection,
                suggestionId: suggestion.id,
                appliedAt: new Date().toISOString(),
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
          document: {
            ...prev.document,
            sections: {
              ...prev.document.sections,
              [snapshot.sectionKey]: snapshot.previousSection,
            },
          },
          currentGrading: nextGrading,
          undoStack: prev.undoStack.filter(
            (u) => u.suggestionId !== suggestionId,
          ),
        };
      });
      setHasUnscoredEdits(true);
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
        );
        setHasUnscoredEdits(true);
        updateWorkspace((prev) => ({
          ...prev,
          document: updatedDoc,
        }));
      });
    },
    [workspace.document, runAsync, updateWorkspace],
  );

  const handleResetWorkspace = useCallback(() => {
    setErrorMessage(null);
    setRetryAction(null);
    setHasUnscoredEdits(false);
    setWorkspace(clearWorkspaceState());
  }, []);

  const handleSelectStep = useCallback(
    (nextStep: WorkspaceStep) => {
      updateWorkspace((prev) => ({ ...prev, step: nextStep }));
    },
    [updateWorkspace],
  );

  const isLoading = stage !== 'idle';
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
                s.id === slotId
                  ? {
                      ...s,
                      value,
                      status: value.trim() ? 'filled' : 'needs_user_input',
                    }
                  : s,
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
