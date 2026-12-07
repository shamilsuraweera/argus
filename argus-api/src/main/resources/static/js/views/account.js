import { h } from '../dom.js';
import { api } from '../api.js';
import { session, roleLabel } from '../auth.js';

export default function account(el) {
  const u = session.user;
  const cur = h('input', { type: 'password', autocomplete: 'current-password', required: true, 'aria-label': 'Current password' });
  const next = h('input', { type: 'password', autocomplete: 'new-password', required: true, minlength: 12, 'aria-label': 'New password' });
  const msg = h('span', { class: 'muted', role: 'status' });
  el.append(h('div', { class: 'page-head' }, h('div', {}, h('h1', {}, 'Your account'),
      h('p', { class: 'sub' }, `${u.displayName} · ${u.username} · `, h('span', { class: 'badge neutral' }, roleLabel(u.role))))),
    h('form', { class: 'card', style: 'max-width:420px', onsubmit: async e => {
      e.preventDefault(); msg.className = 'muted'; msg.textContent = 'Saving…';
      try { await api('/auth/password', { method: 'POST', body: { current: cur.value, next: next.value } }); cur.value = ''; next.value = ''; msg.textContent = 'Password changed.'; }
      catch (err) { msg.className = 'err-text'; msg.textContent = err.message; }
    } },
      h('div', { class: 'card-head' }, h('h2', {}, 'Change password')),
      h('div', { class: 'stack', style: 'gap:12px' },
        h('label', { class: 'field', style: 'display:block' }, 'Current password', cur),
        h('label', { class: 'field', style: 'display:block' }, 'New password (12 characters or more)', next),
        h('div', {}, h('button', { class: 'btn primary', type: 'submit' }, 'Change password'), ' ', msg))));
}
