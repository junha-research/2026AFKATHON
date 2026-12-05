# PSST 사업계획서 AI 코파일럿 백엔드

Spring Boot 3.4.5 (Java 21) 기반의 **PSST 사업계획서 AI 코파일럿** 백엔드 서버입니다.  
기본 포트는 **`9999`** 이며, 비로그인·무인증 진입(FR-001)과 서버 DB 미보관(FR-008, NFR-005) 원칙으로 설계되었습니다.

---

## 1. Quick Start

### 로컬 실행

```bash
cd backend
./gradlew bootRun
```

- **기본 서버 주소**: `http://localhost:9999`
- **Swagger UI**: `http://localhost:9999/swagger-ui.html`
- **OpenAPI JSON**: `http://localhost:9999/v3/api-docs`
- **Actuator Health**: `http://localhost:9999/actuator/health`

### 프론트엔드(`fe/`) 연동 설정

`fe/`의 Vite 프록시는 `/api/psst/*` 요청을 `PSST_API_TARGET`으로 전달합니다. 아래 환경변수로 실행하면 라이브 React 프론트엔드가 Spring Boot 백엔드(포트 `9999`)와 즉시 연동됩니다.

```bash
cd ../fe
PSST_API_TARGET=http://127.0.0.1:9999 pnpm dev
```

레거시 `BE_API_SPEC.md` 8개 엔드포인트 테스트용으로는 `VITE_API_BASE_URL=http://localhost:9999`를 함께 사용할 수 있습니다.

### Docker 빌드 및 실행

```bash
cd backend
docker build -t psst-copilot-backend .
docker run --rm -p 9999:9999 \
  -e GEMINI_API_KEY=your_api_key_here \
  psst-copilot-backend
```

---

## 2. AI 실행 모드 (`ai/server.mjs` 연동 · `GEMINI_API_KEY` · Mock 폴백)

`AiEngineRouter` 및 `AiServerProxyClient`는 `app.ai.mode`(`AI_MODE`, 기본값 `auto`)와 `AI_SERVER_URL` 설정에 따라 실행 경로를 선택합니다.

| 환경변수 (`AI_MODE`) | `AI_SERVER_URL` / `GEMINI_API_KEY` | 활성 모드 | 설명 |
| --- | --- | --- | --- |
| `auto` (기본값) | `AI_SERVER_URL` 설정됨 (예: `http://127.0.0.1:3000`) | `ai-server` | 레포 루트 팀 Node AI 서버(`ai/server.mjs`)로 `/api/psst/*` 및 `/api/analyze-idea`, `/api/research-slot` 중계 |
| `auto` (기본값) | `AI_SERVER_URL` 미설정, `GEMINI_API_KEY` 설정됨 | `gemini` | Google Gemini API(`gemini-2.5-flash`) 및 Search Grounding 호출 |
| `auto` (기본값) | 둘 다 미설정 / 빈 값 | `mock` | 외부 API 키 없이 즉시 동작하는 결정적 Mock 폴백 엔진 사용 (실시간 검색 미연결 시 `[사용자 입력 필요]` 반환) |
| `ai-server` | `AI_SERVER_URL` (기본 `http://127.0.0.1:3000`) | `ai-server` | 팀 Node AI 서버(`ai/server.mjs`) 연동 강제 사용 |
| `gemini` | `GEMINI_API_KEY` 설정됨 | `gemini` | Gemini 모드 강제 사용 |
| `mock` | 무관 | `mock` | 로컬 개발·오프라인 테스트용 Mock 모드 강제 사용 |

### 동일 서버 인스턴스 AI(`ai/server.mjs`) 연동 실행 예시

`ai/server.mjs`는 외부 비노출 루프백(`127.0.0.1:3000`)으로 실행하고, 백엔드는 `BACKEND_PORT`로 `PORT` 충돌을 피해 기동합니다.

```bash
# 터미널 1: 팀 Node AI 서버 실행 (루프백 전용)
cd ai
HOST=127.0.0.1 PORT=3000 npm start

# 터미널 2: Spring Boot 백엔드 실행 (포트 9999)
cd backend
BACKEND_PORT=9999 SERVER_ADDRESS=0.0.0.0 AI_SERVER_URL=http://127.0.0.1:3000 \
  java -jar build/libs/psst-copilot-backend-0.1.0.jar
```

