import {
  DEFAULT_EXAMPLE_IDEA,
  KANGWON_RUBRIC_CRITERIA,
  PSST_CATEGORIES,
  PSST_CATEGORY_ORDER,
  PSST_SLOT_TEMPLATES,
} from '../data/psstSchema';
import type {
  ChatMessage,
  GradingCriterion,
  GradingReport,
  ImprovementSuggestion,
  PsstCategoryKey,
  PsstDocument,
  PsstSectionDoc,
  PsstSlot,
  ResearchSource,
} from '../types/psst';

const MISSING_MARKER = '[사용자 입력 필요]';

function nowIso(): string {
  return new Date().toISOString();
}

function makeId(prefix: string): string {
  return `${prefix}-${Date.now()}-${Math.random().toString(36).slice(2, 7)}`;
}

function isExampleIdea(idea: string): boolean {
  const normalized = idea.replace(/\s+/g, '');
  const sampleNormalized = DEFAULT_EXAMPLE_IDEA.prompt.replace(/\s+/g, '');
  return (
    normalized.includes('식자재발주') ||
    normalized.includes('공동발주') ||
    normalized === sampleNormalized
  );
}

function deriveProjectTitle(idea: string): string {
  if (isExampleIdea(idea)) {
    return DEFAULT_EXAMPLE_IDEA.title;
  }
  const cleaned = idea
    .replace(/\n+/g, ' ')
    .replace(/[.!?]+$/, '')
    .trim();
  if (cleaned.length <= 34) return cleaned;
  return `${cleaned.slice(0, 32).trim()} 기반 사업`;
}

export function analyzeIdeaLocally(idea: string): {
  projectTitle: string;
  slots: PsstSlot[];
  initialMessages: ChatMessage[];
  firstActiveSlotId: string | null;
} {
  const trimmed = idea.trim();
  const exampleMode = isExampleIdea(trimmed);
  const projectTitle = deriveProjectTitle(trimmed);

  const slots: PsstSlot[] = PSST_SLOT_TEMPLATES.map((tpl) => {
    if (exampleMode) {
      if (tpl.id === 'p-pain') {
        return {
          ...tpl,
          value:
            '소형 카페·외식 자영업자는 매일 수기·경험에 의존해 식자재를 발주하면서 평균 12~18%의 폐기 손실과 인기 품목 조기 품절로 인한 기회 손실을 동시에 겪고 있습니다.',
          status: 'filled',
          sources: [],
        };
      }
      if (tpl.id === 's1-core') {
        return {
          ...tpl,
          value:
            'POS 판매 이력, 기상청 예보, 요일·주변 행사 변수를 결합해 익일 적정 발주 수량을 자동 추천하고, 반경 2km 내 동종 매장의 물량을 묶어 도매 공동발주를 실행하는 웹·모바일 코파일럿입니다.',
          status: 'filled',
          sources: [],
        };
      }
      if (tpl.id === 'p-timing') {
        return {
          ...tpl,
          value:
            '기존 엑셀 재고 관리나 프랜차이즈 ERP는 소형 개인 매장에 비용(월 20만 원 이상)과 입력 공수가 과도하며, 최근 클라우드 POS API 개방과 소량 다빈도 물류 인프라 확대가 맞물려 즉시 도입이 가능해졌습니다.',
          status: 'filled',
          sources: [],
        };
      }
      if (tpl.id === 's2-bm') {
        return {
          ...tpl,
          value:
            '기본 재고·발주 AI SaaS 구독료(매장당 월 29,000원)와 공동발주 매입 거래액 수수료(3.5%)의 하이브리드 수익 모델을 적용합니다.',
          status: 'filled',
          sources: [],
        };
      }
    } else {
      if (tpl.id === 'p-pain') {
        return {
          ...tpl,
          value: `타깃 고객이 기존 방식에서 겪는 핵심 불편(${trimmed.slice(0, 48)}${trimmed.length > 48 ? '…' : ''})을 해결하고자 합니다.`,
          status: 'filled',
          sources: [],
        };
      }
      if (tpl.id === 's1-core') {
        return {
          ...tpl,
          value: `${projectTitle}의 핵심 문제 해결 기능 및 사용자 워크플로우를 중심으로 초기 서비스를 구성합니다.`,
          status: 'filled',
          sources: [],
        };
      }
    }

    return {
      ...tpl,
      value: '',
      status: tpl.defaultKind === 'research' ? 'needs_research' : 'needs_question',
      sources: [],
    };
  });

  const firstQuestionSlot = slots.find((s) => s.status === 'needs_question') ?? null;
  const filledCount = slots.filter((s) => s.status === 'filled').length;
  const researchCount = slots.filter((s) => s.status === 'needs_research').length;
  const questionCount = slots.filter((s) => s.status === 'needs_question').length;

  const initialMessages: ChatMessage[] = [
    {
      id: makeId('msg'),
      role: 'assistant',
      content: `아이디어를 PSST 11개 핵심 슬롯으로 분해했습니다. 현재 ${filledCount}개 슬롯이 초안으로 채워졌고, 웹 조사 가능 항목 ${researchCount}개와 추가 질문 항목 ${questionCount}개가 남아 있습니다.`,
      createdAt: nowIso(),
    },
  ];

  if (firstQuestionSlot?.questionPrompt) {
    initialMessages.push({
      id: makeId('msg'),
      role: 'assistant',
      content: `[${PSST_CATEGORIES[firstQuestionSlot.category].shortLabel} · ${firstQuestionSlot.label}] ${firstQuestionSlot.questionPrompt}`,
      slotId: firstQuestionSlot.id,
      sectionKey: firstQuestionSlot.category,
      createdAt: nowIso(),
    });
  }

  return {
    projectTitle,
    slots,
    initialMessages,
    firstActiveSlotId: firstQuestionSlot?.id ?? null,
  };
}

