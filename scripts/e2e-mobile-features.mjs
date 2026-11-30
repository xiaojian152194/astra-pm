// 移动端补全功能验证：首页工作区切换 / 我的任务 / 动态 / 团队 / 知识库问答 / 新建任务
import { spawn, execSync } from 'node:child_process'
import fs from 'node:fs'
import path from 'node:path'
import os from 'node:os'

const CHROME = 'C:\\Program Files\\Google\\Chrome\\Application\\chrome.exe'
const BASE = process.env.MOBILE_BASE || 'http://127.0.0.1:5174'
const API = process.env.MOBILE_API || 'http://117.73.22.90:8080/api'
const EMAIL = process.env.MOBILE_EMAIL || 'admin@inspur.com'
const PASSWORD = process.env.MOBILE_PASSWORD || 'bsp@1&BSP@2'
const OUT = path.resolve('logs/shots')
const USER_DIR = path.join(os.tmpdir(), 'astra-feat-' + Date.now())
const sleep = (ms) => new Promise((r) => setTimeout(r, ms))

const chrome = spawn(CHROME, [
  '--headless=new', '--remote-debugging-port=0', `--user-data-dir=${USER_DIR}`,
  '--no-first-run', '--no-default-browser-check', '--hide-scrollbars', 'about:blank',
], { stdio: 'ignore' })

