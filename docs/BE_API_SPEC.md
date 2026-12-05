# PSST AI 코파일럿 — 백엔드 API 연동 명세서

> **작성 기준일**: 2026-12-05  
> **기준**: 현재 구현된 FE 화면(`2026AFKATHON/fe`) 및 `2026AFKATHON/PRD.md` 요구사항  
> **목적**: 별도 BE 개발자가 FE와 즉시 연동할 수 있도록 엔드포인트, 요청/응답 JSON 스키마, 상태 코드, 비기능 가드레일을 정의한다.
>
> **구현 상태:** 아래 8개 엔드포인트 명세는 최초 프론트엔드 기준의 설계 초안입니다. 현재 실행 가능한 AI 백엔드는 [`ai/server.mjs`](../ai/server.mjs)의 `/api/psst/*` 계약을 제공합니다. 아래 초안의 `/api/analyze-idea`, `/api/parse-pdf` 등은 이 서버에 구현되어 있지 않습니다.

## 현재 구현 연결

- **연결:** 브라우저는 동일 오리진의 `/api/psst/*`를 호출합니다. 로컬에서는 Vite 프록시가 `PSST_API_TARGET`(기본 `http://127.0.0.1:3000`)에 경로를 그대로 전달합니다. 배포에서도 `/api/psst/*`는 API 서버로, 나머지는 빌드한 프론트엔드로 라우팅합니다.
- **분석 및 조사:** `GET /api/psst/config`로 승인된 슬롯 정의를 받고, `POST /api/psst/analyze`에는 `{idea}`, `POST /api/psst/research`에는 `{slotId, topic}`을 보냅니다. 검색에는 공개 검색어만 전달합니다.
- **작성 및 개선:** `POST /api/psst/draft`에는 슬롯 버전, 슬롯 값, 서명된 근거(`slotsVersion`, `slots`, `evidence`)를 보냅니다. 반환된 구조화 `document`를 보관하고, 그대로 `POST /api/psst/grade` 또는 `POST /api/psst/revise`에 전달합니다. 원클릭 개선과 섹션 수정 채팅은 동일한 `revise` 엔드포인트를 사용합니다.
- **브라우저 책임:** 슬롯 답변, PDF 텍스트 추출, 자동 저장, 미리보기 및 내보내기에는 별도 AI 호출이 필요하지 않습니다. `OPENROUTER_API_KEY`, `OPENROUTER_MODEL`은 서버에만 설정합니다.
- **코드 기준:** 서버의 [`ai/contracts.mjs`](../ai/contracts.mjs)와 프론트엔드의 [`fe/src/types/psstApi.ts`](../fe/src/types/psstApi.ts)를 참조하세요.

---

## 1. 연동 기본 규칙

### 1.1 Base URL 및 CORS
- FE는 환경변수 `VITE_API_BASE_URL`이 설정된 경우 아래 API를 호출하고, 미설정 시 내장 로컬 데모 엔진으로 동작합니다.
- 개발 환경(`http://localhost:5173`) 및 배포 도메인에 대해 CORS(`Access-Control-Allow-Origin`, `Content-Type: application/json`, `multipart/form-data`) 허용이 필요합니다.
- **인증 없음 (`FR-001`)**: 로그인/회원가입/사용자 개인 API 키 헤더를 요구하지 않습니다.

### 1.2 타임아웃 및 성능 (`NFR-001`)
- FE 클라이언트 요청 타임아웃:
  - 일반 JSON API: **24초**
  - PDF 업로드(`/api/parse-pdf`): **30초**
- 해커톤 3단계 검증 전체 제한 시간(3분) 준수를 위해 개별 API는 **15~25초 이내** 응답 완료를 목표로 합니다.