export function researchSlotLocally(
  slot: PsstSlot,
  idea: string,
  options?: { simulateFailure?: boolean },
): PsstSlot {
  if (options?.simulateFailure) {
    return {
      ...slot,
      value: slot.value || '',
      status: 'needs_user_input',
      reliability: '사용자 입력 필요',
      researchError:
        '실시간 웹 검색에서 검증된 통계 출처를 찾지 못했습니다. 임의 수치를 생성하지 않았으니 직접 입력하거나 다시 검색해 주세요.',
    };
  }

  const exampleMode = isExampleIdea(idea);
  const retrievedAt = nowIso();

  if (slot.id === 'p-market') {
    const sources: ResearchSource[] = exampleMode
      ? [
          {
            title: '통계청 · 프랜차이즈 및 외식업 사업체 현황 조사',
            url: 'https://kostat.go.kr/board.es?mid=a10301010000&bid=241',
            snippet: '국내 외식·카페 업종 소상공인 사업체 수 및 매출 규모 공식 통계',
            badge: '출처 확인됨',
            retrievedAt,
          },
          {
            title: '중소벤처기업부 · 소상공인 디지털 전환 지원 정책 브리핑',
            url: 'https://www.mss.go.kr/site/smba/main.do',
            snippet: '소상공인 스마트상점 기술보급 및 경영 효율화 정부 정책 방향',
            badge: '출처 확인됨',
            retrievedAt,
          },
        ]
      : [
          {
            title: '통계청 · 서비스업 및 중소기업 산업 동향 포털',
            url: 'https://kostat.go.kr/',
            snippet: '국내 타깃 산업군 사업체 수 및 시장 성장 추세 참고 통계',
            badge: '출처 확인됨',
            retrievedAt,
          },
          {
            title: '산업·타깃 세그먼트 3개년 초기 점유 시장(SOM) 산출 참고',
            url: 'https://www.kstartup.go.kr/',
            snippet: '초기 창업기업 목표 점유율(0.5~1.5%) 기반의 보수적 추정치',
            badge: '추정치',
            retrievedAt,
          },
        ];

    const value = exampleMode
      ? '국내 외식·음료 소상공인 사업체 기반 전체 시장(TAM)은 식자재 유통 포함 연간 약 42조 원 규모로 추산되며[추정치], 비프랜차이즈 소형 카페·음식점(약 38만 개소) 유효 시장(SAM) 중 초기 3년 내 수도권 3,500개 매장 확보(SOM, 연 매출 약 28억 원 목표)를 타깃합니다. [출처: 통계청, 중소벤처기업부]'
      : `공식 산업 통계를 바탕으로 타깃 고객군 전체 시장(TAM)과 초기 집중 지역·업종 유효 시장(SAM)을 정의하고, 초기 3년 내 유료 고객 1% 확보 기준 목표 시장(SOM)을 보수적으로 산정했습니다[추정치]. 세부 시장 수치 보강을 위해 최신 업종 보고서 링크를 첨부했습니다.`;

    return {
      ...slot,
      value,
      status: 'filled',
      sources,
      reliability: sources.some((s) => s.badge === '출처 확인됨')
        ? '출처 확인됨'
        : '추정치',
      researchError: undefined,
    };
  }

  if (slot.id === 's1-diff') {
    const sources: ResearchSource[] = [
      {
        title: 'K-Startup · 소상공인 스마트상점 및 SaaS 도입 사례 비교',
        url: 'https://www.kstartup.go.kr/',
        snippet: '기존 ERP·수기 발주 솔루션 대비 경량 SaaS 도입 장벽 및 비용 비교',
        badge: '출처 확인됨',
        retrievedAt,
      },
      {
        title: '국내 외식·유통 SaaS 요금제 비교 조사 참고',
        url: 'https://www.sbiz.or.kr/',
        snippet: '소상공인 대상 B2B 구독 서비스 평균 월 이용료 구간 참고',
        badge: '추정치',
        retrievedAt,
      },
    ];

    const value = exampleMode
      ? '기존 매장 관리 ERP(월 15~30만 원, 수동 재고 실사 필수) 및 단순 식자재 도매몰(수요 예측 부재)과 달리, 본 솔루션은 POS 연동 기반 무입력 자동 발주 추천과 인근 매장 묶음 공동발주를 결합해 도입 비용을 80% 낮추고 식자재 원가를 평균 7~10% 절감합니다[추정치].'
      : '기존 범용 솔루션의 높은 도입 비용 및 복잡한 수동 입력 한계를 개선해, 현장 데이터 자동 연동과 경량 워크플로우로 초기 진입 장벽과 운영 공수를 대폭 낮춘 것이 핵심 차별점입니다.';

    return {
      ...slot,
      value,
      status: 'filled',
      sources,
      reliability: '출처 확인됨',
      researchError: undefined,
    };
  }

  return {
    ...slot,
    value: slot.value || '웹 조사 근거를 바탕으로 핵심 동향과 참고 자료를 반영했습니다.',
    status: 'filled',
    sources: [
      {
        title: '창업진흥원 K-Startup · 정부지원사업 표준 가이드',
        url: 'https://www.kstartup.go.kr/',
        snippet: '사업화 전략 및 시장 검증 관련 공공 참고 자료',
        badge: '출처 확인됨',
        retrievedAt,
      },
    ],
    reliability: '출처 확인됨',
    researchError: undefined,
  };
}

