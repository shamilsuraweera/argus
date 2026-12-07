// Small DOM helpers. All dynamic text goes through text nodes, never innerHTML, so data can't inject markup.
export function h(tag, attrs, ...children) {
  const el = document.createElement(tag);
  for (const [k, v] of Object.entries(attrs || {})) {
    if (v == null || v === false) continue;
    if (k === 'class') el.className = v;
    else if (k.startsWith('on')) el.addEventListener(k.slice(2), v);
    else if (v === true) el.setAttribute(k, '');
    else el.setAttribute(k, v);
  }
  append(el, children);
  return el;
}

export function svg(tag, attrs, ...children) {
  const el = document.createElementNS('http://www.w3.org/2000/svg', tag);
  for (const [k, v] of Object.entries(attrs || {})) {
    if (v == null || v === false) continue;
    if (k.startsWith('on')) el.addEventListener(k.slice(2), v);
    else el.setAttribute(k, v);
  }
  append(el, children);
  return el;
}

function append(el, children) {
  for (const c of children.flat(Infinity)) {
    if (c == null || c === false) continue;
    el.append(c instanceof Node ? c : document.createTextNode(String(c)));
  }
}

export function clear(el) { while (el.firstChild) el.removeChild(el.firstChild); return el; }

export const fmt = {
  int: n => Number(n ?? 0).toLocaleString('en-US'),
  money: n => Number(n ?? 0).toLocaleString('en-US', { maximumFractionDigits: 0 }),
  pct: (a, b) => (b ? Math.round((a / b) * 100) + '%' : '0%'),
  short: id => (id || '').slice(0, 8),
  ago(iso) {
    if (!iso) return '';
    const s = Math.max(0, (Date.now() - new Date(iso).getTime()) / 1000);
    if (s < 60) return 'just now';
    if (s < 3600) return Math.floor(s / 60) + ' min ago';
    if (s < 86400) return Math.floor(s / 3600) + ' h ago';
    return Math.floor(s / 86400) + ' d ago';
  },
  time: iso => (iso ? new Date(iso).toLocaleString() : ''),
};

export function levelOf(score) { return score >= 70 ? 'high' : score >= 40 ? 'medium' : 'low'; }

// Risk always shows an icon and a word, so colour is never the only signal.
export function riskBadge(score) {
  const level = levelOf(score);
  const icon = { high: '▲', medium: '◆', low: '●' }[level];
  const word = { high: 'High', medium: 'Medium', low: 'Low' }[level];
  return h('span', { class: 'badge ' + level, title: 'Risk score ' + score }, icon, ' ', word, ' ', h('span', { class: 'mono' }, score));
}

export function statusBadge(status, resolution) {
  const label = status.charAt(0) + status.slice(1).toLowerCase();
  if (status === 'CLOSED' && resolution) return resolutionBadge(resolution, 'Closed · ');
  return h('span', { class: 'badge neutral' }, label);
}

export function resolutionBadge(resolution, prefix = '') {
  if (resolution === 'CONFIRMED_FRAUD') return h('span', { class: 'badge high' }, '▲ ', prefix, 'Confirmed fraud');
  if (resolution === 'FALSE_POSITIVE') return h('span', { class: 'badge low' }, '✓ ', prefix, 'False positive');
  return null;
}

export function chips(reasons) {
  return (reasons || []).map(r => h('span', { class: 'chip', title: r.reason }, r.rule));
}

export function empty(text) { return h('div', { class: 'empty' }, text); }
export function loading(text = 'Loading') { return h('div', { class: 'empty' }, h('span', { class: 'spinner' }), text); }
export function errorBox(e) { return h('div', { class: 'empty err-text' }, '⚠ ', e?.message || String(e)); }

// Shared tooltip: one element, positioned next to the pointer.
const tip = () => document.getElementById('tooltip');
export function showTip(event, lines) {
  const t = tip();
  clear(t);
  lines.forEach((l, i) => t.append(h('div', {}, i === 0 ? h('b', {}, l) : l)));
  t.hidden = false;
  const pad = 14, w = t.offsetWidth, hgt = t.offsetHeight;
  let x = event.clientX + pad, y = event.clientY + pad;
  if (x + w > window.innerWidth - 8) x = event.clientX - w - pad;
  if (y + hgt > window.innerHeight - 8) y = event.clientY - hgt - pad;
  t.style.left = Math.max(8, x) + 'px';
  t.style.top = Math.max(8, y) + 'px';
}
export function hideTip() { tip().hidden = true; }