### 1.3 에러 및 Rate Limit (`NFR-006`)
- **HTTP `429 Too Many Requests`**: IP/세션 기반 Rate Limit 초과 시 반환합니다. FE는 `"요청 횟수 제한(Rate Limit)을 초과했습니다. 잠시 후 다시 시도해 주세요."` 안내를 표시합니다.
- **HTTP `413 Payload Too Large`**: 20MB 초과 PDF 업로드 시 반환합니다.
- **HTTP `4xx / 5xx`**: 에러 시 JSON `{ "message": "사용자 안내 메시지" }` 형태를 권장합니다.

### 1.4 프라이버시 · 보안 가드레일 (`NFR-002`, `NFR-005`)
1. **데이터 미보관**: 사용자의 아이디어, 업로드 PDF, 슬롯 답변, 생성된 사업계획서 본문은 서버 DB에 영구 저장하지 않습니다(추론·검색 처리 중 일시적 메모리 사용만 허용).
2. **원문 자산 비노출**: 모두의 창업 4R 원문 및 강원창경 채점표 원문·비공개 정보는 응답 텍스트에 절대 노출하지 않고 추상화된 슬롯/기준명만 사용합니다.
3. **환각(임의 수치 생성) 금지**: 웹 조사에서 신뢰 가능한 통계·근거를 찾지 못한 경우 수치를 지어내지 않고 `status: "needs_user_input"`, `reliability: "사용자 입력 필요"`로 반환해야 합니다.

---

## 2. 화면 단계별 필요 API 목록 (총 8개)

| 단계 | 화면 / 기능 | Method & Path | Content-Type |
| --- | --- | --- | --- |
| 1단계 | PDF 업로드 → 아이디어 텍스트 추출 | `POST /api/parse-pdf` | `multipart/form-data` |
| 1→2단계 | 아이디어 분석 → PSST 슬롯 추출 | `POST /api/analyze-idea` | `application/json` |
| 2단계 | 특정 슬롯 실시간 웹 조사 (Search Grounding) | `POST /api/research-slot` | `application/json` |
| 2단계 | 채팅 답변 기반 빈칸 슬롯 반영 & 다음 질문 | `POST /api/chat-slot` | `application/json` |
| 2→3단계 | PSST 표준 양식 사업계획서 초안 생성 | `POST /api/generate-psst` | `application/json` |
| 3단계 | 강원창경 추상화 채점표 평가 & 감점 근거 | `POST /api/grade-psst` | `application/json` |
| 3단계 | 개선 제안 카드 '원클릭 반영' (대상 섹션만 수정) | `POST /api/apply-improvement` | `application/json` |
| 3단계 | 채팅 기반 특정 섹션 수정 요청 | `POST /api/edit-section` | `application/json` |

---

## 3. 공통 데이터 타입 (TypeScript 기준)

```ts
export type PsstCategoryKey = 'P' | 'S1' | 'S2' | 'T';

export type SlotStatus =
  | 'filled'            // 초안 작성/보완 완료
  | 'needs_question'    // 채팅/사용자 추가 질문 필요
  | 'needs_research'    // AI 실시간 웹 조사 가능
  | 'needs_user_input'; // 웹 조사 근거 없음 → 사용자 직접 입력 필요

export type ReliabilityBadge =
  | '출처 확인됨'
  | '추정치'
  | '사용자 입력 필요';

export interface ResearchSource {
  title: string;
  url: string;
  snippet: string;
  badge: ReliabilityBadge;
  retrievedAt: string; // ISO 8601
}

export interface PsstSlot {
  id: string;
  category: PsstCategoryKey;
  label: string;
  description: string;
  value: string;
  status: SlotStatus;
  questionPrompt?: string;
  researchQuery?: string;
  sources: ResearchSource[];
  reliability?: ReliabilityBadge;
  researchError?: string;
}

export interface ChatMessage {
  id: string;
  role: 'assistant' | 'user' | 'system';
  content: string;
  slotId?: string;
  sectionKey?: PsstCategoryKey;
  createdAt: string; // ISO 8601
  sources?: ResearchSource[];
}

export interface PsstSectionDoc {
  key: PsstCategoryKey;
  code: string; // 예: "1. 문제인식 (Problem)"
  title: string;
  summary: string;
  bullets: string[];
  table: {
    caption: string;
    headers: string[];
    rows: string[][];
  };
  missingSlotLabels: string[];
  sources: ResearchSource[];
}

export interface PsstDocument {
  projectTitle: string;
  oneLineSummary: string;
  generatedAt: string; // ISO 8601
  sections: Record<PsstCategoryKey, PsstSectionDoc>;
  references: ResearchSource[];
}
```

