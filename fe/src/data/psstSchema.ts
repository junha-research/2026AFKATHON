import type { PsstCategoryKey, PsstSlot } from '../types/psst';

export interface CategoryMeta {
  key: PsstCategoryKey;
  code: string;
  title: string;
  englishTitle: string;
  shortLabel: string;
  accentDesc: string;
}

export const PSST_CATEGORIES: Record<PsstCategoryKey, CategoryMeta> = {
  P: {
    key: 'P',
    code: '1. 문제인식 (Problem)',
    title: '문제인식',
    englishTitle: 'Problem',
    shortLabel: 'P · 문제인식',
    accentDesc: '타깃 고객의 현장 페인포인트, 시장 규모(TAM/SAM/SOM), 기존 대안의 한계',
  },
  S1: {
    key: 'S1',
    code: '2. 실현가능성 (Solution)',
    title: '실현가능성',
    englishTitle: 'Solution',
    shortLabel: 'S1 · 실현가능성',
    accentDesc: '핵심 해결 메커니즘, 경쟁 대비 차별성, MVP 구현 및 검증 계획',
  },
  S2: {
    key: 'S2',
    code: '3. 성장전략 (Scale-up)',
    title: '성장전략',
    englishTitle: 'Scale-up',
    shortLabel: 'S2 · 성장전략',
    accentDesc: '수익모델(BM), 초기 고객 확보(GTM), 정부지원금 집행 및 마일스톤',
  },
  T: {
    key: 'T',
    code: '4. 팀구성 (Team)',
    title: '팀구성',
    englishTitle: 'Team',
    shortLabel: 'T · 팀구성',
    accentDesc: '대표자·팀원 전문성 및 역할 분담, 외부 협력·보완 채용 계획',
  },
};

export const PSST_CATEGORY_ORDER: PsstCategoryKey[] = ['P', 'S1', 'S2', 'T'];

/**
 * 4R 사업계획서 구조에서 추상화한 PSST 슬롯 템플릿.
 * 원문 고유 사업 내용·개인정보 없이 구조적 슬롯 정의만 포함한다.
 */
export const PSST_SLOT_TEMPLATES: Array<
  Pick<
    PsstSlot,
    'id' | 'category' | 'label' | 'description' | 'questionPrompt' | 'researchQuery'
  > & { defaultKind: 'question' | 'research' }
> = [
  {
    id: 'p-pain',
    category: 'P',
    label: '핵심 고객 문제 및 현장 페인포인트',
    description: '누가, 어떤 상황에서, 어느 정도의 비용·시간 손실을 겪고 있는지 정량적으로 정의',
    questionPrompt:
      '이 문제를 가장 크게 겪는 핵심 타깃 고객은 누구이며, 기존 방식 때문에 매주/매월 겪는 구체적인 손실(시간·비용·불편)은 무엇인가요?',
    defaultKind: 'question',
  },
  {
    id: 'p-market',
    category: 'P',
    label: '목표 시장 규모 (TAM·SAM·SOM) 및 정책 동향',
    description: '국내외 전체 시장, 유효 시장, 초기 3년 내 점유 목표 시장과 공신력 있는 통계 출처',
    researchQuery: '국내 타깃 시장 규모 통계 및 정부 지원 정책 동향',
    defaultKind: 'research',
  },
  {
    id: 'p-timing',
    category: 'P',
    label: '기존 대안의 한계 및 진입 시점(Why Now)',
    description: '기존 솔루션이 문제를 풀지 못하는 구조적 이유와 지금이 적기인 환경 변화',
    questionPrompt:
      '현재 고객들이 대신 쓰고 있는 방법(엑셀, 수기, 기존 서비스 등)의 가장 치명적인 한계는 무엇인가요?',
    defaultKind: 'question',
  },
  {
    id: 's1-core',
    category: 'S1',
    label: '핵심 솔루션 구조 및 작동 방식',
    description: '문제를 해결하는 제품·서비스의 핵심 기능과 고객 사용 흐름',
    questionPrompt:
      '고객이 서비스를 처음 접해서 핵심 가치를 체감하기까지 가장 중요한 2~3단계 기능은 무엇인가요?',
    defaultKind: 'question',
  },
  {
    id: 's1-diff',
    category: 'S1',
    label: '경쟁 서비스 비교 및 핵심 차별성',
    description: '유사 서비스 대비 기술·데이터·도입 비용·사용성 측면의 비교 우위',
    researchQuery: '국내외 주요 경쟁 서비스 현황 및 단가·기능 비교',
    defaultKind: 'research',
  },
  {
    id: 's1-mvp',
    category: 'S1',
    label: 'MVP 개발 범위 및 실증(PoC) 계획',
    description: '협약 기간 내 구현할 최소기능제품 범위와 초기 고객 파일럿 검증 지표',
    questionPrompt:
      '현재까지 제작된 프로토타입/인터뷰 현황이 있다면 알려주세요. 협약 기간 첫 3개월 안에 어떤 MVP를 검증할 계획인가요?',
    defaultKind: 'question',
  },
  {
    id: 's2-bm',
    category: 'S2',
    label: '수익 모델 (BM) 및 단가 구조',
    description: '과금 방식(구독·수수료·라이선스), 예상 객단가(ARPU), 손익분기 목표',
    questionPrompt:
      '구체적인 과금 모델(예: 월 구독료, 거래 수수료 등)과 예상 월 단가는 얼마로 설정하고 계신가요?',
    defaultKind: 'question',
  },
  {
    id: 's2-gtm',
    category: 'S2',
    label: '초기 고객 확보(GTM) 및 유통 채널',
    description: '첫 10~100개 유료 고객 확보 경로, 지자체·협회 등 B2B/B2G 연계 전략',
    questionPrompt:
      '초기 고객 30곳을 가장 빠르게 확보할 수 있는 영업·마케팅 채널이나 제휴처가 있다면 알려주세요.',
    defaultKind: 'question',
  },
  {
    id: 's2-fund',
    category: 'S2',
    label: '정부지원금 집행 및 마일스톤 계획',
    description: '외주·인건비·마케팅 등 항목별 예산 배분과 협약 기간 내 핵심 KPI',
    questionPrompt:
      '정부지원금을 받는다면 개발비(인건비/외주), 마케팅비, 시험·인증비 중 어디에 가장 우선 투자할 계획인가요?',
    defaultKind: 'question',
  },
  {
    id: 't-founder',
    category: 'T',
    label: '대표자 및 핵심 팀원 역량·역할 분담',
    description: '문제 영역 관련 도메인 경험, 기술·사업화 역량 및 팀 내 역할',
    questionPrompt:
      '대표자 본인의 핵심 경력(개발/기획/영업/도메인 경험)과 함께하는 팀원(또는 채용 예정 인력) 구성을 알려주세요.',
    defaultKind: 'question',
  },
  {
    id: 't-network',
    category: 'T',
    label: '외부 전문가·멘토링 및 역량 보완 계획',
    description: '부족한 역량을 보완할 자문단, 산학협력, 추가 채용 일정',
    questionPrompt:
      '현재 팀에서 보완이 필요한 역량(예: AI 엔지니어링, B2B 영업, 법률·특허)은 어떻게 채울 계획인가요?',
    defaultKind: 'question',
  },
];

