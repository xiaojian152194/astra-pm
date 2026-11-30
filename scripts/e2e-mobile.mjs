// 移动端 H5 冒烟：按 iPhone 尺寸走一遍登录 / 首页 / 项目 / 项目详情 / 任务 / AI / 我的
import { spawn, execSync } from 'node:child_process'
import fs from 'node:fs'
import path from 'node:path'
import os from 'node:os'

const CHROME = 'C:\\Program Files\\Google\\Chrome\\Application\\chrome.exe'
const BASE = 'http://127.0.0.1:5174'
const API = 'http://127.0.0.1:8080/api'
const OUT = path.resolve('logs/shots')
const USER_DIR = path.join(os.tmpdir(), 'astra-mobile-' + Date.now())
const sleep = (ms) => new Promise((r) => setTimeout(r, ms))

const chrome = spawn(CHROME, [
  '--headless=new',
  // 端口交给 Chrome 自己挑，再从 DevToolsActivePort 读回实际端口，避免端口被占时静默失败
  '--remote-debugging-port=0',
  `--user-data-dir=${USER_DIR}`,
  '--no-first-run', '--no-default-browser-check', '--hide-scrollbars', 'about:blank',
], { stdio: 'ignore' })

async function discoverPort() {
  const file = path.join(USER_DIR, 'DevToolsActivePort')
  for (let i = 0; i < 80; i++) {
    try {
      const text = fs.readFileSync(file, 'utf-8')
      const port = Number(text.split('\n')[0])
      if (port > 0) return port
    } catch { /* 等文件出现 */ }
    await sleep(300)
  }
  throw new Error('Chrome CDP 端口未就绪')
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
  setTimeout(() => { if (pending.has(mid)) { pending.delete(mid); rej(new Error('timeout ' + m)) } }, 40000)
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

for (let i = 0; i < 40; i++) {
  try { const r = await fetch(`http://127.0.0.1:${PORT}/json/list`); if (r.ok) break } catch { /* wait */ }
  await sleep(300)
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
await send('Emulation.setDeviceMetricsOverride', {
  width: 390, height: 844, deviceScaleFactor: 3, mobile: true,
})
await send('Emulation.setTouchEmulationEnabled', { enabled: true, maxTouchPoints: 5 })

const results = {}
const goto = async (url, wait = 2500) => {
  await send('Page.navigate', { url })
  await sleep(wait)
}

// 1) 登录页
await goto(`${BASE}/#/login`, 3000)
results.login = await evaluate(`(() => ({
  hasBrand: document.body.innerText.includes('Astra PM'),
  hasInputs: document.querySelectorAll('input').length,
  hint: document.body.innerText.includes('账号由系统管理员开通'),
}))()`)
await shot('31-mobile-login')

// 2) 用真实账号登录（直接调接口拿 token，再写入 localStorage，避免输入法输入模拟）
const login = await (await fetch(`${API}/auth/login`, {
  method: 'POST', headers: { 'Content-Type': 'application/json' },
  body: JSON.stringify({ email: 'admin@inspur.com', password: 'bsp@1&BSP@2' }),
})).json()
await evaluate(`localStorage.setItem('astra.token', ${JSON.stringify(login.data.token)});
                localStorage.setItem('astra.workspace.id', ${JSON.stringify(String(login.data.workspaces[0].id))}); true`)

await goto(`${BASE}/#/home`, 4000)
results.home = await evaluate(`(() => {
  const text = document.body.innerText;
  return {
    greeting: text.includes('你好'),
    metrics: document.querySelectorAll('.metric').length,
    tasks: document.querySelectorAll('.task').length,
    tabbar: document.querySelectorAll('.tabbar__item').length,
  };
})()`)
await shot('32-mobile-home')

// 3) 项目列表
await goto(`${BASE}/#/projects`, 3000)
results.projects = await evaluate(`(() => ({
  cards: document.querySelectorAll('.project').length,
  firstClickable: !!document.querySelector('.project'),
}))()`)
await shot('33-mobile-projects')

// 4) 项目详情
await evaluate(`document.querySelector('.project')?.click(); true`)
await sleep(3000)
results.projectDetail = await evaluate(`(() => ({
  url: location.hash,
  hasSummary: !!document.querySelector('.summary'),
  groups: document.querySelectorAll('.group').length,
  tasks: document.querySelectorAll('.task').length,
}))()`)
await shot('34-mobile-project')

// 5) 切到看板
await evaluate(`(() => {
  const btn = [...document.querySelectorAll('.segmented button')].find((b) => b.innerText.includes('看板'));
  if (btn) btn.click();
  return !!btn;
})()`)
await sleep(800)
results.board = await evaluate(`(() => ({
  columns: document.querySelectorAll('.board__col').length,
  cards: document.querySelectorAll('.board-card').length,
}))()`)
await shot('35-mobile-board')

// 6) 任务详情
await evaluate(`document.querySelector('.board-card, .task')?.click(); true`)
await sleep(2500)
results.task = await evaluate(`(() => ({
  url: location.hash,
  hasTitle: !!document.querySelector('.title'),
  hasActions: document.querySelectorAll('.actions button').length,
  hasComment: !!document.querySelector('.comment-form'),
}))()`)
await shot('36-mobile-task')

// 7) AI 页
await goto(`${BASE}/#/ai`, 2500)
results.ai = await evaluate(`(() => ({
  hasComposer: !!document.querySelector('.composer input, .composer textarea, .composer .am-input'),
  hasWelcome: document.body.innerText.includes('问点什么'),
}))()`)
await shot('37-mobile-ai')

// 8) 我的
await goto(`${BASE}/#/me`, 2500)
results.me = await evaluate(`(() => ({
  hasAvatar: !!document.querySelector('.profile__avatar'),
  rows: document.querySelectorAll('.row').length,
}))()`)
await shot('38-mobile-me')
// 打开工作区切换弹层
await evaluate(`(() => {
  const row = [...document.querySelectorAll('.row')].find((r) => r.innerText.includes('当前工作区'));
  if (row) row.click();
  return !!row;
})()`)
await sleep(900)
results.switchSheet = await evaluate(`(() => ({
  items: document.querySelectorAll('.sheet__item').length,
  opened: !!document.querySelector('.sheet'),
}))()`)
await shot('39-mobile-workspace-switch')

const pass =
  results.login.hasBrand &&
  results.login.hint &&
  results.home.metrics === 4 &&
  results.home.tabbar === 4 &&
  results.projects.cards > 0 &&
  results.projectDetail.tasks > 0 &&
  results.board.columns === 4 &&
  results.task.hasComment &&
  results.ai.hasWelcome &&
  results.me.rows >= 3

const report = { results, pass, pageErrors }
fs.writeFileSync(path.resolve('logs/e2e-mobile.json'), JSON.stringify(report, null, 2))
console.log(JSON.stringify(report, null, 2))

ws.close(); chrome.kill()
try { execSync(`rmdir /s /q "${path.join(os.tmpdir(), 'astra-mobile-' + Date.now())}"`, { stdio: 'ignore' }) } catch { /* ignore */ }
