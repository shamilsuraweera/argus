import { h, clear, fmt, errorBox } from '../dom.js';
import { api } from '../api.js';
import { can } from '../auth.js';

const LISTS = [
  ['suspiciousIndicators', 'Suspicious indicators'],
  ['recommendedActions', 'Recommended actions'],
  ['policyReferences', 'Policy references'],
  ['dataGaps', 'Data gaps'],
];

/** Suspicious Activity Report card: generate with Claude, edit, approve, download. */
export function sarCard(caseId) {
  const body = h('div', {});
  const card = h('div', { class: 'card' }, h('div', { class: 'card-head' }, h('h2', {}, 'Suspicious activity report'),
    h('span', { class: 'hint' }, 'AI draft, analyst approves')), body);
  let drafts = [];
  let selected = null;

  async function load(selectId) {
    try {
      drafts = await api(`/cases/${caseId}/sar`);
      selected = drafts.find(d => d.id === selectId) || drafts.find(d => d.id === selected) || drafts[0] || null;
      if (selected) selected = selected.id;
      draw();
    } catch (e) { clear(body).append(errorBox(e)); }
  }

  function generateButton(label) {
    const msg = h('span', { class: 'muted', role: 'status' });
    const btn = h('button', { class: 'btn primary', type: 'button' }, label);
    btn.addEventListener('click', async () => {
      btn.disabled = true; msg.className = 'muted'; msg.textContent = 'Drafting with Claude, this can take up to a minute…';
      try { const d = await api(`/cases/${caseId}/sar`, { method: 'POST' }); await load(d.id); }
      catch (e) { msg.className = 'err-text'; msg.textContent = e.message; btn.disabled = false; }
    });
    return h('div', { class: 'toolbar', style: 'margin:0' }, btn, msg);
  }

  function draw() {
    clear(body);
    if (!drafts.length) {
      body.append(h('p', { class: 'sub', style: 'margin-bottom:10px' }, 'Argus gathers the facts from the case, ring and policies. Claude writes the narrative from them. You review, edit and approve.'),
        can('ANALYST') ? generateButton('Draft a report') : h('p', { class: 'muted' }, 'No report has been drafted yet.'));
      return;
    }
    const d = drafts.find(x => x.id === selected);
    const versions = h('select', { 'aria-label': 'Report version' }, drafts.map(x => h('option', { value: x.id, selected: x.id === d.id }, `v${x.version} · ${x.status.toLowerCase()}`)));
    versions.addEventListener('change', () => { selected = versions.value; draw(); });
    const integrity = h('span', { class: 'muted', role: 'status' });
    api(`/sar/${d.id}/integrity`).then(r => {
      integrity.className = r.state === 'VERIFIED' ? 'badge low' : r.state === 'MODIFIED' ? 'badge high' : 'badge neutral';
      integrity.textContent = (r.state === 'VERIFIED' ? '✓ Matches audit log' : r.state === 'MODIFIED' ? '▲ Changed since logged' : '– Not in audit log');
      integrity.title = r.message;
    }, () => {});
    body.append(h('div', { class: 'toolbar', style: 'margin:0 0 12px' }, versions, statusBadge(d), integrity,
      h('a', { class: 'btn', href: `/api/sar/${d.id}/export`, download: '' }, 'Download .md')), editor(d), can('ANALYST') ? h('div', { style: 'margin-top:14px' }, generateButton('Draft a new version')) : null);
  }

  function statusBadge(d) {
    const approved = d.status === 'APPROVED';
    return h('span', {}, h('span', { class: 'badge ' + (approved ? 'low' : 'neutral') }, approved ? '✓ Approved' : '✎ Draft'),
      d.edited ? h('span', { class: 'chip', style: 'margin-left:6px' }, 'edited') : null);
  }

  function editor(d) {
    const locked = d.status === 'APPROVED' || !can('ANALYST');
    const c = d.content;
    const subject = h('input', { type: 'text', value: c.subject || '', disabled: locked, 'aria-label': 'Subject', style: 'width:100%' });
    const narrative = h('textarea', { rows: 8, disabled: locked, 'aria-label': 'Narrative', style: 'width:100%' }, c.narrative || '');
    const lists = LISTS.map(([key, title]) => [key, title, h('textarea', { rows: 3, disabled: locked, 'aria-label': title, style: 'width:100%' }, (c[key] || []).join('\n'))]);
    const msg = h('span', { class: 'muted', role: 'status' });
    const lines = t => t.value.split('\n').map(s => s.trim()).filter(Boolean);
    const content = () => Object.assign({ subject: subject.value.trim(), narrative: narrative.value.trim() }, ...lists.map(([k, , t]) => ({ [k]: lines(t) })));

    const factsBox = h('dl', { class: 'kv' },
      kv('Account', d.facts.accountId), kv('Transactions', fmt.int(d.facts.transactionCount)), kv('Alerts', fmt.int(d.facts.alertCount)),
      kv('Amount', Object.entries(d.facts.totalByCurrency || {}).map(([cur, v]) => `${fmt.money(v)} ${cur}`).join(', ') || 'n/a'),
      d.facts.ring ? kv('Ring', `${d.facts.ring.size} accounts, devices ${(d.facts.ring.sharedDevices || []).join(', ')}`) : null);

    const actions = [];
    if (!locked) {
      const save = h('button', { class: 'btn', type: 'button' }, 'Save edits');
      save.addEventListener('click', async () => {
        save.disabled = true; msg.className = 'muted'; msg.textContent = 'Saving…';
        try { await api(`/sar/${d.id}`, { method: 'PUT', body: content() }); await load(d.id); }
        catch (e) { msg.className = 'err-text'; msg.textContent = e.message; save.disabled = false; }
      });
      const approve = h('button', { class: 'btn primary', type: 'button' }, 'Approve and lock');
      approve.addEventListener('click', async () => {
        if (!confirm('Approve this report? It is signed with your name and can no longer be edited.')) return;
        approve.disabled = true; msg.className = 'muted'; msg.textContent = 'Approving…';
        try {
          await api(`/sar/${d.id}`, { method: 'PUT', body: content() });
          await api(`/sar/${d.id}/approve`, { method: 'POST' });
          await load(d.id);
        } catch (e) { msg.className = 'err-text'; msg.textContent = e.message; approve.disabled = false; }
      });
      actions.push(h('div', { class: 'toolbar', style: 'margin:12px 0 0' }, save, can('MANAGER') ? approve : null, msg));
      if (!can('MANAGER')) actions.push(h('p', { class: 'muted', style: 'margin-top:8px;font-size:.85rem' }, 'A manager signs off the report once you have saved your edits.'));
    } else if (d.status === 'APPROVED') {
      actions.push(h('p', { class: 'muted', style: 'margin-top:10px' }, `Approved by ${d.approvedBy} ${fmt.ago(d.approvedAt)}. Locked: draft a new version to change it.`));
    }
    return h('div', {}, factsBox,
      field('Subject', subject), field('Narrative', narrative), lists.map(([, title, t]) => field(title + ' (one per line)', t)), actions,
      h('p', { class: 'muted', style: 'margin-top:10px;font-size:.85rem' }, `Drafted by ${d.model}. AI-generated text can be wrong: check every statement against the evidence before filing.`));
  }

  load();
  return card;
}

function kv(k, v) { return v == null ? null : h('div', { style: 'display:flex;gap:8px' }, h('dt', { class: 'muted', style: 'min-width:100px' }, k), h('dd', { style: 'margin:0' }, v)); }
function field(label, input) { return h('label', { class: 'field', style: 'display:block;margin-top:12px' }, label, input); }
