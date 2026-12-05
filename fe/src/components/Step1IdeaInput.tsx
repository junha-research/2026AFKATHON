import {
  ArrowRight,
  CheckCircle2,
  ClipboardCheck,
  FileText,
  FileUp,
  Search,
  Sparkles,
  X,
} from 'lucide-react';
import {
  useMemo,
  useRef,
  useState,
  type ChangeEvent,
  type DragEvent,
  type FormEvent,
} from 'react';
import { DEFAULT_EXAMPLE_IDEA, PSST_SLOT_TEMPLATES } from '../data/psstSchema';
import {
  analyzeIdeaLocally,
  generatePsstDocumentLocally,
} from '../services/mockCopilotEngine';
import type { UploadedPdfMeta } from '../types/psst';
import { LivePsstPreview } from './LivePsstPreview';

interface Step1IdeaInputProps {
  ideaInput: string;
  uploadedPdf: UploadedPdfMeta | null;
  isLoading: boolean;
  onChangeIdea: (value: string) => void;
  onUploadPdf: (file: File) => void;
  onClearPdf: () => void;
  onSubmitIdea: (idea: string) => void;
  onTryExample: () => void;
}

const MIN_IDEA_LENGTH = 10;

function formatFileSize(bytes: number): string {
  if (bytes < 1024) return `${bytes}B`;
  if (bytes < 1024 * 1024) return `${Math.round(bytes / 1024)}KB`;
  return `${(bytes / (1024 * 1024)).toFixed(1)}MB`;
}

