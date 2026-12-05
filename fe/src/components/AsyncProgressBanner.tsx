import { AlertTriangle, Loader2, RefreshCw } from 'lucide-react';

interface AsyncProgressBannerProps {
  isLoading: boolean;
  progressLabel: string;
  progressPercent: number;
  errorMessage: string | null;
  onRetry?: () => void;
  onDismissError?: () => void;
}

export function AsyncProgressBanner({
  isLoading,
  progressLabel,
  progressPercent,
  errorMessage,
  onRetry,
  onDismissError,
}: AsyncProgressBannerProps) {
  if (!isLoading && !errorMessage) return null;

  return (
    <div className="no-print mx-auto mt-4 max-w-7xl px-4 sm:px-6">
      {isLoading && (
        <div
          role="status"
          aria-live="polite"
          className="rounded-xl border border-blue-200 bg-blue-50 px-4 py-3 text-blue-950 shadow-xs"
        >
          <div className="flex items-center justify-between gap-3">
            <div className="flex items-center gap-2.5 text-sm font-semibold">
              <Loader2 className="h-4 w-4 animate-spin text-blue-700" aria-hidden="true" />
              <span>{progressLabel || 'AI가 요청을 처리하고 있습니다...'}</span>
            </div>
            <span className="tabular-nums text-xs font-bold text-blue-700">
              {progressPercent}%
            </span>
          </div>
          <div className="mt-2 h-1.5 w-full overflow-hidden rounded-full bg-blue-100">
            <div
              className="h-full rounded-full bg-blue-700 transition-all duration-300"
              style={{ width: `${Math.max(8, progressPercent)}%` }}
            />
          </div>
        </div>
      )}

      {errorMessage && (
        <div
          role="alert"
          className="mt-2 flex flex-wrap items-center justify-between gap-3 rounded-xl border border-rose-200 bg-rose-50 px-4 py-3 text-rose-900"
        >
          <div className="flex items-center gap-2 text-sm font-medium">
            <AlertTriangle className="h-4 w-4 shrink-0 text-rose-600" aria-hidden="true" />
            <span>{errorMessage}</span>
          </div>
          <div className="flex items-center gap-2">
            {onRetry && (
              <button
                type="button"
                onClick={onRetry}
                className="inline-flex items-center gap-1.5 rounded-lg bg-rose-600 px-3 py-1.5 text-xs font-semibold text-white hover:bg-rose-700"
              >
                <RefreshCw className="h-3.5 w-3.5" aria-hidden="true" />
                다시 시도
              </button>
            )}
            {onDismissError && (
              <button
                type="button"
                onClick={onDismissError}
                className="rounded-lg border border-rose-300 bg-white px-3 py-1.5 text-xs font-semibold text-rose-700 hover:bg-rose-100"
              >
                닫기
              </button>
            )}
          </div>
        </div>
      )}
    </div>
  );
}
