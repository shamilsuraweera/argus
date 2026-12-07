import { clear, h } from './dom.js';
import dashboard from './views/dashboard.js';
import cases from './views/cases.js';
import caseDetail from './views/caseDetail.js';
import { ringList, ringDetail } from './views/rings.js';
import policies from './views/policies.js';
import copilot from './views/copilot.js';

const routes = [
  [/^\/?$/, 'dashboard', dashboard],
  [/^\/cases\/?$/, 'cases', cases],
  [/^\/cases\/([^/]+)$/, 'cases', (el, m) => caseDetail(el, { id: m[1] })],
  [/^\/rings\/?$/, 'rings', ringList],
  [/^\/rings\/([^/]+)$/, 'rings', (el, m) => ringDetail(el, { account: decodeURIComponent(m[1]) })],
  [/^\/policies\/?$/, 'policies', policies],
  [/^\/copilot\/?$/, 'copilot', copilot],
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
window.addEventListener('hashchange', route);
route();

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
