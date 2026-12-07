import { svg, h, showTip, hideTip } from './dom.js';

// One series, one hue. Values are labelled directly on the bars, hover gives the exact number.
// Data ends are rounded (4px) and anchored to the baseline.

function roundedEnd(x, y, w, hgt, r, horizontal) {
  r = Math.max(0, Math.min(r, horizontal ? w : hgt, horizontal ? hgt / 2 : w / 2));
  if (horizontal) { // anchored left, rounded on the right
    return `M${x},${y} H${x + w - r} a${r},${r} 0 0 1 ${r},${r} V${y + hgt - r} a${r},${r} 0 0 1 ${-r},${r} H${x} Z`;
  }
  return `M${x},${y + hgt} V${y + r} a${r},${r} 0 0 1 ${r},${-r} H${x + w - r} a${r},${r} 0 0 1 ${r},${r} V${y + hgt} Z`;
}

/** Horizontal bars: data = [{label, value, hint?}] */
export function barChart(data, { unit = '', label = 'Bar chart' } = {}) {
  const rowH = 38, left = 118, right = 56, W = 520, top = 4;
  const H = top + data.length * rowH + 4;
  const max = Math.max(1, ...data.map(d => d.value));
  const root = svg('svg', { class: 'chart', viewBox: `0 0 ${W} ${H}`, role: 'img', 'aria-label': label });
  data.forEach((d, i) => {
    const y = top + i * rowH;
    const w = d.value > 0 ? Math.max(6, ((W - left - right) * d.value) / max) : 0;
    const g = svg('g', {
      onmousemove: e => showTip(e, [d.label, `${d.value.toLocaleString('en-US')} ${unit}`.trim(), d.hint].filter(Boolean)),
      onmouseleave: hideTip,
    });
    g.append(svg('rect', { class: 'hit', x: 0, y, width: W, height: rowH }));
    g.append(svg('text', { x: left - 10, y: y + rowH / 2 + 4, 'text-anchor': 'end' }, d.label));
    if (w > 0) g.append(svg('path', { class: 'bar', d: roundedEnd(left, y + 8, w, rowH - 16, 4, true) }));
    g.append(svg('text', { class: 'val', x: left + w + 8, y: y + rowH / 2 + 4 }, d.value.toLocaleString('en-US')));
    root.append(g);
  });
  root.append(svg('line', { class: 'axis', x1: left, x2: left, y1: top, y2: H - 4 }));
  return root;
}

/** Vertical bars: data = [{label, value, hint?}] */
export function columnChart(data, { unit = '', label = 'Column chart' } = {}) {
  const W = 520, H = 230, left = 8, right = 8, top = 24, bottom = 30;
  const max = Math.max(1, ...data.map(d => d.value));
  const slot = (W - left - right) / data.length, bw = Math.min(46, slot - 10);
  const base = H - bottom;
  const root = svg('svg', { class: 'chart', viewBox: `0 0 ${W} ${H}`, role: 'img', 'aria-label': label });
  data.forEach((d, i) => {
    const x = left + i * slot + (slot - bw) / 2;
    const hgt = d.value > 0 ? Math.max(4, ((base - top) * d.value) / max) : 0;
    const g = svg('g', {
      onmousemove: e => showTip(e, [d.label, `${d.value.toLocaleString('en-US')} ${unit}`.trim(), d.hint].filter(Boolean)),
      onmouseleave: hideTip,
    });
    g.append(svg('rect', { class: 'hit', x: left + i * slot, y: 0, width: slot, height: H }));
    if (hgt > 0) g.append(svg('path', { class: 'bar', d: roundedEnd(x, base - hgt, bw, hgt, 4, false) }));
    g.append(svg('text', { class: 'val', x: x + bw / 2, y: base - hgt - 6, 'text-anchor': 'middle' }, d.value.toLocaleString('en-US')));
    g.append(svg('text', { x: x + bw / 2, y: H - 10, 'text-anchor': 'middle' }, d.label));
    root.append(g);
  });
  root.append(svg('line', { class: 'axis', x1: left, x2: W - right, y1: base, y2: base }));
  return root;
}

/** Visually hidden table with the same numbers, for screen readers. */
export function dataTable(caption, data, unit) {
  return h('table', { class: 'sr-only' },
    h('caption', {}, caption),
    h('thead', {}, h('tr', {}, h('th', {}, 'Category'), h('th', {}, unit))),
    h('tbody', {}, data.map(d => h('tr', {}, h('td', {}, d.label), h('td', {}, String(d.value))))));
}
