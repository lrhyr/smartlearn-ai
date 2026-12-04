// 用 Chrome DevTools Protocol 抓取界面截图（无需 puppeteer）
const fs = require('fs');
const path = require('path');

const OUT = process.argv[2] || 'shots';
const PORT = 9222;
const BASE = 'http://127.0.0.1:8099';

const shots = [
  ['01-login', '/login', 2500],
  ['03-knowledge', '/knowledge', 3000],
  ['04-ask', '/ask?q=' + encodeURIComponent('forward 和 sendRedirect 有什么区别？'), 9000],
  ['05-history', '/history', 3000],
  ['02-dashboard', '/', 3000],
];

function sleep(ms) { return new Promise(r => setTimeout(r, ms)); }

async function main() {
  fs.mkdirSync(OUT, { recursive: true });
  const ver = await (await fetch(`http://127.0.0.1:${PORT}/json/version`)).json();
  const ws = new WebSocket(ver.webSocketDebuggerUrl);
  await new Promise((res, rej) => { ws.onopen = res; ws.onerror = rej; });

  let id = 0;
  const pending = new Map();
  ws.onmessage = ev => {
    const msg = JSON.parse(ev.data);
    if (msg.id && pending.has(msg.id)) {
      const { resolve, reject } = pending.get(msg.id);
      pending.delete(msg.id);
      msg.error ? reject(new Error(JSON.stringify(msg.error))) : resolve(msg.result);
    }
  };
  function send(method, params = {}, sessionId) {
    const mid = ++id;
    return new Promise((resolve, reject) => {
      pending.set(mid, { resolve, reject });
      ws.send(JSON.stringify({ id: mid, method, params, sessionId }));
    });
  }

  for (const [name, url, wait] of shots) {
    const { targetId } = await send('Target.createTarget', { url: 'about:blank' });
    const { sessionId } = await send('Target.attachToTarget', { targetId, flatten: true });
    await send('Page.enable', {}, sessionId);
    await send('Emulation.setDeviceMetricsOverride',
      { width: 1440, height: 900, deviceScaleFactor: 1, mobile: false }, sessionId);
    await send('Page.navigate', { url: BASE + url }, sessionId);
    await sleep(wait);
    const { data } = await send('Page.captureScreenshot', { format: 'png' }, sessionId);
    fs.writeFileSync(path.join(OUT, name + '.png'), Buffer.from(data, 'base64'));
    console.log('saved', name, url);
    await send('Target.closeTarget', { targetId });
  }
  ws.close();
}

main().catch(e => { console.error(e); process.exit(1); });
