import { h, clear, fmt, empty, errorBox, loading } from '../dom.js';
import { api } from '../api.js';

const ACTIONS = ['LOGIN_OK', 'LOGIN_FAIL', 'LOGIN_LOCKED', 'LOGOUT', 'PASSWORD_CHANGED', 'USER_CREATED', 'USER_UPDATED',
  'CASE_STATUS_CHANGED', 'SAR_GENERATED', 'SAR_EDITED', 'SAR_APPROVED', 'COPILOT_QUESTION', 'POLICY_ADDED', 'POLICY_DELETED', 'VECTOR_INDEX_REBUILT'];

const BAD = new Set(['LOGIN_FAIL', 'LOGIN_LOCKED']);

/** Detail as short readable text: keeps scalar values, drops long fingerprints. */
function summary(detail) {
  if (!detail) return '';
  try {
    return Object.entries(JSON.parse(detail)).filter(([k]) => !/sha256|Id$/i.test(k) || k === 'caseId').map(([k, v]) => `${k}: ${Array.isArray(v) ? v.join(', ') : v}`).join(' · ');
  } catch { return detail; }
}

export default function audit(el) {
  const action = h('select', { 'aria-label': 'Action' }, h('option', { value: '' }, 'All actions'), ACTIONS.map(a => h('option', { value: a }, a)));
  const actor = h('input', { type: 'search', placeholder: 'Person', 'aria-label': 'Person', style: 'width:160px' });
  const body = h('tbody', {});
  const more = h('button', { class: 'btn', type: 'button', hidden: true }, 'Older entries');
  const status = h('div', {}, loading());
  const verifyOut = h('div', { style: 'margin-top:12px' });
  let lowest = null;

  async function load(reset) {
    if (reset) { clear(body); lowest = null; }
    try {
      const q = new URLSearchParams({ limit: 50 });
      if (action.value) q.set('action', action.value);
      if (actor.value.trim()) q.set('actor', actor.value.trim());
      if (lowest != null) q.set('before', lowest);
      const rows = await api('/audit?' + q);
      for (const e of rows) body.append(h('tr', {}, h('td', { class: 'num muted' }, e.seq), h('td', { class: 'muted', title: fmt.time(e.occurredAt) }, fmt.ago(e.occurredAt)),
        h('td', {}, e.actor || '—'), h('td', {}, h('span', { class: 'badge ' + (BAD.has(e.action) ? 'medium' : 'neutral') }, (BAD.has(e.action) ? '▲ ' : '') + e.action)),
        h('td', { class: 'muted' }, e.targetType ? `${e.targetType} ${e.targetId ? fmt.short(e.targetId) : ''}` : ''), h('td', { class: 'muted', style: 'max-width:360px;overflow-wrap:anywhere' }, summary(e.detail))));
      if (rows.length) lowest = rows[rows.length - 1].seq;
      more.hidden = rows.length < 50;
      if (!body.children.length) body.append(h('tr', {}, h('td', { colspan: 6 }, empty('No entries match.'))));
      clear(status).append(h('p', { class: 'muted', style: 'margin:0 0 12px' }, 'Entries are append-only and hash-chained. Oracle refuses any change to them, and Verify re-checks every link.'));
    } catch (e) { clear(status).append(errorBox(e)); }
  }

  async function verify() {
    clear(verifyOut).append(loading('Verifying the whole chain'));
    try {
      const v = await api('/audit/verify');
      const errors = v.problems.filter(p => p.severity === 'ERROR'), warns = v.problems.filter(p => p.severity !== 'ERROR');
      clear(verifyOut).append(
        h('div', { class: 'card', style: 'margin-bottom:0' },
          h('div', { class: 'card-head' }, h('h2', {}, v.ok ? '✓ Chain intact' : '▲ Tampering detected'), h('span', { class: 'hint' }, `checked ${fmt.ago(v.checkedAt)}`)),
          h('p', { style: 'margin:0 0 8px' }, `${fmt.int(v.entries)} entries checked (${v.firstSeq} to ${v.lastSeq}). Oracle verified ${v.oracleRowsVerified ?? 'no'} rows. Hashes are ${v.keyed ? 'keyed (HMAC)' : 'unkeyed (SHA-256): set ARGUS_AUDIT_KEY'}.`),
          errors.length ? h('ul', { class: 'err-text', style: 'margin:0 0 8px;padding-left:18px' }, errors.map(p => h('li', {}, p.seq ? `Entry ${p.seq}: ` : '', p.message))) : null,
          warns.length ? h('ul', { class: 'muted', style: 'margin:0;padding-left:18px' }, warns.map(p => h('li', {}, 'Note: ' + p.message))) : null));
    } catch (e) { clear(verifyOut).append(errorBox(e)); }
  }

  async function downloadAnchor() {
    try {
      const a = await api('/audit/anchor');
      const url = URL.createObjectURL(new Blob([JSON.stringify(a, null, 2)], { type: 'application/json' }));
      const link = h('a', { href: url, download: `argus-audit-anchor-${a.seq}.json` });
      document.body.append(link); link.click(); link.remove(); URL.revokeObjectURL(url);
    } catch (e) { clear(verifyOut).append(errorBox(e)); }
  }

  action.addEventListener('change', () => load(true));
  actor.addEventListener('change', () => load(true));
  more.addEventListener('click', () => load(false));

  el.append(h('div', { class: 'page-head' }, h('div', {}, h('h1', {}, 'Audit trail'), h('p', { class: 'sub' }, 'Who did what, tamper-evident.')),
      h('div', { class: 'toolbar', style: 'margin:0' }, h('button', { class: 'btn primary', type: 'button', onclick: verify }, 'Verify integrity'),
        h('button', { class: 'btn', type: 'button', onclick: downloadAnchor, title: 'Save the latest link of the chain somewhere outside the database' }, 'Download anchor'))),
    h('div', { class: 'stack' }, verifyOut, h('div', { class: 'card' },
      h('div', { class: 'toolbar', style: 'margin:0 0 12px' }, action, actor), status,
      h('table', {}, h('thead', {}, h('tr', {}, h('th', { class: 'num' }, '#'), h('th', {}, 'When'), h('th', {}, 'Who'), h('th', {}, 'Action'), h('th', {}, 'Target'), h('th', {}, 'Detail'))), body),
      h('div', { style: 'margin-top:12px' }, more))));
  load(true);
}
