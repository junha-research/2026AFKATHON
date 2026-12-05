export class StageError extends Error {
  constructor(code, message, status, retryable = false, options) {
    super(message, options);
    this.code = code;
    this.status = status;
    this.retryable = retryable;
  }
}

export const invalidInput = () => new StageError('invalid_input', '입력 데이터를 확인해 주세요.', 400);
export const notConfigured = () => new StageError('not_configured', '이 기능의 서버 설정이 아직 완료되지 않았습니다.', 503);
export const invalidAI = (cause) => new StageError(
  'invalid_ai_output', 'AI 응답을 확인할 수 없습니다. 다시 시도해 주세요.', 502, true, { cause },
);
