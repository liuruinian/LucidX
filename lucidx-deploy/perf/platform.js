import http from 'k6/http';
import { check, sleep } from 'k6';
import { Rate, Trend, Counter } from 'k6/metrics';

const base = __ENV.LX_BFF;
if (!/^http:\/\/127\.0\.0\.1:\d+$/.test(base)) throw new Error('Only the isolated local stack is allowed');
const rateProbe = __ENV.LX_MODE === 'rate';
const failures = new Rate('business_failures');
const throttled = new Counter('rate_limited');
const accepted = new Counter('rate_accepted');
const stages = ['login', 'session', 'list', 'permission', 'audit', 'audit_burst', 'export'];
const trends = {};
for (const name of stages) trends[name] = new Trend('lx_' + name, true);

export const options = {
  noCookiesReset: true,
  vus: rateProbe ? 1 : Number(__ENV.LX_VUS),
  ...(rateProbe ? { iterations: 1 } : { duration: __ENV.LX_SECONDS + 's' }),
  batchPerHost: 12,
  maxRedirects: 0,
  summaryTrendStats: ['count', 'avg', 'p(50)', 'p(95)', 'p(99)', 'max'],
  thresholds: rateProbe
    ? { rate_accepted: ['count>0'], rate_limited: ['count>0'], business_failures: ['rate==0'] }
    : { business_failures: ['rate<0.001'], http_req_failed: ['rate<0.001'] },
};

let authenticated = false;

function record(name, response, ok) {
  const good = response.status === 200 && ok;
  trends[name].add(response.timings.duration);
  check(response, { [name]: () => good });
  failures.add(!good);
  if (!good && __ITER < 2) console.error(name, response.status, response.headers['Content-Type'] || 'no-type');
  return good;
}

function data(response) {
  if (response.status !== 200) return null;
  try {
    const body = response.json();
    return body.code === 0 ? body.data : null;
  } catch (_) {
    return null;
  }
}

function login(tenantCode) {
  const csrf = data(http.get(base + '/bff/auth/csrf'));
  if (!csrf) {
    failures.add(true);
    return false;
  }
  const response = http.post(base + '/bff/auth/login', JSON.stringify({
    tenantCode, username: 'admin', password: __ENV.LX_EPHEMERAL_PASSWORD,
  }), { headers: { 'Content-Type': 'application/json', 'X-CSRF-Token': csrf.csrfToken } });
  return record('login', response, data(response)?.profile?.tenantCode === tenantCode);
}

export default function () {
  const tenant = __VU % 5 === 0 ? 'quiet' : 'fixture';
  if (!authenticated || __ITER % 25 === 0) authenticated = login(tenant);
  if (!authenticated) {
    sleep(1);
    return;
  }
  const system = base + '/bff/api/system';
  if (rateProbe) {
    const expected = http.expectedStatuses(200, 429);
    const batch = Array.from({ length: 18 }, () => ({
      method: 'GET', url: system + '/role/page?pageNum=1&pageSize=1',
      params: { responseCallback: expected },
    }));
    for (const result of http.batch(batch)) {
      const ok = result.status === 200 && !!data(result);
      const limited = result.status === 429;
      accepted.add(ok ? 1 : 0);
      throttled.add(limited ? 1 : 0);
      failures.add(!ok && !limited);
    }
    return;
  }
  const session = http.get(base + '/bff/auth/session');
  record('session', session, data(session)?.profile?.tenantCode === tenant);
  for (const [name, path] of [
    ['list', '/role/page?pageNum=1&pageSize=25'],
    ['permission', '/user/page?pageNum=1&pageSize=50'],
    ['audit', '/audit/page?pageNum=' + (tenant === 'quiet' ? 90 : 850) + '&pageSize=50'],
  ]) {
    const result = http.get(system + path);
    const page = data(result);
    const scoped = name !== 'audit' || page?.records?.every(r => String(r.tenantId) === (tenant === 'quiet' ? '3' : '2'));
    record(name, result, !!page?.records?.length && scoped && typeof page.total === 'string');
  }
  if (__ITER % 4 === 0) {
    for (const response of http.batch(Array(3).fill(system + '/audit/export?operation=bench.burst'))) {
      record('audit_burst', response, /text\/csv/.test(response.headers['Content-Type']) && response.body.length > 300);
    }
    const csv = http.get(system + '/user/export?keyword=bench_');
    const hot = tenant === 'fixture';
    record('export', csv, /text\/csv/.test(csv.headers['Content-Type']) && csv.body.includes(hot ? 'hot' : 'cold')
      && !csv.body.includes(hot ? 'cold' : 'hot') && csv.body.length > (hot ? 50000 : 5000));
  }
  sleep(0.15);
}

export function handleSummary(data) {
  return { 'metrics.json': JSON.stringify({ metrics: data.metrics }) };
}
