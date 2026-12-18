#!/usr/bin/env node
// Replays docs/postman/order-management.postman_collection.json without newman: Node >= 18, no dependency.
// The `pm` API used by the collection scripts (test, expect/chai subset, response, collectionVariables) is emulated.
// Usage: node docs/recette/scripts/postman-runner.mjs [baseUrl=http://localhost:8081] [collectionPath]
import { readFileSync } from 'node:fs';
import { deepStrictEqual, strictEqual } from 'node:assert';
import { fileURLToPath } from 'node:url';
import { dirname, resolve } from 'node:path';

const here = dirname(fileURLToPath(import.meta.url));
const baseUrl = process.argv[2] ?? 'http://localhost:8081';
const path = process.argv[3] ?? resolve(here, '../../postman/order-management.postman_collection.json');
const collection = JSON.parse(readFileSync(path, 'utf8'));
const vars = Object.fromEntries((collection.variable ?? []).map(v => [v.key, v.value]));
vars.baseUrl = baseUrl;

// Minimal chai-like expect (only what the collection uses). Chain words are no-ops; `not` flips the assertion.
function expect(actual, negate = false) {
  const ok = (cond, msg) => { if (negate ? cond : !cond) throw new Error(negate ? `(negated) ${msg}` : msg); };
  const api = {
    eql: (e) => {
      let same = true;
      try { deepStrictEqual(actual, e); } catch { same = false; }
      ok(same, `${JSON.stringify(actual)} is not deeply equal to ${JSON.stringify(e)}`);
      return api;
    },
    match: (re) => { ok(re.test(actual), `${actual} does not match ${re}`); return api; },
    include: (s) => { ok(actual.includes(s), `${JSON.stringify(actual)} does not include ${s}`); return api; },
    property: (name, value) => {
      const has = actual !== null && typeof actual === 'object' && name in actual;
      ok(has, `missing property ${name}`);
      if (has && value !== undefined && !negate) deepStrictEqual(actual[name], value);
      return api;
    },
    keys: (...k) => { deepStrictEqual(Object.keys(actual).sort(), [...k].sort()); return api; },
    an: (type) => { ok(type === 'array' ? Array.isArray(actual) : typeof actual === type, `not ${type}`); return api; },
  };
  for (const w of ['to', 'be', 'have', 'that', 'is', 'all', 'and']) Object.defineProperty(api, w, { get: () => api });
  Object.defineProperty(api, 'not', { get: () => expect(actual, !negate) });
  Object.defineProperty(api, 'empty', { get: () => { ok(actual.length === 0, 'expected empty'); return api; } });
  return api;
}

let pass = 0, fail = 0;
const failures = [];

async function run(item, folder) {
  const req = item.request;
  const url = (typeof req.url === 'string' ? req.url : req.url.raw).replace(/\{\{(\w+)\}\}/g, (_, k) => vars[k] ?? '');
  const headers = Object.fromEntries((req.header ?? []).map(h => [h.key, h.value]));
  const res = await fetch(url, { method: req.method, headers, body: req.body?.raw });
  const text = await res.text();
  const response = {
    code: res.status,
    json: () => JSON.parse(text),
    headers: { get: (k) => res.headers.get(k) },
    to: { have: { status: (s) => strictEqual(res.status, s) } },
  };
  const pm = {
    response,
    expect: (v) => expect(v),
    collectionVariables: { get: (k) => vars[k], set: (k, v) => { vars[k] = v; } },
    test: (name, fn) => {
      try { fn(); pass++; console.log(`PASS  ${folder} / ${item.name} : ${name}`); }
      catch (e) { fail++; failures.push(`${folder} / ${item.name} : ${name} -- ${e.message}`);
                  console.log(`FAIL  ${folder} / ${item.name} : ${name} -- ${e.message}`); }
    },
  };
  for (const ev of item.event ?? []) {
    if (ev.listen !== 'test') continue;
    new Function('pm', ev.script.exec.join('\n'))(pm);
  }
}

async function walk(items, folder = '') {
  for (const it of items) {
    if (it.item) await walk(it.item, it.name);
    else await run(it, folder);
  }
}

await walk(collection.item);
console.log(`\nRESUME : ${pass + fail} assertions, ${pass} PASS, ${fail} FAIL`);
process.exit(fail ? 1 : 0);
