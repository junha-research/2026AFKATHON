import { AlertCircle, CheckCircle2, HelpCircle, Search } from 'lucide-react';
import { PSST_CATEGORIES } from '../data/psstSchema';
import type {
  PsstCategoryKey,
  ReliabilityBadge,
  SlotStatus,
} from '../types/psst';

export function CategoryBadge({ category }: { category: PsstCategoryKey }) {
  const meta = PSST_CATEGORIES[category];
  const colorMap: Record<PsstCategoryKey, string> = {
    P: 'bg-blue-50 text-blue-700 border-blue-200',
    S1: 'bg-indigo-50 text-indigo-700 border-indigo-200',
    S2: 'bg-emerald-50 text-emerald-700 border-emerald-200',
    T: 'bg-amber-50 text-amber-800 border-amber-200',
  };

  return (
    <span
      className={`inline-flex items-center rounded-md border px-2 py-0.5 text-xs font-semibold ${colorMap[category]}`}
    >
      {meta.shortLabel}
    </span>
  );
}

export function SlotStatusBadge({ status }: { status: SlotStatus }) {
  switch (status) {
    case 'filled':
      return (
        <span className="inline-flex items-center gap-1 rounded-full bg-emerald-50 px-2.5 py-0.5 text-xs font-medium text-emerald-700 border border-emerald-200">
          <CheckCircle2 className="h-3.5 w-3.5" aria-hidden="true" />
          초안 완료
        </span>
      );
    case 'needs_research':
      return (
        <span className="inline-flex items-center gap-1 rounded-full bg-sky-50 px-2.5 py-0.5 text-xs font-medium text-sky-700 border border-sky-200">
          <Search className="h-3.5 w-3.5" aria-hidden="true" />
          AI 웹 조사 가능
        </span>
      );
    case 'needs_question':
      return (
        <span className="inline-flex items-center gap-1 rounded-full bg-amber-50 px-2.5 py-0.5 text-xs font-medium text-amber-800 border border-amber-200">
          <HelpCircle className="h-3.5 w-3.5" aria-hidden="true" />
          추가 질문 필요
        </span>
      );
    case 'needs_user_input':
      return (
        <span className="inline-flex items-center gap-1 rounded-full bg-rose-50 px-2.5 py-0.5 text-xs font-medium text-rose-700 border border-rose-200">
          <AlertCircle className="h-3.5 w-3.5" aria-hidden="true" />
          [사용자 입력 필요]
        </span>
      );
  }
}

export function ReliabilityStatusBadge({ badge }: { badge: ReliabilityBadge }) {
  if (badge === '출처 확인됨') {
    return (
      <span className="inline-flex items-center rounded bg-emerald-100 px-2 py-0.5 text-[11px] font-semibold text-emerald-800">
        [출처 확인됨]
      </span>
    );
  }
  if (badge === '추정치') {
    return (
      <span className="inline-flex items-center rounded bg-amber-100 px-2 py-0.5 text-[11px] font-semibold text-amber-900">
        [추정치]
      </span>
    );
  }
  return (
    <span className="inline-flex items-center rounded bg-rose-100 px-2 py-0.5 text-[11px] font-semibold text-rose-800">
      [사용자 입력 필요]
    </span>
  );
}
