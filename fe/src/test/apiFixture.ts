import { expect, vi } from 'vitest';
import type { ApiConfig, ApiDocument, ApiDraftSource, ApiEvidence, ApiGrade, ApiSection, ApiSectionId } from '../types/psstApi';

export const evidence: ApiEvidence = {
  id: 'fe3a1a95-465c-4947-93b2-b43c389cb51d', slotId: 'P-1-2',
  url: 'https://statistics.example.org/report', title: '시험 통계 자료', proof: 'A'.repeat(43),
  quote: '2025년 대한민국의 조사 대상 식당은 총 5,123곳으로 집계되었습니다.',
};
export const config: ApiConfig = { slots: { version: 'test-slots', slots: [
  { id: 'P-1-2', sectionId: 'problem', label: '목표시장 현황', completeWhen: '시장 근거', research: { hint: '시장 통계' } },
  { id: 'S1-2-1', sectionId: 'solution', label: '제품 기능', completeWhen: '기능 정의', research: null },
  { id: 'S2-3-1', sectionId: 'scaleUp', label: '성장 계획', completeWhen: '성장 전략', research: null },
  { id: 'T-4-1', sectionId: 'team', label: '팀의 역량', completeWhen: '팀의 역할', research: null },
] } };
const initial: ApiDraftSource = { slotsVersion: 'test-slots', evidence: [], slots: [
  { id: 'P-1-2', value: null, question: null },
  { id: 'S1-2-1', value: null, question: '제품의 주요 기능은 무엇인가요?' },
  { id: 'S2-3-1', value: null, question: '초기 고객 확보 방법은 무엇인가요?' },
  { id: 'T-4-1', value: null, question: '팀원의 관련 경험은 무엇인가요?' },
] };
const revision = (n: number) => `fe3a1a95-465c-4947-93b2-b43c389cb5${String(n).padStart(2, '0')}`;
export const section = (id: ApiSectionId, value: string): ApiSection => ({ id, blocks: [{ style: 'bullet', parts: [{ kind: 'text', value }] }] });
export const sourceProblem = '식당의 재고 기록을 개선하는 방안을 제안합니다.';
export const revisedProblem = '매장 마감 후 재고를 기록하는 업무에 초점을 맞춥니다.';
export const editedTeam = '운영 점검과 제품 개발을 분담하는 계획입니다.';

export function draftDocument(source: ApiDraftSource = initial): ApiDocument {
  return { ...source, revision: revision(1), sections: [
    section('problem', sourceProblem), section('solution', '재고 기록 도구를 제안합니다.'),
    section('scaleUp', '초기 고객에게 서비스를 알릴 계획입니다.'), section('team', '팀의 역할을 정리할 필요가 있습니다.'),
  ] };
}

export function installApiFixture({ rateLimitFirst = false, noEvidenceFirst = false } = {}) {
  let attempt = 0;
  let searchCount = 0;
  let draftRevision = 1;
  let expectedProblem: ApiSection | undefined;
  const fetcher = vi.fn(async (url: string, init?: RequestInit) => {
    const input = init?.body ? JSON.parse(String(init.body)) : null;
    switch (url) {
      case '/api/psst/config': return Response.json(config);
      case '/api/psst/analyze':
        if (++attempt === 1 && rateLimitFirst) {
          return Response.json({ error: { message: '요청 한도에 도달했습니다.', retryable: true } }, { status: 429 });
        }
        return Response.json(initial);
      case '/api/psst/research':
        expect(input).toEqual({ slotId: 'P-1-2', topic: expect.any(String) });
        return ++searchCount === 1 && noEvidenceFirst
          ? Response.json({ status: 'needs_input', message: '[사용자 입력 필요]' })
          : Response.json({ status: 'found', evidence: [evidence] });
      case '/api/psst/draft': {
        expect(input.slots).toContainEqual({ id: 'P-1-2', value: { kind: 'research', evidenceIds: [evidence.id] }, question: null });
        expect(input.evidence).toEqual([evidence]);
        return Response.json({ document: draftDocument(input) });
      }
      case '/api/psst/grade': {
        const document: ApiDocument = input.document;
        const before = document.revision === revision(1);
        if (!before) expect(document.sections[0]).toEqual(expectedProblem);
        const points = before ? 8 : 6;
        const grade: ApiGrade = { revision: document.revision, rubricVersion: 'test-rubric', scorer: 'test-scorer', total: points, maxTotal: 10,
          criteria: [{ id: 'E-01', label: '고객 정의 기준', points, maxPoints: 10, deduction: {
            sectionId: 'problem', quote: before ? sourceProblem : revisedProblem, missingSlotId: null,
            reason: '고객 맥락이 부족합니다.', suggestion: '고객의 업무 상황을 구체화하세요.',
          } }],
        };
        return Response.json({ grade });
      }
      case '/api/psst/revise': {
        const document: ApiDocument = input.document;
        const revised = input.sectionId === 'team' ? section('team', editedTeam) : section('problem', revisedProblem);
        if (revised.id === 'problem') expectedProblem = revised;
        return Response.json({ baseRevision: document.revision, revision: revision(++draftRevision), section: revised });
      }
      default: throw new Error(`Unexpected API request ${url}`);
    }
  });
  vi.stubGlobal('fetch', fetcher);
  return fetcher;
}
