import { openRouterFromEnv } from './openrouter.mjs';
import { searchEvidence } from './research.mjs';

const router = openRouterFromEnv();
const start = performance.now();
let usage;
try {
  const result = await searchEvidence({ async complete(request) {
    const completion = await router.complete(request);
    usage = completion.usage;
    return completion;
  } }, 'koreanMarket', '한국 소상공인을 위한 매장 운영 도구의 잠재 고객 규모를 조사합니다.', {
    hint: '공식 통계에서 최근 연도의 전국 소상공인 사업체 수를 인용하세요.',
    domains: ['kosis.kr', 'kostat.go.kr', 'mods.go.kr', 'mss.go.kr'],
  });
  console.log(JSON.stringify({ elapsedMs: Math.round(performance.now() - start), usage, ...result }, null, 2));
  if (result.status !== 'found') process.exitCode = 1;
} catch (error) {
  console.error(error.code === 'not_configured' ? 'Set OPENROUTER_API_KEY and OPENROUTER_MODEL before running this check.' : 'Search check failed.');
  process.exitCode = 1;
}
