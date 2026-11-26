// 设置页模型配置检查：服务商预设（含 Ollama Cloud）+ 拉取模型按钮
// 用法：node scripts/e2e-settings-llm.mjs（后端可用；拉取模型需配置可访问的 baseUrl，如 mock）
import { spawn, execSync } from 'node:child_process'
import fs from 'node:fs'
import path from 'node:path'
import os from 'node:os'

const CHROME = 'C:\\Program Files\\Google\\Chrome\\Application\\chrome.exe'
const PORT = 9229
const BASE = 'http://127.0.0.1:5173'
const API = 'http://127.0.0.1:8080/api'
const OUT = path.resolve('logs/shots')
const sleep = (ms) => new Promise((r) => setTimeout(r, ms))

const chrome = spawn(CHROME, [
  '--headless=new', `--remote-debugging-port=${PORT}`,
  `--user-data-dir=${path.join(os.tmpdir(), 'astra-set-' + Date.now())}`,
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

async function waitCdp() {
  for (let i = 0; i < 60; i++) {
    try {
      const r = await fetch(`http://127.0.0.1:${PORT}/json/list`)
      if (r.ok) return r.json()
    } catch { /* 等 Chrome 起来 */ }
    await sleep(500)
  }
  throw new Error('CDP 未就绪')
}

async function main() {
  const list = await waitCdp()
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
  await send('Page.navigate', { url: `${BASE}/settings` })
  await sleep(3500)

  // antdv-next 的选择器内容节点是 .ant-select-content（旧版叫 .ant-select-selector）
  const clickSelect = async (index) => {
    await evaluate(`(() => {
      const s = document.querySelectorAll('.ant-select')[${index}];
      if (!s) return false;
      const hit = s.querySelector('.ant-select-content') || s;
      ['mousedown','mouseup','click'].forEach((t) => hit.dispatchEvent(new MouseEvent(t, { bubbles: true })));
      return true;
    })()`)
    await sleep(800)
  }
  const closeDropdown = async () => {
    await evaluate(`document.body.dispatchEvent(new MouseEvent('mousedown', { bubbles: true })); true`)
    await sleep(300)
  }

  // 1) 拉取模型
  await evaluate(`(() => {
    const btn = [...document.querySelectorAll('button')].find((b) => b.innerText.includes('拉取模型'));
    if (btn) btn.click();
    return true;
  })()`)
  await sleep(3000)
  await clickSelect(1)
  const fetchedModels = await evaluate(`[...document.querySelectorAll('.ant-select-item-option')].map((o) => o.textContent.trim())`)
  await closeDropdown()

  // 2) 服务商预设：Ollama Cloud 是否存在、选中后是否自动填 baseUrl
  await clickSelect(0)
  const presets = await evaluate(`[...document.querySelectorAll('.ant-select-item-option')].map((o) => o.textContent.trim())`)
  const picked = await evaluate(`(() => {
    const opt = [...document.querySelectorAll('.ant-select-item-option')].find((o) => o.textContent.includes('Ollama Cloud'));
    if (!opt) return false;
    opt.dispatchEvent(new MouseEvent('click', { bubbles: true }));
    return true;
  })()`)
  await sleep(900)
  const baseUrlValue = await evaluate(`(() => {
    const input = [...document.querySelectorAll('input')].find((i) => (i.placeholder || '').includes('api.deepseek.com'));
    return input ? input.value : null;
  })()`)
  await closeDropdown()

  const shot = await send('Page.captureScreenshot', { format: 'png' })
  fs.mkdirSync(OUT, { recursive: true })
  fs.writeFileSync(path.join(OUT, '23-settings-llm-ollama.png'), Buffer.from(shot.data, 'base64'))

  const result = {
    presets,
    hasOllamaCloud: presets.some((p) => p.includes('Ollama Cloud')),
    pickedOllamaCloud: picked,
    baseUrlAfterPreset: baseUrlValue,
    fetchedModels,
    pass:
      presets.some((p) => p.includes('Ollama Cloud')) &&
      picked === true &&
      baseUrlValue === 'https://ollama.com' &&
      fetchedModels.length > 0,
    pageErrors,
  }
  fs.writeFileSync(path.resolve('logs/e2e-settings-llm.json'), JSON.stringify(result, null, 2))
  console.log(JSON.stringify(result, null, 2))

  ws.close()
  chrome.kill()
  try { execSync(`rmdir /s /q "${path.join(os.tmpdir(), 'astra-set-' + Date.now())}"`, { stdio: 'ignore' }) } catch { /* ignore */ }
}

main().catch((e) => { console.error('FAILED:', e.message); process.exit(1) })
