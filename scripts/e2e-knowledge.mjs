// 知识库页面连通性检查：连接成功时应当展示知识库列表与文档数，而不是"未连接"
// 用法：node scripts/e2e-knowledge.mjs（需后端已配置 WEKNORA_BASE_URL / WEKNORA_API_KEY）
import { spawn, execSync } from 'node:child_process'
import fs from 'node:fs'
import path from 'node:path'
import os from 'node:os'

const CHROME = 'C:\\Program Files\\Google\\Chrome\\Application\\chrome.exe'
const PORT = 9227
const BASE = 'http://127.0.0.1:5173'
const API = 'http://127.0.0.1:8080/api'
const OUT = path.resolve('logs/shots')
const sleep = (ms) => new Promise((r) => setTimeout(r, ms))

const chrome = spawn(CHROME, [
  '--headless=new', `--remote-debugging-port=${PORT}`,
  `--user-data-dir=${path.join(os.tmpdir(), 'astra-kb-' + Date.now())}`,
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

async function main() {
  await new Promise((r) => setTimeout(r, 300))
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

  await send('Page.navigate', { url: `${BASE}/login` })
  await sleep(2500)
  await evaluate(`localStorage.setItem('astra.token', ${JSON.stringify(token)});
                  localStorage.setItem('astra.workspace.id', ${JSON.stringify(String(wsId))}); true`)
  await send('Page.navigate', { url: `${BASE}/knowledge` })
  await sleep(5000)

  const state = await evaluate(`(() => {
    const text = document.body.innerText.replace(/\\s+/g, ' ');
    return {
      notConnected: text.includes('知识库未连接'),
      hasKbName: text.includes('基层一表通'),
      snippet: text.slice(0, 260),
    };
  })()`)
  const shot = await send('Page.captureScreenshot', { format: 'png' })
  fs.writeFileSync(path.join(OUT, '22-knowledge-connected.png'), Buffer.from(shot.data, 'base64'))

  const result = { ...state, pass: !state.notConnected && state.hasKbName, pageErrors }
  fs.writeFileSync(path.resolve('logs/e2e-knowledge.json'), JSON.stringify(result, null, 2))
  console.log(JSON.stringify(result, null, 2))

  ws.close()
  chrome.kill()
  try { execSync(`rmdir /s /q "${path.join(os.tmpdir(), 'astra-kb-' + Date.now())}"`, { stdio: 'ignore' }) } catch { /* ignore */ }
}

main().catch((e) => { console.error('FAILED:', e.message); process.exit(1) })
