// 复现/验证：项目详情页新建任务后，看板与列表是否无需刷新即可看到新任务
// 用法：node scripts/e2e-task-create.mjs
import { spawn, execSync } from 'node:child_process'
import fs from 'node:fs'
import path from 'node:path'
import os from 'node:os'

const CHROME = 'C:\\Program Files\\Google\\Chrome\\Application\\chrome.exe'
const PORT = 9225
const BASE = 'http://127.0.0.1:5173'
const API = 'http://127.0.0.1:8080/api'
const OUT = path.resolve('logs/shots')
const sleep = (ms) => new Promise((r) => setTimeout(r, ms))

const TITLE = '自动刷新验证-' + Date.now().toString().slice(-6)

const chrome = spawn(CHROME, [
  '--headless=new', `--remote-debugging-port=${PORT}`,
  `--user-data-dir=${path.join(os.tmpdir(), 'astra-task-' + Date.now())}`,
  '--no-first-run', '--no-default-browser-check', '--hide-scrollbars', '--window-size=1680,1000', 'about:blank',
], { stdio: 'ignore' })

let ws
let id = 0
const pending = new Map()
const pageErrors = []

const send = (method, params = {}) => new Promise((resolve, reject) => {
  const mid = ++id
  pending.set(mid, { resolve, reject })
  ws.send(JSON.stringify({ id: mid, method, params }))
  setTimeout(() => { if (pending.has(mid)) { pending.delete(mid); reject(new Error('timeout ' + method)) } }, 30000)
})

async function evaluate(expression) {
  const res = await send('Runtime.evaluate', { expression, awaitPromise: true, returnByValue: true, userGesture: true })
  if (res.exceptionDetails) throw new Error(res.exceptionDetails.exception?.description || res.exceptionDetails.text)
  return res.result?.value
}

async function shot(name) {
  const r = await send('Page.captureScreenshot', { format: 'png' })
  fs.writeFileSync(path.join(OUT, name + '.png'), Buffer.from(r.data, 'base64'))
}

async function goto(url) {
  await send('Page.navigate', { url })
  await sleep(800)
  await sleep(2200)
}