function discoverPort() {
  const file = path.join(USER_DIR, 'DevToolsActivePort')
  return new Promise((resolve, reject) => {
    let n = 0
    const timer = setInterval(() => {
      n += 1
      try {
        const port = Number(fs.readFileSync(file, 'utf-8').split('\n')[0])
        if (port > 0) { clearInterval(timer); resolve(port) }
      } catch { /* wait */ }
      if (n > 80) { clearInterval(timer); reject(new Error('CDP 未就绪')) }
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
  setTimeout(() => { if (pending.has(mid)) { pending.delete(mid); rej(new Error('timeout ' + m)) } }, 90000)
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
    const d = m.params.exceptionDetails
    pageErrors.push((d.exception?.description || d.text || '').slice(0, 200))
  }
  if (m.method === 'Network.responseReceived') {
    const { url, status } = m.params.response
    if (url.includes('/api/')) apiCalls.push({ url: url.replace(/^https?:\/\/[^/]+/, ''), status })
  }
})
await new Promise((r) => ws.addEventListener('open', r, { once: true }))
await send('Page.enable'); await send('Runtime.enable'); await send('Network.enable')
await send('Emulation.setDeviceMetricsOverride', { width: 390, height: 844, deviceScaleFactor: 3, mobile: true })
await send('Emulation.setTouchEmulationEnabled', { enabled: true, maxTouchPoints: 5 })

const results = {}

/* 1. 登录 */
await goto('/login', 3000)
await evaluate(`localStorage.clear(); true`)
await send('Page.reload', { ignoreCache: true })
await sleep(2200)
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

/* 2. 首页：顶部工作区切换 + 常用入口 */
results.home = await evaluate(`(() => ({
  hash: location.hash,
  hasWorkspaceChip: !!document.querySelector('.ws'),
  workspaceName: (document.querySelector('.ws__name') || {}).innerText || '',
  shortcuts: document.querySelectorAll('.shortcut').length,
  metrics: document.querySelectorAll('.metric').length,
}))()`)
await shot('47-feat-home')

await evaluate(`document.querySelector('.ws')?.click(); true`)
await sleep(900)
results.switchSheet = await evaluate(`(() => ({
  opened: !!document.querySelector('.sheet'),
  items: document.querySelectorAll('.sheet__item').length,
}))()`)
await evaluate(`(() => {
  const mask = document.querySelector('.am-popup-mask, .am-mask');
  if (mask) mask.click();
  return true;
})()`)
await sleep(600)

/* 3. 我的任务 */
await goto('/my-tasks', 2600)
results.myTasks = await evaluate(`(() => ({
  hasBar: document.body.innerText.includes('我的任务'),
  groups: document.querySelectorAll('.group').length,
  tasks: document.querySelectorAll('.task').length,
  empty: document.body.innerText.includes('没有匹配的任务'),
}))()`)
await shot('48-feat-mytasks')

/* 4. 动态 */
await goto('/activities', 2600)
results.activities = await evaluate(`(() => ({
  events: document.querySelectorAll('.event').length,
  empty: document.body.innerText.includes('还没有动态'),
}))()`)

/* 5. 团队 */
await goto('/team', 2600)
results.team = await evaluate(`(() => ({
  members: document.querySelectorAll('.member').length,
}))()`)
await shot('49-feat-team')

/* 6. 知识库 */
await goto('/knowledge', 3000)
results.knowledge = await evaluate(`(() => ({
  chips: document.querySelectorAll('.chip').length,
  offline: document.body.innerText.includes('知识库未连接'),
  hasComposer: !!document.querySelector('.composer input'),
}))()`)

if (results.knowledge.chips > 0) {
  await evaluate(`(() => { const i = document.querySelector('.composer input'); if (i) i.focus(); return !!i; })()`)
  await send('Input.insertText', { text: '这个知识库主要讲什么？一句话回答' })
  await sleep(200)
  await evaluate(`(() => {
    const btn = [...document.querySelectorAll('button')].find((b) => b.innerText.trim() === '提问');
    if (btn) btn.click();
    return !!btn;
  })()`)
  let kbState = null
  for (let i = 0; i < 60; i++) {
    kbState = await evaluate(`(() => {
      const answer = document.querySelector('.answer');
      const asking = [...document.querySelectorAll('button')].some((b) => b.innerText.includes('停止'));
      return {
        asking,
        textLen: answer ? answer.innerText.length : 0,
        hasMdNode: !!document.querySelector('.answer .md-p, .answer .md-h, .answer .md-list, .answer .md-table'),
        cites: document.querySelectorAll('.cite').length,
        error: (document.querySelector('.error') || {}).innerText || '',
      };
    })()`)
    if (!kbState.asking && kbState.textLen > 0) break
    await sleep(1000)
  }
  results.knowledge.answer = kbState
  await shot('50-feat-knowledge')
}

/* 7. 项目详情：新建任务 → 校验 → 清理 */
await goto('/projects', 2600)
await evaluate(`document.querySelector('.project')?.click(); true`)
await sleep(3000)
const projectId = await evaluate(`Number(location.hash.split('/').pop())`)
await evaluate(`document.querySelector('.fab')?.click(); true`)
await sleep(900)
await evaluate(`(() => { const i = document.querySelector('.create input'); if (i) i.focus(); return !!i; })()`)
await send('Input.insertText', { text: '移动端创建测试' })
await sleep(200)
await evaluate(`(() => {
  const btn = [...document.querySelectorAll('.create button')].find((b) => b.innerText.trim() === '创建');
  if (btn) btn.click();
  return !!btn;
})()`)
await sleep(3500)
results.createTask = await evaluate(`(() => ({
  appeared: document.body.innerText.includes('移动端创建测试'),
  tasks: document.querySelectorAll('.task').length,
}))()`)
await shot('51-feat-create-task')

// 清理：找到刚建的任务并软删除
const token = await evaluate(`localStorage.getItem('astra.token')`)
const wsId = await evaluate(`localStorage.getItem('astra.workspace.id')`)
const listed = await (await fetch(`${API}/projects/${projectId}/tasks?size=100`, {
  headers: { Authorization: `Bearer ${token}`, 'X-Workspace-Id': String(wsId) },
})).json()
let cleaned = 0
for (const t of listed?.data?.items ?? []) {
  if (t.title === '移动端创建测试') {
    await fetch(`${API}/tasks/${t.id}`, {
      method: 'DELETE',
      headers: { Authorization: `Bearer ${token}`, 'X-Workspace-Id': String(wsId) },
    })
    cleaned += 1
  }
}
results.cleaned = cleaned

const badCalls = apiCalls.filter((c) => c.status >= 400)
const pass =
  results.home.hasWorkspaceChip === true &&
  results.home.shortcuts === 4 &&
  results.home.metrics === 4 &&
  results.switchSheet.items >= 1 &&
  results.myTasks.hasBar === true &&
  results.activities.events >= 0 &&
  results.team.members >= 1 &&
  results.knowledge.offline === false &&
  results.knowledge.hasComposer === true &&
  results.createTask.appeared === true &&
  badCalls.length === 0 &&
  pageErrors.length === 0

const report = { base: BASE, api: API, results, apiCallCount: apiCalls.length, badCalls, pageErrors, pass }
fs.writeFileSync(path.resolve('logs/e2e-mobile-features.json'), JSON.stringify(report, null, 2))
console.log(JSON.stringify({ results, badCalls, pageErrors, pass }, null, 2))

ws.close(); chrome.kill()
try { execSync(`rmdir /s /q "${USER_DIR}"`, { stdio: 'ignore' }) } catch { /* ignore */ }
