// 知识库页改版验证：
//  1) 问答区占据主区域（高度占比）
//  2) 文档改为抽屉，且页面不再有上传入口
//  3) 问答答案用 Markdown 组件渲染
//  4) AI 助手页的 Markdown 渲染在重构后仍然正常
import { spawn, execSync } from 'node:child_process'
import fs from 'node:fs'
import path from 'node:path'
import os from 'node:os'

const CHROME = 'C:\\Program Files\\Google\\Chrome\\Application\\chrome.exe'
const PORT = 9233
const BASE = 'http://127.0.0.1:5173'
const API = 'http://127.0.0.1:8080/api'
const OUT = path.resolve('logs/shots')
const sleep = (ms) => new Promise((r) => setTimeout(r, ms))

const chrome = spawn(CHROME, [
  '--headless=new', `--remote-debugging-port=${PORT}`,
  `--user-data-dir=${path.join(os.tmpdir(), 'astra-kblayout-' + Date.now())}`,
  '--no-first-run', '--hide-scrollbars', '--window-size=1680,1000', 'about:blank',
], { stdio: 'ignore' })

let ws
let id = 0
const pending = new Map()
const pageErrors = []

const send = (method, params = {}) => new Promise((resolve, reject) => {
  const mid = ++id
  pending.set(mid, { resolve, reject })
  ws.send(JSON.stringify({ id: mid, method, params }))
  setTimeout(() => { if (pending.has(mid)) { pending.delete(mid); reject(new Error('timeout ' + method)) } }, 40000)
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
    } catch { /* wait */ }
    await sleep(500)
  }
  throw new Error('CDP 未就绪')
}

async function shot(name) {
  const r = await send('Page.captureScreenshot', { format: 'png' })
  fs.mkdirSync(OUT, { recursive: true })
  fs.writeFileSync(path.join(OUT, name + '.png'), Buffer.from(r.data, 'base64'))
}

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

/* ---------------- 知识库页 ---------------- */
await send('Page.navigate', { url: `${BASE}/knowledge` })
await sleep(5000)

const layout = await evaluate(`(() => {
  const main = document.querySelector('.kb-main');
  const chat = document.querySelector('.kb-chat');
  const text = document.body.innerText;
  return {
    hasMain: !!main,
    hasChat: !!chat,
    mainHeight: main ? Math.round(main.getBoundingClientRect().height) : 0,
    chatHeight: chat ? Math.round(chat.getBoundingClientRect().height) : 0,
    chatRatio: main && chat ? +(chat.getBoundingClientRect().height / main.getBoundingClientRect().height).toFixed(2) : 0,
    hasUploadText: text.includes('把文件拖到这里'),
    hasUploadDom: !!document.querySelector('.doc-upload, .ant-upload-drag'),
    hasDocsButton: text.includes('查看文档'),
    hasWeKnoraHint: text.includes('WeKnora 后台'),
  };
})()`)

// 打开文档抽屉
await evaluate(`(() => {
  const btn = [...document.querySelectorAll('button')].find((b) => b.innerText.includes('查看文档'));
  if (btn) btn.click();
  return !!btn;
})()`)
await sleep(1500)
const drawer = await evaluate(`(() => {
  const d = document.querySelector('.ant-drawer');
  return {
    open: !!d,
    rows: document.querySelectorAll('.ant-drawer .ant-table-tbody tr.ant-table-row').length,
    hasDelete: (d ? d.innerText : '').includes('删除'),
    hasHint: (d ? d.innerText : '').includes('WeKnora 后台'),
  };
})()`)
await shot('24-kb-docs-drawer')
await evaluate(`(() => {
  const close = document.querySelector('.ant-drawer-close');
  if (close) close.click();
  return true;
})()`)
await sleep(800)
await shot('25-kb-chat-main')