### Vercel 프론트엔드 연동 가이드

1. **(권장) `vercel.json` 서버사이드 Rewrite로 HTTPS→HTTP Mixed Content 회피**:
   Vercel 프로젝트 루트(`fe/vercel.json`)에 아래와 같이 rewrite를 두면 브라우저가 동일 오리진 HTTPS(`/api/*`)로 요청하고 Vercel 서버가 백엔드 URL로 중계합니다.
   ```json
   {
     "rewrites": [
       { "source": "/api/:path*", "destination": "http://<백엔드-공인IP>:9999/api/:path*" }
     ]
   }
   ```
2. **백엔드 앞단 HTTPS(Nginx/Caddy 등) 사용 시 직접 호출**:
   TLS 종단 프록시 뒤에서 직접 호출할 때는 허용 오리진을 명시해 배포하세요.
   ```bash
   CORS_ALLOWED_ORIGINS=https://fe-one-dusky.vercel.app,https://*.vercel.app,http://localhost:5173,http://127.0.0.1:5173
   ```

주요 환경변수(`src/main/resources/application.yml` 기준):

- `SERVER_ADDRESS` (기본값 `0.0.0.0`)
- `BACKEND_PORT` (우선 적용, 미설정 시 `PORT`, 기본값 `9999`)
- `AI_MODE` (기본값 `auto`, 허용값: `auto|ai-server|gemini|mock`)
- `AI_SERVER_URL` (기본값 빈 문자열, 동일 인스턴스 `ai/server.mjs` 연동 시 `http://127.0.0.1:3000`)
- `GEMINI_API_KEY` (기본값 빈 문자열)
- `GEMINI_MODEL`, `GEMINI_RESEARCH_MODEL`, `GEMINI_EVALUATION_MODEL` (기본값 `gemini-2.5-flash`)
- `CORS_ALLOWED_ORIGINS` (기본값 `https://fe-one-dusky.vercel.app,https://*.vercel.app,http://localhost:5173,http://127.0.0.1:5173`, 콤마 구분으로 `https://*.vercel.app` 패턴 지원)
- `STORAGE_ALLOW_PUBLIC_LISTING` (기본값 `false`)

> **운영 주의사항 (Rate Limit)**: 백엔드 자체 Rate Limit 필터는 제거되었습니다(연속 버스트 요청 허용). 단, 동일 인스턴스의 팀 `ai/server.mjs`에는 자체 `perMinute = 24`(127.0.0.1 기준) 제한이 적용되어 있으며, `429` 및 `Retry-After` 헤더가 발생하면 백엔드가 클라이언트로 그대로 전달합니다.

---

## 3. 승인된 도메인 스키마 로딩 (`SchemaRegistry`)

서버 기동 시 `SchemaRegistry`가 아래 우선순위로 JSON 스키마를 로드하고 정합성을 검증합니다(검증 실패 시 기동 중단):

1. 명시적 환경변수 경로 (`PSST_SLOTS_PATH`, `PSST_RUBRIC_PATH`, `SAMPLE_IDEAS_PATH`)
2. 레포지토리 상대 경로:
   - `../schemas/psst-slots.json` (또는 `schemas/psst-slots.json`)
   - `../schemas/evaluation-rubric.json` (또는 `schemas/evaluation-rubric.json`)
   - `../schemas/sample-ideas.json` (또는 `schemas/sample-ideas.json`)
3. 클래스패스 기본 내장 리소스: `classpath:schemas/psst-slots.json`, `classpath:schemas/evaluation-rubric.json`, `classpath:schemas/sample-ideas.json`

> 원본 사업계획서·채점표의 민감 정보는 포함하지 않으며, 비식별화·추상화된 스키마만 사용합니다(NFR-005).

---

## 4. 프로젝트 내부 파일 저장소 (`./storage/exports`) 및 보안 정책