export function applyChatReplyLocally(
  userText: string,
  activeSlotId: string | null,
  slots: PsstSlot[],
): {
  updatedSlots: PsstSlot[];
  targetSlot: PsstSlot | null;
  nextActiveSlotId: string | null;
  assistantMessage: ChatMessage;
} {
  const target =
    slots.find((s) => s.id === activeSlotId) ??
    slots.find((s) => s.status === 'needs_question' || s.status === 'needs_user_input') ??
    slots[0] ??
    null;

  if (!target) {
    return {
      updatedSlots: slots,
      targetSlot: null,
      nextActiveSlotId: null,
      assistantMessage: {
        id: makeId('msg'),
        role: 'assistant',
        content: '반영할 슬롯을 찾지 못했습니다. 아이디어를 먼저 분석해 주세요.',
        createdAt: nowIso(),
      },
    };
  }

  const updatedSlots = slots.map((s) =>
    s.id === target.id
      ? {
          ...s,
          value: userText.trim(),
          status: 'filled' as const,
          reliability: undefined,
          researchError: undefined,
        }
      : s,
  );

  const nextSlot =
    updatedSlots.find(
      (s) =>
        s.id !== target.id &&
        (s.status === 'needs_question' || s.status === 'needs_user_input'),
    ) ?? null;

  const assistantContent = nextSlot
    ? `'${target.label}' 슬롯에 답변을 반영했습니다.\n\n다음 빈칸을 채워볼까요? [${PSST_CATEGORIES[nextSlot.category].shortLabel} · ${nextSlot.label}]\n${nextSlot.questionPrompt ?? nextSlot.description}`
    : `'${target.label}' 슬롯에 답변을 반영했습니다. 모든 질문형 빈칸이 채워졌으니 이제 'PSST 사업계획서 생성'을 눌러 문서를 확인해 보세요!`;

  return {
    updatedSlots,
    targetSlot: updatedSlots.find((s) => s.id === target.id) ?? null,
    nextActiveSlotId: nextSlot?.id ?? null,
    assistantMessage: {
      id: makeId('msg'),
      role: 'assistant',
      content: assistantContent,
      slotId: nextSlot?.id,
      sectionKey: nextSlot?.category,
      createdAt: nowIso(),
    },
  };
}

