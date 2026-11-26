// 验证切换工作区会整页刷新：页面里的临时变量在切换后应消失，且数据换成新工作区的
import { spawn, execSync } from 'node:child_process'
import fs from 'node:fs'
import path from 'node:path'
import os from 'node:os'

const CHROME = 'C:\\Program Files\\Google\\Chrome\\Application\\chrome.exe'
const PORT = 9241
const BASE = 'http://127.0.0.1:5173'
const API = 'http://127.0.0.1:8080/api'
const OUT = path.resolve('logs/shots')
const sleep = (ms) => new Promise((r) => setTimeout(r, ms))

const chrome = spawn(CHROME, [
  '--headless=new', `--remote-debugging-port=${PORT}`,
  `--user-data-dir=${path.join(os.tmpdir(), 'astra-ws-' + Date.now())}`,
  '--no-first-run', '--hide-scrollbars', '--window-size=1680,1000', 'about:blank',
], { stdio: 'ignore' })

let ws
let id = 0
const pending = new Map()
const pageErrors = []
const send = (m, p = {}) => new Promise((res, rej) => {
  const mid = ++id
  pending.set(mid, { res, rej })
  ws.send(JSON.stringify({ id: mid, method: m, params: p }))
  setTimeout(() => { if (pending.has(mid)) { pending.delete(mid); rej(new Error('timeout ' + m)) } }, 40000)
})
const evaluate = async (e) => {
  const r = await send('Runtime.evaluate', { expression: e, awaitPromise: true, returnByValue: true, userGesture: true })
  if (r.exceptionDetails) throw new Error(r.exceptionDetails.exception?.description || 'eval error')
  return r.result?.value
}

for (let i = 0; i < 60; i++) {
  try { const r = await fetch(`http://127.0.0.1:${PORT}/json/list`); if (r.ok) break } catch { /* wait */ }
  await sleep(500)
}
const list = await (await fetch(`http://127.0.0.1:${PORT}/json/list`)).json()
ws = new WebSocket(list.find((t) => t.type === 'page').webSocketDebuggerUrl)
ws.addEventListener('message', (ev) => {
  const m = JSON.parse(ev.data)
  if (m.id && pending.has(m.id)) {
    const { res, rej } = pending.get(m.id)
    pending.delete(m.id)
    m.error ? rej(new Error(m.error.message)) : res(m.result)
    return
  }
  if (m.method === 'Runtime.exceptionThrown') {
    pageErrors.push((m.params.exceptionDetails.exception?.description || '').slice(0, 200))
  }
})
await new Promise((r) => ws.addEventListener('open', r, { once: true }))
await send('Page.enable'); await send('Runtime.enable')
await send('Emulation.setDeviceMetricsOverride', { width: 1680, height: 1000, deviceScaleFactor: 1, mobile: false })

const login = await (await fetch(`${API}/auth/login`, {
  method: 'POST', headers: { 'Content-Type': 'application/json' },
  body: JSON.stringify({ email: 'admin@inspur.com', password: 'bsp@1&BSP@2' }),
})).json()
const token = login.data.token
const workspaces = login.data.workspaces
const from = workspaces.find((w) => w.name === '内蒙浪潮') ?? workspaces[0]
const to = workspaces.find((w) => w.id !== from.id) ?? workspaces[1]

await send('Page.navigate', { url: `${BASE}/login` })
await sleep(2500)
await evaluate(`localStorage.setItem('astra.token', ${JSON.stringify(token)});
                localStorage.setItem('astra.workspace.id', ${JSON.stringify(String(from.id))}); true`)
await send('Page.navigate', { url: `${BASE}/projects` })
await sleep(4000)

const before = await evaluate(`(() => {
  window.__wsMarker = 'before-switch';
  return {
    workspaceId: localStorage.getItem('astra.workspace.id'),
    cards: document.querySelectorAll('.project-card, .project-grid > *').length,
    text: document.body.innerText.replace(/\\s+/g, ' ').slice(0, 60),
  };
})()`)

// 打开工作区下拉并点另一个
await evaluate(`(() => {
  const trigger = document.querySelector('.workspace-trigger');
  if (!trigger) return false;
  ['mousedown','click'].forEach((t) => trigger.dispatchEvent(new MouseEvent(t, { bubbles: true })));
  return true;
})()`)
await sleep(700)
const clicked = await evaluate(`(() => {
  const items = [...document.querySelectorAll('.ant-dropdown-menu-item')];
  const target = items.find((i) => i.innerText.includes(${JSON.stringify(to.name)}));
  if (!target) return { clicked: false, items: items.map((i) => i.innerText.trim()) };
  target.dispatchEvent(new MouseEvent('click', { bubbles: true }));
  return { clicked: true };
})()`)

// 等待整页刷新
await sleep(4000)
const after = await evaluate(`(() => ({
  markerGone: typeof window.__wsMarker === 'undefined',
  workspaceId: localStorage.getItem('astra.workspace.id'),
  url: location.pathname,
  cards: document.querySelectorAll('.project-card, .project-grid > *').length,
  text: document.body.innerText.replace(/\\s+/g, ' ').slice(0, 100),
}))()`)

await send('Page.captureScreenshot', { format: 'png' }).then((r) => {
  fs.mkdirSync(OUT, { recursive: true })
  fs.writeFileSync(path.join(OUT, '30-workspace-switched.png'), Buffer.from(r.data, 'base64'))
})

const result = {
  from: { id: from.id, name: from.name },
  to: { id: to.id, name: to.name },
  before,
  clicked,
  after,
  pass:
    clicked.clicked === true &&
    after.markerGone === true &&
    String(after.workspaceId) === String(to.id),
  pageErrors,
}

/* ---------------- 第二阶段：工作区管理页的「进入」 ---------------- */
await send('Page.navigate', { url: `${BASE}/admin/workspaces` })
await sleep(3500)
const enterBefore = await evaluate(`(() => {
  window.__marker2 = 'before-enter';
  const rows = [...document.querySelectorAll('.ant-table-tbody tr.ant-table-row')];
  return { rows: rows.length, names: rows.map((r) => r.innerText.replace(/\\s+/g, ' ').slice(0, 20)) };
})()`)
const enterClick = await evaluate(`(() => {
  const rows = [...document.querySelectorAll('.ant-table-tbody tr.ant-table-row')];
  const row = rows.find((r) => r.innerText.includes(${JSON.stringify(from.name)}));
  if (!row) return { clicked: false };
  const btn = [...row.querySelectorAll('a, button')].find((el) => el.innerText.trim() === '进入');
  if (!btn) return { clicked: false, reason: 'no-enter' };
  btn.click();
  return { clicked: true };
})()`)
await sleep(4500)
const enterAfter = await evaluate(`(() => ({
  markerGone: typeof window.__marker2 === 'undefined',
  workspaceId: localStorage.getItem('astra.workspace.id'),
  url: location.pathname,
  cards: document.querySelectorAll('.project-card, .project-grid > *').length,
}))()`)

result.enter = { before: enterBefore, click: enterClick, after: enterAfter }
result.pass = result.pass && enterClick.clicked === true && enterAfter.markerGone === true
  && String(enterAfter.workspaceId) === String(from.id) && enterAfter.url === '/projects'
fs.writeFileSync(path.resolve('logs/e2e-workspace-switch.json'), JSON.stringify(result, null, 2))
console.log(JSON.stringify(result, null, 2))

ws.close(); chrome.kill()
try { execSync(`rmdir /s /q "${path.join(os.tmpdir(), 'astra-ws-' + Date.now())}"`, { stdio: 'ignore' }) } catch { /* ignore */ }