---

## 4. 엔드포인트 상세 명세

### 4.1 PDF 업로드 및 아이디어 텍스트 추출 (1단계)
사용자가 올린 아이디어 소개서/기존 기획서 PDF에서 사업 아이디어를 추출해 입력창에 채웁니다. (스캔 PDF 대응을 위해 BE에서 OCR 또는 멀티모달 LLM 파싱 권장)

- **Endpoint**: `POST /api/parse-pdf`
- **Request (`multipart/form-data`)**:
  - `file`: `.pdf` 바이너리 파일 (FE 사전 제한: 최대 20MB)
- **Response (`200 OK`)**:
```json
{
  "fileName": "startup-idea.pdf",
  "pageCount": 4,
  "extractedText": "PDF에서 추출한 원문 텍스트 또는 정제된 본문...",
  "summaryIdea": "사업계획서 작성용으로 핵심만 요약한 아이디어 문장(있으면 FE가 우선 사용)"
}
```
> FE는 `summaryIdea ?? extractedText` 순서로 텍스트를 읽어 입력창에 채웁니다.

---

### 4.2 아이디어 분석 및 PSST 슬롯 추출 (1단계 → 2단계)
입력된 아이디어 텍스트를 분석해 과제명과 PSST(P·S1·S2·T) 하위 슬롯 목록, 첫 질문 메시지를 생성합니다.

- **Endpoint**: `POST /api/analyze-idea`
- **Request (`application/json`)**:
```json
{
  "idea": "동네 소형 카페·식당 사장님들이 감으로 발주하다 식자재를 폐기하는 문제를 해결하기 위해..."
}
```
- **Response (`200 OK`)**:
```json
{
  "projectTitle": "소상공인 매장 AI 식자재 발주·폐기 절감 플랫폼",
  "slots": [
    {
      "id": "p-pain",
      "category": "P",
      "label": "핵심 고객 문제 및 현장 페인포인트",
      "description": "누가, 어떤 상황에서, 어느 정도의 비용·시간 손실을 겪고 있는지 정량적으로 정의",
      "value": "소형 카페·외식 자영업자는 수기 발주로 인해 평균 12~18%의 폐기 손실을 겪고 있습니다.",
      "status": "filled",
      "sources": []
    },
    {
      "id": "p-market",
      "category": "P",
      "label": "목표 시장 규모 (TAM·SAM·SOM) 및 정책 동향",
      "description": "국내외 전체 시장, 유효 시장, 초기 3년 목표 시장과 통계 출처",
      "value": "",
      "status": "needs_research",
      "researchQuery": "국내 외식업 소상공인 시장 규모 통계",
      "sources": []
    }
  ],
  "initialMessages": [
    {
      "id": "msg-1",
      "role": "assistant",
      "content": "아이디어를 PSST 슬롯으로 분해했습니다...",
      "createdAt": "2026-12-05T06:00:00.000Z"
    }
  ],
  "firstActiveSlotId": "p-timing"
}
```

---

### 4.3 실시간 웹 조사 — Search Grounding (2단계)
시장 규모, 경쟁사, 정책 동향 등 객관적 근거가 필요한 슬롯에 대해 실시간 웹 검색을 수행하고 출처 URL과 신뢰도 배지를 반환합니다.

