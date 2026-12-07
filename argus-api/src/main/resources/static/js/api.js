export class ApiError extends Error {
  constructor(status, message) { super(message); this.status = status; }
}

function csrfToken() {
  const m = document.cookie.match(/(?:^|; )XSRF-TOKEN=([^;]*)/);
  return m ? decodeURIComponent(m[1]) : null;
}

export async function api(path, { method = 'GET', body } = {}) {
  let res;
  try {
    const headers = {};
    if (body) headers['Content-Type'] = 'application/json';
    if (method !== 'GET') { const t = csrfToken(); if (t) headers['X-XSRF-TOKEN'] = t; }
    res = await fetch('/api' + path, { method, headers, body: body ? JSON.stringify(body) : undefined });
  } catch {
    throw new ApiError(0, 'Cannot reach the Argus API. Is it running?');
  }
  const text = await res.text();
  let data = null;
  try { data = text ? JSON.parse(text) : null; } catch { data = text; }
  if (res.status === 401 && path !== '/auth/login') window.dispatchEvent(new Event('argus:signed-out'));
  if (!res.ok) throw new ApiError(res.status, data?.error || data?.message || res.statusText || 'Request failed');
  return data;
}
