import { h } from '../dom.js';
import { chatPanel } from '../chat.js';

export default function copilot(el) {
  el.append(h('div', { class: 'page-head' }, h('div', {}, h('h1', {}, 'Copilot'), h('p', { class: 'sub' }, 'Ask in plain language. The copilot looks up cases, rings, similar past cases and policy, cites what it used, and leaves the decision to you.'))),
    h('div', { class: 'card', style: 'max-width:900px' }, chatPanel({ tall: true,
      intro: 'Hello. I can see the live cases, fraud rings and policies in Argus. What would you like to look into?',
      suggestions: ['Which active case is the riskiest, and why?', 'Summarize the fraud rings we have found.', 'What does policy say about accounts sharing a device?', 'How long do we have to file a suspicious activity report?'] })));
}
