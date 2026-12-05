import { FileText, RotateCcw, Save } from 'lucide-react';
import { useState } from 'react';
import { isRemoteApiConfigured } from '../services/copilotService';
import type { WorkspaceStep } from '../types/psst';

interface HeaderBarProps {
  currentStep: WorkspaceStep;
  canAccessStep2: boolean;
  canAccessStep3: boolean;
  lastSavedAt: string | null;
  hasData: boolean;
  onSelectStep: (step: WorkspaceStep) => void;
  onResetWorkspace: () => void;
}

const STEPS: Array<{ step: WorkspaceStep; label: string; shortLabel: string }> = [
  { step: 1, label: '1. 아이디어 입력', shortLabel: '1. 입력' },
  { step: 2, label: '2. 빈칸 보완 · 초안', shortLabel: '2. 보완' },
  { step: 3, label: '3. 채점 · 개선 · 내보내기', shortLabel: '3. 채점' },
];

export function HeaderBar({
  currentStep,
  canAccessStep2,
  canAccessStep3,
  lastSavedAt,
  hasData,
  onSelectStep,
  onResetWorkspace,
}: HeaderBarProps) {
  const [confirmOpen, setConfirmOpen] = useState(false);

  const isStepEnabled = (step: WorkspaceStep) => {
    if (step === 1) return true;
    if (step === 2) return canAccessStep2;
    return canAccessStep3;
  };

  return (
    <>
      <header className="no-print sticky top-0 z-30 border-b border-slate-200 bg-white/95 backdrop-blur-sm">
        <div className="mx-auto flex max-w-7xl flex-wrap items-center justify-between gap-3 px-4 py-3 sm:px-6">
          <div className="flex items-center gap-2.5">
            <div className="flex h-9 w-9 items-center justify-center rounded-lg bg-blue-700 text-white shadow-xs">
              <FileText className="h-5 w-5" aria-hidden="true" />
            </div>
            <div>
              <div className="flex items-center gap-2">
                <span className="text-base font-bold tracking-tight text-slate-900">
                  PSST AI 코파일럿
                </span>
                <span className="hidden rounded-full border border-slate-200 bg-slate-100 px-2 py-0.5 text-[11px] font-medium text-slate-600 sm:inline-flex">
                  {isRemoteApiConfigured ? 'API 연결됨' : '로컬 데모 엔진'}
                </span>
              </div>
              <p className="text-xs text-slate-500">
                정부지원사업 PSST 작성 · 심사 채점 · 원클릭 개선
              </p>
            </div>
          </div>

          <nav
            aria-label="작업 단계"
            className="order-3 flex w-full items-center gap-1.5 overflow-x-auto pb-0.5 md:order-2 md:w-auto md:pb-0"
          >
            {STEPS.map((item) => {
              const active = currentStep === item.step;
              const enabled = isStepEnabled(item.step);
              return (
                <button
                  key={item.step}
                  type="button"
                  disabled={!enabled}
                  onClick={() => onSelectStep(item.step)}
                  aria-current={active ? 'step' : undefined}
                  className={`whitespace-nowrap rounded-lg px-3 py-1.5 text-xs font-semibold transition-colors sm:text-sm ${
                    active
                      ? 'bg-blue-700 text-white shadow-xs'
                      : enabled
                        ? 'bg-slate-100 text-slate-700 hover:bg-slate-200'
                        : 'cursor-not-allowed bg-slate-50 text-slate-400'
                  }`}
                >
                  <span className="sm:hidden">{item.shortLabel}</span>
                  <span className="hidden sm:inline">{item.label}</span>
                </button>
              );
            })}
          </nav>

          <div className="order-2 flex items-center gap-2 md:order-3">
            {lastSavedAt && (
              <span
                className="hidden items-center gap-1 text-xs text-slate-500 lg:inline-flex"
                title={`브라우저 자동 저장 시각: ${new Date(lastSavedAt).toLocaleTimeString('ko-KR')}`}
              >
                <Save className="h-3.5 w-3.5 text-emerald-600" aria-hidden="true" />
                자동 저장됨
              </span>
            )}
            {hasData && (
              <button
                type="button"
                onClick={() => setConfirmOpen(true)}
                className="inline-flex items-center gap-1.5 rounded-lg border border-slate-300 bg-white px-3 py-1.5 text-xs font-semibold text-slate-700 hover:bg-slate-50"
              >
                <RotateCcw className="h-3.5 w-3.5" aria-hidden="true" />
                새 프로젝트 시작
              </button>
            )}
          </div>
        </div>
      </header>

      {confirmOpen && (
        <div
          role="dialog"
          aria-modal="true"
          aria-labelledby="reset-dialog-title"
          className="no-print fixed inset-0 z-50 flex items-center justify-center bg-slate-900/50 p-4"
        >
          <div className="w-full max-w-md rounded-2xl border border-slate-200 bg-white p-6 shadow-xl">
            <h2
              id="reset-dialog-title"
              className="text-lg font-bold text-slate-900"
            >
              새 프로젝트를 시작할까요?
            </h2>
            <p className="mt-2 text-sm leading-relaxed text-slate-600">
              브라우저에 임시 저장된 아이디어, 슬롯 답변, 생성된 PSST 초안 및 채점 이력이 모두 삭제되고 첫 화면으로 돌아갑니다.
            </p>
            <div className="mt-5 flex justify-end gap-2">
              <button
                type="button"
                onClick={() => setConfirmOpen(false)}
                className="rounded-lg border border-slate-300 bg-white px-4 py-2 text-sm font-semibold text-slate-700 hover:bg-slate-50"
              >
                취소
              </button>
              <button
                type="button"
                onClick={() => {
                  setConfirmOpen(false);
                  onResetWorkspace();
                }}
                className="rounded-lg bg-rose-600 px-4 py-2 text-sm font-semibold text-white hover:bg-rose-700"
              >
                삭제하고 새로 시작
              </button>
            </div>
          </div>
        </div>
      )}
    </>
  );
}
