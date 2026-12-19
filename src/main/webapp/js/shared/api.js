import { API_BASE } from '../../config.js';
import { state } from './state.js';
import { $ } from './ui.js';

export let passwordMin = 6;

export async function api(path, options = {}) {
  const requestedSession = state.session, view = state.pageRevision;
  const method = (options.method || 'GET').toUpperCase();
  const headers = Object.assign({ Accept: 'application/json' }, options.headers || {});
  if (options.body !== undefined) headers['Content-Type'] = 'application/json; charset=UTF-8';
  if (!['GET', 'HEAD', 'OPTIONS'].includes(method) && state.csrf) headers['X-CSRF-Token'] = state.csrf;
  if (options.ifMatch) headers['If-Match'] = options.ifMatch;

  const res = await fetch(`${API_BASE}${path}`, {
    method,
    headers,
    credentials: 'include',
    body: options.body !== undefined ? JSON.stringify(options.body) : undefined
  });
  const minimum = Number(res.headers.get('X-Password-Min-Length'));
  if (minimum > 0) {
    passwordMin = minimum;
    const demo = $('.demo-accounts');
    if (demo && minimum > 6) demo.remove();
    else if (demo) demo.hidden = false;
  }
  const text = res.status === 204 ? '' : await res.text();
  if (requestedSession && (state.session !== requestedSession || (method === 'GET' && view !== state.pageRevision))) {
    throw new DOMException('页面已切换','AbortError');
  }
  const etag = res.headers.get('ETag');
  if (etag) state.etag = etag;
  if (res.status === 204) return null;
  let data = null;
  try { data = text ? JSON.parse(text) : null; } catch { data = null; }
  if (!res.ok) {
    const msg = data?.error?.message || data?.message || `请求失败（HTTP ${res.status}）`;
    const err = new Error(msg);
    err.status = res.status;
    err.code = data?.error?.code;
    throw err;
  }
  return data;
}
