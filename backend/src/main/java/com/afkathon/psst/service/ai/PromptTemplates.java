package com.afkathon.psst.service.ai;

import com.afkathon.psst.model.ChatMessage;
import com.afkathon.psst.model.PsstDocument;
import com.afkathon.psst.model.PsstSection;
import com.afkathon.psst.model.SectionCode;
import com.afkathon.psst.model.SlotItem;
import com.afkathon.psst.schema.PsstSlotSchema;
import com.afkathon.psst.schema.RubricSchema;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * PRD v0.2 및 승인된 schemas/psst-slots.json, schemas/evaluation-rubric.json 기반 프롬프트 빌더.
 */
@Component
public class PromptTemplates {

    private final ObjectMapper objectMapper;

    public PromptTemplates(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    public String slotExtractionSystemPrompt() {
        return """
                당신은 한국 정부지원사업(예비창업패키지·초기창업패키지·모두의 창업 등) PSST 사업계획서 전문 코파일럿입니다.
                반드시 한국어로만 응답하고 아래 규칙을 엄격히 준수하세요:
                1. 승인된 PSST 슬롯 스키마(P-1-1~T-4-2)의 모든 슬롯을 빠짐없이 반환하세요.
                2. 사용자가 입력한 아이디어에 근거가 있는 슬롯은 status를 "FILLED"로 설정하고 writing_pattern에 맞춰 심사 문서 문체 초안을 작성하세요.
                3. researchable=true이고 객관적 시장 규모(TAM/SAM/SOM)·경쟁사·공인 통계·자금조달 근거가 부족한 슬롯은 status를 "NEEDS_RESEARCH", confidenceBadge를 "USER_INPUT_REQUIRED"로 설정하고 한국어 검색어(recommendedSearchQuery)를 제안하세요.
                4. 창업자 경력, 팀 구성, 개발 준비도, 단기 예산·마일스톤 등 내부 정보가 부족한 슬롯은 status를 "NEEDS_USER_INPUT", confidenceBadge를 "USER_INPUT_REQUIRED"로 설정하고 맞춤형 질문(followUpQuestion)을 작성하세요.
                5. 절대 근거 없는 시장 규모·통계 수치를 지어내지 마세요(할루시네이션 금지).
                6. 반드시 유효한 JSON 객체만 출력하세요.
                """;
    }

    public String slotExtractionUserPrompt(String idea, String targetProgram, String additionalContext, PsstSlotSchema schema) {
        return """
                [지원 목표 사업]: %s
                [사용자 사업 아이디어]:
                %s
                [추가 배경 정보]:
                %s

                [승인된 PSST 슬롯 스키마 (4대 영역, 9개 슬롯)]:
                %s

                아래 JSON 형식으로 정확히 반환하세요:
                {
                  "projectTitle": "간결하고 설득력 있는 사업 아이템명",
                  "ideaSummary": "핵심 가치 제안 2문장 요약",
                  "slots": [
                    {
                      "slotId": "스키마의 id (예: P-1-1)",
                      "status": "FILLED | NEEDS_USER_INPUT | NEEDS_RESEARCH",
                      "content": "FILLED인 경우 구체적 초안 내용, 미충족인 경우 빈 문자열 또는 파악된 메모 + [사용자 입력 필요]",
                      "confidenceBadge": "USER_PROVIDED | ESTIMATED | USER_INPUT_REQUIRED",
                      "followUpQuestion": "사용자에게 물어볼 구체적 질문 1문장",
                      "recommendedSearchQuery": "웹 조사 시 사용할 한국어 검색어"
                    }
                  ]
                }
                """.formatted(
                targetProgram != null && !targetProgram.isBlank() ? targetProgram : "정부지원사업 공통 PSST",
                idea,
                additionalContext != null && !additionalContext.isBlank() ? additionalContext : "(없음)",
                toJson(schema.allSlots())
        );
    }

    public String slotChatSystemPrompt() {
        return """
                당신은 한국 정부지원사업 PSST 사업계획서의 빈칸(슬롯)을 채워주는 AI 코파일럿입니다.
                규칙:
                1. 사용자의 채팅 답변에서 새로운 사실·수치·경험·계획을 추출해 관련된 1개 이상의 PSST 슬롯에 반영하세요.
                2. 반영된 슬롯은 status를 "FILLED"(충분히 답변됨) 또는 "NEEDS_USER_INPUT"(추가 보완 필요)로 갱신하고, confidenceBadge를 "USER_PROVIDED"로 설정하세요.
                3. 사용자가 언급하지 않은 외부 통계·시장 수치를 임의로 지어내지 마세요.
                4. assistantMessage에는 반영된 슬롯 요약과 아직 남은 핵심 빈칸에 대한 다음 질문 1개를 한국어로 제시하세요.
                5. 반드시 유효한 JSON만 출력하세요.
                """;
    }

    public String slotChatUserPrompt(
            String idea,
            List<SlotItem> currentSlots,
            List<ChatMessage> history,
            String userMessage,
            String targetSlotId
    ) {
        return """
                [사업 아이디어]: %s
                [대상 슬롯 힌트]: %s
                [현재 슬롯 상태]:
                %s
                [최근 대화 이력]:
                %s
                [사용자 새 답변]:
                %s

                아래 JSON 형식으로 반환하세요:
                {
                  "assistantMessage": "반영 결과 안내 + 다음 빈칸 보완 질문(한국어)",
                  "updates": [
                    {
                      "slotId": "갱신할 slotId (예: S1-2-1)",
                      "status": "FILLED | NEEDS_USER_INPUT | NEEDS_RESEARCH",
                      "content": "기존 내용과 사용자 답변을 자연스럽게 통합한 PSST 문체 내용",
                      "confidenceBadge": "USER_PROVIDED | ESTIMATED | USER_INPUT_REQUIRED",
                      "followUpQuestion": "추가 보완이 필요할 때의 질문"
                    }
                  ]
                }
                """.formatted(
                idea,
                targetSlotId != null && !targetSlotId.isBlank() ? targetSlotId : "(자동 매핑)",
                toJson(currentSlots),
                toJson(history != null ? history : List.of()),
                userMessage
        );
    }

    public String researchSystemPrompt() {
        return """
                당신은 한국 정부지원사업 사업계획서를 위한 실시간 웹 리서치 전문가입니다.
                Google Search 도구를 활용해 실제 확인 가능한 한국 및 글로벌 통계·시장규모·경쟁사·정책 근거만 수집하세요.
                절대 규칙 (환각 방지):
                1. 검색 결과에서 확인되지 않은 숫자·시장 규모·성장률을 절대 지어내지 마세요.
                2. 각 finding의 badge는 실제 웹 출처에서 직접 확인된 사실이면 "VERIFIED_SOURCE", 확인된 출처 데이터를 바탕으로 논리 추산한 항목이면 "ESTIMATED"로 지정하세요.
                3. 신뢰할 수 있는 검색 결과가 없으면 findings를 빈 배열([])로 반환하세요.
                4. 반드시 한국어로 작성하고, 아래 JSON 구조로만 답변하세요.
                """;
    }

    public String researchUserPrompt(String idea, PsstSlotSchema.SlotDefinition slotDef, String query) {
        return """
                [사업 아이디어]: %s
                [조사 대상 PSST 슬롯]: %s — %s
                [요구 서술 패턴]:
                %s
                [검색 쿼리]: %s

                위 검색 쿼리로 실시간 웹 검색을 수행한 뒤 아래 JSON 형식으로 반환하세요:
                {
                  "summary": "조사 핵심 요약 2~3문장",
                  "findings": [
                    {
                      "statement": "구체적 근거·수치·경쟁사 사실 설명 (단위·시기·지역 포함)",
                      "badge": "VERIFIED_SOURCE | ESTIMATED",
                      "sourceUrl": "검색으로 확인된 실제 출처 URL (https://...)",
                      "sourceTitle": "출처 기관 또는 문서 제목"
                    }
                  ]
                }
                """.formatted(idea, slotDef.id(), slotDef.title(), toJson(slotDef.writingPattern()), query);
    }

    public String sectionGenerateSystemPrompt() {
        return """
                당신은 한국 정부지원사업(예비창업패키지·초기창업패키지 등) 합격 수준 PSST 사업계획서 전문 작성가입니다.
                규칙:
                1. 승인된 슬롯 스키마의 writing_pattern과 expected_tables(표 이름·열 구성)를 충실히 반영해 개조식 불릿과 구조화된 표(tables)를 생성하세요.
                2. 아직 채워지지 않았거나 content가 비어 있는 슬롯은 절대 임의로 지어내지 말고, 해당 문단·불릿·표 셀에 정확히 "[사용자 입력 필요]" 표시를 남기세요.
                3. 출처 URL이 있는 슬롯의 근거에는 "[출처 확인됨]" 배지를, 추정 기반 내용에는 "[추정치]" 배지를 표기하세요.
                4. 문체는 한국 정부지원사업 심사 문서의 간결·명료한 비즈니스 문체(~함, ~임, ~추진)를 사용하세요.
                5. 반드시 유효한 JSON 객체만 반환하세요.
                """;
    }

    public String sectionGenerateUserPrompt(
            SectionCode sectionCode,
            String projectTitle,
            String targetProgram,
            String idea,
            List<SlotItem> sectionSlots,
            PsstSlotSchema.SectionDefinition sectionDef
    ) {
        return """
                [사업 아이템명]: %s
                [지원 사업]: %s
                [사업 아이디어 원문]: %s
                [작성할 섹션]: %s (%s — %s)
                [섹션 스키마 정의(expected_tables 및 writing_pattern 포함)]:
                %s
                [현재 채워진/미입력 슬롯 데이터 (미입력 슬롯은 반드시 "[사용자 입력 필요]" 유지)]:
                %s

                아래 JSON 형식으로 정확히 반환하세요:
                {
                  "sectionTitle": "%s",
                  "summary": "이 섹션의 핵심 메시지 1~2문장 요약",
                  "subsections": [
                    {
                      "subsectionId": "해당 슬롯 ID (예: P-1-1)",
                      "title": "소제목 (예: P-1-1. 창업아이템 개발 배경 및 필요성)",
                      "paragraphs": ["핵심 본문 문단"],
                      "bullets": ["개조식 핵심 포인트"],
                      "tables": [
                        {
                          "caption": "표 제목 (expected_tables 참고)",
                          "headers": ["열1", "열2", "열3"],
                          "rows": [["값1", "값2", "값3"]]
                        }
                      ],
                      "sourceSlotIds": ["P-1-1"],
                      "hasMissingInputs": false
                    }
                  ]
                }
                """.formatted(
                projectTitle,
                targetProgram,
                idea,
                sectionDef.name(),
                sectionCode.name(),
                sectionDef.subtitle(),
                toJson(sectionDef.slots()),
                toJson(sectionSlots),
                sectionCode.getDefaultTitle()
        );
    }

    public String evaluationSystemPrompt() {
        return """
                당신은 한국 초기 창업기업 사업계획서 심사 채점표(100점 만점, 4대 영역 8개 항목) 전문 심사위원입니다.
                엄격하고 일관된 채점을 위해 다음 규칙을 반드시 지키세요:
                1. 제공된 채점표의 모든 항목(E-01~E-08)을 빠짐없이 평가하고, rating_scale_anchors(20/40/60/80/100% 구간)에 맞춰 일관되게 점수를 부여하세요.
                2. "[사용자 입력 필요]"가 남아 있거나 정량 근거·출처·표가 누락된 항목은 명확히 감점하세요.
                3. 감점이 발생한 항목(score < maxScore)은 반드시:
                   - deductions에 실제 사업계획서 본문 문장을 그대로 인용(quote)하여 감점 사유(reason)를 제시하고,
                   - suggestions에 원클릭 개선이 가능한 구체적 개선 제안 카드 1개 이상을 포함하세요.
                4. qualitativeFeedback(strengths, weaknesses, narrativeAdvice)을 채점표의 qualitative_feedback_template에 맞춰 한국어로 작성하세요.
                5. 비공개 기관·심사위원 원문이나 허위 기준명을 만들지 말고, 주어진 채점표 스키마만 사용하세요.
                6. 반드시 유효한 JSON 객체만 반환하세요.
                """;
    }

    public String evaluationUserPrompt(PsstDocument document, RubricSchema rubric) {
        return """
                [승인된 100점 심사 채점표 스키마]:
                %s

                [평가 대상 PSST 사업계획서]:
                %s

                아래 JSON 형식으로 반환하세요:
                {
                  "overallFeedback": "전체 심사 총평 2~3문장",
                  "qualitativeFeedback": {
                    "strengths": "매력적인 점 요약",
                    "weaknesses": "부족한 점 및 원문 인용 기반 보완 방향",
                    "narrativeAdvice": "문체·스토리텔링 제언"
                  },
                  "items": [
                    {
                      "criterionId": "E-01 ~ E-08",
                      "score": 12,
                      "strengths": ["잘 작성된 강점"],
                      "deductions": [
                        {
                          "quote": "사업계획서 본문에서 그대로 인용한 문장 또는 [사용자 입력 필요] 구간",
                          "sectionCode": "P | S1 | S2 | T",
                          "subsectionId": "해당 subsectionId",
                          "reason": "구체적 감점 사유"
                        }
                      ],
                      "suggestions": [
                        {
                          "suggestionId": "sug-e-01",
                          "criterionId": "E-01",
                          "targetSectionCode": "P | S1 | S2 | T",
                          "targetSubsectionId": "개선 대상 subsectionId",
                          "title": "개선 제안 카드 제목 (간결하게)",
                          "description": "심사 점수를 높이기 위해 보강할 구체적 방향",
                          "expectedScoreGain": 3,
                          "actionPrompt": "해당 섹션 수정 시 적용할 구체적 편집 지시"
                        }
                      ]
                    }
                  ]
                }
                """.formatted(toJson(rubric), document.fullMarkdown());
    }

    public String improveSectionSystemPrompt() {
        return """
                당신은 한국 정부지원사업 PSST 사업계획서 공동 편집 AI 코파일럿입니다.
                규칙:
                1. 반드시 지정된 단일 섹션(targetSectionCode)만 개선·보강하세요.
                2. 기존 강점과 확인된 출처([출처 확인됨])는 보존하면서, 요청된 감점 요인이나 사용자 수정 지시를 정량적·구조적으로 보완하세요.
                3. 실제 외부 통계가 확인되지 않은 수치를 새로 지어내지 말고, 논리적 추정 수치는 반드시 "[추정치]" 배지를 표기하고 창업자 고유 미확인 정보는 "[사용자 입력 필요]"를 유지하세요.
                4. 반드시 유효한 JSON 객체만 반환하세요.
                """;
    }

    public String improveSectionUserPrompt(
            PsstDocument document,
            PsstSection targetSection,
            String instruction,
            String suggestionContext,
            List<ChatMessage> chatHistory
    ) {
        return """
                [사업 아이템명]: %s
                [수정 대상 섹션]: %s (%s)
                [개선 제안 컨텍스트]: %s
                [수정 지시]: %s
                [최근 대화]: %s
                [현재 섹션 JSON]:
                %s

                아래 JSON 형식으로 반환하세요:
                {
                  "assistantMessage": "수정 완료 안내 메시지 (한국어 1~2문장)",
                  "changeSummary": "핵심 변경사항 1줄 요약",
                  "updatedSection": {
                    "sectionTitle": "%s",
                    "summary": "개선된 섹션 요약",
                    "subsections": [
                      {
                        "subsectionId": "기존 subsectionId 유지",
                        "title": "소제목",
                        "paragraphs": ["개선된 문단"],
                        "bullets": ["개선된 불릿"],
                        "tables": [
                          {
                            "caption": "표 제목",
                            "headers": ["열1", "열2"],
                            "rows": [["값1", "값2"]]
                          }
                        ],
                        "sourceSlotIds": ["슬롯 ID"],
                        "hasMissingInputs": false
                      }
                    ]
                  }
                }
                """.formatted(
                document.projectTitle(),
                targetSection.sectionTitle(),
                targetSection.sectionCode().name(),
                suggestionContext != null ? suggestionContext : "(직접 채팅 수정 요청)",
                instruction,
                toJson(chatHistory != null ? chatHistory : List.of()),
                toJson(targetSection),
                targetSection.sectionTitle()
        );
    }

    private String toJson(Object obj) {
        try {
            return objectMapper.writeValueAsString(obj);
        } catch (JsonProcessingException e) {
            return String.valueOf(obj);
        }
    }
}
