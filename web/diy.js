/* 捏一个：HandDIY.open()，她自己定形状、颜色、眼睛、嘴。要先 Hand.start 接上后端 */
(() => {
'use strict';
const OPT = {
  shape: ['团子', '小熊', '兔兔', '猫猫', '云朵', '幽灵', '星星'],
  col: ['#ffd1dc', '#ffb3a7', '#ffe08a', '#bfe3c0', '#a9d3f5', '#c9b8f0', '#f4efe8', '#5b5566'],
  eye: ['豆豆眼', '笑眼', '凶凶眼'],
  mouth: ['微笑', '猫嘴', '嘟嘴'],
};
const CSS = `:host{all:initial}section{position:fixed;left:0;right:0;bottom:0;max-height:58vh;overflow:auto;z-index:2147482999;box-sizing:border-box;padding:18px 18px max(22px,env(safe-area-inset-bottom));border-radius:26px 26px 0 0;background:#fbf7f3;color:#3d3733;font:15px/1.4 system-ui;touch-action:pan-y;box-shadow:0 -8px 30px #4b443f22}
div{display:flex;gap:8px;overflow-x:auto;padding:4px 0 12px;scrollbar-width:none}button{flex:none;min-height:44px;padding:0 15px;border:1px solid #cfc4ba;border-radius:22px;background:#fff;color:inherit;font:inherit}
button[aria-pressed=true],.go{border-color:#6b5b50;background:#6b5b50;color:#fff}.c{width:44px;padding:0;border:3px solid #fff;box-shadow:0 0 0 1px #cfc4ba}.c[aria-pressed=true]{border-color:#fff;box-shadow:0 0 0 2px #6b5b50}
input[type=color]{flex:none;width:44px;height:44px;padding:0;border:0;background:none}input[type=text]{flex:1;min-width:0;height:44px;box-sizing:border-box;padding:0 16px;border:1px solid #cfc4ba;border-radius:22px;background:#fff;color:inherit;font:16px system-ui}p{margin:0;min-height:1.4em}`;
let host = null;

async function open() {
  if (host) return;
  let list = [], me = { name: '', shape: 0, col: OPT.col[0], eye: 0, mouth: 0 }, note = '';
  try { list = (await Hand.call('/diy')).list; } catch (e) { note = '没连上后端，捏了存不住'; }
  host = document.createElement('div');
  const root = host.attachShadow({ mode: 'open' }), box = document.createElement('section');
  root.append(Object.assign(document.createElement('style'), { textContent: CSS }), box);
  document.body.append(host);
  Hand.stop();

  const el = (tag, props) => Object.assign(document.createElement(tag), props);
  const row = (...kids) => { const d = el('div', {}); d.append(...kids); box.append(d); return d; };
  const chip = (text, on, click) => { const b = el('button', { type: 'button', textContent: text, onclick: click }); b.setAttribute('aria-pressed', on); return b; };
  const close = () => { host.remove(); host = null; Hand.stop(); };

  const show = () => {
    Hand.pose(me);
    const y = box.scrollTop;
    box.replaceChildren();
    if (list.length) row(...list.map(o => chip(o.name, o.name === me.name, () => { me = { ...o }; show(); })));
    for (const f of ['shape', 'col', 'eye', 'mouth']) {
      const line = row(...OPT[f].map((x, i) => {
        const v = f === 'col' ? x : i;
        const b = chip(f === 'col' ? '' : x, me[f] === v, () => {
          me[f] = v;
          const left = line.scrollLeft, at = [...box.children].indexOf(line);
          show(); box.children[at].scrollLeft = left;
        });
        if (f === 'col') { b.className = 'c'; b.style.background = x; b.setAttribute('aria-label', '颜色 ' + x); }
        return b;
      }));
      if (f === 'col') {
        const p = el('input', { type: 'color', value: me.col, oninput: () => { me.col = p.value; Hand.pose(me); } });
        p.setAttribute('aria-label', '自己调颜色'); line.append(p);
      }
    }
    const name = el('input', { type: 'text', maxLength: 8, value: me.name, placeholder: '给它起个名字', oninput: () => { me.name = name.value; } });
    name.setAttribute('aria-label', '名字');
    const send = async (body, done) => { try { list = (await Hand.call('/diy', body)).list; done(); } catch (e) { note = '没存上，换个名字再试试'; show(); } };
    const ok = el('button', { type: 'button', className: 'go', textContent: '给他穿', onclick: () => {
      me.name = me.name.trim();
      if (!me.name) { note = '先起个名字'; show(); return; }
      send(me, close);
    } });
    row(name, chip('不捏了', false, close), ok);
    if (list.some(o => o.name === me.name)) row(chip('扔掉这个', false, () => send({ del: me.name }, () => { me = { ...me, name: '' }; show(); })));
    const p = el('p', { textContent: note }); p.setAttribute('role', 'status'); box.append(p); note = '';
    box.scrollTop = y;
  };
  show();
}
window.HandDIY = { open };
})();