// 提问，验证答案用 Markdown 组件渲染（WeKnora 未连接时跳过）
let answerProbe = { skipped: true }
const connected = await evaluate(`!document.body.innerText.includes('知识库未连接')`)
if (connected) {
  await evaluate(`(() => {
    const ta = document.querySelector('.kb-chat__input textarea') || document.querySelector('.kb-chat textarea');
    if (!ta) return false;
    const setter = Object.getOwnPropertyDescriptor(window.HTMLTextAreaElement.prototype, 'value').set;
    setter.call(ta, '用一句话说明这个知识库主要讲什么');
    ta.dispatchEvent(new Event('input', { bubbles: true }));
    return true;
  })()`)
  await sleep(400)
  await evaluate(`(() => {
    const btn = [...document.querySelectorAll('button')].find((b) => b.innerText.trim() === '提问');
    if (btn) btn.click();
    return !!btn;
  })()`)
  for (let i = 0; i < 30; i++) {
    const done = await evaluate(`(() => {
      const stop = [...document.querySelectorAll('button')].some((b) => b.innerText.includes('停止'));
      const md = document.querySelector('.qa__answer.markdown-view, .qa__answer .markdown-view, .qa__answer');
      return !stop && !!md;
    })()`)
    if (done) break
    await sleep(1000)
  }
  answerProbe = await evaluate(`(() => {
    const body = document.querySelector('.qa__answer');
    return {
      skipped: false,
      exists: !!body,
      isMarkdownView: !!document.querySelector('.markdown-view'),
      hasMdNode: !!document.querySelector('.md-p, .md-h, .md-list'),
      textLen: body ? body.innerText.length : 0,
      snippet: body ? body.innerText.replace(/\\s+/g, ' ').slice(0, 80) : '',
    };
  })()`)
  await shot('26-kb-chat-answer')
}

/* ---------------- AI 助手页（回归） ---------------- */
await send('Page.navigate', { url: `${BASE}/ai` })
await sleep(6000)
const aiProbe = await evaluate(`(() => {
  const ta = document.querySelector('textarea');
  if (!ta) return { error: 'no textarea' };
  ta.focus();
  return { sent: true };
})()`)
let aiMarkdown = { skipped: true }
if (!aiProbe.error) {
  // 用 CDP 的真实输入事件，才能触发 v-model 与 Enter 发送
  await send('Input.insertText', { text: '列出三条本周重点' })
  await sleep(300)
  await send('Input.dispatchKeyEvent', {
    type: 'keyDown', key: 'Enter', code: 'Enter',
    windowsVirtualKeyCode: 13, nativeVirtualKeyCode: 13,
  })
  await send('Input.dispatchKeyEvent', {
    type: 'keyUp', key: 'Enter', code: 'Enter',
    windowsVirtualKeyCode: 13, nativeVirtualKeyCode: 13,
  })
  for (let i = 0; i < 30; i++) {
    const ok = await evaluate(`(() => {
      const el = document.querySelector('.msg--assistant .msg__bubble');
      return !!el && el.innerText.trim().length > 0;
    })()`)
    if (ok) break
    await sleep(1000)
  }
  aiMarkdown = await evaluate(`(() => {
    const el = document.querySelector('.msg--assistant .msg__bubble');
    return {
      skipped: false,
      // AI 助手页仍用 v-html 直接渲染（共用 utils/markdown.ts），所以看 .md-* 节点
      hasMdNode: !!document.querySelector('.msg--assistant .md-p, .msg--assistant .md-h, .msg--assistant .md-list'),
      bubbleSnippet: (el?.innerText || '').replace(/\\s+/g, ' ').slice(0, 60),
    };
  })()`)
  await shot('27-ai-markdown')
}

const result = {
  layout,
  drawer,
  answerProbe,
  aiMarkdown,
  pass:
    layout.chatRatio >= 0.8 &&
    !layout.hasUploadText &&
    !layout.hasUploadDom &&
    drawer.open &&
    drawer.rows > 0 &&
    (answerProbe.skipped || answerProbe.isMarkdownView) &&
    (aiMarkdown.skipped || aiMarkdown.hasMdNode),
  pageErrors,
}
fs.writeFileSync(path.resolve('logs/e2e-kb-layout.json'), JSON.stringify(result, null, 2))
console.log(JSON.stringify(result, null, 2))

ws.close()
chrome.kill()
try { execSync(`rmdir /s /q "${path.join(os.tmpdir(), 'astra-kblayout-' + Date.now())}"`, { stdio: 'ignore' }) } catch { /* ignore */ }
