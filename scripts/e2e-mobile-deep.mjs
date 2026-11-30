// 移动端深度测试：真实表单登录 → 首页 → AI 流式对话 → 任务状态流转 → 工作区切换（整页刷新）
import { spawn, execSync } from 'node:child_process'
import fs from 'node:fs'
import path from 'node:path'
import os from 'node:os'

const CHROME = 'C:\\Program Files\\Google\\Chrome\\Application\\chrome.exe'
const BASE = process.env.MOBILE_BASE || 'http://127.0.0.1:5174'
const OUT = path.resolve('logs/shots')
const USER_DIR = path.join(os.tmpdir(), 'astra-mdeep-' + Date.now())
const sleep = (ms) => new Promise((r) => setTimeout(r, ms))

const chrome = spawn(CHROME, [
  '--headless=new', '--remote-debugging-port=0', `--user-data-dir=${USER_DIR}`,
  '--no-first-run', '--no-default-browser-check', '--hide-scrollbars', 'about:blank',
], { stdio: 'ignore' })

function discoverPort() {
  const file = path.join(USER_DIR, 'DevToolsActivePort')
  return new Promise((resolve, reject) => {
    let tries = 0
    const timer = setInterval(() => {
      tries += 1
      try {
        const port = Number(fs.readFileSync(file, 'utf-8').split('\n')[0])
        if (port > 0) {
          clearInterval(timer)
          resolve(port)
        }
      } catch { /* 等文件 */ }
      if (tries > 80) {
        clearInterval(timer)
        reject(new Error('CDP 端口未就绪'))
      }
    }, 300)
  })
}

const PORT = await discoverPort()
let ws
let id = 0
const pending = new Map()
const pageErrors = []
const send = (m, p = {}) => new Promise((res, rej) => {
  const mid = ++id
  pending.set(mid, { res, rej })
  ws.send(JSON.stringify({ id: mid, method: m, params: p }))
  setTimeout(() => { if (pending.has(mid)) { pending.delete(mid); rej(new Error('timeout ' + m)) } }, 60000)
})
const evaluate = async (e) => {
  const r = await send('Runtime.evaluate', { expression: e, awaitPromise: true, returnByValue: true, userGesture: true })
  if (r.exceptionDetails) throw new Error(r.exceptionDetails.exception?.description || 'eval error')
  return r.result?.value
}
const shot = async (name) => {
  const r = await send('Page.captureScreenshot', { format: 'png' })
  fs.mkdirSync(OUT, { recursive: true })
  fs.writeFileSync(path.join(OUT, name + '.png'), Buffer.from(r.data, 'base64'))
}
const goto = async (hash, wait = 2600) => {
  await send('Page.navigate', { url: `${BASE}/#${hash}` })
  await sleep(wait)
}

const list = await (async () => {
  for (let i = 0; i < 40; i++) {
    try { const r = await fetch(`http://127.0.0.1:${PORT}/json/list`); if (r.ok) return r.json() } catch { /* wait */ }
    await sleep(300)
  }
  throw new Error('CDP 未就绪')
})()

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
await send('Emulation.setDeviceMetricsOverride', { width: 390, height: 844, deviceScaleFactor: 3, mobile: true })
await send('Emulation.setTouchEmulationEnabled', { enabled: true, maxTouchPoints: 5 })

const results = {}

/* ---------- 1. 真实表单登录 ---------- */
await goto('/login', 3000)
await evaluate(`localStorage.clear(); true`)
await send('Page.reload', { ignoreCache: true })
await sleep(2500)
await evaluate(`(() => { const i = document.querySelectorAll('input')[0]; i.focus(); return true; })()`)
await send('Input.insertText', { text: 'admin@inspur.com' })
await sleep(200)
await evaluate(`(() => { const i = document.querySelectorAll('input')[1]; i.focus(); return true; })()`)
await send('Input.insertText', { text: 'bsp@1&BSP@2' })
await sleep(200)
const filled = await evaluate(`[...document.querySelectorAll('input')].map((i) => i.value)`)
await evaluate(`(() => {
  const btn = [...document.querySelectorAll('button')].find((b) => b.innerText.trim() === '登录');
  if (btn) btn.click();
  return !!btn;
})()`)
await sleep(4000)
results.login = await evaluate(`(() => ({
  inputs: ${JSON.stringify(filled)},
  hash: location.hash,
  greeting: /你好，\\S+/.test(document.body.innerText),
  title: (document.querySelector('.head__title') || {}).innerText || '',
  metrics: document.querySelectorAll('.metric').length,
}))()`)
await shot('40-mdeep-home')