export interface RubricCriterionTemplate {
  id: string;
  category: PsstCategoryKey;
  name: string;
  description: string;
  maxScore: number;
}

/**
 * 강원창경(강원창조경제혁신센터) 심사 채점표에서 추상화한 평가 기준 스키마.
 * 원문 문구·비공개 메타데이터 없이 평가 항목·배점·진단 관점만 정의한다.
 */
export const KANGWON_RUBRIC_CRITERIA: RubricCriterionTemplate[] = [
  {
    id: 'crit-problem',
    category: 'P',
    name: '문제인식의 명확성 및 시장성',
    description: '현장 페인포인트의 구체성, 타깃 고객 정의, 목표 시장 규모(TAM/SAM/SOM)의 논리적 타당성',
    maxScore: 25,
  },
  {
    id: 'crit-solution',
    category: 'S1',
    name: '실현가능성 및 기술·서비스 차별성',
    description: '핵심 솔루션의 구체적 구현 방안, 기존 대안·경쟁사 대비 명확한 우위와 MVP 검증 계획',
    maxScore: 25,
  },
  {
    id: 'crit-scaleup',
    category: 'S2',
    name: '성장전략 및 수익모델(BM) 구체성',
    description: '지속 가능한 과금 구조, 초기 고객 확보(GTM) 실행력, 사업화 로드맵의 현실성',
    maxScore: 25,
  },
  {
    id: 'crit-team',
    category: 'T',
    name: '팀 역량 및 실행 적합성',
    description: '대표자와 팀원의 도메인·기술 보유 역량, 역할 분담 및 부족 역량 보완 계획',
    maxScore: 15,
  },
  {
    id: 'crit-evidence',
    category: 'P',
    name: '근거 신뢰성 및 사업비 논리 완결성',
    description: '객관적 통계·출처 기반 서술, 미검증 추정치 배제, 정부지원금 집행 및 KPI 연계성',
    maxScore: 10,
  },
];

export const DEFAULT_EXAMPLE_IDEA = {
  title: '소상공인 매장 AI 식자재 발주·폐기 절감 플랫폼',
  prompt:
    '동네 소형 카페·음식점 사장님들이 매일 감으로 식자재를 발주하다가 재고가 남아 폐기하거나, 반대로 재료가 떨어져 주문을 놓치는 문제를 해결하고 싶습니다. POS 매출 데이터와 날씨·요일·주변 행사 데이터를 AI로 분석해 다음 날 적정 발주량을 추천하고, 인근 소상공인들의 물량을 묶어 공동 발주로 매입 원가까지 낮춰주는 SaaS 플랫폼을 만들고자 합니다.',
};
