import { Eye, FileText } from 'lucide-react';
import { useState } from 'react';
import { PSST_CATEGORIES, PSST_CATEGORY_ORDER } from '../data/psstSchema';
import type { PsstCategoryKey, PsstPreview } from '../types/psst';

interface LivePsstPreviewProps {
  document: PsstPreview | null;
  ideaPreview?: string;
  filledCount: number;
  totalCount: number;
  activeCategory?: PsstCategoryKey | null;
  emptyGuideText?: string;
  maxBodyHeightClass?: string;
}

function renderInlineMarkers(text: string) {
  const parts = text.split(/(\[사용자 입력 필요\]|\[출처 확인됨\]|\[추정치\])/g);
  return parts.map((part, idx) => {
    if (part === '[사용자 입력 필요]') {
      return (
        <span
          key={idx}
          className="mx-0.5 inline-flex items-center rounded bg-rose-100 px-1.5 py-0.5 text-[11px] font-semibold text-rose-800"
        >
          [사용자 입력 필요]
        </span>
      );
    }
    if (part === '[출처 확인됨]') {
      return (
        <span
          key={idx}
          className="mx-0.5 inline-flex items-center rounded bg-emerald-100 px-1.5 py-0.5 text-[11px] font-semibold text-emerald-800"
        >
          [출처 확인됨]
        </span>
      );
    }
    if (part === '[추정치]') {
      return (
        <span
          key={idx}
          className="mx-0.5 inline-flex items-center rounded bg-amber-100 px-1.5 py-0.5 text-[11px] font-semibold text-amber-900"
        >
          [추정치]
        </span>
      );
    }
    return <span key={idx}>{part}</span>;
  });
}

