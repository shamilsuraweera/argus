import { h, clear, empty, errorBox, loading } from '../dom.js';
import { api } from '../api.js';
import { can } from '../auth.js';

export default function policies(el) {
  const results = h('div', {});
  const q = h('input', { type: 'search', placeholder: 'Ask in plain language, e.g. what do we do when accounts share a device?', style: 'flex:1;min-width:260px', 'aria-label': 'Search policies' });
  const docs = h('div', {}, loading());
  const title = h('input', { placeholder: 'Policy title', 'aria-label': 'Policy title' });
  const content = h('textarea', { rows: 5, placeholder: 'Policy text. Separate paragraphs with a blank line.', 'aria-label': 'Policy text' });
  const addMsg = h('span', { class: 'muted', role: 'status' });

  async function search(e) {
    e?.preventDefault();
    if (!q.value.trim()) return;
    clear(results).append(loading('Searching'));
    try {
      const hits = await api('/policies/search?limit=4&q=' + encodeURIComponent(q.value));
      clear(results).append(hits.length ? h('div', { class: 'stack' }, hits.map(x => h('div', { class: 'card' },
        h('div', { class: 'card-head' }, h('h3', { style: 'margin:0' }, x.title, h('span', { class: 'muted' }, ` · passage ${x.chunkNo}`)), h('span', { class: 'badge neutral' }, Math.round(x.similarity * 100) + '% match')),
        h('p', { style: 'margin:0' }, x.content)))) : empty('No policies yet.'));
    } catch (err) { clear(results).append(errorBox(err)); }
  }

  async function loadDocs() {
    try {
      const list = await api('/policies');
      clear(docs).append(list.length ? h('table', {}, h('thead', {}, h('tr', {}, h('th', {}, 'Policy'), h('th', { class: 'num' }, 'Passages'), h('th', {}, ''))),
        h('tbody', {}, list.map(d => h('tr', {}, h('td', {}, d.title), h('td', { class: 'num' }, d.chunks),
          h('td', { style: 'text-align:right' }, !can('MANAGER') ? null : h('button', { class: 'btn ghost danger', type: 'button', onclick: async () => {
            if (!confirm(`Delete "${d.title}"?`)) return;
            try { await api('/policies/' + d.id, { method: 'DELETE' }); loadDocs(); } catch (err) { alert(err.message); }
          } }, 'Delete')))))) : empty('No policy documents.'));
    } catch (e) { clear(docs).append(errorBox(e)); }
  }

  async function add(e) {
    e.preventDefault();
    addMsg.className = 'muted'; addMsg.textContent = 'Adding and embedding…';
    try {
      await api('/policies', { method: 'POST', body: { title: title.value, content: content.value } });
      title.value = ''; content.value = ''; addMsg.textContent = 'Added.';
      loadDocs();
    } catch (err) { addMsg.className = 'err-text'; addMsg.textContent = err.message; }
  }

  el.append(h('div', { class: 'page-head' }, h('div', {}, h('h1', {}, 'Policies'), h('p', { class: 'sub' }, 'Search compliance policy by meaning, not keywords. Passages are embedded and ranked in Oracle.'))),
    h('div', { class: 'stack' },
      h('form', { class: 'toolbar', onsubmit: search, style: 'margin:0' }, q, h('button', { class: 'btn primary', type: 'submit' }, 'Search')),
      results,
      h('div', { class: 'grid cols-2' },
        h('div', { class: 'card' }, h('div', { class: 'card-head' }, h('h2', {}, 'Policy documents')), docs),
        !can('MANAGER') ? null : h('form', { class: 'card', onsubmit: add }, h('div', { class: 'card-head' }, h('h2', {}, 'Add a policy')),
          h('div', { class: 'stack', style: 'gap:10px' }, title, content, h('div', {}, h('button', { class: 'btn primary', type: 'submit' }, 'Add policy'), ' ', addMsg))))));
  loadDocs();
}