export function Step1IdeaInput({
  ideaInput,
  uploadedPdf,
  isLoading,
  onChangeIdea,
  onUploadPdf,
  onClearPdf,
  onSubmitIdea,
  onTryExample,
}: Step1IdeaInputProps) {
  const [validationError, setValidationError] = useState<string | null>(null);
  const [isDragging, setIsDragging] = useState(false);
  const fileInputRef = useRef<HTMLInputElement | null>(null);

  const livePreview = useMemo(() => {
    const trimmed = ideaInput.trim();
    if (!trimmed) {
      return {
        document: null,
        filledCount: 0,
        totalCount: PSST_SLOT_TEMPLATES.length,
      };
    }
    const analyzed = analyzeIdeaLocally(trimmed);
    const doc = generatePsstDocumentLocally(
      analyzed.projectTitle,
      trimmed,
      analyzed.slots,
    );
    return {
      document: doc,
      filledCount: analyzed.slots.filter((s) => s.status === 'filled').length,
      totalCount: analyzed.slots.length,
    };
  }, [ideaInput]);

  const handleFileSelected = (file: File | undefined) => {
    if (!file || isLoading) return;
    setValidationError(null);
    onUploadPdf(file);
  };

  const handleFileInputChange = (e: ChangeEvent<HTMLInputElement>) => {
    const file = e.target.files?.[0];
    handleFileSelected(file);
    e.target.value = '';
  };

  const handleDragOver = (e: DragEvent<HTMLDivElement>) => {
    e.preventDefault();
    if (!isLoading) setIsDragging(true);
  };

  const handleDragLeave = (e: DragEvent<HTMLDivElement>) => {
    e.preventDefault();
    setIsDragging(false);
  };

  const handleDrop = (e: DragEvent<HTMLDivElement>) => {
    e.preventDefault();
    setIsDragging(false);
    const file = e.dataTransfer.files?.[0];
    handleFileSelected(file);
  };

  const handleSubmit = (e: FormEvent) => {
    e.preventDefault();
    const trimmed = ideaInput.trim();
    if (!trimmed) {
      setValidationError(
        '창업 아이디어를 입력하거나 PDF 파일을 업로드해 주세요. 아직 정리가 안 됐다면 상단의 "예시 아이디어로 체험하기" 버튼을 눌러 바로 시작할 수 있습니다.',
      );
      return;
    }
    if (trimmed.length < MIN_IDEA_LENGTH) {
      setValidationError(
        `아이디어가 너무 짧습니다(${trimmed.length}자). 해결하려는 문제와 대상을 포함해 최소 ${MIN_IDEA_LENGTH}자 이상 입력해 주세요.`,
      );
      return;
    }
    setValidationError(null);
    onSubmitIdea(trimmed);
  };

  return (
    <main className="mx-auto max-w-7xl px-4 py-6 sm:px-6 sm:py-8">
      <div className="grid grid-cols-1 gap-6 lg:grid-cols-12">
        <div className="min-w-0 space-y-6 lg:col-span-7">
          <section className="rounded-2xl border border-slate-200 bg-white p-6 shadow-xs sm:p-8">
        <div className="flex flex-col gap-4 sm:flex-row sm:items-start sm:justify-between">
          <div className="max-w-2xl">
            <p className="inline-flex items-center gap-1.5 rounded-full bg-blue-50 px-3 py-1 text-xs font-semibold text-blue-700">
              로그인 · API 키 없이 바로 시작
            </p>
            <h1 className="mt-3 text-2xl font-bold tracking-tight text-slate-900 sm:text-3xl">
              사업 아이디어 한 줄로, 합격 구조 PSST 사업계획서 완성하기
            </h1>
            <p className="mt-2.5 text-sm leading-relaxed text-slate-600 sm:text-base">
              합격 사업계획서의 빈칸 구조를 기반으로 필요한 질문을 채우고, 실시간 웹 조사 출처를 붙인 뒤,
              심사 채점표 기준 진단과 원클릭 개선까지 한 번에 진행합니다.
            </p>
          </div>

          <div className="shrink-0">
            <button
              type="button"
              disabled={isLoading}
              onClick={() => {
                setValidationError(null);
                onTryExample();
              }}
              className="inline-flex w-full items-center justify-center gap-2 rounded-xl bg-blue-700 px-5 py-3 text-sm font-semibold text-white shadow-xs transition-colors hover:bg-blue-800 disabled:cursor-not-allowed disabled:opacity-60 sm:w-auto"
            >
              <Sparkles className="h-4 w-4" aria-hidden="true" />
              예시 아이디어로 체험하기
            </button>
          </div>
        </div>

        <form onSubmit={handleSubmit} className="mt-7 space-y-5" noValidate>
          {/* PDF 업로드 선택 영역 */}
          <div
            onDragOver={handleDragOver}
            onDragLeave={handleDragLeave}
            onDrop={handleDrop}
            className={`rounded-xl border border-dashed p-4 transition-colors ${
              isDragging
                ? 'border-blue-600 bg-blue-50/70'
                : 'border-slate-300 bg-slate-50/70'
            }`}
          >
            <input
              ref={fileInputRef}
              id="idea-pdf-input"
              type="file"
              accept=".pdf,application/pdf"
              placeholder="PDF 파일 선택"
              aria-label="사업 아이디어 PDF 파일 업로드"
              disabled={isLoading}
              onChange={handleFileInputChange}
              className="sr-only"
            />

            <div className="flex flex-col gap-3 sm:flex-row sm:items-center sm:justify-between">
              <div className="flex items-start gap-3">
                <div className="flex h-9 w-9 shrink-0 items-center justify-center rounded-lg bg-white text-blue-700 border border-slate-200">
                  <FileUp className="h-4 w-4" aria-hidden="true" />
                </div>
                <div>
                  <p className="text-sm font-semibold text-slate-800">
                    아이디어 소개서·기존 기획서 PDF로 불러오기 (선택)
                  </p>
                  <p className="mt-0.5 text-xs text-slate-500">
                    PDF 파일을 끌어다 놓거나 버튼을 눌러 텍스트를 추출해 아래 입력칸에 자동으로 채웁니다 (최대 20MB).
                  </p>
                </div>
              </div>

              <button
                type="button"
                disabled={isLoading}
                onClick={() => fileInputRef.current?.click()}
                className="inline-flex shrink-0 items-center justify-center gap-1.5 rounded-lg border border-slate-300 bg-white px-3.5 py-2 text-xs font-semibold text-slate-800 hover:bg-slate-100 disabled:cursor-not-allowed disabled:opacity-60"
              >
                <FileUp className="h-3.5 w-3.5 text-blue-700" aria-hidden="true" />
                {uploadedPdf ? '다른 PDF 선택' : 'PDF 파일 업로드'}
              </button>
            </div>

            {uploadedPdf && (
              <div className="mt-3 flex flex-wrap items-center justify-between gap-2 rounded-lg border border-emerald-200 bg-emerald-50 px-3 py-2 text-xs text-emerald-900">
                <div className="flex min-w-0 items-center gap-2">
                  <FileText className="h-4 w-4 shrink-0 text-emerald-700" aria-hidden="true" />
                  <span className="truncate font-semibold">
                    {uploadedPdf.fileName}
                  </span>
                  <span className="tabular-nums shrink-0 text-emerald-700">
                    ({uploadedPdf.pageCount}페이지 · {formatFileSize(uploadedPdf.fileSize)} · {uploadedPdf.extractedLength}자 추출)
                  </span>
                </div>
                <button
                  type="button"
                  disabled={isLoading}
                  onClick={onClearPdf}
                  className="inline-flex items-center gap-1 rounded-md px-2 py-1 font-semibold text-emerald-800 hover:bg-emerald-100"
                >
                  <X className="h-3.5 w-3.5" aria-hidden="true" />
                  첨부 지우기
                </button>
              </div>
            )}
          </div>

          <div>
            <div className="flex items-center justify-between gap-2">
              <label
                htmlFor="idea-textarea"
                className="block text-sm font-semibold text-slate-800"
              >
                나의 사업 아이디어
              </label>
              <span className="tabular-nums text-xs text-slate-500">
                {ideaInput.trim().length}자 (최소 {MIN_IDEA_LENGTH}자)
              </span>
            </div>
            <textarea
              id="idea-textarea"
              rows={5}
              value={ideaInput}
              disabled={isLoading}
              onChange={(e) => {
                onChangeIdea(e.target.value);
                if (validationError) setValidationError(null);
              }}
              placeholder="예: 동네 소형 카페·식당 사장님들이 감으로 발주하다 식자재를 폐기하는 문제를 해결하기 위해, POS 매출과 날씨를 분석해 적정 발주량을 추천하고 공동발주를 연결하는 AI 플랫폼"
              className="mt-2 w-full rounded-xl border border-slate-300 bg-slate-50/50 px-4 py-3 text-sm leading-relaxed text-slate-900 placeholder:text-slate-400 focus:border-blue-600 focus:bg-white focus:outline-none focus:ring-2 focus:ring-blue-100"
            />
          </div>

          {validationError && (
            <div
              role="alert"
              className="rounded-xl border border-amber-200 bg-amber-50 px-4 py-3 text-sm text-amber-900"
            >
              <p className="font-semibold">{validationError}</p>
              <p className="mt-1.5 text-xs text-amber-800">
                작성 팁: “누구의 어떤 불편을, 어떤 방식으로 해결하려는지” 한두 문장으로 적어 주세요.
                (예시: {DEFAULT_EXAMPLE_IDEA.title})
              </p>
            </div>
          )}

          <div className="flex flex-col-reverse gap-3 sm:flex-row sm:items-center sm:justify-between">
            <p className="text-xs text-slate-500">
              입력한 아이디어와 초안은 서버 DB에 저장되지 않고 현재 브라우저에만 임시 저장됩니다.
            </p>
            <button
              type="submit"
              disabled={isLoading}
              className="inline-flex items-center justify-center gap-2 rounded-xl bg-slate-900 px-6 py-3 text-sm font-semibold text-white transition-colors hover:bg-slate-800 disabled:cursor-not-allowed disabled:opacity-60"
            >
              PSST 슬롯 분석 시작
              <ArrowRight className="h-4 w-4" aria-hidden="true" />
            </button>
          </div>
        </form>
      </section>

      <section
        aria-label="3단계 진행 안내"
        className="mt-6 grid gap-4 sm:grid-cols-3"
      >
        <div className="rounded-xl border border-slate-200 bg-white p-5">
          <div className="flex items-center gap-2 text-sm font-bold text-slate-900">
            <span className="flex h-6 w-6 items-center justify-center rounded-md bg-blue-50 text-xs font-bold text-blue-700">
              1
            </span>
            PSST 슬롯 자동 분해
          </div>
          <p className="mt-2 text-xs leading-relaxed text-slate-600">
            아이디어에서 도출 가능한 항목을 우선 채우고, 질문이 필요한 빈칸과 웹 조사가 필요한 항목을 구분합니다.
          </p>
        </div>

        <div className="rounded-xl border border-slate-200 bg-white p-5">
          <div className="flex items-center gap-2 text-sm font-bold text-slate-900">
            <Search className="h-4 w-4 text-blue-700" aria-hidden="true" />
            채팅 보완 · 실시간 웹 조사
          </div>
          <p className="mt-2 text-xs leading-relaxed text-slate-600">
            짧은 채팅으로 빈칸을 채우고, 시장 규모·경쟁사는 출처 URL과 신뢰도 배지가 붙은 근거를 수집합니다.
          </p>
        </div>

        <div className="rounded-xl border border-slate-200 bg-white p-5">
          <div className="flex items-center gap-2 text-sm font-bold text-slate-900">
            <ClipboardCheck className="h-4 w-4 text-emerald-700" aria-hidden="true" />
            채점 진단 · 원클릭 개선
          </div>
          <p className="mt-2 text-xs leading-relaxed text-slate-600">
            심사 기준별 점수와 원문 감점 근거를 확인하고, 개선 제안을 원클릭 반영해 점수 상승을 확인한 뒤 내보냅니다.
          </p>
        </div>
      </section>

      <div className="mt-4 flex flex-wrap items-center justify-center gap-x-6 gap-y-2 text-xs text-slate-500">
        <span className="inline-flex items-center gap-1">
          <CheckCircle2 className="h-3.5 w-3.5 text-emerald-600" aria-hidden="true" />
          DOCX · Markdown · PDF 인쇄 지원
        </span>
        <span className="inline-flex items-center gap-1">
          <CheckCircle2 className="h-3.5 w-3.5 text-emerald-600" aria-hidden="true" />
          근거 없는 통계 임의 생성 차단
        </span>
        <span className="inline-flex items-center gap-1">
          <CheckCircle2 className="h-3.5 w-3.5 text-emerald-600" aria-hidden="true" />
          새로고침 시 작업 내용 자동 복원
        </span>
      </div>
        </div>

        <aside className="min-w-0 lg:col-span-5">
          <div className="lg:sticky lg:top-20">
            <LivePsstPreview
              document={livePreview.document}
              filledCount={livePreview.filledCount}
              totalCount={livePreview.totalCount}
              maxBodyHeightClass="lg:max-h-[calc(100vh-13rem)]"
            />
          </div>
        </aside>
      </div>
    </main>
  );
}
