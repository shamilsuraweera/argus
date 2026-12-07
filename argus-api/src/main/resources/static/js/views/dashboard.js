import { h, clear, fmt, riskBadge, chips, empty, errorBox, loading, statusBadge } from '../dom.js';
import { api } from '../api.js';
import { barChart, columnChart, dataTable } from '../charts.js';

export default function dashboard(el) {
  const body = h('div', {}, loading());
  el.append(
    h('div', { class: 'page-head' }, h('div', {}, h('h1', {}, 'Dashboard'), h('p', { class: 'sub' }, 'Live view of transactions, alerts and cases. Refreshes every 10 seconds.'))),
    body);

  let last = '';
  async function load() {
    try {
      const [stats, cases, alerts] = await Promise.all([api('/stats'), api('/cases?limit=100'), api('/alerts?limit=8')]);
      const key = JSON.stringify([stats.transactions, stats.alerts, stats.casesByStatus, stats.rings, cases.map(c => [c.id, c.status, c.alertCount]), alerts.map(a => a.id)]);
      if (key === last) return;
      last = key;
      clear(body).append(render(stats, cases, alerts));
    } catch (e) { clear(body).append(errorBox(e)); last = ''; }
  }
  load();
  const timer = setInterval(load, 10000);
  return () => clearInterval(timer);
}

function tile(label, value, note) {
  return h('div', { class: 'card tile' }, h('div', { class: 'label' }, label), h('div', { class: 'value' }, value), note ? h('div', { class: 'note' }, note) : null);
}

function render(s, cases, alerts) {
  const by = s.casesByStatus;
  const active = by.OPEN + by.INVESTIGATING + by.ESCALATED;
  const statusData = Object.entries(by).map(([k, v]) => ({ label: k.charAt(0) + k.slice(1).toLowerCase(), value: v }));
  const scoreData = s.alertsByScore.map(b => ({ label: `${b.from}–${b.to}`, value: b.count, hint: 'Risk score band' }));
  const topCases = cases.filter(c => c.status !== 'CLOSED').slice(0, 6);

  return h('div', { class: 'stack' },
    h('div', { class: 'grid tiles', style: 'margin-bottom:0' },
      tile('Transactions scored', fmt.int(s.transactions)),
      tile('Flagged', fmt.int(s.flaggedTransactions), fmt.pct(s.flaggedTransactions, s.transactions) + ' of all transactions'),
      tile('Alerts raised', fmt.int(s.alerts)),
      tile('Active cases', fmt.int(active), `${fmt.int(by.CLOSED)} closed`),
      tile('Fraud rings', fmt.int(s.rings), 'shared device or transfer loop')),
    h('div', { class: 'grid cols-2' },
      h('div', { class: 'card' }, h('div', { class: 'card-head' }, h('h2', {}, 'Cases by status')),
        barChart(statusData, { unit: 'cases', label: 'Cases by status' }), dataTable('Cases by status', statusData, 'Cases')),
      h('div', { class: 'card' }, h('div', { class: 'card-head' }, h('h2', {}, 'Alerts by risk score'), h('span', { class: 'hint' }, 'Alerts start at score 40')),
        columnChart(scoreData, { unit: 'alerts', label: 'Alerts by risk score band' }), dataTable('Alerts by risk score band', scoreData, 'Alerts'))),
    h('div', { class: 'card' }, h('div', { class: 'card-head' }, h('h2', {}, 'Riskiest active cases'), h('a', { href: '#/cases' }, 'All cases →')),
      topCases.length ? h('table', {}, h('thead', {}, h('tr', {}, h('th', {}, 'Risk'), h('th', {}, 'Case'), h('th', {}, 'Status'), h('th', { class: 'num' }, 'Alerts'), h('th', {}, 'Opened'))),
        h('tbody', {}, topCases.map(c => h('tr', { class: 'click', tabindex: 0, onclick: () => (location.hash = '#/cases/' + c.id), onkeydown: e => { if (e.key === 'Enter') location.hash = '#/cases/' + c.id; } },
          h('td', {}, riskBadge(c.maxScore)), h('td', {}, c.title), h('td', {}, statusBadge(c.status, c.resolution)),
          h('td', { class: 'num' }, c.alertCount), h('td', { class: 'muted' }, fmt.ago(c.openedAt)))))) : empty('No active cases. Run the simulator to generate some.')),
    h('div', { class: 'card' }, h('div', { class: 'card-head' }, h('h2', {}, 'Latest alerts')),
      alerts.length ? h('table', {}, h('thead', {}, h('tr', {}, h('th', {}, 'Score'), h('th', {}, 'Account'), h('th', {}, 'Rules fired'), h('th', {}, 'When'))),
        h('tbody', {}, alerts.map(a => h('tr', {}, h('td', {}, riskBadge(a.score)), h('td', { class: 'mono' }, a.accountId), h('td', {}, chips(a.reasons)), h('td', { class: 'muted' }, fmt.ago(a.createdAt)))))) : empty('No alerts yet.')));
}