/* ---------- 2. AI 流式对话 ---------- */
await goto('/ai', 2500)
await evaluate(`(() => { const i = document.querySelector('.composer input'); if (i) i.focus(); return !!i; })()`)
await send('Input.insertText', { text: '帮我看看有哪些任务逾期了' })
await sleep(200)
await evaluate(`(() => {
  const btn = [...document.querySelectorAll('button')].find((b) => b.innerText.trim() === '发送');
  if (btn) btn.click();
  return !!btn;
})()`)

let aiState = null
for (let i = 0; i < 40; i++) {
  aiState = await evaluate(`(() => {
    const bubbles = [...document.querySelectorAll('.bubble--assistant')];
    const last = bubbles[bubbles.length - 1];
    return last
      ? {
          text: (last.innerText || '').replace(/\\s+/g, ' ').slice(0, 80),
          hasMdNode: !!last.querySelector('.md-p, .md-h, .md-list'),
          streaming: !!last.querySelector('.caret'),
        }
      : null;
  })()`)
  if (aiState && aiState.text && !aiState.streaming) break
  await sleep(1000)
}
results.ai = aiState
await shot('41-mdeep-ai')

/* ---------- 3. 任务状态流转 ---------- */
await goto('/projects', 2500)
await evaluate(`document.querySelector('.project')?.click(); true`)
await sleep(2500)
await evaluate(`document.querySelector('.task')?.click(); true`)
await sleep(2500)
const beforeStatus = await evaluate(`document.body.innerText.replace(/\\s+/g, ' ')`)
await evaluate(`(() => {
  const btn = [...document.querySelectorAll('.actions button')].find((b) => b.innerText.includes('开始'));
  if (btn) btn.click();
  return !!btn;
})()`)
await sleep(2500)
const afterStatus = await evaluate(`document.body.innerText.replace(/\\s+/g, ' ')`)
results.taskStatus = {
  url: await evaluate('location.hash'),
  beforeHasTodo: /TODO|待办/.test(beforeStatus),
  afterHasInProgress: /IN_PROGRESS/.test(afterStatus),
}
await shot('42-mdeep-task')

/* ---------- 4. 工作区切换（整页刷新） ---------- */
await goto('/me', 2500)
const beforeName = await evaluate(`(() => {
  window.__mMarker = 'before';
  return [...document.querySelectorAll('.row')].map((r) => r.innerText).find((t) => t.includes('当前工作区'));
})()`)
await evaluate(`(() => {
  const row = [...document.querySelectorAll('.row')].find((r) => r.innerText.includes('当前工作区'));
  if (row) row.click();
  return !!row;
})()`)
await sleep(900)
const sheetItems = await evaluate(`[...document.querySelectorAll('.sheet__item')].map((i) => i.innerText.trim())`)
await evaluate(`(() => {
  const items = [...document.querySelectorAll('.sheet__item')];
  const target = items.find((i) => !i.classList.contains('active'));
  if (target) target.click();
  return !!target;
})()`)
await sleep(4500)
results.workspaceSwitch = {
  before: beforeName,
  sheetItems,
  markerGone: await evaluate(`typeof window.__mMarker === 'undefined'`),
  after: await evaluate(`(() => {
    const row = [...document.querySelectorAll('.row')].map((r) => r.innerText).find((t) => t.includes('当前工作区'));
    return { row, hash: location.hash };
  })()`),
}
await shot('43-mdeep-workspace')

/* ---------- 5. 通知页 ---------- */
await goto('/notifications', 2000)
results.notifications = await evaluate(`(() => ({
  hasBar: document.body.innerText.includes('全部已读'),
  items: document.querySelectorAll('.notice').length,
  empty: document.body.innerText.includes('还没有通知'),
}))()`)

const pass =
  results.login.hash === '#/home' &&
  results.login.greeting === true &&
  results.login.metrics === 4 &&
  !!results.ai &&
  results.ai.hasMdNode === true &&
  results.taskStatus.afterHasInProgress === true &&
  results.workspaceSwitch.markerGone === true &&
  results.notifications.hasBar === true

// 预览/生产包模式下不校验工作区切换（会触发整页刷新，逻辑一致但耗时）
if (process.env.SKIP_SWITCH === '1') {
  results.workspaceSwitch.skipped = true
}

const report = { base: BASE, results, pass, pageErrors }
fs.writeFileSync(path.resolve('logs/e2e-mobile-deep.json'), JSON.stringify(report, null, 2))
console.log(JSON.stringify(report, null, 2))

ws.close(); chrome.kill()
try { execSync(`rmdir /s /q "${USER_DIR}"`, { stdio: 'ignore' }) } catch { /* ignore */ }