async function main() {
  await new Promise((r) => setTimeout(r, 300))
  const v = await (await fetch(`http://127.0.0.1:${PORT}/json/version`)).json()
  const list = await (await fetch(`http://127.0.0.1:${PORT}/json/list`)).json()
  ws = new WebSocket(list.find((t) => t.type === 'page').webSocketDebuggerUrl)
  ws.addEventListener('message', (ev) => {
    const m = JSON.parse(ev.data)
    if (m.id && pending.has(m.id)) {
      const { resolve, reject } = pending.get(m.id)
      pending.delete(m.id)
      m.error ? reject(new Error(m.error.message)) : resolve(m.result)
      return
    }
    if (m.method === 'Runtime.exceptionThrown') {
      pageErrors.push((m.params.exceptionDetails.exception?.description || '').slice(0, 300))
    }
  })
  await new Promise((r) => ws.addEventListener('open', r, { once: true }))
  await send('Page.enable')
  await send('Runtime.enable')
  await send('Emulation.setDeviceMetricsOverride', { width: 1680, height: 1000, deviceScaleFactor: 1, mobile: false })

  const login = await (await fetch(`${API}/auth/login`, {
    method: 'POST', headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ email: 'admin@inspur.com', password: 'bsp@1&BSP@2' }),
  })).json()
  const token = login.data.token
  const wsId = login.data.workspaces[0].id
  const projects = await (await fetch(`${API}/projects?size=10`, {
    headers: { Authorization: `Bearer ${token}`, 'X-Workspace-Id': String(wsId) },
  })).json()
  const projectId = projects.data.items[0].id

  await goto(`${BASE}/login`)
  await evaluate(`localStorage.setItem('astra.token', ${JSON.stringify(token)});
                  localStorage.setItem('astra.workspace.id', ${JSON.stringify(String(wsId))}); true`)

  await goto(`${BASE}/projects/${projectId}`)
  await sleep(1500)

  const before = await evaluate(`(() => ({
    cards: document.querySelectorAll('.kanban-card').length,
    hasTitle: document.body.innerText.includes(${JSON.stringify(TITLE)}),
  }))()`)

  // 点「新建任务」
  const opened = await evaluate(`(() => {
    const btn = [...document.querySelectorAll('button')].find((b) => b.innerText.trim().includes('新建任务'));
    if (!btn) return 'no-button';
    btn.click();
    return 'clicked';
  })()`)
  await sleep(900)

  // 填标题：用原生 setter 触发 Vue 的 v-model
  const filled = await evaluate(`(() => {
    const input = [...document.querySelectorAll('.ant-modal input')]
      .find((i) => (i.placeholder || '').includes('一句话写清楚'));
    if (!input) return 'no-input';
    const setter = Object.getOwnPropertyDescriptor(window.HTMLInputElement.prototype, 'value').set;
    setter.call(input, ${JSON.stringify(TITLE)});
    input.dispatchEvent(new Event('input', { bubbles: true }));
    input.dispatchEvent(new Event('change', { bubbles: true }));
    return 'filled';
  })()`)
  await sleep(300)

  // 提交
  const submitted = await evaluate(`(() => {
    const btns = [...document.querySelectorAll('.ant-modal button')];
    const ok = btns.find((b) => b.innerText.trim() === '创建任务');
    if (!ok) return 'no-ok';
    ok.click();
    return 'clicked';
  })()`)
  await sleep(3000)

  const afterBoard = await evaluate(`(() => ({
    modalStillOpen: !!document.querySelector('.ant-modal-root .ant-modal-wrap:not([style*="display: none"])'),
    cards: document.querySelectorAll('.kanban-card').length,
    boardHasTitle: document.body.innerText.includes(${JSON.stringify(TITLE)}),
    bodySnippet: document.body.innerText.replace(/\\s+/g, ' ').slice(0, 200),
  }))()`)
  await shot('19-after-create-board')

  // 切到「列表」页签，看是否也出现
  await evaluate(`(() => {
    const t = [...document.querySelectorAll('.ant-tabs-tab')].find((x) => x.innerText.trim() === '列表');
    if (t) t.click();
    return !!t;
  })()`)
  await sleep(2000)
  const afterList = await evaluate(`(() => ({
    listHasTitle: document.body.innerText.includes(${JSON.stringify(TITLE)}),
    rows: document.querySelectorAll('.ant-table-tbody tr.ant-table-row').length,
  }))()`)
  await shot('20-after-create-list')

  // 走一遍其余页签，确认重构后四个页签都能正常渲染
  const tabs = {}
  for (const [key, label, probe] of [
    ['gantt', '甘特', '今天'],
    ['overview', '概况', '里程碑'],
  ]) {
    await evaluate(`(() => {
      const t = [...document.querySelectorAll('.ant-tabs-tab')].find((x) => x.innerText.trim() === ${JSON.stringify(label)});
      if (t) t.click();
      return !!t;
    })()`)
    await sleep(1800)
    tabs[key] = await evaluate(`(() => ({
      text: document.body.innerText.replace(/\\s+/g, ' ').includes(${JSON.stringify(probe)}),
      emptyState: document.body.innerText.includes('建设中'),
    }))()`)
    await shot('21-tab-' + key)
  }

  // 清理本次测试创建的任务，避免污染演示数据
  const listAfter = await (await fetch(`${API}/projects/${projectId}/tasks?size=200`, {
    headers: { Authorization: `Bearer ${token}`, 'X-Workspace-Id': String(wsId) },
  })).json()
  let cleaned = 0
  for (const t of listAfter?.data?.items ?? []) {
    if ((t.title || '').startsWith('自动刷新验证')) {
      await fetch(`${API}/tasks/${t.id}`, {
        method: 'DELETE',
        headers: { Authorization: `Bearer ${token}`, 'X-Workspace-Id': String(wsId) },
      })
      cleaned += 1
    }
  }

  const result = {
    title: TITLE,
    projectId,
    before,
    opened, filled, submitted,
    afterBoard,
    afterList,
    tabs,
    cleaned,
    pass: afterBoard.boardHasTitle && afterList.listHasTitle && tabs.gantt.text && tabs.overview.text,
    pageErrors,
  }
  fs.writeFileSync(path.resolve('logs/e2e-task-create.json'), JSON.stringify(result, null, 2))
  console.log(JSON.stringify(result, null, 2))

  ws.close()
  chrome.kill()
  try { execSync(`rmdir /s /q "${path.join(os.tmpdir(), 'astra-task-' + Date.now())}"`, { stdio: 'ignore' }) } catch { /* ignore */ }
}

main().catch((e) => { console.error('FAILED:', e.message); process.exit(1) })
