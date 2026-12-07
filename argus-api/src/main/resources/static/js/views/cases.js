import { h, clear, fmt, riskBadge, statusBadge, empty, errorBox, loading } from '../dom.js';
import { api } from '../api.js';

export default function cases(el) {
  let all = [];
  const status = h('select', { 'aria-label': 'Filter by status', onchange: draw },
    h('option', { value: 'ACTIVE' }, 'Active (not closed)'), ...['OPEN', 'INVESTIGATING', 'ESCALATED', 'CLOSED'].map(s => h('option', { value: s }, s.charAt(0) + s.slice(1).toLowerCase())), h('option', { value: 'ALL' }, 'All'));
  const search = h('input', { type: 'search', placeholder: 'Filter by account…', 'aria-label': 'Filter by account', oninput: draw });
  const list = h('div', {}, loading());
  el.append(h('div', { class: 'page-head' }, h('div', {}, h('h1', {}, 'Cases'), h('p', { class: 'sub' }, 'Riskiest first. One case per account, grouping its high-risk alerts.'))),
    h('div', { class: 'card' }, h('div', { class: 'toolbar' }, status, search), list));

  function draw() {
    const q = search.value.trim().toLowerCase(), f = status.value;
    const rows = all.filter(c => (f === 'ALL' || (f === 'ACTIVE' ? c.status !== 'CLOSED' : c.status === f)) && (!q || (c.accountId || '').toLowerCase().includes(q)));
    clear(list).append(rows.length ? h('table', {}, h('thead', {}, h('tr', {}, h('th', {}, 'Risk'), h('th', {}, 'Case'), h('th', {}, 'Status'), h('th', { class: 'num' }, 'Alerts'), h('th', {}, 'Opened'))),
      h('tbody', {}, rows.map(c => h('tr', { class: 'click', tabindex: 0, onclick: () => (location.hash = '#/cases/' + c.id), onkeydown: e => { if (e.key === 'Enter') location.hash = '#/cases/' + c.id; } },
        h('td', {}, riskBadge(c.maxScore)), h('td', {}, c.title), h('td', {}, statusBadge(c.status, c.resolution)), h('td', { class: 'num' }, c.alertCount), h('td', { class: 'muted', title: fmt.time(c.openedAt) }, fmt.ago(c.openedAt)))))) : empty('No cases match.'));
  }
  api('/cases?limit=500').then(r => { all = r; draw(); }).catch(e => clear(list).append(errorBox(e)));
}
