import {
  ArrowRight,
  ExternalLink,
  MessageSquare,
  RefreshCw,
  Search,
  Send,
  Sparkles,
} from 'lucide-react';
import { useMemo, useState, type FormEvent } from 'react';
import { DEFAULT_EXAMPLE_IDEA, PSST_CATEGORIES, PSST_CATEGORY_ORDER } from '../data/psstSchema';
import { previewSlots } from '../services/documentView';
import type {
  ChatMessage,
  PsstCategoryKey,
  PsstSlot,
} from '../types/psst';
import { LivePsstPreview } from './LivePsstPreview';
import {
  CategoryBadge,
  ReliabilityStatusBadge,
  SlotStatusBadge,
} from './StatusBadges';

interface Step2WorkspaceProps {
  projectTitle: string;
  ideaInput: string;
  slots: PsstSlot[];
  activeSlotId: string | null;
  chatMessages: ChatMessage[];
  isLoading: boolean;
  onChangeProjectTitle: (title: string) => void;
  onUpdateSlotValue: (slotId: string, value: string) => void;
  onSelectActiveSlot: (slotId: string) => void;
  onResearchSlot: (slotId: string, topic: string) => void;
  onResearchAllPending: (topic: string) => void;
  onSendChat: (message: string) => void;
  onGenerateDocument: () => void;
}