- 내보내기(`DOCX`, `Markdown`, `Print HTML`) 생성 시 `STORAGE_SAVE_EXPORTS_LOCALLY=true`(기본값)이면 `STORAGE_EXPORT_DIR`(기본값 `./storage/exports`)에 산출물을 저장하고, 응답 헤더 `X-Saved-File-Name` 및 파일별 일회성 접근 토큰 `X-Export-Access-Token`을 반환합니다.
- **토큰 기반 접근 보호**: `GET /api/v1/export/files/{fileName}` 및 `DELETE /api/v1/export/files/{fileName}` 호출 시 발급받은 `X-Export-Access-Token` 헤더가 필수이며, 토큰이 없거나 불일치하면 `403 Forbidden`으로 차단됩니다. (파일 삭제 시 해당 토큰도 함께 폐기됩니다.)
- **공개 목록 기본 비활성화**: `STORAGE_ALLOW_PUBLIC_LISTING` 기본값은 `false`이며, 기본 설정에서 `GET /api/v1/export/files` 호출 시 `403 EXPORT_LISTING_DISABLED`를 반환합니다. 로컬 디버깅 등으로 목록 조회가 필요한 경우에만 `STORAGE_ALLOW_PUBLIC_LISTING=true`로 명시적으로 활성화하세요.
- 사용자의 아이디어·슬롯·사업계획서 원문은 서버 DB에 저장하지 않으며, 브라우저 `localStorage`에서 관리하고 API 요청 시 전달합니다(FR-008, NFR-005).

---

## 5. API 엔드포인트 및 PRD 요구사항 매핑

### 라이브 FE 연동 API (`/api/psst/*` 6개 엔드포인트)

라이브 프론트엔드(`fe/src/services/copilotService.ts`)가 `PSST_API_TARGET=http://127.0.0.1:9999` 또는 Vercel rewrite(`/api/*`) 설정 시 직접 호출하는 엔드포인트입니다.

| 단계 | Method | Path | 설명 |
| --- | --- | --- | --- |
| 설정 | `GET` | `/api/psst/config` | 승인된 9개 PSST 슬롯 정의(`slots.version`) 및 채점표 버전(`rubricVersion`) 조회 |
| 1→2단계 | `POST` | `/api/psst/analyze` | 아이디어 검증(최소 10자) 및 9개 슬롯 매핑(`value` / `question`) |
| 2단계 | `POST` | `/api/psst/research` | 실시간 웹 조사 + HMAC-SHA256 서명(`proof`) 기반 근거 반환 (`found` / `needs_input`) |
| 2→3단계 | `POST` | `/api/psst/draft` | `slotsVersion`·`proof` 검증 후 `problem`/`solution`/`scaleUp`/`team` 구조화 초안 생성 |
| 3단계 | `POST` | `/api/psst/grade` | 100점 채점표(E-01~E-08) 채점 및 감점 근거(`quote` 또는 `missingSlotId`) 반환 |
| 3단계 | `POST` | `/api/psst/revise` | 지정된 `sectionId`만 수정하고 새 `revision` UUID 발급 |

### FE 직접 연동 API (`docs/BE_API_SPEC.md` 8개 엔드포인트)

프론트엔드(`fe/src/services/copilotService.ts`)가 `VITE_API_BASE_URL` 설정 시 직접 호출하는 엔드포인트입니다. 인증 헤더나 서버 DB 영구 저장 없이 동작합니다(FR-001, NFR-005).

| 단계 | Method | Path | Content-Type | 설명 |
| --- | --- | --- | --- | --- |
| 1단계 | `POST` | `/api/parse-pdf` | `multipart/form-data` | PDF(최대 20MB) 인메모리 텍스트/페이지 수 추출 + 요약 아이디어 생성 (스캔 PDF 시 Gemini 멀티모달 폴백) |
| 1→2단계 | `POST` | `/api/analyze-idea` | `application/json` | 아이디어 분석 → 과제명, 9개 PSST 슬롯, 초기 대화 메시지, 첫 질문 슬롯 ID 반환 |
| 2단계 | `POST` | `/api/research-slot` | `application/json` | Search Grounding 기반 실시간 웹 조사 + 출처 배지(`출처 확인됨`/`추정치`/`사용자 입력 필요`) |
| 2단계 | `POST` | `/api/chat-slot` | `application/json` | 채팅 답변 반영 → 갱신 슬롯 배열, 대상 슬롯, 다음 질문 슬롯 ID, 어시스턴트 메시지 반환 |
| 2→3단계 | `POST` | `/api/generate-psst` | `application/json` | P·S1·S2·T 4개 섹션 병렬 생성 (미입력 슬롯 `[사용자 입력 필요]` 유지, 표·출처 포함) |
| 3단계 | `POST` | `/api/grade-psst` | `application/json` | 100점 추상화 채점표(E-01~E-08) 채점 + 원문 인용 감점 근거 + 원클릭 개선 제안 생성 |
| 3단계 | `POST` | `/api/apply-improvement` | `application/json` | 개선 제안 카드 원클릭 반영 (`suggestion.targetSection` 만 수정, 나머지 3개 섹션 불변) |
| 3단계 | `POST` | `/api/edit-section` | `application/json` | 채팅 기반 특정 섹션 수정 (`targetSection` 만 수정, 나머지 3개 섹션 불변) |

