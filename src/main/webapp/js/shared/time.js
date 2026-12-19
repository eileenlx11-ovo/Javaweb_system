import { state } from './state.js';

const campusFormat = new Intl.DateTimeFormat('sv-SE', {
  timeZone: 'Asia/Shanghai',year:'numeric',month:'2-digit',day:'2-digit',hour:'2-digit',minute:'2-digit',hourCycle:'h23'
});
export const fmtTime = ms => ms ? campusFormat.format(new Date(Number(ms))) : '—';
// 一次选课可能在同一秒内触发多个请求。日志保留毫秒，方便与本地文件对照。
const logClock = new Intl.DateTimeFormat('en-GB', {
  timeZone:'Asia/Shanghai', hourCycle:'h23', hour:'2-digit', minute:'2-digit', second:'2-digit',
  fractionalSecondDigits:3
});
export const fmtLogTime = ms => ms ? fmtTime(ms).slice(0,10) + ' ' + logClock.format(Number(ms)) : '—';
export const toDatetimeLocal = ms => ms ? fmtTime(ms).replace(' ', 'T') : '';
export const campusMillis = value => Date.parse(value + ':00+08:00');
export const campusNow = () => Date.now() + (state.clockOffset || 0);
export function entryYear(term = state.portalData?.term) {
  const year = term?.name?.match(/(?:19|20)\d{2}/);
  if (year) return Number(year[0]);
  const [y,m] = fmtTime(term?.selectionStart || campusNow()).split('-').map(Number);
  return m < 9 ? y - 1 : y;
}

export function fmtCountdown(msLeft) {
  if (msLeft <= 0) return '即将开放';
  const sec = Math.ceil(msLeft / 1000);
  const d = Math.floor(sec / 86400);
  const h = Math.floor((sec % 86400) / 3600);
  const m = Math.floor((sec % 3600) / 60);
  const s = sec % 60;
  const pad = (n) => String(n).padStart(2, '0');
  return d > 0 ? `${d}天 ${pad(h)}:${pad(m)}:${pad(s)}` : `${pad(h)}:${pad(m)}:${pad(s)}`;
}
