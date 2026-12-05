import {
  AlertCircle,
  ArrowRight,
  Check,
  ClipboardCheck,
  Copy,
  Download,
  ExternalLink,
  FileDown,
  Printer,
  RefreshCw,
  Send,
  Sparkles,
  TrendingUp,
  Undo2,
} from 'lucide-react';
import { useState, type FormEvent } from 'react';
import { PSST_CATEGORIES, PSST_CATEGORY_ORDER } from '../data/psstSchema';
import {
  downloadDocx,
  downloadMarkdown,
  formatSectionForClipboard,
} from '../services/exporters';
import type {
  GradingReport,
  ImprovementSuggestion,
  PsstCategoryKey,
  PsstDocument,
  SectionSnapshot,
} from '../types/psst';
import { CategoryBadge, ReliabilityStatusBadge } from './StatusBadges';

interface Step3ReviewAndExportProps {
  document: PsstDocument;
  previousGrading: GradingReport | null;
  currentGrading: GradingReport | null;
  gradingHistory: GradingReport[];
  undoStack: SectionSnapshot[];
  hasUnscoredEdits: boolean;
  isLoading: boolean;
  onBackToStep2: () => void;
  onRunGrading: () => void;
  onApplySuggestion: (suggestion: ImprovementSuggestion) => void;
  onUndoSuggestion: (suggestionId: string) => void;
  onApplySectionChatEdit: (sectionKey: PsstCategoryKey, instruction: string) => void;
}

function renderFormattedBullet(text: string) {
  const parts = text.split(/(\[사용자 입력 필요\]|\[출처 확인됨\]|\[추정치\])/g);
  return parts.map((part, index) => {
    if (part === '[사용자 입력 필요]') {
      return (
        <span
          key={index}
          className="mx-0.5 inline-flex items-center rounded bg-rose-100 px-1.5 py-0.5 text-xs font-semibold text-rose-800"
        >
          [사용자 입력 필요]
        </span>
      );
    }
    if (part === '[출처 확인됨]') {
      return (
        <span
          key={index}
          className="mx-0.5 inline-flex items-center rounded bg-emerald-100 px-1.5 py-0.5 text-xs font-semibold text-emerald-800"
        >
          [출처 확인됨]
        </span>
      );
    }
    if (part === '[추정치]') {
      return (
        <span
          key={index}
          className="mx-0.5 inline-flex items-center rounded bg-amber-100 px-1.5 py-0.5 text-xs font-semibold text-amber-900"
        >
          [추정치]
        </span>
      );
    }
    return <span key={index}>{part}</span>;
  });
}

