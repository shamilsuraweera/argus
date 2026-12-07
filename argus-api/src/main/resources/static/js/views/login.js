import { h } from '../dom.js';
import { api } from '../api.js';

/** Sign-in screen. Calls onSignedIn(user) on success. */
export default function login(el, onSignedIn) {
  const user = h('input', { type: 'text', autocomplete: 'username', required: true, 'aria-label': 'Username', autofocus: true });
  const pass = h('input', { type: 'password', autocomplete: 'current-password', required: true, 'aria-label': 'Password' });
  const msg = h('p', { class: 'err-text', role: 'alert', style: 'margin:0;min-height:1.2em' });
  const btn = h('button', { class: 'btn primary', type: 'submit', style: 'width:100%' }, 'Sign in');
  el.append(h('div', { class: 'login' },
    h('form', { class: 'card', onsubmit: async e => {
      e.preventDefault();
      btn.disabled = true; msg.textContent = '';
      try { onSignedIn(await api('/auth/login', { method: 'POST', body: { username: user.value, password: pass.value } })); }
      catch (err) { msg.textContent = err.message; pass.value = ''; pass.focus(); }
      btn.disabled = false;
    } },
      h('h1', { style: 'margin:0 0 4px' }, 'Sign in to Argus'),
      h('p', { class: 'sub', style: 'margin-bottom:14px' }, 'Fraud monitoring and investigation.'),
      h('div', { class: 'stack', style: 'gap:12px' },
        h('label', { class: 'field', style: 'display:block' }, 'Username', user),
        h('label', { class: 'field', style: 'display:block' }, 'Password', pass),
        msg, btn))));
}
