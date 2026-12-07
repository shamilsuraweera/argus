import { h, clear, fmt, riskBadge, empty, errorBox, loading } from '../dom.js';
import { api } from '../api.js';
import { ringGraph } from '../graph.js';

export function ringList(el) {
  const list = h('div', {}, loading());
  el.append(h('div', { class: 'page-head' }, h('div', {}, h('h1', {}, 'Fraud rings'), h('p', { class: 'sub' }, 'Groups of accounts tied together by a device used by 3+ accounts, or by a loop of transfers. Found with Oracle SQL property graphs.'))), list);
  api('/rings').then(rings => {
    clear(list).append(rings.length ? h('div', { class: 'grid cols-2' }, rings.map(r => h('div', { class: 'card' },
      h('div', { class: 'card-head' }, h('h2', {}, `${r.size} linked accounts`), r.alertCount ? riskBadge(r.maxScore) : h('span', { class: 'badge neutral' }, 'No alerts')),
      h('dl', { class: 'kv' },
        h('dt', {}, 'Accounts'), h('dd', { class: 'mono' }, r.accounts.slice(0, 6).join(', ') + (r.accounts.length > 6 ? ` +${r.accounts.length - 6}` : '')),
        h('dt', {}, 'Shared devices'), h('dd', { class: 'mono' }, r.sharedDevices.join(', ') || 'none'),
        h('dt', {}, 'Transfer loops'), h('dd', {}, r.transferCycles.length),
        h('dt', {}, 'Alerts'), h('dd', {}, fmt.int(r.alertCount)),
        h('dt', {}, 'Active cases'), h('dd', {}, r.activeCaseIds.length)),
      h('p', { style: 'margin:12px 0 0' }, h('a', { href: '#/rings/' + encodeURIComponent(r.accounts[0]) }, 'View graph →'))))) : empty('No rings detected yet. Run the simulator to seed some.'));
  }).catch(e => clear(list).append(errorBox(e)));
}

export function ringDetail(el, { account }) {
  const body = h('div', {}, loading());
  el.append(h('p', {}, h('a', { href: '#/rings' }, '← All rings')), body);
  Promise.all([api('/rings/by-account/' + encodeURIComponent(account) + '/graph'), api('/rings/by-account/' + encodeURIComponent(account))]).then(([view, ring]) => {
    const nodes = view.nodes.filter(n => n.type === 'account').sort((a, b) => b.maxScore - a.maxScore);
    clear(body).append(h('div', { class: 'page-head' }, h('div', {}, h('h1', {}, `Ring of ${ring.size} accounts`), h('p', { class: 'sub' }, `Shared device${ring.sharedDevices.length === 1 ? '' : 's'}: ${ring.sharedDevices.join(', ') || 'none'} · ${ring.transferCycles.length} transfer loop${ring.transferCycles.length === 1 ? '' : 's'}`))),
      h('div', { class: 'grid cols-2' },
        h('div', { class: 'card' }, ringGraph(view, { focusAccount: account, onOpenCase: id => (location.hash = '#/cases/' + id) })),
        h('div', { class: 'card' }, h('div', { class: 'card-head' }, h('h2', {}, 'Accounts')),
          h('table', {}, h('thead', {}, h('tr', {}, h('th', {}, 'Account'), h('th', {}, 'Top risk'), h('th', { class: 'num' }, 'Alerts'), h('th', {}, 'Case'))),
            h('tbody', {}, nodes.map(n => h('tr', {}, h('td', { class: 'mono' }, n.id), h('td', {}, n.alertCount ? riskBadge(n.maxScore) : h('span', { class: 'muted' }, '–')), h('td', { class: 'num' }, n.alertCount),
              h('td', {}, n.caseId ? h('a', { href: '#/cases/' + n.caseId }, 'Open') : h('span', { class: 'muted' }, 'none')))))))));
  }).catch(e => clear(body).append(e.status === 404 ? empty('That account is not part of a detected ring.') : errorBox(e)));
}