function slotDisplayText(slot: PsstSlot | undefined): string {
  if (!slot || !slot.value.trim()) {
    return `${MISSING_MARKER} (${slot?.label ?? '항목'} 정보가 아직 입력되지 않았습니다)`;
  }
  return slot.value.trim();
}

export function generatePsstDocumentLocally(
  projectTitle: string,
  ideaInput: string,
  slots: PsstSlot[],
): PsstDocument {
  const byCategory = (cat: PsstCategoryKey) =>
    slots.filter((s) => s.category === cat);

  const allSourcesMap = new Map<string, ResearchSource>();
  slots.forEach((slot) => {
    slot.sources.forEach((src) => {
      if (!allSourcesMap.has(src.url)) {
        allSourcesMap.set(src.url, src);
      }
    });
  });

  const buildSection = (cat: PsstCategoryKey): PsstSectionDoc => {
    const meta = PSST_CATEGORIES[cat];
    const catSlots = byCategory(cat);
    const missingSlotLabels = catSlots
      .filter((s) => !s.value.trim())
      .map((s) => s.label);
    const catSources = catSlots.flatMap((s) => s.sources);

    const bullets = catSlots.map((s) => {
      const badgeSuffix = s.reliability ? ` [${s.reliability}]` : '';
      return `${s.label}: ${slotDisplayText(s)}${badgeSuffix}`;
    });

    const summary =
      cat === 'P'
        ? `${projectTitle}이 해결하려는 핵심 현장 문제와 목표 시장 규모 및 진입 시점의 타당성을 정의합니다.`
        : cat === 'S1'
          ? `문제를 해결하는 핵심 솔루션 메커니즘, 경쟁 대안 대비 차별성 및 MVP 실증 계획을 구체화합니다.`
          : cat === 'S2'
            ? `지속 가능한 수익모델(BM), 초기 고객 확보(GTM) 채널 및 정부지원금 집행 계획을 제시합니다.`
            : `과제를 완수할 대표자·팀원의 핵심 역량과 부족 역량 보완 로드맵을 정리합니다.`;

    const table = {
      caption: `${meta.title} 핵심 요약 표`,
      headers: ['세부 구성요소', '핵심 내용', '상태 / 근거'],
      rows: catSlots.map((s) => [
        s.label,
        s.value.trim() ? s.value.trim() : MISSING_MARKER,
        s.value.trim()
          ? s.reliability ?? '작성 완료'
          : MISSING_MARKER,
      ]),
    };

    return {
      key: cat,
      code: meta.code,
      title: meta.title,
      summary,
      bullets,
      table,
      missingSlotLabels,
      sources: catSources,
    };
  };

  const sections = PSST_CATEGORY_ORDER.reduce(
    (acc, key) => {
      acc[key] = buildSection(key);
      return acc;
    },
    {} as Record<PsstCategoryKey, PsstSectionDoc>,
  );

  return {
    projectTitle: projectTitle || '신규 창업 아이디어 PSST 사업계획서',
    oneLineSummary: ideaInput.trim(),
    generatedAt: nowIso(),
    sections,
    references: Array.from(allSourcesMap.values()),
  };
}

