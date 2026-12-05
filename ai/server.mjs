import { readFile } from 'node:fs/promises';
import { createServer } from 'node:http';
import { resolve } from 'node:path';
import { fileURLToPath } from 'node:url';
import { rubricConfig, slotConfig } from './contracts.mjs';
import { invalidInput, StageError } from './errors.mjs';
import { openRouterFromEnv } from './openrouter.mjs';
import { createWorkflow } from './workflow.mjs';

const prefix = '/api/psst/';
const stages = new Set(['analyze', 'research', 'draft', 'grade', 'revise']);
const maxBytes = 256 * 1024;

async function readJson(req) {
  if (req.headers['content-type']?.split(';', 1)[0].trim().toLowerCase() !== 'application/json') throw invalidInput();
  const tooLarge = () => new StageError('body_too_large', '요청 데이터가 너무 큽니다.', 413);
  if (Number(req.headers['content-length']) > maxBytes) throw tooLarge();
  const chunks = [];
  let size = 0;
  for await (const chunk of req.iterator({ destroyOnReturn: false })) {
    size += chunk.length;
    if (size > maxBytes) throw tooLarge();
    chunks.push(chunk);
  }
  try {
    return JSON.parse(Buffer.concat(chunks, size).toString('utf8'));
  } catch {
    throw invalidInput();
  }
}

function send(res, status, value) {
  res.writeHead(status, { 'Content-Type': 'application/json; charset=utf-8', 'Cache-Control': 'no-store', 'X-Content-Type-Options': 'nosniff' });
  res.end(JSON.stringify(value));
}

// Set getClientIp only when the deployment's proxy authenticates the client address.
export function createApiHandler(workflow, { perMinute = 24, getClientIp = (req) => req.socket.remoteAddress } = {}) {
  const counts = new Map();
  let windowStart = Date.now();
  return async (req, res) => {
    const path = req.url?.split('?', 1)[0] ?? '';
    const stage = path.startsWith(prefix) ? path.slice(prefix.length) : '';
    if (stage === 'config' && req.method === 'GET') return send(res, 200, workflow.config());
    if (!stages.has(stage)) return send(res, 404, { error: { code: 'not_found', message: '요청 경로를 찾을 수 없습니다.', retryable: false } });
    if (req.method !== 'POST') {
      res.setHeader('Allow', 'POST');
      return send(res, 405, { error: { code: 'method_not_allowed', message: '지원하지 않는 요청 방식입니다.', retryable: false } });
    }
    try {
      const now = Date.now();
      if (now - windowStart >= 60_000) {
        counts.clear();
        windowStart = now;
      }
      const ip = getClientIp(req) ?? 'unknown';
      const count = counts.get(ip) ?? 0;
      if (count >= perMinute) {
        res.setHeader('Retry-After', Math.ceil((windowStart + 60_000 - now) / 1000));
        throw new StageError('rate_limit', '요청 한도에 도달했습니다. 잠시 후 다시 시도해 주세요.', 429, true);
      }
      counts.set(ip, count + 1);
      return send(res, 200, await workflow[stage](await readJson(req)));
    } catch (error) {
      if (res.destroyed) return;
      req.resume();
      if (error instanceof StageError) {
        if (error.status === 413) res.setHeader('Connection', 'close');
        return send(res, error.status, { error: { code: error.code, message: error.message, retryable: error.retryable } });
      }
      console.error('Unexpected PSST API error');
      return send(res, 500, { error: { code: 'unexpected', message: '요청을 처리하지 못했습니다. 다시 시도해 주세요.', retryable: true } });
    }
  };
}

async function loadConfig(path, schema, name) {
  if (!path) return undefined;
  try {
    return schema.parse(JSON.parse(await readFile(path, 'utf8')));
  } catch {
    throw new Error(`${name}: cannot read or validate configured JSON.`);
  }
}

if (process.argv[1] && resolve(process.argv[1]) === fileURLToPath(import.meta.url)) {
  const [slots, rubric] = await Promise.all([
    loadConfig(process.env.PSST_SLOTS_PATH, slotConfig, 'PSST_SLOTS_PATH'),
    loadConfig(process.env.PSST_RUBRIC_PATH, rubricConfig, 'PSST_RUBRIC_PATH'),
  ]);
  const router = openRouterFromEnv();
  const evidenceSecret = process.env.PSST_EVIDENCE_SECRET || process.env.OPENROUTER_API_KEY;
  const workflow = createWorkflow({ router, slots, rubric, evidenceSecret });
  const server = createServer({ requestTimeout: 30_000 }, createApiHandler(workflow));
  const host = process.env.HOST || '127.0.0.1';
  const port = Number(process.env.PORT || 3000);
  server.listen(port, host, () => console.log(`PSST API listening at ${host}:${server.address().port}`));
}