### 확장 `/api/v1/**` 엔드포인트 목록 (SSE 스트리밍 · 스키마 · 내보내기 포함)

| 구분 | Method | Path | 설명 | PRD 매핑 |
| --- | --- | --- | --- | --- |
| **Meta & Bootstrap** | `GET` | `/api/v1/health` | 서버 상태, 활성 AI 모드, 스키마 버전, Rate Limit 상태 조회 | FR-001, NFR-006 |
| **Meta & Bootstrap** | `GET` | `/api/v1/bootstrap` | 비로그인 진입용 예시 아이디어·슬롯/채점 스키마·입력 가이드 일괄 조회 | FR-001, FR-008, NFR-007 |
| **Meta & Bootstrap** | `GET` | `/api/v1/samples` | 예시 사업 아이디어 목록 조회 | FR-001 |
| **Meta & Bootstrap** | `GET` | `/api/v1/schemas/slots` | 승인된 PSST 슬롯 스키마 조회 | FR-002, NFR-005 |
| **Meta & Bootstrap** | `GET` | `/api/v1/schemas/rubric` | 승인된 100점 추상화 심사 채점표 스키마 조회 | FR-005, NFR-005 |
| **Slot & Research** | `POST` | `/api/v1/slots/extract` | 아이디어 검증 및 PSST 4대 영역 슬롯·빈칸 추출 | FR-002, NFR-001, NFR-007 |
| **Slot & Research** | `POST` | `/api/v1/slots/extract/stream` | 슬롯 추출 진행 단계 및 결과 SSE 스트리밍 | FR-002, NFR-001 |
| **Slot & Research** | `POST` | `/api/v1/slots/chat` | 채팅 답변 기반 PSST 빈칸 보완 | FR-003, NFR-007 |
| **Slot & Research** | `POST` | `/api/v1/slots/chat/stream` | 채팅 기반 빈칸 보완 SSE 스트리밍 | FR-003, NFR-001 |
| **Slot & Research** | `POST` | `/api/v1/slots/research` | 실시간 웹 조사(Search Grounding) + 출처 URL·신뢰도 배지 부여 | FR-003, NFR-002 |
| **Slot & Research** | `POST` | `/api/v1/slots/research/stream` | 실시간 웹 조사 및 근거 검증 SSE 스트리밍 | FR-003, NFR-001, NFR-002 |
| **PSST & Improve** | `POST` | `/api/v1/psst/generate` | PSST 양식 문서 생성 (미입력 슬롯 `[사용자 입력 필요]` 유지) | FR-004, NFR-002, NFR-007 |
| **PSST & Improve** | `POST` | `/api/v1/psst/generate/stream` | P·S1·S2·T 섹션 완료 시마다 `SECTION_READY` SSE 스트리밍 | FR-004, NFR-001 |
| **PSST & Improve** | `POST` | `/api/v1/psst/improve/one-click` | 개선 제안 카드 원클릭 반영 (대상 섹션만 수정 + 선택적 재채점) | FR-006 |
| **PSST & Improve** | `POST` | `/api/v1/psst/improve/one-click/stream` | 원클릭 개선 반영 SSE 스트리밍 | FR-006, NFR-001 |
| **PSST & Improve** | `POST` | `/api/v1/psst/improve/chat` | 채팅 지시 기반 특정 PSST 섹션 수정 | FR-006 |
| **PSST & Improve** | `POST` | `/api/v1/psst/improve/chat/stream` | 채팅 기반 섹션 수정 SSE 스트리밍 | FR-006, NFR-001 |
| **Evaluation** | `POST` | `/api/v1/evaluation/score` | 추상화 채점표 기준 점수·감점 원문 인용·개선 제안·`Before → After` 비교 | FR-005, FR-006, NFR-007 |
| **Evaluation** | `POST` | `/api/v1/evaluation/score/stream` | 채점 진행 단계 및 결과 SSE 스트리밍 | FR-005, NFR-001 |
| **Export** | `POST` | `/api/v1/export/docx` | PSST DOCX 파일 생성·다운로드 및 `./storage/exports` 저장 | FR-007 |
| **Export** | `POST` | `/api/v1/export/markdown` | PSST Markdown(`.md`) 파일 생성·다운로드 및 로컬 저장 | FR-007 |
| **Export** | `POST` | `/api/v1/export/print-html` | PDF 인쇄용 HTML 생성 및 로컬 저장 | FR-007 |
| **Export** | `POST` | `/api/v1/export/sections` | 섹션별 Markdown/PlainText 원클릭 복사 데이터 반환 | FR-007 |
| **Export** | `GET` | `/api/v1/export/files` | `./storage/exports` 저장 파일 목록 조회 | FR-007 |
| **Export** | `GET` | `/api/v1/export/files/{fileName}` | `./storage/exports` 저장 파일 다운로드 | FR-007 |
| **Export** | `DELETE` | `/api/v1/export/files/{fileName}` | `./storage/exports` 저장 파일 삭제 (`204` / `404`) | FR-007 |