export function Step2Workspace({
  projectTitle,
  ideaInput,
  slots,
  activeSlotId,
  chatMessages,
  isLoading,
  onChangeProjectTitle,
  onUpdateSlotValue,
  onSelectActiveSlot,
  onResearchSlot,
  onResearchAllPending,
  onSendChat,
  onGenerateDocument,
}: Step2WorkspaceProps) {
  const [filter, setFilter] = useState<'ALL' | PsstCategoryKey>('ALL');
  const [hideCompletedSlots, setHideCompletedSlots] = useState(false);
  const [mobilePane, setMobilePane] = useState<'slots' | 'chat' | 'preview'>('slots');
  const [chatInput, setChatInput] = useState('');
  const [researchTopic, setResearchTopic] = useState(() =>
    ideaInput === DEFAULT_EXAMPLE_IDEA.prompt ? '국내 소형 카페·음식점의 식자재 발주와 음식물 폐기 현황' : '',
  );
  const canResearch = !isLoading && Boolean(researchTopic.trim());

  const filledCount = slots.filter((s) => s.status === 'filled').length;
  const researchPendingCount = slots.filter(
    (s) => s.status === 'needs_research',
  ).length;
  const questionPendingCount = slots.filter(
    (s) => s.status === 'needs_question' || s.status === 'needs_user_input',
  ).length;

  const visibleSlots = slots.filter((s) => {
    if (filter !== 'ALL' && s.category !== filter) return false;
    if (hideCompletedSlots && s.status === 'filled') return false;
    return true;
  });

  const activeSlot = slots.find((s) => s.id === activeSlotId) ?? null;

  const liveDocument = useMemo(
    () => previewSlots(projectTitle, ideaInput, slots),
    [projectTitle, ideaInput, slots],
  );

  const handleChatSubmit = (e: FormEvent) => {
    e.preventDefault();
    const trimmed = chatInput.trim();
    if (!trimmed || isLoading || !activeSlot) return;
    setChatInput('');
    onSendChat(trimmed);
  };

  return (
    <main className="mx-auto max-w-7xl px-4 py-6 sm:px-6">
      {/* 상단 요약 및 주요 액션 바 */}
      <section className="rounded-2xl border border-slate-200 bg-white p-5 shadow-xs">
        <div className="flex flex-col gap-4 lg:flex-row lg:items-center lg:justify-between">
          <div className="min-w-0 flex-1">
            <label
              htmlFor="project-title-input"
              className="block text-xs font-semibold text-slate-500"
            >
              사업계획서 과제명
            </label>
            <input
              id="project-title-input"
              type="text"
              value={projectTitle}
              disabled={isLoading}
              onChange={(e) => onChangeProjectTitle(e.target.value)}
              placeholder="사업 아이템 또는 과제명을 입력하세요"
              className="mt-1 w-full rounded-lg border border-slate-200 bg-slate-50 px-3 py-1.5 text-base font-bold text-slate-900 placeholder:text-slate-400 focus:border-blue-600 focus:bg-white focus:outline-none focus:ring-2 focus:ring-blue-100 sm:text-lg"
            />
            <div className="mt-2.5 flex flex-wrap items-center gap-2 text-xs">
              <span className="tabular-nums rounded-md bg-slate-100 px-2.5 py-1 font-semibold text-slate-700">
                전체 {slots.length}개 슬롯
              </span>
              <span className="tabular-nums rounded-md bg-emerald-50 px-2.5 py-1 font-semibold text-emerald-700">
                완료 {filledCount}
              </span>
              <span className="tabular-nums rounded-md bg-sky-50 px-2.5 py-1 font-semibold text-sky-700">
                웹 조사 가능 {researchPendingCount}
              </span>
              <span className="tabular-nums rounded-md bg-amber-50 px-2.5 py-1 font-semibold text-amber-800">
                질문/입력 필요 {questionPendingCount}
              </span>
            </div>
            <p className="mt-2 text-xs text-slate-600">
              {researchPendingCount > 0
                ? '추천 진행: ① 미조사 항목 일괄 웹 조사로 출처 확보 → ② PSST 사업계획서 생성'
                : '웹 조사가 완료되었습니다. 이제 "PSST 사업계획서 생성"을 눌러 채점·개선을 진행해 보세요.'}
            </p>
          </div>

          <div className="flex flex-col gap-2 sm:flex-row sm:items-center">
            {researchPendingCount > 0 && (
              <button
                type="button"
                disabled={!canResearch}
                onClick={() => onResearchAllPending(researchTopic)}
                className="inline-flex items-center justify-center gap-1.5 rounded-xl border border-sky-300 bg-sky-50 px-4 py-2.5 text-sm font-semibold text-sky-800 transition-colors hover:bg-sky-100 disabled:cursor-not-allowed disabled:opacity-60"
              >
                <Search className="h-4 w-4" aria-hidden="true" />
                미조사 항목 일괄 웹 조사
              </button>
            )}
            <button
              type="button"
              disabled={isLoading}
              onClick={onGenerateDocument}
              className="inline-flex items-center justify-center gap-2 rounded-xl bg-blue-700 px-5 py-2.5 text-sm font-semibold text-white shadow-xs transition-colors hover:bg-blue-800 disabled:cursor-not-allowed disabled:opacity-60"
            >
              PSST 사업계획서 생성
              <ArrowRight className="h-4 w-4" aria-hidden="true" />
            </button>
          </div>
        </div>
        {slots.some((slot) => slot.researchQuery) && (
          <div className="mt-4">
            <label htmlFor="research-topic" className="block text-xs font-semibold text-slate-600">공개 웹 검색어</label>
            <input
              id="research-topic"
              type="text"
              value={researchTopic}
              maxLength={300}
              disabled={isLoading}
              onChange={(event) => setResearchTopic(event.target.value)}
              placeholder="예: 국내 소형 음식점 식자재 발주 현황"
              className="mt-1 w-full rounded-lg border border-slate-300 bg-slate-50 px-3 py-2 text-sm"
            />
            <p className="mt-1 text-xs text-slate-500">검색 서비스에 이 검색어가 전송됩니다. 개인정보나 비공개 사업 정보를 입력하지 마세요.</p>
          </div>
        )}
      </section>

      {/* 모바일 전용 뷰 전환 탭 */}
      <div
        role="tablist"
        aria-label="2단계 작업 영역 선택"
        className="mt-4 grid grid-cols-3 gap-1.5 rounded-xl border border-slate-200 bg-white p-1 lg:hidden"
      >
        <button
          type="button"
          onClick={() => setMobilePane('slots')}
          className={`rounded-lg px-2.5 py-2 text-xs font-semibold transition-colors ${
            mobilePane === 'slots'
              ? 'bg-blue-700 text-white'
              : 'text-slate-700 hover:bg-slate-100'
          }`}
        >
          슬롯 ({slots.length - filledCount} 남음)
        </button>
        <button
          type="button"
          onClick={() => setMobilePane('chat')}
          className={`rounded-lg px-2.5 py-2 text-xs font-semibold transition-colors ${
            mobilePane === 'chat'
              ? 'bg-blue-700 text-white'
              : 'text-slate-700 hover:bg-slate-100'
          }`}
        >
          AI 채팅
        </button>
        <button
          type="button"
          onClick={() => setMobilePane('preview')}
          className={`rounded-lg px-2.5 py-2 text-xs font-semibold transition-colors ${
            mobilePane === 'preview'
              ? 'bg-blue-700 text-white'
              : 'text-slate-700 hover:bg-slate-100'
          }`}
        >
          실시간 미리보기
        </button>
      </div>

      <div className="mt-6 grid grid-cols-1 gap-6 lg:grid-cols-12">
        {/* 좌측: PSST 슬롯 보드 */}
        <section
          aria-label="PSST 구성 슬롯 목록"
          className={`min-w-0 space-y-4 lg:col-span-6 ${
            mobilePane === 'slots' ? 'block' : 'hidden lg:block'
          }`}
        >
          <div className="flex flex-wrap items-center justify-between gap-2">
            <div className="flex flex-wrap items-center gap-1.5">
              <button
                type="button"
                onClick={() => setFilter('ALL')}
                className={`rounded-lg px-3 py-1.5 text-xs font-semibold transition-colors ${
                  filter === 'ALL'
                    ? 'bg-slate-900 text-white'
                    : 'border border-slate-200 bg-white text-slate-700 hover:bg-slate-100'
                }`}
              >
                전체 ({slots.length})
              </button>
              {PSST_CATEGORY_ORDER.map((cat) => {
                const count = slots.filter((s) => s.category === cat).length;
                return (
                  <button
                    key={cat}
                    type="button"
                    onClick={() => setFilter(cat)}
                    className={`rounded-lg px-3 py-1.5 text-xs font-semibold transition-colors ${
                      filter === cat
                        ? 'bg-slate-900 text-white'
                        : 'border border-slate-200 bg-white text-slate-700 hover:bg-slate-100'
                    }`}
                  >
                    {PSST_CATEGORIES[cat].shortLabel} ({count})
                  </button>
                );
              })}
            </div>

            <button
              type="button"
              onClick={() => setHideCompletedSlots((prev) => !prev)}
              className={`rounded-lg border px-2.5 py-1.5 text-xs font-semibold transition-colors ${
                hideCompletedSlots
                  ? 'border-blue-300 bg-blue-50 text-blue-800'
                  : 'border-slate-200 bg-white text-slate-600 hover:bg-slate-100'
              }`}
            >
              {hideCompletedSlots ? '완료 포함 전체 보기' : '미완료만 보기'}
            </button>
          </div>

          <div className="space-y-3">
            {visibleSlots.map((slot) => {
              const isActive = slot.id === activeSlotId;
              return (
                <article
                  key={slot.id}
                  className={`rounded-2xl border bg-white p-4 shadow-xs transition-colors sm:p-5 ${
                    isActive
                      ? 'border-blue-500 ring-2 ring-blue-100'
                      : 'border-slate-200'
                  }`}
                >
                  <div className="flex flex-wrap items-start justify-between gap-2">
                    <div className="min-w-0 flex-1">
                      <div className="flex flex-wrap items-center gap-2">
                        <CategoryBadge category={slot.category} />
                        <SlotStatusBadge status={slot.status} />
                        {slot.reliability && (
                          <ReliabilityStatusBadge badge={slot.reliability} />
                        )}
                      </div>
                      <h2 className="mt-2 text-sm font-bold text-slate-900 sm:text-base">
                        {slot.label}
                      </h2>
                      <p className="mt-0.5 text-xs text-slate-500">
                        {slot.description}
                      </p>
                    </div>

                    <div className="flex flex-wrap items-center gap-1.5">
                      {slot.researchQuery && (
                        <button
                          type="button"
                          disabled={!canResearch}
                          onClick={() => onResearchSlot(slot.id, researchTopic)}
                          className="inline-flex items-center gap-1 rounded-lg border border-sky-300 bg-sky-50 px-3 py-1.5 text-xs font-semibold text-sky-800 hover:bg-sky-100 disabled:opacity-60"
                        >
                          <Search className="h-3.5 w-3.5" aria-hidden="true" />
                          AI 조사하기
                        </button>
                      )}
                      {slot.status !== 'filled' && (
                        <button
                          type="button"
                          disabled={isLoading}
                          onClick={() => onSelectActiveSlot(slot.id)}
                          className="inline-flex items-center gap-1 rounded-lg border border-slate-300 bg-white px-3 py-1.5 text-xs font-semibold text-slate-700 hover:bg-slate-50"
                        >
                          <MessageSquare className="h-3.5 w-3.5" aria-hidden="true" />
                          채팅으로 답변하기
                        </button>
                      )}
                    </div>
                  </div>

                  <div className="mt-3">
                    <label htmlFor={`slot-input-${slot.id}`} className="sr-only">
                      {slot.label} 내용
                    </label>
                    <textarea
                      id={`slot-input-${slot.id}`}
                      rows={3}
                      maxLength={2500}
                      disabled={isLoading}
                      value={slot.value}
                      onChange={(e) => onUpdateSlotValue(slot.id, e.target.value)}
                      placeholder={
                        slot.status === 'needs_user_input'
                          ? '[사용자 입력 필요] 검증된 통계를 찾지 못했습니다. 보유하신 근거나 수치를 직접 입력해 주세요.'
                          : slot.questionPrompt ??
                            `${slot.label} 내용을 직접 입력하거나 오른쪽 채팅창으로 답변해 주세요.`
                      }
                      className="w-full rounded-xl border border-slate-200 bg-slate-50/70 px-3.5 py-2.5 text-sm leading-relaxed text-slate-900 placeholder:text-slate-400 focus:border-blue-600 focus:bg-white focus:outline-none focus:ring-2 focus:ring-blue-100"
                    />
                  </div>

                  {slot.researchError && (
                    <div
                      role="alert"
                      className="mt-2.5 flex flex-wrap items-center justify-between gap-2 rounded-xl border border-rose-200 bg-rose-50 px-3 py-2 text-xs text-rose-800"
                    >
                      <span>{slot.researchError}</span>
                      <button
                        type="button"
                        disabled={!canResearch}
                        onClick={() => onResearchSlot(slot.id, researchTopic)}
                        className="inline-flex items-center gap-1 rounded-md bg-rose-600 px-2.5 py-1 font-semibold text-white hover:bg-rose-700"
                      >
                        <RefreshCw className="h-3 w-3" aria-hidden="true" />
                        다시 시도
                      </button>
                    </div>
                  )}

                  {slot.sources.length > 0 && (
                    <div className="mt-3 space-y-1.5 rounded-xl border border-slate-200 bg-slate-50 p-3">
                      <p className="text-xs font-semibold text-slate-700">
                        웹 조사 근거 및 출처
                      </p>
                      <ul className="space-y-1.5">
                        {slot.sources.map((src) => (
                          <li
                            key={src.id}
                            className="flex flex-col gap-1 rounded-lg bg-white p-2 text-xs border border-slate-100"
                          >
                            <div className="flex flex-wrap items-center gap-1.5">
                              <ReliabilityStatusBadge badge={src.badge} />
                              <a
                                href={src.url}
                                target="_blank"
                                rel="noopener noreferrer"
                                className="inline-flex items-center gap-1 font-semibold text-blue-700 hover:underline break-all"
                              >
                                {src.title}
                                <ExternalLink className="h-3 w-3 shrink-0" aria-hidden="true" />
                              </a>
                            </div>
                            <p className="text-slate-600">{src.snippet}</p>
                          </li>
                        ))}
                      </ul>
                    </div>
                  )}
                </article>
              );
            })}
          </div>
        </section>

        {/* 우측: 채팅 보완 + 실시간 PSST 문서 미리보기 */}
        <aside
          aria-label="빈칸 보완 AI 채팅 및 실시간 미리보기"
          className={`min-w-0 lg:col-span-6 ${
            mobilePane === 'slots' ? 'hidden lg:block' : 'block'
          }`}
        >
          <div className="space-y-4 lg:sticky lg:top-20">
            <div
              className={`flex-col rounded-2xl border border-slate-200 bg-white shadow-xs ${
                mobilePane === 'chat' ? 'flex' : 'hidden lg:flex'
              }`}
            >
              <div className="border-b border-slate-200 px-5 py-3.5">
                <div className="flex items-center gap-2">
                  <Sparkles className="h-4 w-4 text-blue-700" aria-hidden="true" />
                  <h2 className="text-sm font-bold text-slate-900">
                    빈칸 보완 AI 코파일럿
                  </h2>
                </div>
                <p className="mt-1 text-xs text-slate-500">
                  {activeSlot
                    ? `현재 입력 대상: [${PSST_CATEGORIES[activeSlot.category].shortLabel}] ${activeSlot.label}`
                    : '질문형 슬롯을 모두 채웠거나, 원하는 슬롯의 "채팅으로 답변하기"를 선택할 수 있습니다.'}
                </p>
              </div>

              <div className="max-h-[240px] min-h-[160px] space-y-2.5 overflow-y-auto p-4">
                {chatMessages.map((msg) => {
                  const isUser = msg.role === 'user';
                  return (
                    <div
                      key={msg.id}
                      className={`flex ${isUser ? 'justify-end' : 'justify-start'}`}
                    >
                      <div
                        className={`max-w-[88%] whitespace-pre-line rounded-2xl px-3.5 py-2 text-xs leading-relaxed sm:text-sm ${
                          isUser
                            ? 'bg-blue-700 text-white'
                            : 'border border-slate-200 bg-slate-50 text-slate-800'
                        }`}
                      >
                        {msg.content}
                      </div>
                    </div>
                  );
                })}
              </div>

              <form
                onSubmit={handleChatSubmit}
                className="border-t border-slate-200 p-3 sm:px-4 sm:py-3"
              >
                <label htmlFor="slot-chat-input" className="sr-only">
                  빈칸 질문에 대한 답변 입력
                </label>
                <div className="flex items-center gap-2">
                  <input
                    id="slot-chat-input"
                    type="text"
                    value={chatInput}
                    maxLength={2500}
                    disabled={isLoading || !activeSlot}
                    onChange={(e) => setChatInput(e.target.value)}
                    placeholder="답변을 입력하면 선택한 PSST 슬롯에 자동 반영됩니다..."
                    className="min-w-0 flex-1 rounded-xl border border-slate-300 bg-slate-50 px-3.5 py-2 text-sm text-slate-900 placeholder:text-slate-400 focus:border-blue-600 focus:bg-white focus:outline-none focus:ring-2 focus:ring-blue-100"
                  />
                  <button
                    type="submit"
                    disabled={isLoading || !activeSlot || !chatInput.trim()}
                    className="inline-flex shrink-0 items-center gap-1.5 rounded-xl bg-slate-900 px-4 py-2 text-sm font-semibold text-white hover:bg-slate-800 disabled:cursor-not-allowed disabled:opacity-50"
                  >
                    <Send className="h-4 w-4" aria-hidden="true" />
                    반영
                  </button>
                </div>
              </form>
            </div>

            <div className={mobilePane === 'preview' ? 'block' : 'hidden lg:block'}>
              <LivePsstPreview
                document={liveDocument}
                filledCount={filledCount}
                totalCount={slots.length}
                activeCategory={activeSlot?.category ?? null}
                maxBodyHeightClass="max-h-[360px]"
              />
            </div>
          </div>
        </aside>
      </div>
    </main>
  );
}
