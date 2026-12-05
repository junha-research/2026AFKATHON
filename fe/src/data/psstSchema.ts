import type { PsstCategoryKey } from '../types/psst';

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

export const DEFAULT_EXAMPLE_IDEA = {
  title: '소상공인 매장 AI 식자재 발주·폐기 절감 플랫폼',
  prompt:
    '동네 소형 카페·음식점 사장님들이 매일 감으로 식자재를 발주하다가 재고가 남아 폐기하거나, 반대로 재료가 떨어져 주문을 놓치는 문제를 해결하고 싶습니다. POS 매출 데이터와 날씨·요일·주변 행사 데이터를 AI로 분석해 다음 날 적정 발주량을 추천하고, 인근 소상공인들의 물량을 묶어 공동 발주로 매입 원가까지 낮춰주는 SaaS 플랫폼을 만들고자 합니다.',
};