### 비기능 요구사항(NFR-001 ~ NFR-007) 반영 요약

- **NFR-001 (응답 시간 및 스트리밍)**: Virtual Threads(`aiTaskExecutor`)와 `/stream` SSE 엔드포인트(`progress`, `chunk`, `result`, `error`)로 단계별 실시간 진행 상태를 제공합니다.
- **NFR-002 (AI 신뢰성 및 환각 방지)**: 근거가 없는 수치는 임의로 생성하지 않고 `[사용자 입력 필요]` 및 신뢰도 배지(`VERIFIED_SOURCE`, `ESTIMATED`, `USER_INPUT_REQUIRED`, `USER_PROVIDED`)로 구분합니다.
- **NFR-003 / NFR-004 (프론트엔드 연동성)**: `/api/v1/bootstrap`으로 첫 화면 진입에 필요한 샘플/스키마/입력 가이드를 한 번에 제공하며 CORS 및 `ExposedHeaders`를 열어두었습니다.
- **NFR-005 (프라이버시·기밀 보호)**: 서버 DB를 사용하지 않으며, 예외 응답에도 스택 트레이스·API 키·사용자 원문을 노출하지 않습니다.
- **NFR-006 (Rate Limit 제거 및 업스트림 429 전달)**: 백엔드 자체 Rate Limit 필터는 제거되어 버스트 요청 시 자체 `429`를 발생시키지 않습니다. 동일 인스턴스 `ai/server.mjs` 등 업스트림에서 `429`와 `Retry-After`가 반환되는 경우에만 응답 헤더와 오류 본문을 클라이언트로 투명하게 전달합니다.
- **NFR-007 (현지화)**: 모든 오류 메시지, 입력 가이드, 진행 단계 메시지, 문서 출력을 한국어로 제공합니다.

---

## 6. `curl` 빠른 테스트

```bash
# 1) 헬스 체크
curl -s http://localhost:9999/api/v1/health | jq

# 2) 부트스트랩 조회 (예시 아이디어 + 스키마)
curl -s http://localhost:9999/api/v1/bootstrap | jq '{aiMode, authRequired, featuredSample}'

# 3) PSST 슬롯 추출
curl -s -X POST http://localhost:9999/api/v1/slots/extract \
  -H "Content-Type: application/json" \
  -d '{
    "idea": "동네 카페 점주들의 식자재 폐기를 줄이기 위해 POS 매출과 날씨를 연동해 적정 발주량을 추천하는 AI SaaS",
    "targetProgram": "예비창업패키지"
  }' | jq '{projectTitle, aiMode, completionStats}'

# 4) SSE 스트리밍 슬롯 추출
curl -N -X POST http://localhost:9999/api/v1/slots/extract/stream \
  -H "Content-Type: application/json" \
  -d '{
    "idea": "독거 고령층의 복약 누락을 방지하기 위해 음성 안부 전화로 복약을 확인하고 보호자에게 알리는 케어 서비스"
  }'

# 5) 저장된 내보내기 파일 목록 확인
curl -s http://localhost:9999/api/v1/export/files | jq
```
