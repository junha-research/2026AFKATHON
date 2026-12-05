package com.afkathon.psst.config;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.tags.Tag;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.List;

@Configuration
public class OpenApiConfig {

    @Bean
    public OpenAPI psstCopilotOpenApi(AppProperties properties) {
        return new OpenAPI()
                .info(new Info()
                        .title(properties.getServiceName() + " API")
                        .version(properties.getServiceVersion())
                        .description("""
                                2026 AFK 해커톤 MVP — 한국 정부지원사업 PSST 사업계획서 AI 코파일럿 백엔드 API입니다.
                                
                                **핵심 설계 원칙 (PRD 준수)**:
                                - **비로그인/무인증 즉시 진입 (FR-001)**: 인증·권한 헤더 없이 바로 호출 가능
                                - **서버 DB 미보관 (FR-008, NFR-005)**: 사용자 아이디어·사업계획서는 브라우저 localStorage에 저장하고 요청 시 전달
                                - **실시간 웹 조사 & 환각 방지 (FR-003, NFR-002)**: Google Search Grounding + 출처 URL·신뢰도 배지(`[출처 확인됨]`/`[추정치]`/`[사용자 입력 필요]`)
                                - **강원창경 추상화 채점표 & 원클릭 개선 (FR-005, FR-006)**: 항목별 감점 근거 인용, 섹션 단위 수정, Before→After 재채점 비교
                                - **서버 측 Rate Limit (NFR-006)**: IP/세션 기반 분당·일일 요청 제한 (초과 시 HTTP 429)
                                """))
                .tags(List.of(
                        new Tag().name("0-A. Live FE API (/api/psst/*)").description("라이브 React 프론트엔드 연동용 6개 API 엔드포인트 (config, analyze, research, draft, grade, revise)"),
                        new Tag().name("0. FE Integration API (BE_API_SPEC)").description("프론트엔드 직접 연동용 8개 API 엔드포인트 (docs/BE_API_SPEC.md 기준)"),
                        new Tag().name("1. Meta & Bootstrap").description("비로그인 진입용 부트스트랩, 예시 아이디어, PSST 슬롯·채점표 스키마 조회 (FR-001)"),
                        new Tag().name("2. Slot & Research").description("PSST 슬롯 추출, 채팅 기반 빈칸 보완, 실시간 웹 조사(Search Grounding) 및 SSE 스트리밍 (FR-002, FR-003)"),
                        new Tag().name("3. PSST Document & Improve").description("PSST 사업계획서 생성, 원클릭 개선 반영, 채팅 기반 섹션 수정 및 SSE 스트리밍 (FR-004, FR-006)"),
                        new Tag().name("4. Rubric Evaluation").description("강원창경 추상화 채점표 기반 점수 산출, 감점 근거 인용, Before→After 비교 (FR-005, FR-006)"),
                        new Tag().name("5. Export").description("DOCX, Markdown, PDF 인쇄용 HTML, 섹션별 원클릭 복사 내보내기 (FR-007)")
                ));
    }
}