- **Endpoint**: `POST /api/research-slot`
- **Request (`application/json`)**:
```json
{
  "slot": { "...PsstSlot 객체..." },
  "idea": "사용자의 원문 아이디어 텍스트"
}
```
- **Response (`200 OK`) — 근거 확보 성공 시**:
  - 갱신된 `PsstSlot` 객체 전체를 반환합니다 (`status: "filled"`, `sources` 1개 이상, `reliability: "출처 확인됨"` 또는 `"추정치"`).
- **Response (`200 OK`) — 검색 결과 없음/근거 부재 시 (`NFR-002` 가드레일)**:
  - 임의 수치를 지어내지 말고 아래와 같이 반환합니다.
```json
{
  "id": "p-market",
  "category": "P",
  "label": "목표 시장 규모 (TAM·SAM·SOM) 및 정책 동향",
  "description": "...",
  "value": "",
  "status": "needs_user_input",
  "sources": [],
  "reliability": "사용자 입력 필요",
  "researchError": "실시간 웹 검색에서 검증된 통계 출처를 찾지 못했습니다. 직접 입력하거나 다시 시도해 주세요."
}
```

---

### 4.4 채팅 기반 빈칸 보완 (2단계)
사용자가 채팅창에 입력한 짧은 답변을 대상 슬롯(또는 문맥상 해당하는 슬롯)에 반영하고, 다음 미입력 질문 슬롯을 안내합니다.

- **Endpoint**: `POST /api/chat-slot`
- **Request (`application/json`)**:
```json
{
  "userText": "기존 수기 엑셀 발주는 실시간 날씨와 판매 패턴 반영이 어렵습니다.",
  "activeSlotId": "p-timing",
  "slots": [ "...현재 전체 PsstSlot[] 배열..." ]
}
```
- **Response (`200 OK`)**:
```json
{
  "updatedSlots": [ "...갱신된 전체 PsstSlot[] 배열..." ],
  "targetSlot": { "...방금 반영된 PsstSlot..." },
  "nextActiveSlotId": "s1-mvp",
  "assistantMessage": {
    "id": "msg-2",
    "role": "assistant",
    "content": "'기존 대안의 한계' 슬롯에 반영했습니다. 다음으로 MVP 계획을 알려주세요.",
    "slotId": "s1-mvp",
    "sectionKey": "S1",
    "createdAt": "2026-12-05T06:01:00.000Z"
  }
}
```

---

### 4.5 PSST 사업계획서 초안 생성 (2단계 → 3단계)
보완된 슬롯 데이터를 기반으로 정부지원사업 공통 PSST(P·S1·S2·T) 양식 문서를 생성합니다.
- 미입력 슬롯이 있어도 생성을 차단하지 않으며, 해당 위치에 `[사용자 입력 필요]`를 명시해야 합니다(`FR-004`).

- **Endpoint**: `POST /api/generate-psst`
- **Request (`application/json`)**:
```json
{
  "projectTitle": "소상공인 매장 AI 식자재 발주·폐기 절감 플랫폼",
  "ideaInput": "사용자의 원문 아이디어",
  "slots": [ "...현재 전체 PsstSlot[] 배열..." ]
}
```
- **Response (`200 OK`)**: `PsstDocument` 객체 (상단 공통 스키마 참조)

---

### 4.6 강원창경 채점표 기반 평가 및 개선 제안 생성 (3단계)
생성된 PSST 문서를 추상화된 심사 기준(100점 만점)으로 채점하고, 원문 문장 인용 기반 감점 근거와 개선 제안 카드를 생성합니다.

