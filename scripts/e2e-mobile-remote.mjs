// 移动端连「线上服务器」的连通性测试（不依赖演示数据）：
// 表单登录 → 首页空态 → 项目空态 → 我的（工作区/知识库状态），并统计所有 /api 请求状态码
import { spawn, execSync } from 'node:child_process'
import fs from 'node:fs'
import path from 'node:path'
import os from 'node:os'

const CHROME = 'C:\\Program Files\\Google\\Chrome\\Application\\chrome.exe'
const BASE = process.env.MOBILE_BASE || 'http://127.0.0.1:8123/mobile'
const API = process.env.MOBILE_API || 'http://117.73.22.90:8080/api'
const EMAIL = process.env.MOBILE_EMAIL || 'admin@inspur.com'
const PASSWORD = process.env.MOBILE_PASSWORD || 'bsp@1&BSP@2'
const OUT = path.resolve('logs/shots')
const USER_DIR = path.join(os.tmpdir(), 'astra-remote-' + Date.now())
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
        if (port > 0) { clearInterval(timer); resolve(port) }
      } catch { /* wait */ }
      if (tries > 80) { clearInterval(timer); reject(new Error('CDP 未就绪')) }
    }, 300)
  })
}

const PORT = await discoverPort()
let ws
let id = 0
const pending = new Map()
const pageErrors = []
const apiCalls = []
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
    const d = m.params.exceptionDetails
    pageErrors.push((d.exception?.description || d.text || '').slice(0, 200))
  }
  if (m.method === 'Network.responseReceived') {
    const { url, status } = m.params.response
    if (url.includes('/api/')) apiCalls.push({ url: url.replace(/^https?:\/\/[^/]+/, ''), status })
  }
  if (m.method === 'Network.loadingFailed') {
    apiCalls.push({ url: 'FAILED', status: 0, error: m.params.errorText })
  }
})
await new Promise((r) => ws.addEventListener('open', r, { once: true }))
await send('Page.enable'); await send('Runtime.enable'); await send('Network.enable')
await send('Emulation.setDeviceMetricsOverride', { width: 390, height: 844, deviceScaleFactor: 3, mobile: true })
await send('Emulation.setTouchEmulationEnabled', { enabled: true, maxTouchPoints: 5 })

const results = {}
const goto = async (hash, wait = 2600) => {
  await send('Page.navigate', { url: `${BASE}/#${hash}` })
  await sleep(wait)
}

/* 1. 登录页（确认打的是线上地址） */
await goto('/login', 3000)
results.loginPage = await evaluate(`(() => ({
  hasBrand: document.body.innerText.includes('Astra PM'),
  inputs: document.querySelectorAll('input').length,
}))()`)

/* 2. 表单登录 */
await evaluate(`(() => { const i = document.querySelectorAll('input')[0]; i.focus(); return true; })()`)
await send('Input.insertText', { text: EMAIL })
await sleep(150)
await evaluate(`(() => { const i = document.querySelectorAll('input')[1]; i.focus(); return true; })()`)
await send('Input.insertText', { text: PASSWORD })
await sleep(150)
await evaluate(`(() => {
  const btn = [...document.querySelectorAll('button')].find((b) => b.innerText.trim() === '登录');
  if (btn) btn.click();
  return !!btn;
})()`)
await sleep(5000)
results.home = await evaluate(`(() => ({
  hash: location.hash,
  greeting: /你好，\\S+/.test(document.body.innerText),
  metrics: document.querySelectorAll('.metric').length,
  emptyTasks: document.body.innerText.includes('暂时没有指派给你的任务'),
}))()`)
await shot('44-remote-home')

/* 3. 项目页（线上库可能是空的） */
await goto('/projects', 2600)
results.projects = await evaluate(`(() => ({
  cards: document.querySelectorAll('.project').length,
  empty: document.body.innerText.includes('还没有项目'),
}))()`)
await shot('45-remote-projects')

/* 4. 我的（工作区 + 知识库状态） */
await goto('/me', 2600)
results.me = await evaluate(`(() => {
  const rows = [...document.querySelectorAll('.row')].map((r) => r.innerText.replace(/\\s+/g, ' '));
  return {
    rows,
    kbConnected: rows.some((r) => r.includes('知识库') && r.includes('已连接')),
    workspace: rows.find((r) => r.includes('当前工作区')) || '',
  };
})()`)
await shot('46-remote-me')

/* 5. AI 配置状态（不发消息，避免消耗线上额度） */
await goto('/ai', 2200)
results.ai = await evaluate(`(() => ({
  model: (document.querySelector('.chat__head span') || {}).innerText || '',
  hasComposer: !!document.querySelector('.composer input'),
}))()`)

const badCalls = apiCalls.filter((c) => c.status === 0 || c.status >= 400)
const pass =
  results.loginPage.hasBrand &&
  results.loginPage.inputs >= 2 &&
  results.home.hash === '#/home' &&
  results.home.greeting === true &&
  results.home.metrics === 4 &&
  results.me.kbConnected === true &&
  badCalls.length === 0 &&
  pageErrors.length === 0

const report = { base: BASE, api: API, results, apiCalls, badCalls, pass, pageErrors }
fs.writeFileSync(path.resolve('logs/e2e-mobile-remote.json'), JSON.stringify(report, null, 2))
console.log(JSON.stringify(report, null, 2))

ws.close(); chrome.kill()
try { execSync(`rmdir /s /q "${USER_DIR}"`, { stdio: 'ignore' }) } catch { /* ignore */ }
