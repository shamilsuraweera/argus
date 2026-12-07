import { svg, h, showTip, hideTip, fmt } from './dom.js';

// Draws one fraud ring: accounts (circles) around the edge, shared devices (squares) in the middle.
// Encodings never rely on colour alone: shape separates accounts from devices, line style separates
// transfers (solid, arrowed) from device use (dashed), and a thick ring plus a ▲ marks accounts with
// an active high-risk case.
export function ringGraph(view, { focusAccount, onOpenCase } = {}) {
  const accounts = view.nodes.filter(n => n.type === 'account');
  const devices = view.nodes.filter(n => n.type === 'device');
  const W = 680, H = 520, cx = W / 2, cy = H / 2;
  const R = Math.min(215, Math.max(120, accounts.length * 26));
  const pos = new Map();

  accounts.forEach((a, i) => {
    const ang = (i / accounts.length) * Math.PI * 2 - Math.PI / 2;
    pos.set(a.id, { x: cx + R * Math.cos(ang), y: cy + R * Math.sin(ang), ang });
  });
  devices.forEach((d, i) => {
    const r = devices.length === 1 ? 0 : 46;
    const ang = (i / Math.max(1, devices.length)) * Math.PI * 2 - Math.PI / 2;
    pos.set(d.id, { x: cx + r * Math.cos(ang), y: cy + r * Math.sin(ang), ang });
  });

  // Crop the canvas to what is drawn (nodes plus their labels) so small rings are not lost in empty space.
  let minX = Infinity, maxX = -Infinity, minY = Infinity, maxY = -Infinity;
  const grow = (x0, x1, y0, y1) => { minX = Math.min(minX, x0); maxX = Math.max(maxX, x1); minY = Math.min(minY, y0); maxY = Math.max(maxY, y1); };
  accounts.forEach(a => {
    const p = pos.get(a.id), label = a.id.replace(/^ACC-/, '').length + 2, w = label * 7.5;
    const lx = p.x + Math.cos(p.ang) * 34, c = Math.cos(p.ang);
    grow(Math.min(p.x - 28, c > 0.25 ? lx : c < -0.25 ? lx - w : lx - w / 2), Math.max(p.x + 28, c > 0.25 ? lx + w : c < -0.25 ? lx : lx + w / 2),
      p.y - 40, p.y + 44);
  });
  devices.forEach(d => { const p = pos.get(d.id); grow(p.x - 14, p.x + 20 + d.id.replace(/^DEV-/, '').length * 7, p.y - 14, p.y + 14); });
  const pad = 18, vb = [minX - pad, minY - pad, maxX - minX + pad * 2, maxY - minY + pad * 2];

  const root = svg('svg', { class: 'graph', viewBox: vb.map(Math.round).join(' '), role: 'img',
    'aria-label': `Fraud ring graph: ${accounts.length} accounts, ${devices.length} shared devices, ${view.edges.filter(e => e.kind === 'transfers_to').length} transfers` });

  root.append(svg('defs', {}, svg('marker', { id: 'arrow', viewBox: '0 0 10 10', refX: 9, refY: 5, markerWidth: 7, markerHeight: 7, orient: 'auto-start-reverse' },
    svg('path', { class: 'arrow', d: 'M0,0 L10,5 L0,10 z' }))));

  const maxCount = Math.max(1, ...view.edges.filter(e => e.kind === 'transfers_to').map(e => e.count));
  const pairKey = (a, b) => [a, b].sort().join('|');
  const bidirectional = new Set();
  view.edges.filter(e => e.kind === 'transfers_to').forEach(e => {
    if (view.edges.some(o => o.kind === 'transfers_to' && o.source === e.target && o.target === e.source)) bidirectional.add(pairKey(e.source, e.target));
  });

  // device links first (underneath)
  view.edges.filter(e => e.kind === 'uses_device').forEach(e => {
    const a = pos.get(e.source), d = pos.get(e.target);
    if (!a || !d) return;
    root.append(svg('g', {
      onmousemove: ev => showTip(ev, [`${e.source} uses ${e.target}`, `${fmt.int(e.count)} transactions`]),
      onmouseleave: hideTip,
    }, svg('line', { class: 'edge-device', x1: a.x, y1: a.y, x2: d.x, y2: d.y }),
      svg('line', { x1: a.x, y1: a.y, x2: d.x, y2: d.y, stroke: 'transparent', 'stroke-width': 12 })));
  });

  // transfers: curved so opposite directions don't overlap, stopping short of the node edge
  view.edges.filter(e => e.kind === 'transfers_to').forEach(e => {
    const a = pos.get(e.source), b = pos.get(e.target);
    if (!a || !b) return;
    const dx = b.x - a.x, dy = b.y - a.y, len = Math.hypot(dx, dy) || 1;
    const ux = dx / len, uy = dy / len;
    const sx = a.x + ux * 20, sy = a.y + uy * 20, ex = b.x - ux * 24, ey = b.y - uy * 24;
    const bend = bidirectional.has(pairKey(e.source, e.target)) ? 26 : 12;
    const mx = (sx + ex) / 2 - uy * bend, my = (sy + ey) / 2 + ux * bend;
    const width = 1.5 + (2.5 * e.count) / maxCount;
    root.append(svg('g', {
      onmousemove: ev => showTip(ev, [`${e.source} → ${e.target}`, `${fmt.int(e.count)} transfers`, `total ${fmt.money(e.total)}`]),
      onmouseleave: hideTip,
    }, svg('path', { class: 'edge-transfer', d: `M${sx},${sy} Q${mx},${my} ${ex},${ey}`, 'stroke-width': width, 'marker-end': 'url(#arrow)' }),
      svg('path', { d: `M${sx},${sy} Q${mx},${my} ${ex},${ey}`, fill: 'none', stroke: 'transparent', 'stroke-width': 14 })));
  });

  // accounts
  accounts.forEach(a => {
    const p = pos.get(a.id);
    const risky = a.caseId && a.maxScore >= 70;
    const link = a.caseId && onOpenCase;
    const g = svg('g', {
      class: 'node' + (link ? ' link' : ''),
      tabindex: link ? 0 : null, role: link ? 'link' : null, 'aria-label': link ? `Open case for ${a.id}` : null,
      onmousemove: ev => showTip(ev, [a.id, a.country ? 'Country ' + a.country : null,
        `${fmt.int(a.alertCount)} alerts, top score ${a.maxScore}`, a.caseId ? 'Click to open its case' : 'No active case'].filter(Boolean)),
      onmouseleave: hideTip,
      onclick: link ? () => onOpenCase(a.caseId) : null,
      onkeydown: link ? ev => { if (ev.key === 'Enter') onOpenCase(a.caseId); } : null,
    });
    if (a.id === focusAccount) g.append(svg('circle', { class: 'focus-ring', cx: p.x, cy: p.y, r: 27 }));
    if (risky) g.append(svg('circle', { class: 'risk-ring', cx: p.x, cy: p.y, r: 22 }));
    g.append(svg('circle', { class: 'node-account', cx: p.x, cy: p.y, r: 16 }));
    const out = 34;
    const lx = p.x + Math.cos(p.ang) * out, ly = p.y + Math.sin(p.ang) * out + 4;
    const anchor = Math.abs(Math.cos(p.ang)) < 0.25 ? 'middle' : Math.cos(p.ang) > 0 ? 'start' : 'end';
    g.append(svg('text', { x: lx, y: ly, 'text-anchor': anchor, 'font-weight': risky ? 700 : 400 }, (risky ? '▲ ' : '') + a.id.replace(/^ACC-/, '')));
    root.append(g);
  });

  // devices
  devices.forEach(d => {
    const p = pos.get(d.id);
    const g = svg('g', { class: 'node', onmousemove: ev => showTip(ev, [d.id, 'Shared device']), onmouseleave: hideTip });
    g.append(svg('rect', { class: 'node-device', x: p.x - 12, y: p.y - 12, width: 24, height: 24, rx: 4 }));
    g.append(svg('text', { x: p.x + 18, y: p.y + 4, 'text-anchor': 'start' }, d.id.replace(/^DEV-/, '')));
    root.append(g);
  });

  const legend = h('div', { class: 'legend' },
    legendItem(svg('circle', { cx: 8, cy: 8, r: 7, fill: 'var(--series-1)' }), 'Account'),
    legendItem(svg('rect', { x: 1, y: 1, width: 14, height: 14, rx: 3, fill: 'var(--series-2)' }), 'Shared device'),
    legendItem(svg('g', {}, svg('line', { x1: 0, y1: 8, x2: 14, y2: 8, stroke: 'var(--text-2)', 'stroke-width': 2 })), 'Transfer (arrow shows direction, width shows count)'),
    legendItem(svg('line', { x1: 0, y1: 8, x2: 16, y2: 8, stroke: 'var(--series-2)', 'stroke-width': 2, 'stroke-dasharray': '3 3' }), 'Uses device'),
    legendItem(svg('circle', { cx: 8, cy: 8, r: 6, fill: 'none', stroke: 'var(--critical)', 'stroke-width': 3 }), '▲ Active high-risk case'));
  return h('div', {}, root, legend);
}

function legendItem(icon, text) {
  return h('span', {}, svg('svg', { width: 16, height: 16, viewBox: '0 0 16 16', 'aria-hidden': 'true' }, icon), text);
}
