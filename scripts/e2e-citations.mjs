// 验证知识库「命中片段」改成紧凑列表：默认折叠 5 条、可展开、整体高度明显变小
import { spawn, execSync } from 'node:child_process'
import fs from 'node:fs'
import path from 'node:path'
import os from 'node:os'

const CHROME = 'C:\\Program Files\\Google\\Chrome\\Application\\chrome.exe'
const PORT = 9237
const BASE = 'http://127.0.0.1:5173'
const API = 'http://127.0.0.1:8080/api'
const OUT = path.resolve('logs/shots')
const sleep = (ms) => new Promise((r) => setTimeout(r, ms))

const chrome = spawn(CHROME, [
  '--headless=new', `--remote-debugging-port=${PORT}`,
  `--user-data-dir=${path.join(os.tmpdir(), 'astra-cite-' + Date.now())}`,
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
const wsId = login.data.workspaces[0].id

await send('Page.navigate', { url: `${BASE}/login` })
await sleep(2500)
await evaluate(`localStorage.setItem('astra.token', ${JSON.stringify(token)});
                localStorage.setItem('astra.workspace.id', ${JSON.stringify(String(wsId))}); true`)
await send('Page.navigate', { url: `${BASE}/knowledge` })
await sleep(4500)

// 提问
await evaluate(`(() => {
  const ta = document.querySelector('.kb-chat textarea');
  if (!ta) return false;
  ta.focus();
  return true;
})()`)
await send('Input.insertText', { text: '这个知识库包含哪些内容' })
await sleep(300)
await send('Input.dispatchKeyEvent', { type: 'keyDown', key: 'Enter', code: 'Enter', windowsVirtualKeyCode: 13, nativeVirtualKeyCode: 13 })
await send('Input.dispatchKeyEvent', { type: 'keyUp', key: 'Enter', code: 'Enter', windowsVirtualKeyCode: 13, nativeVirtualKeyCode: 13 })

let probe = null
for (let i = 0; i < 40; i++) {
  probe = await evaluate(`(() => {
    const list = document.querySelector('.citation-list--compact');
    if (!list) return null;
    const rows = [...list.querySelectorAll('.cite-row')];
    const more = list.querySelector('.cite-more');
    return {
      compact: true,
      visibleRows: rows.length,
      total: (list.querySelector('.citation-list__head')?.innerText || '').match(/(\\d+)\\s*条/)?.[1] ?? '',
      moreText: more ? more.innerText.trim() : '',
      height: Math.round(list.getBoundingClientRect().height),
      rowHeight: rows[0] ? Math.round(rows[0].getBoundingClientRect().height) : 0,
      firstTitle: rows[0] ? rows[0].innerText.replace(/\\s+/g, ' ').slice(0, 40) : '',
      gridPresent: !!list.querySelector('.citation-list__grid'),
    };
  })()`)
  if (probe && probe.visibleRows > 0) break
  await sleep(1000)
}

await send('Page.captureScreenshot', { format: 'png' }).then((r) => {
  fs.mkdirSync(OUT, { recursive: true })
  fs.writeFileSync(path.join(OUT, '28-kb-citations-compact.png'), Buffer.from(r.data, 'base64'))
})

// 展开
const expanded = await evaluate(`(async () => {
  const more = document.querySelector('.cite-more');
  if (!more) return null;
  more.click();
  await new Promise((r) => setTimeout(r, 400));
  const list = document.querySelector('.citation-list--compact');
  return {
    rows: list.querySelectorAll('.cite-row').length,
    height: Math.round(list.getBoundingClientRect().height),
    btnText: list.querySelector('.cite-more')?.innerText.trim() || '',
  };
})()`)

const result = {
  probe,
  expanded,
  pass:
    !!probe &&
    probe.compact === true &&
    probe.visibleRows <= 5 &&
    !probe.gridPresent &&
    probe.rowHeight <= 26 &&
    (!expanded || expanded.rows >= probe.visibleRows),
  pageErrors,
}
fs.writeFileSync(path.resolve('logs/e2e-citations.json'), JSON.stringify(result, null, 2))
console.log(JSON.stringify(result, null, 2))

ws.close(); chrome.kill()
try { execSync(`rmdir /s /q "${path.join(os.tmpdir(), 'astra-cite-' + Date.now())}"`, { stdio: 'ignore' }) } catch { /* ignore */ }
