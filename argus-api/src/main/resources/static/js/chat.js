import { h, clear } from './dom.js';
import { api } from './api.js';

const CITE = /(\*\*[^*]+\*\*|`[^`]+`|\[(?:case|account|ring|policy)\s+[^\]]+\])/g;
const UUID = /[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}/i;

function inline(text) {
  return text.split(CITE).filter(Boolean).map(part => {
    if (part.startsWith('**') && part.endsWith('**')) return h('strong', {}, part.slice(2, -2));
    if (part.startsWith('`') && part.endsWith('`')) return h('code', {}, part.slice(1, -1));
    if (part.startsWith('[') && part.endsWith(']')) {
      const id = part.match(UUID);
      if (part.startsWith('[case') && id) return h('a', { class: 'cite', href: '#/cases/' + id[0] }, part.slice(1, -1));
      if (part.startsWith('[account')) {
        const acc = part.replace(/^\[account\s+/, '').replace(/\]$/, '');
        return h('a', { class: 'cite', href: '#/rings/' + encodeURIComponent(acc) }, part.slice(1, -1));
      }
      return h('span', { class: 'cite' }, part.slice(1, -1));
    }
    return part;
  });
}

// A small, safe markdown subset: paragraphs, bullet/numbered lists, headings as bold, **bold**, `code`, citations.
export function renderMarkdown(text) {
  const out = [];
  let list = null, para = [];
  const flushPara = () => { if (para.length) { out.push(h('p', {}, inline(para.join(' ')))); para = []; } };
  const flushList = () => { if (list) { out.push(list); list = null; } };
  for (const raw of String(text || '').split('\n')) {
    const line = raw.trimEnd();
    const bullet = line.match(/^\s*[-*•]\s+(.*)/), num = line.match(/^\s*\d+[.)]\s+(.*)/), head = line.match(/^#{1,4}\s+(.*)/);
    if (!line.trim()) { flushPara(); flushList(); continue; }
    if (bullet || num) {
      flushPara();
      const tag = bullet ? 'ul' : 'ol';
      if (!list || list.tagName.toLowerCase() !== tag) { flushList(); list = h(tag, {}); }
      list.append(h('li', {}, inline((bullet || num)[1])));
    } else if (head) { flushPara(); flushList(); out.push(h('p', {}, h('strong', {}, inline(head[1])))); }
    else { flushList(); para.push(line.trim()); }
  }
  flushPara(); flushList();
  return out;
}

function toolChip(t) {
  const arg = Object.values(t.input || {}).filter(v => typeof v !== 'object').map(v => String(v).slice(0, 24)).join(', ');
  return h('span', { class: 'chip' + (t.error ? ' err' : ''), title: JSON.stringify(t.input) }, t.name + (arg ? `(${arg})` : '') + (t.error ? ' ✕' : ''));
}

/** A chat panel. Optionally scoped to one case so the copilot knows what the analyst is looking at. */
export function chatPanel({ caseId = null, suggestions = [], tall = false, intro, placeholder = 'Ask about cases, rings or policy…' } = {}) {
  let conversationId = null, busy = false;
  const log = h('div', { class: 'chat-log', 'aria-live': 'polite' });
  const input = h('textarea', { rows: 1, placeholder, 'aria-label': 'Message to the copilot' });
  const send = h('button', { class: 'btn primary', type: 'submit' }, 'Send');
  const sugg = h('div', { class: 'suggest' }, suggestions.map(s => h('button', { type: 'button', onclick: () => ask(s) }, s)));

  if (intro) log.append(h('div', { class: 'msg bot' }, h('p', {}, intro)));

  function add(el) { log.append(el); log.scrollTop = log.scrollHeight; return el; }

  async function ask(text) {
    text = (text ?? input.value).trim();
    if (!text || busy) return;
    busy = true; send.disabled = true; input.value = '';
    sugg.hidden = true;
    add(h('div', { class: 'msg user' }, text));
    const started = Date.now();
    const pending = add(h('div', { class: 'msg bot thinking' }, h('span', { class: 'spinner' }), 'Looking into it…'));
    const tick = setInterval(() => { pending.lastChild.textContent = `Looking into it… ${Math.floor((Date.now() - started) / 1000)}s`; }, 1000);
    try {
      const r = await api('/copilot/chat', { method: 'POST', body: { message: text, conversationId, caseId } });
      conversationId = r.conversationId;
      const bubble = h('div', { class: 'msg bot' }, renderMarkdown(r.answer));
      if (r.outcome !== 'ANSWERED') bubble.append(h('p', { class: 'muted' }, r.outcome === 'TRUNCATED' ? '(stopped at the tool limit)' : '(the model declined)'));
      if (r.toolCalls?.length) {
        bubble.append(h('div', { class: 'tools' }, 'Looked at: ', r.toolCalls.map(toolChip),
          h('div', {}, `${r.model} · ${r.inputTokens.toLocaleString()} in / ${r.outputTokens.toLocaleString()} out tokens`)));
      }
      pending.replaceWith(bubble);
    } catch (e) {
      pending.replaceWith(h('div', { class: 'msg error' }, '⚠ ' + e.message));
    } finally {
      clearInterval(tick); busy = false; send.disabled = false; log.scrollTop = log.scrollHeight; input.focus();
    }
  }

  const form = h('form', { class: 'chat-form', onsubmit: e => { e.preventDefault(); ask(); } }, input, send);
  input.addEventListener('keydown', e => { if (e.key === 'Enter' && !e.shiftKey) { e.preventDefault(); ask(); } });
  return h('div', { class: 'chat' + (tall ? ' tall' : '') }, log, suggestions.length ? sugg : null, form);
}