export function LivePsstPreview({
  document,
  ideaPreview,
  filledCount,
  totalCount,
  activeCategory = null,
  emptyGuideText = '아이디어를 입력한 뒤 슬롯 분석을 실행하면 PSST 구성 항목을 확인할 수 있습니다.',
  maxBodyHeightClass = 'max-h-[540px]',
}: LivePsstPreviewProps) {
  const [selectedTab, setSelectedTab] = useState<'ALL' | PsstCategoryKey>('ALL');

  const visibleCategories =
    selectedTab === 'ALL' ? PSST_CATEGORY_ORDER : [selectedTab];

  return (
    <section
      aria-label="실시간 PSST 미리보기"
      className="flex flex-col rounded-2xl border border-slate-200 bg-white shadow-xs"
    >
      <div className="border-b border-slate-200 px-4 py-3.5 sm:px-5">
        <div className="flex flex-wrap items-center justify-between gap-2">
          <div className="flex items-center gap-2">
            <Eye className="h-4 w-4 text-blue-700" aria-hidden="true" />
            <h2 className="text-sm font-bold text-slate-900">
              실시간 PSST 미리보기
            </h2>
            <span className="inline-flex items-center gap-1 rounded-full bg-emerald-50 px-2 py-0.5 text-[11px] font-semibold text-emerald-700 border border-emerald-200">
              <span className="h-1.5 w-1.5 rounded-full bg-emerald-500 animate-pulse" />
              실시간 반영
            </span>
          </div>
          {totalCount > 0 && (
            <span className="tabular-nums rounded-md bg-slate-100 px-2 py-0.5 text-[11px] font-semibold text-slate-700">
              슬롯 {filledCount}/{totalCount}
            </span>
          )}
        </div>

        <div className="mt-2.5 flex flex-wrap gap-1">
          <button
            type="button"
            onClick={() => setSelectedTab('ALL')}
            className={`rounded-md px-2 py-1 text-[11px] font-semibold transition-colors ${
              selectedTab === 'ALL'
                ? 'bg-slate-900 text-white'
                : 'bg-slate-100 text-slate-600 hover:bg-slate-200'
            }`}
          >
            전체
          </button>
          {PSST_CATEGORY_ORDER.map((cat) => (
            <button
              key={cat}
              type="button"
              onClick={() => setSelectedTab(cat)}
              className={`rounded-md px-2 py-1 text-[11px] font-semibold transition-colors ${
                selectedTab === cat
                  ? 'bg-slate-900 text-white'
                  : 'bg-slate-100 text-slate-600 hover:bg-slate-200'
              }`}
            >
              {cat === 'S1' ? 'S1·실현' : cat === 'S2' ? 'S2·성장' : cat === 'P' ? 'P·문제' : 'T·팀'}
            </button>
          ))}
        </div>
      </div>

      <div className={`${maxBodyHeightClass} overflow-y-auto p-4 sm:p-5`}>
        {!document ? (
          <div className="space-y-3">
            <div className="rounded-xl border border-dashed border-slate-300 bg-slate-50 p-4 text-xs leading-relaxed text-slate-600">
              <div className="flex items-center gap-2 font-semibold text-slate-800">
                <FileText className="h-4 w-4 text-blue-700" aria-hidden="true" />
                {ideaPreview ? '입력한 아이디어 · 분석 전' : '입력 대기 중'}
              </div>
              <p className="mt-1.5 whitespace-pre-line break-words">{ideaPreview || emptyGuideText}</p>
            </div>
            {PSST_CATEGORY_ORDER.map((cat) => {
              const meta = PSST_CATEGORIES[cat];
              return (
                <div
                  key={cat}
                  className="rounded-xl border border-slate-200 bg-slate-50/50 p-3.5"
                >
                  <p className="text-xs font-bold text-slate-800">{meta.code}</p>
                  <p className="mt-1 text-xs text-slate-500">{meta.accentDesc}</p>
                </div>
              );
            })}
          </div>
        ) : (
          <div className="space-y-4">
            <div className="border-b border-slate-200 pb-3">
              <p className="text-[11px] font-semibold text-blue-700">
                정부지원사업 PSST 초안 미리보기
              </p>
              <h3 className="mt-1 text-base font-bold text-slate-900 break-words">
                {document.projectTitle}
              </h3>
              {document.oneLineSummary && (
                <p className="mt-1 line-clamp-3 text-xs leading-relaxed text-slate-600 break-words">
                  {document.oneLineSummary}
                </p>
              )}
            </div>

            {visibleCategories.map((cat) => {
              const section = document.sections[cat];
              const isHighlighted = activeCategory === cat;
              return (
                <div
                  key={cat}
                  className={`rounded-xl border p-3.5 transition-colors ${
                    isHighlighted
                      ? 'border-blue-400 bg-blue-50/30'
                      : 'border-slate-200 bg-slate-50/40'
                  }`}
                >
                  <div className="flex items-center justify-between gap-2">
                    <h4 className="text-xs font-bold text-slate-900">
                      {PSST_CATEGORIES[cat].code}
                    </h4>
                    {section.missingSlotLabels.length > 0 ? (
                      <span className="tabular-nums rounded bg-amber-100 px-1.5 py-0.5 text-[10px] font-semibold text-amber-900">
                        미입력 {section.missingSlotLabels.length}
                      </span>
                    ) : (
                      <span className="rounded bg-emerald-100 px-1.5 py-0.5 text-[10px] font-semibold text-emerald-800">
                        작성 완료
                      </span>
                    )}
                  </div>

                  <ul className="mt-2 space-y-1.5 text-xs leading-relaxed text-slate-700">
                    {section.bullets.map((bullet, idx) => (
                      <li key={idx} className="flex gap-1.5">
                        <span className="mt-1.5 h-1 w-1 shrink-0 rounded-full bg-blue-600" />
                        <span className="min-w-0 break-words">
                          {renderInlineMarkers(bullet)}
                        </span>
                      </li>
                    ))}
                  </ul>
                </div>
              );
            })}
          </div>
        )}
      </div>
    </section>
  );
}
