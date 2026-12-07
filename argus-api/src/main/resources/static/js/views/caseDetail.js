import { h, clear, fmt, riskBadge, statusBadge, resolutionBadge, chips, empty, errorBox, loading } from '../dom.js';
import { api } from '../api.js';
import { ringGraph } from '../graph.js';
import { chatPanel } from '../chat.js';
import { sarCard } from './sarCard.js';
import { can } from '../auth.js';

export default function caseDetail(el, { id }) {
  const head = h('div', {}, loading());
  const graphCard = h('div', { class: 'card' }, h('div', { class: 'card-head' }, h('h2', {}, 'Ring connections')), loading());
  const alertsCard = h('div', { class: 'card' }, h('div', { class: 'card-head' }, h('h2', {}, 'Alerts')), loading());
  const similarCard = h('div', { class: 'card' }, h('div', { class: 'card-head' }, h('h2', {}, 'Similar past cases'), h('span', { class: 'hint' }, 'by meaning, from Oracle vector search')), loading('Comparing'));
  const copilot = h('div', { class: 'card' }, h('div', { class: 'card-head' }, h('h2', {}, 'Copilot'), h('span', { class: 'hint' }, 'knows this case')),
    !can('ANALYST') ? empty('The copilot is available to analysts and above.') : chatPanel({ caseId: id, placeholder: 'Ask about this case…', intro: 'Ask me about this case. I look things up in Argus and cite what I use.',
      suggestions: ['Why was this case flagged?', 'Is this account part of a ring?', 'Have we seen similar cases, and how did they end?', 'What does our policy say we should do?'] }));

  el.append(h('p', {}, h('a', { href: '#/cases' }, '← All cases')), head,
    h('div', { class: 'grid case-layout' }, h('div', { class: 'stack' }, graphCard, alertsCard, similarCard, sarCard(id)), h('div', { class: 'stack', style: 'position:sticky;top:72px' }, copilot)));

  let accountId = null;

  async function loadCase() {
    try {
      const d = await api('/cases/' + id);
      const c = d.fraudCase;
      const firstLoad = accountId === null;
      accountId = c.accountId;
      clear(head).append(header(c, loadCase));
      drawAlerts(d.alerts);
      if (firstLoad) { loadGraph(c.accountId); loadSimilar(); }
    } catch (e) { clear(head).append(errorBox(e)); }
  }

  function drawAlerts(alerts) {
    clear(alertsCard).append(h('div', { class: 'card-head' }, h('h2', {}, 'Alerts'), h('span', { class: 'hint' }, `${alerts.length} in this case`)),
      alerts.length ? h('table', {}, h('thead', {}, h('tr', {}, h('th', {}, 'Score'), h('th', {}, 'Why it fired'), h('th', {}, 'When'))),
        h('tbody', {}, alerts.map(a => h('tr', {}, h('td', {}, riskBadge(a.score)),
          h('td', {}, a.reasons.map(r => h('div', {}, h('span', { class: 'chip' }, r.rule), ' ', h('span', { class: 'muted' }, r.reason)))),
          h('td', { class: 'muted', title: fmt.time(a.createdAt) }, fmt.ago(a.createdAt)))))) : empty('No alerts.'));
  }

  async function loadGraph(account) {
    try {
      const view = await api('/rings/by-account/' + encodeURIComponent(account) + '/graph');
      clear(graphCard).append(h('div', { class: 'card-head' }, h('h2', {}, 'Ring connections'), h('a', { href: '#/rings/' + encodeURIComponent(account) }, 'Open full view →')),
        h('p', { class: 'sub', style: 'margin-bottom:10px' }, `${account} is linked to ${view.nodes.filter(n => n.type === 'account').length - 1} other accounts through a shared device or a loop of transfers.`),
        ringGraph(view, { focusAccount: account, onOpenCase: cid => { if (cid !== id) location.hash = '#/cases/' + cid; } }));
    } catch (e) {
      clear(graphCard).append(h('div', { class: 'card-head' }, h('h2', {}, 'Ring connections')),
        e.status === 404 ? empty('This account is not part of a detected ring.') : errorBox(e));
    }
  }

  async function loadSimilar() {
    try {
      const rows = await api(`/cases/${id}/similar?limit=5`);
      clear(similarCard).append(h('div', { class: 'card-head' }, h('h2', {}, 'Similar past cases'), h('span', { class: 'hint' }, 'by meaning, from Oracle vector search')),
        rows.length ? h('div', { class: 'similar' }, rows.map(r => h('div', { class: 'item', tabindex: 0, onclick: () => (location.hash = '#/cases/' + r.id), onkeydown: e => { if (e.key === 'Enter') location.hash = '#/cases/' + r.id; } },
          h('div', { class: 'top' }, h('strong', {}, r.accountId), h('span', {}, r.resolution ? resolutionBadge(r.resolution) : statusBadge(r.status))),
          h('div', { class: 'meter', title: 'Similarity' }, h('span', { style: `width:${Math.max(2, Math.round(r.similarity * 100))}%` })),
          h('div', { class: 'sum', style: 'margin-top:6px' }, `${Math.round(r.similarity * 100)}% similar · ${r.summary || ''}`)))) : empty('No other cases to compare with yet.'));
    } catch (e) { clear(similarCard).append(h('div', { class: 'card-head' }, h('h2', {}, 'Similar past cases')), errorBox(e)); }
  }

  loadCase();
}

function header(c, reload) {
  const statusSel = h('select', { 'aria-label': 'New status' }, ['OPEN', 'INVESTIGATING', 'ESCALATED', 'CLOSED'].map(s => h('option', { value: s, selected: s === c.status }, s.charAt(0) + s.slice(1).toLowerCase())));
  const resSel = h('select', { 'aria-label': 'Resolution' }, h('option', { value: '' }, 'Choose outcome…'), h('option', { value: 'CONFIRMED_FRAUD', selected: c.resolution === 'CONFIRMED_FRAUD' }, 'Confirmed fraud'), h('option', { value: 'FALSE_POSITIVE', selected: c.resolution === 'FALSE_POSITIVE' }, 'False positive'));
  const msg = h('span', { class: 'muted', role: 'status' });
  const apply = h('button', { class: 'btn primary', type: 'button' }, 'Update');
  const outcome = h('label', { class: 'field' }, 'Outcome', resSel);
  const sync = () => { outcome.hidden = statusSel.value !== 'CLOSED'; };
  statusSel.addEventListener('change', sync); sync();
  apply.addEventListener('click', async () => {
    if (statusSel.value === 'CLOSED' && !resSel.value) { msg.textContent = 'Choose an outcome to close the case.'; msg.className = 'err-text'; return; }
    apply.disabled = true; msg.className = 'muted'; msg.textContent = 'Saving…';
    try {
      await api(`/cases/${c.id}/status`, { method: 'PATCH', body: { status: statusSel.value, resolution: resSel.value || undefined } });
      reload();
    } catch (e) { msg.textContent = e.message; msg.className = 'err-text'; apply.disabled = false; }
  });
  return h('div', { class: 'page-head' },
    h('div', {}, h('h1', {}, c.title), h('p', { class: 'sub' }, riskBadge(c.maxScore), ' ', statusBadge(c.status, c.resolution), h('span', { class: 'muted' }, ` · ${c.alertCount} alerts · opened ${fmt.ago(c.openedAt)}`))),
    can('ANALYST') ? h('div', { class: 'toolbar', style: 'margin:0' }, h('label', { class: 'field' }, 'Status', statusSel), outcome, apply, msg) : null);
}
