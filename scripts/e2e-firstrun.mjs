// 生产首次启动冒烟：库里只有管理员、没有任何演示数据时，前端应当给出引导而不是报错
// 用法：先以 prod profile + 空库启动后端，再 node scripts/e2e-firstrun.mjs
import { spawn, execSync } from 'node:child_process'
import fs from 'node:fs'
import path from 'node:path'
import os from 'node:os'

const CHROME = 'C:\\Program Files\\Google\\Chrome\\Application\\chrome.exe'
const PORT = 9223
const BASE = 'http://127.0.0.1:5173'
const API = process.env.FIRSTRUN_API || 'http://127.0.0.1:8080/api'
const OUT_DIR = path.resolve('logs/shots')
const sleep = (ms) => new Promise((r) => setTimeout(r, ms))

async function waitFor(fn, timeout = 20000) {
  const start = Date.now()
  while (Date.now() - start < timeout) {
    try {
      const v = await fn()
      if (v) return v
    } catch { /* retry */ }
    await sleep(300)
  }
  throw new Error('timeout')
}

fs.mkdirSync(OUT_DIR, { recursive: true })
const userDataDir = path.join(os.tmpdir(), 'astra-firstrun-' + Date.now())
const chrome = spawn(CHROME, [
  '--headless=new', `--remote-debugging-port=${PORT}`, `--user-data-dir=${userDataDir}`,
  '--no-first-run', '--no-default-browser-check', '--hide-scrollbars', '--window-size=1680,900', 'about:blank',
], { stdio: 'ignore' })

let ws
let msgId = 0
const pending = new Map()
const pageErrors = []

const send = (method, params = {}) => new Promise((resolve, reject) => {
  const id = ++msgId
  pending.set(id, { resolve, reject })
  ws.send(JSON.stringify({ id, method, params }))
  setTimeout(() => { if (pending.has(id)) { pending.delete(id); reject(new Error('timeout ' + method)) } }, 30000)
})

async function evaluate(expression) {
  const res = await send('Runtime.evaluate', { expression, awaitPromise: true, returnByValue: true, userGesture: true })
  if (res.exceptionDetails) throw new Error(res.exceptionDetails.exception?.description || res.exceptionDetails.text)
  return res.result?.value
}

async function shot(name) {
  const res = await send('Page.captureScreenshot', { format: 'png' })
  fs.writeFileSync(path.join(OUT_DIR, name + '.png'), Buffer.from(res.data, 'base64'))
}

async function goto(url) {
  await send('Page.navigate', { url })
  await sleep(700)
  await waitFor(async () => (await evaluate('document.readyState')) === 'complete')
  await sleep(2200)
}

async function main() {
  const version = await waitFor(async () => {
    const r = await fetch(`http://127.0.0.1:${PORT}/json/version`)
    return r.ok ? r.json() : null
  }, 30000)
  const list = await (await fetch(`http://127.0.0.1:${PORT}/json/list`)).json()
  ws = new WebSocket(list.find((t) => t.type === 'page').webSocketDebuggerUrl)
  ws.addEventListener('message', (ev) => {
    const msg = JSON.parse(ev.data)
    if (msg.id && pending.has(msg.id)) {
      const { resolve, reject } = pending.get(msg.id)
      pending.delete(msg.id)
      msg.error ? reject(new Error(msg.error.message)) : resolve(msg.result)
      return
    }
    if (msg.method === 'Runtime.exceptionThrown') {
      pageErrors.push((msg.params.exceptionDetails.exception?.description || msg.params.exceptionDetails.text || '').slice(0, 300))
    }
  })
  await new Promise((r) => ws.addEventListener('open', r, { once: true }))
  await send('Page.enable')
  await send('Runtime.enable')
  await send('Emulation.setDeviceMetricsOverride', { width: 1680, height: 900, deviceScaleFactor: 1, mobile: false })

  // 用后端的真实登录拿 token（库是空的，只有内置管理员）
  const login = await (await fetch(`${API}/auth/login`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ email: 'admin@inspur.com', password: 'bsp@1&BSP@2' }),
  })).json()
  if (!login?.data?.token) throw new Error('登录失败：' + JSON.stringify(login).slice(0, 200))
  const token = login.data.token
  const users = await (await fetch(`${API}/admin/users`, { headers: { Authorization: `Bearer ${token}` } })).json()
  const wsList = await (await fetch(`${API}/admin/workspaces`, { headers: { Authorization: `Bearer ${token}` } })).json()

  await goto(`${BASE}/login`)
  await evaluate(`localStorage.setItem('astra.token', ${JSON.stringify(token)}); localStorage.removeItem('astra.workspace.id'); true`)

  const results = []
  for (const [name, route, keywords] of [
    ['dashboard-empty', '/dashboard', ['工作区']],
    ['projects-empty', '/projects', ['工作区']],
    ['admin-workspaces-empty', '/admin/workspaces', ['工作区管理']],
  ]) {
    await goto(BASE + route)
    const text = await evaluate('document.body.innerText')
    await shot('18-firstrun-' + name)
    results.push({
      name,
      ok: keywords.some((k) => text.includes(k)),
      hasCta: text.includes('去创建工作区'),
      snippet: text.replace(/\s+/g, ' ').slice(120, 320),
      chars: text.length,
    })
  }

  const report = {
    checkedAt: new Date().toISOString(),
    browser: version.Browser,
    accounts: users?.data?.total,
    workspaces: wsList?.data?.length,
    pages: results,
    pageErrors,
  }
  fs.writeFileSync(path.resolve('logs/e2e-firstrun.json'), JSON.stringify(report, null, 2))
  console.log(JSON.stringify(report, null, 2))

  ws.close()
  chrome.kill()
  try { execSync(`rmdir /s /q "${userDataDir}"`, { stdio: 'ignore' }) } catch { /* ignore */ }
}

main().catch((e) => { console.error('FIRSTRUN FAILED:', e.message); process.exit(1) })
