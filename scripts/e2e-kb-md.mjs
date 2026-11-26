// 用真实 WeKnora 回答检查知识库答案的 Markdown 是否真的被渲染成 DOM
// 断言：出现 .md-h / .md-list，且可见文本里不再残留 ## 或 ** 等原始标记
import { spawn, execSync } from 'node:child_process'
import fs from 'node:fs'
import path from 'node:path'
import os from 'node:os'

const CHROME = 'C:\\Program Files\\Google\\Chrome\\Application\\chrome.exe'
const PORT = 9239
const BASE = 'http://127.0.0.1:5173'
const API = 'http://127.0.0.1:8080/api'
const OUT = path.resolve('logs/shots')
const QUESTION = '一表通系统有哪三种角色？各自职责是什么？'
const sleep = (ms) => new Promise((r) => setTimeout(r, ms))

const chrome = spawn(CHROME, [
  '--headless=new', `--remote-debugging-port=${PORT}`,
  `--user-data-dir=${path.join(os.tmpdir(), 'astra-md-' + Date.now())}`,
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
  setTimeout(() => { if (pending.has(mid)) { pending.delete(mid); rej(new Error('timeout ' + m)) } }, 60000)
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
const wsId = login.data.workspaces[0].id

await send('Page.navigate', { url: `${BASE}/login` })
await sleep(2500)
await evaluate(`localStorage.setItem('astra.token', ${JSON.stringify(token)});
                localStorage.setItem('astra.workspace.id', ${JSON.stringify(String(wsId))}); true`)
await send('Page.navigate', { url: `${BASE}/knowledge` })
await sleep(4500)

await evaluate(`(() => { const ta = document.querySelector('.kb-chat textarea'); if (ta) ta.focus(); return !!ta; })()`)
await send('Input.insertText', { text: QUESTION })
await sleep(300)
await send('Input.dispatchKeyEvent', { type: 'keyDown', key: 'Enter', code: 'Enter', windowsVirtualKeyCode: 13, nativeVirtualKeyCode: 13 })
await send('Input.dispatchKeyEvent', { type: 'keyUp', key: 'Enter', code: 'Enter', windowsVirtualKeyCode: 13, nativeVirtualKeyCode: 13 })

let state = null
for (let i = 0; i < 60; i++) {
  state = await evaluate(`(() => {
    const answering = [...document.querySelectorAll('button')].some((b) => b.innerText.includes('停止'));
    const box = document.querySelector('.qa__answer');
    if (!box) return answering ? { answering } : null;
    const text = box.innerText;
    return {
      answering,
      length: text.length,
      headings: box.querySelectorAll('.md-h').length,
      paragraphs: box.querySelectorAll('.md-p').length,
      listItems: box.querySelectorAll('.md-list li').length,
      strongs: box.querySelectorAll('strong').length,
      rawHashes: (text.match(/^#{1,6}\\s/gm) || []).length,
      rawStars: (text.match(/\\*\\*/g) || []).length,
      kbTags: (text.match(/<kb/g) || []).length,
      markers: (text.match(/\\[\\d+\\]/g) || []).length,
      snippet: text.replace(/\\s+/g, ' ').slice(0, 120),
    };
  })()`)
  if (state && !state.answering && state.length > 0) break
  await sleep(1500)
}

await send('Page.captureScreenshot', { format: 'png' }).then((r) => {
  fs.mkdirSync(OUT, { recursive: true })
  fs.writeFileSync(path.join(OUT, '29-kb-md-rendered.png'), Buffer.from(r.data, 'base64'))
})

const chips = await evaluate(`(() => {
  const box = document.querySelector('.cite-chips');
  if (!box) return null;
  const chip = box.querySelector('.cite-chip');
  return {
    count: box.querySelectorAll('.cite-chip').length,
    rowHeight: Math.round(box.getBoundingClientRect().height),
    chipHeight: chip ? Math.round(chip.getBoundingClientRect().height) : 0,
    singleLine: chip ? getComputedStyle(chip).whiteSpace === 'nowrap' : false,
  };
})()`)

const result = {
  question: QUESTION,
  state,
  chips,
  pass:
    !!state &&
    state.headings >= 2 &&
    state.listItems >= 2 &&
    state.rawHashes === 0 &&
    state.rawStars === 0 &&
    state.kbTags === 0 &&
    (!chips || chips.rowHeight <= 48),
  pageErrors,
}
fs.writeFileSync(path.resolve('logs/e2e-kb-md.json'), JSON.stringify(result, null, 2))
console.log(JSON.stringify(result, null, 2))

ws.close(); chrome.kill()
try { execSync(`rmdir /s /q "${path.join(os.tmpdir(), 'astra-md-' + Date.now())}"`, { stdio: 'ignore' }) } catch { /* ignore */ }
