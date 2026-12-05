import { z } from 'zod';
import { invalidAI, notConfigured, StageError } from './errors.mjs';

const ENDPOINT = 'https://openrouter.ai/api/v1/chat/completions';
const schemas = new WeakMap();

function responseFormat(schema, name) {
  let structural = schemas.get(schema);
  if (!structural) {
    const { $schema, ...body } = z.toJSONSchema(schema, { target: 'draft-7' });
    structural = body;
    schemas.set(schema, structural);
  }
  return { type: 'json_schema', json_schema: { name, strict: true, schema: structural } };
}

export function openRouterFromEnv(env = process.env) {
  const { OPENROUTER_API_KEY: key, OPENROUTER_MODEL: model, OPENROUTER_PROVIDER: pinnedProvider } = env;
  const gradeModel = env.OPENROUTER_GRADING_MODEL || model;

  async function complete({ schema, name, instructions, data, search, grade = false, maxTokens }) {
    const selected = grade ? gradeModel : model;
    if (!key || !selected) throw notConfigured();
    const provider = { require_parameters: true };
    if (pinnedProvider) {
      provider.order = [pinnedProvider];
      provider.allow_fallbacks = false;
    }
    const signal = AbortSignal.timeout(24_000);
    let completion;
    try {
      const res = await fetch(ENDPOINT, {
        method: 'POST', signal,
        headers: { Authorization: `Bearer ${key}`, 'Content-Type': 'application/json' },
        body: JSON.stringify({
          model: selected, stream: false, provider, temperature: 0, max_tokens: maxTokens,
          response_format: responseFormat(schema, name),
          messages: [{ role: 'system', content: instructions }, { role: 'user', content: JSON.stringify(data) }],
          ...(search && { plugins: [{ id: 'web', engine: 'exa', max_results: 4, ...(search.domains.length && { include_domains: search.domains }) }] }),
        }),
      });
      if (!res.ok) {
        await res.body?.cancel();
        if (res.status === 401 || res.status === 403 || res.status === 402) throw notConfigured();
        if (res.status === 429) throw new StageError('provider_busy', 'AI 요청 한도에 도달했습니다. 잠시 후 다시 시도해 주세요.', 503, true);
        throw new StageError('provider_error', 'AI 서비스에 연결하지 못했습니다. 다시 시도해 주세요.', 502, true);
      }
      completion = await res.json();
    } catch (cause) {
      if (cause instanceof StageError) throw cause;
      if (signal.aborted) throw new StageError('timeout', 'AI 응답 시간이 초과되었습니다. 다시 시도해 주세요.', 504, true);
      throw new StageError('provider_error', 'AI 서비스에 연결하지 못했습니다. 다시 시도해 주세요.', 502, true);
    }
    const choice = completion?.choices?.[0];
    const message = choice?.message;
    if (choice?.finish_reason !== 'stop' || typeof message?.content !== 'string' || message.refusal) throw invalidAI();
    let value;
    try {
      value = schema.parse(JSON.parse(message.content));
    } catch (cause) {
      throw invalidAI(cause);
    }
    return {
      value, annotations: Array.isArray(message.annotations) ? message.annotations : [], usage: completion.usage,
      scorer: grade ? JSON.stringify([completion.model ?? selected, completion.provider ?? pinnedProvider ?? null, 'score-v1']) : null,
    };
  }

  return { complete, configured: Boolean(key && model) };
}
