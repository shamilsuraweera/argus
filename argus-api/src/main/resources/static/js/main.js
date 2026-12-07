import { clear, h } from './dom.js';
import dashboard from './views/dashboard.js';
import cases from './views/cases.js';
import caseDetail from './views/caseDetail.js';
import { ringList, ringDetail } from './views/rings.js';
import policies from './views/policies.js';
import copilot from './views/copilot.js';
import login from './views/login.js';
import account from './views/account.js';
import users from './views/users.js';
import audit from './views/audit.js';
import { api } from './api.js';
import { session, can, roleLabel } from './auth.js';

const routes = [
  [/^\/?$/, 'dashboard', dashboard],
  [/^\/cases\/?$/, 'cases', cases],
  [/^\/cases\/([^/]+)$/, 'cases', (el, m) => caseDetail(el, { id: m[1] })],
  [/^\/rings\/?$/, 'rings', ringList],
  [/^\/rings\/([^/]+)$/, 'rings', (el, m) => ringDetail(el, { account: decodeURIComponent(m[1]) })],
  [/^\/policies\/?$/, 'policies', policies],
  [/^\/copilot\/?$/, 'copilot', copilot],
  [/^\/account\/?$/, 'account', account],
  [/^\/audit\/?$/, 'audit', (el) => (can('MANAGER') ? audit(el) : el.append(h('div', { class: 'empty' }, 'The audit trail is available to managers and administrators.')))],
  [/^\/users\/?$/, 'users', (el) => (can('ADMIN') ? users(el) : el.append(h('div', { class: 'empty' }, 'Only administrators can manage users.')))],
];

const app = document.getElementById('app');
let cleanup = null;

function route() {
  if (cleanup) { try { cleanup(); } catch { /* ignore */ } cleanup = null; }
  document.getElementById('tooltip').hidden = true;
  const path = location.hash.replace(/^#/, '') || '/';
  clear(app);
  for (const [re, name, view] of routes) {
    const m = path.match(re);
    if (!m) continue;
    document.querySelectorAll('#nav a').forEach(a => a.classList.toggle('active', a.dataset.route === name));
    cleanup = view(app, m) || null;
    document.title = 'Argus · ' + name.charAt(0).toUpperCase() + name.slice(1);
    window.scrollTo(0, 0);
    return;
  }
  app.append(h('div', { class: 'empty' }, 'Page not found. ', h('a', { href: '#/' }, 'Go to the dashboard')));
}
window.addEventListener('hashchange', () => { if (session.user) route(); });

// sign-in state: the shell (nav, user name) only shows for a signed-in person
const $ = id => document.getElementById(id);
function showSignedIn(user) {
  session.user = user;
  $('nav').hidden = false;
  $('nav-users').hidden = !can('ADMIN');
  $('nav-audit').hidden = !can('MANAGER');
  $('signout').hidden = false;
  const who = $('who'); who.hidden = false;
  clear(who).append(user.displayName, h('small', {}, roleLabel(user.role)));
  if (!location.hash || location.hash === '#/login') location.hash = '#/';
  route();
}
function showSignedOut() {
  session.user = null;
  if (cleanup) { try { cleanup(); } catch { /* ignore */ } cleanup = null; }
  for (const id of ['nav', 'signout', 'who']) $(id).hidden = true;
  clear(app);
  login(app, showSignedIn);
  document.title = 'Argus · Sign in';
}
window.addEventListener('argus:signed-out', () => { if (session.user) showSignedOut(); });
$('signout').addEventListener('click', async () => {
  try { await api('/auth/logout', { method: 'POST' }); } catch { /* the session may already be gone */ }
  location.hash = '#/';
  showSignedOut();
});
api('/auth/me').then(showSignedIn, showSignedOut);

// theme: follows the OS until the user picks one
const root = document.documentElement;
const saved = localStorage.getItem('argus-theme');
if (saved) root.dataset.theme = saved;
document.getElementById('theme').addEventListener('click', () => {
  const dark = root.dataset.theme ? root.dataset.theme === 'dark' : matchMedia('(prefers-color-scheme: dark)').matches;
  root.dataset.theme = dark ? 'light' : 'dark';
  localStorage.setItem('argus-theme', root.dataset.theme);
});

// API status
const health = document.getElementById('health');
async function ping() {
  try {
    const r = await fetch('/actuator/health');
    const up = r.ok && (await r.json()).status === 'UP';
    health.className = 'health ' + (up ? 'up' : 'down');
    health.querySelector('.health-text').textContent = up ? 'API up' : 'API degraded';
  } catch {
    health.className = 'health down';
    health.querySelector('.health-text').textContent = 'API down';
  }
}
ping();
setInterval(ping, 15000);