- **Endpoint**: `POST /api/grade-psst`
- **Request (`application/json`)**:
```json
{
  "document": { "...현재 PsstDocument 객체..." },
  "appliedSuggestionIds": ["sug-crit-problem"]
}
```
- **Response (`200 OK`)**:
```json
{
  "id": "grade-1733380000",
  "gradedAt": "2026-12-05T06:03:00.000Z",
  "totalScore": 72,
  "maxTotalScore": 100,
  "summaryFeedback": "핵심 문제와 솔루션 방향은 명확하나 정량 KPI 보강이 필요합니다.",
  "criteria": [
    {
      "id": "crit-problem",
      "category": "P",
      "name": "문제인식의 명확성 및 시장성",
      "description": "현장 페인포인트의 구체성, 타깃 고객 정의, 목표 시장 규모 타당성",
      "maxScore": 25,
      "score": 19,
      "deductionReason": "목표 고객 세그먼트의 월간 손실 규모 정량 근거가 보강되면 설득력이 높아집니다.",
      "quotedEvidence": "핵심 고객 문제 및 현장 페인포인트: 소형 카페·외식 자영업자는...",
      "suggestions": [
        {
          "id": "sug-crit-problem",
          "criterionId": "crit-problem",
          "targetSection": "P",
          "title": "고객 손실 규모 정량화 및 세그먼트 집중도 보강",
          "rationale": "주간 관리 시간 및 폐기 비용 절감 기대치를 명시해 심사 설득력을 높입니다.",
          "expectedGain": 4,
          "proposedBullets": [
            "핵심 세그먼트 집중 기준: 초기 진입 대상의 주간 관리 시간 및 폐기 비용 절감 기대치 명시"
          ],
          "proposedSummaryNote": "정량 손실 구조 및 우선 진입 세그먼트 반영",
          "applied": false
        }
      ]
    }
  ]
}
```
> **채점 일관성 권장 (`A-002`)**: 재채점(`Before → After`) 시 점수 변동이 일관되도록 LLM 호출 시 저온도(`temperature <= 0.2`)와 루브릭 앵커 기준을 적용해 주세요.

---

### 4.7 개선 제안 원클릭 반영 (3단계)
사용자가 개선 제안 카드의 **'원클릭 반영'** 버튼을 클릭했을 때 문서 전체를 덮어쓰지 않고 `suggestion.targetSection`만 수정해 반환합니다(`FR-006`).

- **Endpoint**: `POST /api/apply-improvement`
- **Request (`application/json`)**:
```json
{
  "document": { "...현재 PsstDocument 객체..." },
  "suggestion": { "...선택한 ImprovementSuggestion 객체..." }
}
```
- **Response (`200 OK`)**: 대상 섹션(`suggestion.targetSection`)만 갱신된 전체 `PsstDocument` 객체

---

### 4.8 채팅 기반 특정 섹션 수정 (3단계)
사용자가 수정할 섹션(`P`, `S1`, `S2`, `T`)을 고르고 채팅으로 수정 방향을 입력했을 때 해당 섹션만 수정해 반환합니다.

- **Endpoint**: `POST /api/edit-section`
- **Request (`application/json`)**:
```json
{
  "document": { "...현재 PsstDocument 객체..." },
  "targetSection": "S2",
  "instruction": "B2B 월 구독 단가를 4.9만 원으로 보강하고 초기 제휴 채널을 추가해줘"
}
```
- **Response (`200 OK`)**: `targetSection`만 갱신된 전체 `PsstDocument` 객체

---

## 5. FE에서 자체 처리하는 기능 (BE API 불필요)

아래 기능은 현재 FE 브라우저 내부에서 완결되므로 별도 BE API가 필요하지 않습니다.
1. **DOCX / Markdown 다운로드 및 PDF 인쇄 (`FR-007`)**: FE에서 `docx` 라이브러리 및 인쇄 CSS로 직접 생성·다운로드
2. **섹션별 원클릭 클립보드 복사 (`FR-007`)**: FE `navigator.clipboard` 처리
3. **자동 임시저장 및 프로젝트 초기화 (`FR-008`)**: FE `localStorage` 저장·복원
4. **원클릭 반영 실행 취소(Undo, `FR-006`)**: FE 메모리/로컬 상태 스냅샷(`undoStack`) 복원
5. **1·2단계 우측 실시간 PSST 미리보기**: FE 입력 이벤트에 맞춰 즉시 렌더링 (향후 서버 스트리밍 전환 시 선택적 확장)