export function gradePsstDocumentLocally(
  doc: PsstDocument,
  appliedSuggestionIds: string[] = [],
): GradingReport {
  const criteria: GradingCriterion[] = KANGWON_RUBRIC_CRITERIA.map((tpl) => {
    const section = doc.sections[tpl.category];
    const missingCount = section.bullets.filter((b) =>
      b.includes(MISSING_MARKER),
    ).length;
    const hasNumbers = /\d+(%|만|억|조|개|명|원|개월|주)/.test(
      section.bullets.join(' '),
    );
    const hasVerifiedSource = doc.references.some(
      (r) => r.badge === '출처 확인됨',
    );
    const suggestionId = `sug-${tpl.id}`;
    const alreadyApplied = appliedSuggestionIds.includes(suggestionId);

    // 앵커 기반 결정론적 점수 계산 (원클릭 반영 시 점수 상승 체감 보장)
    let ratio = 0.62;
    if (missingCount === 0) ratio += 0.18;
    else if (missingCount === 1) ratio += 0.08;
    else ratio -= 0.14;

    if (hasNumbers) ratio += 0.06;
    if (tpl.id === 'crit-evidence' && hasVerifiedSource) ratio += 0.15;
    if (alreadyApplied) ratio += 0.16;

    ratio = Math.max(0.32, Math.min(0.96, ratio));
    const score = Math.round(tpl.maxScore * ratio);

    const firstEvidenceBullet =
      section.bullets.find((b) => b.includes(MISSING_MARKER)) ??
      section.bullets[0] ??
      section.summary;

    const quotedEvidence =
      firstEvidenceBullet.length > 96
        ? `${firstEvidenceBullet.slice(0, 96)}…`
        : firstEvidenceBullet;

    const deductionReason =
      alreadyApplied
        ? `핵심 개선 내용이 반영되어 완성도가 높아졌으나, 파일럿 실측 데이터(전환율·재구매율)를 추가하면 만점에 근접할 수 있습니다.`
        : missingCount > 0
          ? `'${section.code}' 섹션 내 ${missingCount}개 항목이 '${MISSING_MARKER}' 상태로 남아 있어 심사위원 입장에서 실행 구체성이 부족해 보입니다.`
          : `'${section.code}'의 기본 논리는 갖추었으나, 정량적 성과 목표(KPI)와 검증 근거 문장을 보강하면 변별력을 높일 수 있습니다.`;

    const suggestions: ImprovementSuggestion[] = [
      buildSuggestionForCriterion(tpl.id, tpl.category, section, alreadyApplied),
    ];

    return {
      id: tpl.id,
      category: tpl.category,
      name: tpl.name,
      description: tpl.description,
      maxScore: tpl.maxScore,
      score,
      deductionReason,
      quotedEvidence,
      suggestions,
    };
  });

  const totalScore = criteria.reduce((sum, c) => sum + c.score, 0);
  const maxTotalScore = criteria.reduce((sum, c) => sum + c.maxScore, 0);

  return {
    id: makeId('grade'),
    gradedAt: nowIso(),
    totalScore,
    maxTotalScore,
    summaryFeedback:
      totalScore >= 85
        ? '심사 기준의 핵심 요건을 고르게 충족한 우수 초안입니다. 세부 수치의 최신 출처만 최종 점검하면 제출 가능한 수준입니다.'
        : totalScore >= 70
          ? '핵심 문제와 솔루션 방향은 명확하나, 빈칸 슬롯 보완 및 정량 KPI·수익성 근거를 보강하면 점수를 크게 끌어올릴 수 있습니다.'
          : '아이디어 개요는 확인되었으나 미입력 슬롯과 정량 근거 부족으로 감점이 발생했습니다. 아래 개선 제안 카드를 원클릭 반영해 보완해 보세요.',
    criteria,
  };
}

