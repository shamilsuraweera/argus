import { h, clear, fmt, empty, errorBox, loading } from '../dom.js';
import { api } from '../api.js';
import { session, roleLabel } from '../auth.js';

const ROLES = ['VIEWER', 'ANALYST', 'MANAGER', 'ADMIN'];
const ROLE_HELP = {
  VIEWER: 'read cases, rings, policies and reports',
  ANALYST: 'plus update cases, use the copilot, draft and edit reports',
  MANAGER: 'plus approve reports and manage policies',
  ADMIN: 'plus manage users',
};

export default function users(el) {
  const list = h('div', {}, loading());
  const name = h('input', { required: true, 'aria-label': 'Username', placeholder: 'username', autocomplete: 'off' });
  const display = h('input', { required: true, 'aria-label': 'Display name', placeholder: 'Full name', autocomplete: 'off' });
  const role = h('select', { 'aria-label': 'Role' }, ROLES.map(r => h('option', { value: r, selected: r === 'ANALYST' }, roleLabel(r))));
  const pass = h('input', { type: 'password', required: true, minlength: 12, 'aria-label': 'Initial password', placeholder: 'Initial password (12+ characters)', autocomplete: 'new-password' });
  const msg = h('span', { class: 'muted', role: 'status' });

  async function load() {
    try {
      const rows = await api('/users');
      clear(list).append(h('table', {}, h('thead', {}, h('tr', {}, h('th', {}, 'User'), h('th', {}, 'Role'), h('th', {}, 'Status'), h('th', {}, 'Last sign-in'), h('th', {}, ''))),
        h('tbody', {}, rows.map(row))));
    } catch (e) { clear(list).append(errorBox(e)); }
  }

  function row(u) {
    const me = u.username === session.user.username;
    const sel = h('select', { 'aria-label': `Role for ${u.username}`, disabled: me }, ROLES.map(r => h('option', { value: r, selected: r === u.role }, roleLabel(r))));
    sel.addEventListener('change', () => change(u, { role: sel.value }));
    return h('tr', {}, h('td', {}, h('strong', {}, u.displayName), h('div', { class: 'muted' }, u.username, me ? ' (you)' : '')),
      h('td', {}, sel),
      h('td', {}, h('span', { class: 'badge ' + (u.enabled ? 'low' : 'neutral') }, u.enabled ? '✓ Active' : '⏸ Disabled')),
      h('td', { class: 'muted' }, u.lastLoginAt ? fmt.ago(u.lastLoginAt) : 'never'),
      h('td', { style: 'text-align:right;white-space:nowrap' },
        h('button', { class: 'btn ghost', type: 'button', onclick: () => { const p = prompt(`New password for ${u.username} (12+ characters):`); if (p) change(u, { password: p }, 'Password reset.'); } }, 'Reset password'),
        me ? null : h('button', { class: 'btn ghost' + (u.enabled ? ' danger' : ''), type: 'button', onclick: () => change(u, { enabled: !u.enabled }) }, u.enabled ? 'Disable' : 'Enable')));
  }

  async function change(u, body, done) {
    msg.className = 'muted'; msg.textContent = 'Saving…';
    try { await api('/users/' + u.id, { method: 'PATCH', body }); msg.textContent = done || 'Saved.'; } catch (e) { msg.className = 'err-text'; msg.textContent = e.message; }
    load();
  }

  el.append(h('div', { class: 'page-head' }, h('div', {}, h('h1', {}, 'Users'), h('p', { class: 'sub' }, 'Who can sign in, and what they may do. Changes apply on their next request.'))),
    h('div', { class: 'stack' },
      h('div', { class: 'stack' },
        h('div', { class: 'card' }, h('div', { class: 'card-head' }, h('h2', {}, 'People'), msg), list),
        h('form', { class: 'card', onsubmit: async e => {
          e.preventDefault(); msg.className = 'muted'; msg.textContent = 'Creating…';
          try { await api('/users', { method: 'POST', body: { username: name.value, displayName: display.value, role: role.value, password: pass.value } });
            name.value = ''; display.value = ''; pass.value = ''; msg.textContent = 'User created.'; load(); }
          catch (err) { msg.className = 'err-text'; msg.textContent = err.message; }
        } },
          h('div', { class: 'card-head' }, h('h2', {}, 'Add a user')),
          h('div', { class: 'stack', style: 'gap:10px' }, name, display, role, pass,
            h('ul', { class: 'muted', style: 'margin:0;padding-left:18px;font-size:.85rem' }, ROLES.map(r => h('li', {}, h('strong', {}, roleLabel(r)), ': ', ROLE_HELP[r]))),
            h('div', {}, h('button', { class: 'btn primary', type: 'submit' }, 'Create user')))))));
  load();
}