export function Step3ReviewAndExport({
  document: psstDoc,
  previousGrading,
  currentGrading,
  gradingHistory,
  undoStack,
  hasUnscoredEdits,
  isLoading,
  onBackToStep2,
  onRunGrading,
  onApplySuggestion,
  onUndoSuggestion,
  onApplySectionChatEdit,
}: Step3ReviewAndExportProps) {
  const [copiedSection, setCopiedSection] = useState<PsstCategoryKey | null>(null);
  const [exportNotice, setExportNotice] = useState<string | null>(null);
  const [isExportingDocx, setIsExportingDocx] = useState(false);
  const [mobileTab, setMobileTab] = useState<'document' | 'grading'>('document');
  const [selectedEditSection, setSelectedEditSection] =
    useState<PsstCategoryKey>('P');
  const [sectionInstruction, setSectionInstruction] = useState('');

  const handleCopySection = async (key: PsstCategoryKey) => {
    const text = formatSectionForClipboard(psstDoc.sections[key]);
    try {
      if (navigator.clipboard?.writeText) {
        await navigator.clipboard.writeText(text);
      } else {
        const helper = window.document.createElement('textarea');
        helper.value = text;
        window.document.body.appendChild(helper);
        helper.select();
        window.document.execCommand('copy');
        window.document.body.removeChild(helper);
      }
      setCopiedSection(key);
      window.setTimeout(() => {
        setCopiedSection((prev) => (prev === key ? null : prev));
      }, 2000);
    } catch {
      setExportNotice('클립보드 복사에 실패했습니다. 브라우저 권한을 확인해 주세요.');
    }
  };

  const handleDownloadDocx = async () => {
    setIsExportingDocx(true);
    setExportNotice(null);
    try {
      await downloadDocx(psstDoc);
      setExportNotice('DOCX 사업계획서 파일을 다운로드했습니다.');
    } catch {
      setExportNotice('DOCX 파일 생성 중 오류가 발생했습니다.');
    } finally {
      setIsExportingDocx(false);
    }
  };

  const handleDownloadMarkdown = () => {
    downloadMarkdown(psstDoc);
    setExportNotice('Markdown(.md) 사업계획서 파일을 다운로드했습니다.');
  };

  const handlePrintPdf = () => {
    window.print();
  };

  const handleSectionEditSubmit = (e: FormEvent) => {
    e.preventDefault();
    const trimmed = sectionInstruction.trim();
    if (!trimmed || isLoading) return;
    setSectionInstruction('');
    onApplySectionChatEdit(selectedEditSection, trimmed);
  };

  const verifiedRefs = psstDoc.references.filter((r) => r.badge === '출처 확인됨');
  const totalSlotsInDoc = PSST_CATEGORY_ORDER.reduce(
    (sum, k) => sum + psstDoc.sections[k].table.rows.length,
    0,
  );
  const missingSlotsInDoc = PSST_CATEGORY_ORDER.reduce(
    (sum, k) =>
      sum +
      psstDoc.sections[k].table.rows.filter((r) =>
        r[1].includes('[사용자 입력 필요]'),
      ).length,
    0,
  );
  const filledSlotsInDoc = Math.max(0, totalSlotsInDoc - missingSlotsInDoc);

  const topUnappliedSuggestionId =
    currentGrading?.criteria
      .filter((c) => c.suggestions.some((s) => !s.applied))
      .sort((a, b) => (b.maxScore - b.score) - (a.maxScore - a.score))[0]
      ?.suggestions.find((s) => !s.applied)?.id ?? null;

  const scoreDelta =
    !hasUnscoredEdits && previousGrading && currentGrading
      ? currentGrading.totalScore - previousGrading.totalScore
      : null;

  const handleTriggerGrading = () => {
    setMobileTab('grading');
    onRunGrading();
  };

  return (
    <main className="mx-auto max-w-7xl px-4 py-6 sm:px-6">
      {/* 상단 내보내기 및 채점 액션 툴바 */}
      <section className="no-print rounded-2xl border border-slate-200 bg-white p-4 shadow-xs sm:p-5">
        <div className="flex flex-col gap-4 lg:flex-row lg:items-center lg:justify-between">
          <div>
            <h1 className="text-lg font-bold text-slate-900 sm:text-xl">
              {psstDoc.projectTitle}
            </h1>
            <p className="mt-0.5 text-xs text-slate-500">
              PSST 사업계획서 미리보기 · 강원창경 심사 기준 채점 · 내보내기
            </p>
          </div>

          <div className="flex flex-wrap items-center gap-2">
            <button
              type="button"
              onClick={onBackToStep2}
              className="rounded-xl border border-slate-300 bg-white px-3.5 py-2 text-xs font-semibold text-slate-700 hover:bg-slate-50 sm:text-sm"
            >
              슬롯 보완으로 돌아가기
            </button>

            <button
              type="button"
              disabled={isExportingDocx}
              onClick={handleDownloadDocx}
              className="inline-flex items-center gap-1.5 rounded-xl border border-slate-300 bg-white px-3.5 py-2 text-xs font-semibold text-slate-800 hover:bg-slate-50 disabled:opacity-60 sm:text-sm"
            >
              <FileDown className="h-4 w-4 text-blue-700" aria-hidden="true" />
              {isExportingDocx ? 'DOCX 생성 중...' : 'DOCX 다운로드'}
            </button>

            <button
              type="button"
              onClick={handleDownloadMarkdown}
              className="inline-flex items-center gap-1.5 rounded-xl border border-slate-300 bg-white px-3.5 py-2 text-xs font-semibold text-slate-800 hover:bg-slate-50 sm:text-sm"
            >
              <Download className="h-4 w-4 text-slate-600" aria-hidden="true" />
              Markdown 다운로드
            </button>

            <button
              type="button"
              onClick={handlePrintPdf}
              className="inline-flex items-center gap-1.5 rounded-xl border border-slate-300 bg-white px-3.5 py-2 text-xs font-semibold text-slate-800 hover:bg-slate-50 sm:text-sm"
            >
              <Printer className="h-4 w-4 text-slate-600" aria-hidden="true" />
              PDF 인쇄
            </button>

            <button
              type="button"
              disabled={isLoading}
              onClick={handleTriggerGrading}
              className="inline-flex items-center gap-1.5 rounded-xl bg-blue-700 px-4 py-2 text-xs font-semibold text-white shadow-xs hover:bg-blue-800 disabled:opacity-60 sm:text-sm"
            >
              {currentGrading ? (
                <>
                  <RefreshCw className="h-4 w-4" aria-hidden="true" />
                  재채점하기
                </>
              ) : (
                <>
                  <ClipboardCheck className="h-4 w-4" aria-hidden="true" />
                  채점표로 평가하기
                </>
              )}
            </button>
          </div>
        </div>

        {/* C4 · G-002 · G-003 검수 및 근거 신뢰성 요약 스트립 */}
        <div className="mt-4 flex flex-wrap items-center gap-2 border-t border-slate-100 pt-3 text-xs">
          <span className="tabular-nums rounded-md bg-slate-100 px-2.5 py-1 font-semibold text-slate-700">
            항목 충족 {filledSlotsInDoc}/{totalSlotsInDoc}
          </span>
          <span className="tabular-nums rounded-md bg-emerald-50 px-2.5 py-1 font-semibold text-emerald-800 border border-emerald-200">
            [출처 확인됨] 근거 {verifiedRefs.length}건
          </span>
          <span className="tabular-nums rounded-md bg-amber-50 px-2.5 py-1 font-semibold text-amber-900 border border-amber-200">
            미확인(직접 입력 필요) {missingSlotsInDoc}건 · 임의 수치 생성 0건
          </span>
          {gradingHistory.length >= 2 && (
            <span className="tabular-nums rounded-md bg-blue-50 px-2.5 py-1 font-semibold text-blue-800 border border-blue-200">
              누적 점수: {gradingHistory.map((g, i) => `${i + 1}차 ${g.totalScore}점`).join(' → ')}
            </span>
          )}
        </div>

        {exportNotice && (
          <p
            role="status"
            className="mt-3 rounded-lg bg-emerald-50 px-3 py-2 text-xs font-medium text-emerald-800 border border-emerald-200"
          >
            {exportNotice}
          </p>
        )}
      </section>

      {/* 모바일 전용 뷰 전환 탭 */}
      <div
        role="tablist"
        aria-label="3단계 화면 선택"
        className="no-print mt-4 grid grid-cols-2 gap-1.5 rounded-xl border border-slate-200 bg-white p-1 lg:hidden"
      >
        <button
          type="button"
          onClick={() => setMobileTab('document')}
          className={`rounded-lg px-3 py-2 text-xs font-semibold transition-colors ${
            mobileTab === 'document'
              ? 'bg-blue-700 text-white'
              : 'text-slate-700 hover:bg-slate-100'
          }`}
        >
          PSST 문서 미리보기
        </button>
        <button
          type="button"
          onClick={() => setMobileTab('grading')}
          className={`rounded-lg px-3 py-2 text-xs font-semibold transition-colors ${
            mobileTab === 'grading'
              ? 'bg-blue-700 text-white'
              : 'text-slate-700 hover:bg-slate-100'
          }`}
        >
          {currentGrading
            ? `채점·개선 (${currentGrading.totalScore}점)`
            : '채점·개선 진단'}
        </button>
      </div>

      <div className="mt-6 grid grid-cols-1 gap-6 lg:grid-cols-12">
        {/* 좌측: PSST 문서 미리보기 (인쇄 영역 포함) */}
        <section
          aria-label="PSST 사업계획서 미리보기"
          className={`print-only-area min-w-0 space-y-5 lg:col-span-7 ${
            mobileTab === 'document' ? 'block' : 'hidden lg:block'
          }`}
        >
          <article className="rounded-2xl border border-slate-200 bg-white p-5 shadow-xs sm:p-8">
            <div className="border-b border-slate-200 pb-5">
              <span className="inline-flex rounded-md bg-slate-100 px-2.5 py-1 text-xs font-semibold text-slate-700">
                정부지원사업 표준 PSST 사업계획서
              </span>
              <h2 className="mt-3 text-xl font-bold text-slate-900 sm:text-2xl">
                {psstDoc.projectTitle}
              </h2>
              <p className="mt-2 text-sm leading-relaxed text-slate-600">
                {psstDoc.oneLineSummary}
              </p>

              {/* 목차 링크 */}
              <nav
                aria-label="사업계획서 목차"
                className="no-print mt-4 flex flex-wrap gap-2"
              >
                {PSST_CATEGORY_ORDER.map((key) => (
                  <a
                    key={key}
                    href={`#section-${key}`}
                    className="rounded-lg border border-slate-200 bg-slate-50 px-3 py-1 text-xs font-semibold text-slate-700 hover:bg-slate-100"
                  >
                    {psstDoc.sections[key].code}
                  </a>
                ))}
              </nav>
            </div>

            <div className="mt-6 space-y-8">
              {PSST_CATEGORY_ORDER.map((key) => {
                const section = psstDoc.sections[key];
                const isCopied = copiedSection === key;
                return (
                  <section
                    key={key}
                    id={`section-${key}`}
                    className="print-section scroll-mt-24 border-b border-slate-100 pb-7 last:border-b-0 last:pb-0"
                  >
                    <div className="flex flex-wrap items-center justify-between gap-2">
                      <h3 className="text-lg font-bold text-slate-900">
                        {section.code}
                      </h3>
                      <button
                        type="button"
                        onClick={() => handleCopySection(key)}
                        className="no-print inline-flex items-center gap-1.5 rounded-lg border border-slate-200 bg-slate-50 px-3 py-1.5 text-xs font-semibold text-slate-700 hover:bg-slate-100"
                      >
                        {isCopied ? (
                          <>
                            <Check className="h-3.5 w-3.5 text-emerald-600" aria-hidden="true" />
                            복사 완료
                          </>
                        ) : (
                          <>
                            <Copy className="h-3.5 w-3.5" aria-hidden="true" />
                            섹션 복사
                          </>
                        )}
                      </button>
                    </div>

                    <p className="mt-2 whitespace-pre-line text-sm leading-relaxed text-slate-600">
                      {renderFormattedBullet(section.summary)}
                    </p>

                    <ul className="mt-3 space-y-2 text-sm leading-relaxed text-slate-800">
                      {section.bullets.map((bullet, idx) => {
                        const isHighlighted =
                          section.highlightedBullets?.includes(bullet) ?? false;
                        return (
                          <li
                            key={idx}
                            className={`flex gap-2 ${
                              isHighlighted
                                ? 'rounded-lg border border-emerald-200 bg-emerald-50/70 px-2.5 py-1.5'
                                : ''
                            }`}
                          >
                            <span
                              className={`mt-2 h-1.5 w-1.5 shrink-0 rounded-full ${
                                isHighlighted ? 'bg-emerald-600' : 'bg-blue-600'
                              }`}
                            />
                            <span className="min-w-0 break-words">
                              {isHighlighted && (
                                <span className="mr-1.5 inline-flex items-center rounded bg-emerald-600 px-1.5 py-0.5 text-[10px] font-bold text-white">
                                  개선 반영
                                </span>
                              )}
                              {renderFormattedBullet(bullet)}
                            </span>
                          </li>
                        );
                      })}
                    </ul>

                    <div className="mt-4 overflow-x-auto rounded-xl border border-slate-200">
                      <table className="w-full min-w-[460px] border-collapse text-left text-xs sm:text-sm">
                        <caption className="sr-only">{section.table.caption}</caption>
                        <thead className="bg-slate-50 text-slate-700">
                          <tr>
                            {section.table.headers.map((header) => (
                              <th
                                key={header}
                                scope="col"
                                className="border-b border-slate-200 px-3.5 py-2.5 font-semibold"
                              >
                                {header}
                              </th>
                            ))}
                          </tr>
                        </thead>
                        <tbody className="divide-y divide-slate-100 bg-white">
                          {section.table.rows.map((row, rowIdx) => (
                            <tr key={rowIdx}>
                              <td className="w-1/4 px-3.5 py-2.5 font-semibold text-slate-800 align-top">
                                {row[0]}
                              </td>
                              <td className="px-3.5 py-2.5 text-slate-700 align-top break-words">
                                {renderFormattedBullet(row[1])}
                              </td>
                              <td className="w-1/5 px-3.5 py-2.5 text-slate-600 align-top">
                                {renderFormattedBullet(row[2])}
                              </td>
                            </tr>
                          ))}
                        </tbody>
                      </table>
                    </div>
                  </section>
                );
              })}

              {/* 참고 출처 부록 (FR-007) */}
              <section className="print-section border-t border-slate-200 pt-6">
                <h3 className="text-base font-bold text-slate-900">
                  참고 출처 부록
                </h3>
                {verifiedRefs.length === 0 ? (
                  <p className="mt-2 text-xs text-slate-500">
                    아직 [출처 확인됨] URL이 첨부되지 않았습니다. 2단계에서 웹 조사를 실행하면 자동으로 부록에 수록됩니다.
                  </p>
                ) : (
                  <ul className="mt-3 space-y-2">
                    {verifiedRefs.map((ref, idx) => (
                      <li
                        key={ref.url}
                        className="flex flex-wrap items-baseline gap-2 text-xs text-slate-700"
                      >
                        <span className="tabular-nums font-semibold text-slate-500">
                          [{idx + 1}]
                        </span>
                        <ReliabilityStatusBadge badge={ref.badge} />
                        <span className="font-semibold text-slate-900">
                          {ref.title}
                        </span>
                        <a
                          href={ref.url}
                          target="_blank"
                          rel="noopener noreferrer"
                          className="inline-flex items-center gap-1 text-blue-700 hover:underline break-all"
                        >
                          {ref.url}
                          <ExternalLink className="h-3 w-3 shrink-0" aria-hidden="true" />
                        </a>
                      </li>
                    ))}
                  </ul>
                )}
              </section>
            </div>
          </article>
        </section>

        {/* 우측: 강원창경 채점표 진단 & AI 공동 개선 */}
        <aside
          aria-label="강원창경 채점표 진단 및 개선"
          className={`no-print min-w-0 space-y-5 lg:col-span-5 ${
            mobileTab === 'grading' ? 'block' : 'hidden lg:block'
          }`}
        >
          {!currentGrading ? (
            <div className="rounded-2xl border border-slate-200 bg-white p-6 shadow-xs">
              <div className="flex items-center gap-2 text-base font-bold text-slate-900">
                <ClipboardCheck className="h-5 w-5 text-blue-700" aria-hidden="true" />
                강원창경 채점표 기준 진단
              </div>
              <p className="mt-2 text-sm leading-relaxed text-slate-600">
                생성된 PSST 초안을 승인된 심사 채점표 기준으로 평가하고,
                원문 인용 기반의 감점 사유와 원클릭 개선 제안을 받아보세요.
              </p>
              <button
                type="button"
                disabled={isLoading}
                onClick={onRunGrading}
                className="mt-4 inline-flex w-full items-center justify-center gap-2 rounded-xl bg-blue-700 px-5 py-3 text-sm font-semibold text-white hover:bg-blue-800 disabled:opacity-60"
              >
                <ClipboardCheck className="h-4 w-4" aria-hidden="true" />
                채점표로 평가하기
              </button>
            </div>
          ) : (
            <>
              {/* 총점 및 Before -> After 비교 카드 */}
              <div className="rounded-2xl border border-slate-200 bg-white p-5 shadow-xs">
                <div className="flex items-start justify-between gap-3">
                  <div>
                    <p className="text-xs font-semibold text-slate-500">
                      강원창경 추상화 심사 기준 총점
                    </p>
                    <div className="mt-1 flex items-baseline gap-2">
                      <span className="tabular-nums text-3xl font-extrabold text-slate-900">
                        {currentGrading.totalScore}점
                      </span>
                      <span className="tabular-nums text-sm font-medium text-slate-500">
                        / {currentGrading.maxTotalScore}점
                      </span>
                    </div>
                  </div>

                  <button
                    type="button"
                    disabled={isLoading}
                    onClick={onRunGrading}
                    className="inline-flex items-center gap-1.5 rounded-xl border border-blue-200 bg-blue-50 px-3 py-2 text-xs font-semibold text-blue-800 hover:bg-blue-100 disabled:opacity-60"
                  >
                    <RefreshCw className="h-3.5 w-3.5" aria-hidden="true" />
                    재채점하기
                  </button>
                </div>

                {previousGrading && scoreDelta !== null && (
                  <div
                    role="status"
                    className="mt-4 flex flex-wrap items-center justify-between gap-2 rounded-xl border border-emerald-200 bg-emerald-50 px-4 py-3"
                  >
                    <div className="flex items-center gap-2 text-xs font-semibold text-emerald-900 sm:text-sm">
                      <TrendingUp className="h-4 w-4 text-emerald-700" aria-hidden="true" />
                      <span>Before → After 점수 변화</span>
                    </div>
                    <div className="tabular-nums flex items-center gap-1.5 text-sm font-bold text-emerald-900">
                      <span className="text-slate-600">{previousGrading.totalScore}점</span>
                      <ArrowRight className="h-3.5 w-3.5 text-emerald-700" aria-hidden="true" />
                      <span>{currentGrading.totalScore}점</span>
                      <span
                        className={`ml-1 rounded-md px-2 py-0.5 text-xs ${
                          scoreDelta >= 0
                            ? 'bg-emerald-600 text-white'
                            : 'bg-rose-600 text-white'
                        }`}
                      >
                        {scoreDelta >= 0 ? `+${scoreDelta}점` : `${scoreDelta}점`}
                      </span>
                    </div>
                  </div>
                )}

                {hasUnscoredEdits && (
                  <div className="mt-3 flex items-center justify-between gap-2 rounded-xl border border-amber-200 bg-amber-50 px-3.5 py-2.5 text-xs text-amber-900">
                    <span className="flex items-center gap-1.5 font-medium">
                      <AlertCircle className="h-4 w-4 shrink-0 text-amber-700" aria-hidden="true" />
                      개선 사항이 반영되었습니다. 재채점으로 점수 변화를 확인하세요.
                    </span>
                    <button
                      type="button"
                      disabled={isLoading}
                      onClick={onRunGrading}
                      className="shrink-0 rounded-lg bg-amber-700 px-2.5 py-1 font-semibold text-white hover:bg-amber-800"
                    >
                      지금 재채점
                    </button>
                  </div>
                )}
              </div>

              {/* 항목별 채점 & 개선 제안 카드 */}
              <div className="space-y-3">
                {currentGrading.criteria.map((criterion) => {
                  const prevCrit = previousGrading?.criteria.find(
                    (c) => c.id === criterion.id,
                  );
                  const critDelta = scoreDelta !== null && prevCrit
                    ? criterion.score - prevCrit.score
                    : null;
                  const pct = Math.round(
                    (criterion.score / criterion.maxScore) * 100,
                  );

                  return (
                    <article
                      key={criterion.id}
                      className="rounded-2xl border border-slate-200 bg-white p-4 shadow-xs"
                    >
                      <div className="flex items-start justify-between gap-2">
                        <div>
                          {criterion.category && <CategoryBadge category={criterion.category} />}
                          <h3 className="mt-1.5 text-sm font-bold text-slate-900">
                            {criterion.name}
                          </h3>
                        </div>
                        <div className="text-right">
                          <span className="tabular-nums text-base font-bold text-slate-900">
                            {criterion.score}
                          </span>
                          <span className="tabular-nums text-xs text-slate-500">
                            /{criterion.maxScore}점
                          </span>
                          {critDelta !== null && critDelta !== 0 && (
                            <p
                              className={`tabular-nums text-[11px] font-bold ${
                                critDelta > 0 ? 'text-emerald-700' : 'text-rose-700'
                              }`}
                            >
                              ({critDelta > 0 ? `+${critDelta}` : critDelta})
                            </p>
                          )}
                        </div>
                      </div>

                      <div className="mt-2 h-1.5 w-full overflow-hidden rounded-full bg-slate-100">
                        <div
                          className="h-full rounded-full bg-blue-700 transition-all duration-300"
                          style={{ width: `${pct}%` }}
                        />
                      </div>

                      {criterion.deductionReason && (
                        <div className="mt-3 space-y-2 rounded-xl bg-slate-50 p-3 text-xs">
                          <p className="font-semibold text-slate-800">
                            감점·보완 근거: <span className="font-normal text-slate-700">{criterion.deductionReason}</span>
                          </p>
                          {criterion.quotedEvidence && (
                            <blockquote className="border-l-2 border-slate-300 pl-2.5 text-slate-600 italic">
                              “{criterion.quotedEvidence}”
                            </blockquote>
                          )}
                          {criterion.missingSlotLabel && <p className="text-slate-600">누락된 항목: {criterion.missingSlotLabel}</p>}
                        </div>
                      )}

                      <div className="mt-3 space-y-2">
                        {criterion.suggestions.map((sug) => {
                          const canUndo = undoStack.some(
                            (u) => u.suggestionId === sug.id,
                          );
                          const isTopPriority = sug.id === topUnappliedSuggestionId;
                          return (
                            <div
                              key={sug.id}
                              className={`rounded-xl border p-3 ${
                                isTopPriority
                                  ? 'border-blue-300 bg-blue-50/80 ring-1 ring-blue-200'
                                  : 'border-blue-100 bg-blue-50/50'
                              }`}
                            >
                              <div className="flex items-start justify-between gap-2">
                                <div className="min-w-0">
                                  <div className="flex flex-wrap items-center gap-1.5">
                                    {isTopPriority && (
                                      <span className="rounded bg-blue-700 px-1.5 py-0.5 text-[10px] font-bold text-white">
                                        추천 1순위
                                      </span>
                                    )}
                                    <p className="text-xs font-bold text-slate-900">
                                      <Sparkles
                                        className="mr-1 inline h-3.5 w-3.5 text-blue-700"
                                        aria-hidden="true"
                                      />
                                      수정 제안
                                    </p>
                                  </div>
                                  <p className="mt-1 text-xs leading-relaxed text-slate-600">
                                    {sug.instruction}
                                  </p>
                                </div>
                              </div>

                              <div className="mt-2.5 flex flex-wrap items-center gap-2">
                                <button
                                  type="button"
                                  disabled={isLoading || hasUnscoredEdits || sug.applied}
                                  onClick={() => onApplySuggestion(sug)}
                                  className={`inline-flex items-center gap-1 rounded-lg px-3 py-1.5 text-xs font-semibold transition-colors ${
                                    sug.applied
                                      ? 'bg-emerald-100 text-emerald-800 cursor-default'
                                      : 'bg-blue-700 text-white hover:bg-blue-800 disabled:opacity-60'
                                  }`}
                                >
                                  {sug.applied ? (
                                    <>
                                      <Check className="h-3.5 w-3.5" aria-hidden="true" />
                                      반영 완료
                                    </>
                                  ) : (
                                    '원클릭 반영'
                                  )}
                                </button>

                                {canUndo && (
                                  <button
                                    type="button"
                                    disabled={isLoading}
                                    onClick={() => onUndoSuggestion(sug.id)}
                                    className="inline-flex items-center gap-1 rounded-lg border border-slate-300 bg-white px-2.5 py-1.5 text-xs font-semibold text-slate-700 hover:bg-slate-50"
                                  >
                                    <Undo2 className="h-3.5 w-3.5" aria-hidden="true" />
                                    실행 취소
                                  </button>
                                )}
                              </div>
                            </div>
                          );
                        })}
                      </div>
                    </article>
                  );
                })}
              </div>

              {/* 채팅 기반 특정 섹션 수정 요청 (FR-006) */}
              <div className="rounded-2xl border border-slate-200 bg-white p-4 shadow-xs">
                <h3 className="text-sm font-bold text-slate-900">
                  채팅으로 특정 섹션 수정 요청
                </h3>
                <p className="mt-1 text-xs text-slate-500">
                  수정할 PSST 섹션을 선택한 뒤 지시사항을 입력하면 해당 섹션만 보강합니다.
                </p>

                <div className="mt-3 flex flex-wrap gap-1.5">
                  {PSST_CATEGORY_ORDER.map((cat) => (
                    <button
                      key={cat}
                      type="button"
                      onClick={() => setSelectedEditSection(cat)}
                      className={`rounded-lg px-2.5 py-1 text-xs font-semibold transition-colors ${
                        selectedEditSection === cat
                          ? 'bg-slate-900 text-white'
                          : 'border border-slate-200 bg-slate-50 text-slate-700 hover:bg-slate-100'
                      }`}
                    >
                      {PSST_CATEGORIES[cat].shortLabel}
                    </button>
                  ))}
                </div>

                <form
                  onSubmit={handleSectionEditSubmit}
                  className="mt-3 flex items-center gap-2"
                >
                  <label htmlFor="section-chat-edit-input" className="sr-only">
                    선택한 섹션 수정 요청 입력
                  </label>
                  <input
                    id="section-chat-edit-input"
                    type="text"
                    value={sectionInstruction}
                    maxLength={2500}
                    disabled={isLoading}
                    onChange={(e) => setSectionInstruction(e.target.value)}
                    placeholder={`${PSST_CATEGORIES[selectedEditSection].shortLabel} 섹션 수정 요청 (예: 목표 고객 수치를 구체화해줘)`}
                    className="min-w-0 flex-1 rounded-xl border border-slate-300 bg-slate-50 px-3 py-2 text-xs text-slate-900 placeholder:text-slate-400 focus:border-blue-600 focus:bg-white focus:outline-none focus:ring-2 focus:ring-blue-100 sm:text-sm"
                  />
                  <button
                    type="submit"
                    disabled={isLoading || !sectionInstruction.trim()}
                    className="inline-flex shrink-0 items-center gap-1 rounded-xl bg-slate-900 px-3.5 py-2 text-xs font-semibold text-white hover:bg-slate-800 disabled:opacity-50 sm:text-sm"
                  >
                    <Send className="h-3.5 w-3.5" aria-hidden="true" />
                    수정 반영
                  </button>
                </form>
              </div>
            </>
          )}
        </aside>
      </div>
    </main>
  );
}