function buildSuggestionForCriterion(
  criterionId: string,
  category: PsstCategoryKey,
  section: PsstSectionDoc,
  alreadyApplied: boolean,
): ImprovementSuggestion {
  const id = `sug-${criterionId}`;
  switch (criterionId) {
    case 'crit-problem':
      return {
        id,
        criterionId,
        targetSection: category,
        title: '고객 손실 규모 정량화 및 세그먼트 집중도 보강',
        rationale:
          '문제의 심각성을 시간·비용 절감 지표와 1차 집중 타깃 조건으로 좁혀 심사 설득력을 높입니다.',
        expectedGain: 4,
        proposedBullets: [
          '핵심 세그먼트 집중 기준: 초기 진입 대상(월 매출 1,500만~5,000만 원 독립 매장)의 주간 관리 시간(평균 5.5시간) 및 폐기 비용 절감 기대치 명시',
        ],
        proposedSummaryNote:
          '핵심 타깃 고객의 정량적 손실 구조와 우선 진입 세그먼트 조건을 명확히 반영함.',
        applied: alreadyApplied,
      };
    case 'crit-solution':
      return {
        id,
        criterionId,
        targetSection: category,
        title: 'MVP 파일럿 검증 지표(PoC) 및 3개월 구현 마일스톤 추가',
        rationale:
          '심사위원이 가장 중시하는 실현가능성을 위해 1차 개발 범위와 현장 테스트 성공 기준을 구체화합니다.',
        expectedGain: 5,
        proposedBullets: [
          'MVP 검증 계획(협약 1~3개월): 파일럿 매장 10곳 대상 주간 예측 오차율 15% 이내 달성 및 재사용률 80% 검증 완료 후 정식 출시',
        ],
        proposedSummaryNote:
          '협약 초기 3개월 파일럿 실증(PoC)과 정량 합격 기준을 실현가능성 섹션에 추가함.',
        applied: alreadyApplied,
      };
    case 'crit-scaleup':
      return {
        id,
        criterionId,
        targetSection: category,
        title: '초기 고객 확보(GTM) 단가·회수기간(CAC/LTV) 및 예산 배분 구체화',
        rationale:
          '수익모델과 판로 전략이 실제 매출로 이어지는 단위 경제성(Unit Economics)과 사업비 집행 근거를 보강합니다.',
        expectedGain: 5,
        proposedBullets: [
          '초기 GTM 및 단위 경제성: 지역 소상공인 연합·POS 대리점 제휴를 통해 고객획득비용(CAC) 8만 원 이하, 예상 유지기간(18개월+) 기준 LTV/CAC 6배 이상 달성 목표',
          '정부지원금 집행 비중(예시안): MVP 핵심 개발 인건비·클라우드(55%), 파일럿 마케팅·제휴(25%), 데이터 연동·보안 검증(20%)',
        ],
        proposedSummaryNote:
          '제휴 기반 GTM 채널, CAC/LTV 목표, 정부지원금 배분 비중을 성장전략에 반영함.',
        applied: alreadyApplied,
      };
    case 'crit-team':
      return {
        id,
        criterionId,
        targetSection: category,
        title: '팀원별 책임 영역 및 부족 역량 보완 로드맵 명시',
        rationale:
          '단독 창업·소규모 팀이라도 기술·사업화·자문 역할을 표와 문장으로 명확히 분담해야 감점을 피할 수 있습니다.',
        expectedGain: 3,
        proposedBullets: [
          '팀 실행 체계 및 보완 계획: 대표자(서비스 기획·B2B 영업 총괄) + 핵심 개발 인력(풀스택/데이터 파이프라인) 체제 구축 및 협약 2개월 내 도메인 자문멘토 2인 위촉',
        ],
        proposedSummaryNote:
          '역할 분담 및 외부 자문·채용 보완 계획을 팀구성 섹션에 보강함.',
        applied: alreadyApplied,
      };
    default:
      return {
        id,
        criterionId,
        targetSection: category,
        title: '객관적 출처 인용 정리 및 미확인 추정치 구분 표기',
        rationale:
          '공신력 있는 통계 출처와 내부 추정 목표치를 명확히 분리해 사실 검수 신뢰도를 확보합니다.',
        expectedGain: 3,
        proposedBullets: [
          `근거 관리 원칙: ${section.code} 내 외부 통계는 출처 URL을 연동하고, 사업 목표 수치는 파일럿 실측 전까지 보수적 추정치로 관리`,
        ],
        proposedSummaryNote:
          '외부 통계 출처와 자체 추정치 구분 원칙을 반영해 근거 완결성을 강화함.',
        applied: alreadyApplied,
      };
  }
}

export function applyImprovementToDocumentLocally(
  doc: PsstDocument,
  suggestion: ImprovementSuggestion,
): PsstDocument {
  const targetKey = suggestion.targetSection;
  const targetSection = doc.sections[targetKey];

  // 대상 섹션만 수정하고, [사용자 입력 필요] 문구가 있던 항목은 보완된 내용으로 정리하되 다른 섹션은 보존한다.
  const cleanedBullets = targetSection.bullets.map((b) =>
    b.includes(MISSING_MARKER)
      ? `${b.split(':')[0]}: ${suggestion.proposedBullets[0]}`
      : b,
  );

  const appendedBullets = [...cleanedBullets];
  for (const proposed of suggestion.proposedBullets) {
    if (!appendedBullets.includes(proposed)) {
      appendedBullets.push(proposed);
    }
  }

  const updatedTableRows = targetSection.table.rows.map((row) => {
    if (row[1] === MISSING_MARKER) {
      return [
        row[0],
        suggestion.proposedBullets[0],
        'AI 개선 반영됨',
      ];
    }
    return row;
  });

  const updatedSection: PsstSectionDoc = {
    ...targetSection,
    summary: `${targetSection.summary} (${suggestion.proposedSummaryNote})`,
    bullets: appendedBullets,
    table: {
      ...targetSection.table,
      rows: updatedTableRows,
    },
    missingSlotLabels: targetSection.missingSlotLabels.slice(1),
  };

  return {
    ...doc,
    sections: {
      ...doc.sections,
      [targetKey]: updatedSection,
    },
  };
}

export function applySectionChatEditLocally(
  doc: PsstDocument,
  targetKey: PsstCategoryKey,
  instruction: string,
): PsstDocument {
  const targetSection = doc.sections[targetKey];
  const cleanInstruction = instruction.trim();

  const updatedSection: PsstSectionDoc = {
    ...targetSection,
    bullets: [
      ...targetSection.bullets,
      `사용자 요청 보강: ${cleanInstruction}`,
    ],
    table: {
      ...targetSection.table,
      rows: [
        ...targetSection.table.rows,
        ['추가 보강 사항', cleanInstruction, '채팅 수정 반영'],
      ],
    },
  };

  return {
    ...doc,
    sections: {
      ...doc.sections,
      [targetKey]: updatedSection,
    },
  };
}
