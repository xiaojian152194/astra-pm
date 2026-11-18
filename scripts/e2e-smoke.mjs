// Astra PM 端到端冒烟：用 Chrome DevTools Protocol 走一遍所有页面
// 用法：node scripts/e2e-smoke.mjs
import { spawn, execSync } from 'node:child_process'
import fs from 'node:fs'
import path from 'node:path'
import os from 'node:os'

const CHROME = 'C:\\Program Files\\Google\\Chrome\\Application\\chrome.exe'
const PORT = 9222
const BASE = 'http://127.0.0.1:5173'
const OUT_DIR = path.resolve('logs/shots')
const API = 'http://127.0.0.1:8080/api'

const sleep = (ms) => new Promise((r) => setTimeout(r, ms))

async function waitFor(fn, timeout = 20000, interval = 300) {
  const start = Date.now()
  while (Date.now() - start < timeout) {
    try {
      const v = await fn()
      if (v) return v
    } catch { /* retry */ }
    await sleep(interval)
  }
  throw new Error('waitFor timeout')
}

fs.mkdirSync(OUT_DIR, { recursive: true })
const userDataDir = path.join(os.tmpdir(), 'astra-e2e-' + Date.now())

const chrome = spawn(CHROME, [
  '--headless=new',
  `--remote-debugging-port=${PORT}`,
  `--user-data-dir=${userDataDir}`,
  '--no-first-run',
  '--no-default-browser-check',
  '--hide-scrollbars',
  '--window-size=1680,1050',
  'about:blank',
], { stdio: 'ignore', detached: false })

let ws
let msgId = 0
const pending = new Map()
const consoleErrors = []
const pageErrors = []
let currentLabel = 'boot'

function send(method, params = {}) {
  const id = ++msgId
  return new Promise((resolve, reject) => {
    pending.set(id, { resolve, reject })
    ws.send(JSON.stringify({ id, method, params }))
    setTimeout(() => {
      if (pending.has(id)) {
        pending.delete(id)
        reject(new Error('CDP timeout: ' + method))
      }
    }, 30000)
  })
}

async function evaluate(expression, awaitPromise = true) {
  const res = await send('Runtime.evaluate', {
    expression,
    awaitPromise,
    returnByValue: true,
    userGesture: true,
  })
  if (res.exceptionDetails) {
    throw new Error('eval error: ' + (res.exceptionDetails.exception?.description || res.exceptionDetails.text))
  }
  return res.result?.value
}

async function screenshot(name) {
  const res = await send('Page.captureScreenshot', { format: 'png', captureBeyondViewport: false })
  const file = path.join(OUT_DIR, name + '.png')
  fs.writeFileSync(file, Buffer.from(res.data, 'base64'))
  return file
}

async function goto(url) {
  currentLabel = url
  await send('Page.navigate', { url })
  await sleep(600)
  await waitFor(async () => {
    const ready = await evaluate('document.readyState')
    return ready === 'complete'
  }, 15000)
  await sleep(2200)
}

async function main() {
  // 1. 等 CDP 端口
  const version = await waitFor(async () => {
    const r = await fetch(`http://127.0.0.1:${PORT}/json/version`)
    return r.ok ? r.json() : null
  }, 30000)

  const list = await (await fetch(`http://127.0.0.1:${PORT}/json/list`)).json()
  const page = list.find((t) => t.type === 'page')
  ws = new WebSocket(page.webSocketDebuggerUrl)
  ws.addEventListener('message', (ev) => {
    const msg = JSON.parse(ev.data)
    if (msg.id && pending.has(msg.id)) {
      const { resolve, reject } = pending.get(msg.id)
      pending.delete(msg.id)
      msg.error ? reject(new Error(msg.error.message)) : resolve(msg.result)
      return
    }
    if (msg.method === 'Runtime.consoleAPICalled') {
      const type = msg.params.type
      if (type === 'error' || type === 'warning') {
        const text = msg.params.args.map((a) => a.value ?? a.description ?? a.type).join(' ')
        if (type === 'error') consoleErrors.push({ page: currentLabel, text: text.slice(0, 300) })
      }
    }
    if (msg.method === 'Runtime.exceptionThrown') {
      const d = msg.params.exceptionDetails
      pageErrors.push({ page: currentLabel, text: (d.exception?.description || d.text || '').slice(0, 400) })
    }
    if (msg.method === 'Log.entryAdded' && msg.params.entry.level === 'error') {
      consoleErrors.push({ page: currentLabel, text: ('[log] ' + msg.params.entry.text).slice(0, 300) })
    }
  })
  await new Promise((r) => ws.addEventListener('open', r, { once: true }))

  await send('Page.enable')
  await send('Runtime.enable')
  await send('Log.enable')
  await send('Emulation.setDeviceMetricsOverride', {
    width: 1680, height: 1050, deviceScaleFactor: 1, mobile: false,
  })

  const results = []
  const record = (name, info) => results.push({ name, ...info })

  // 2. 登录页
  await goto(`${BASE}/login`)
  const loginText = await evaluate('document.body.innerText')
  await screenshot('01-login')
  record('login', {
    ok: loginText.includes('Astra'),
    hasForm: loginText.includes('登录'),
    text: loginText.slice(0, 160).replace(/\s+/g, ' '),
  })

  // 3. 通过真实接口拿 token 写入 localStorage（模拟已登录）
  const loginResp = await (await fetch(`${API}/auth/login`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ email: 'admin@inspur.com', password: 'bsp@1&BSP@2' }),
  })).json()
  if (!loginResp?.data?.token) throw new Error('后端登录失败: ' + JSON.stringify(loginResp).slice(0, 200))
  const token = loginResp.data.token
  const wsId = loginResp.data.workspaces[0].id
  const projects = await (await fetch(`${API}/projects?page=0&size=10`, {
    headers: { Authorization: `Bearer ${token}`, 'X-Workspace-Id': String(wsId) },
  })).json()
  const projectId = projects.data.items[0].id

  await evaluate(`localStorage.setItem('astra.token', ${JSON.stringify(token)});
                  localStorage.setItem('astra.workspace.id', ${JSON.stringify(String(wsId))}); true`)

  const pages = [
    ['dashboard', '/dashboard', ['工作台']],
    ['projects', '/projects', ['项目']],
    ['project-detail', `/projects/${projectId}`, ['看板', '列表']],
    ['my-tasks', '/my-tasks', ['我的任务']],
    ['activities', '/activities', ['动态']],
    ['notifications', '/notifications', ['通知']],
    ['team', '/team', ['成员']],
    ['reports', '/reports', ['报表']],
    ['ai', '/ai', ['AI']],
    ['knowledge', '/knowledge', ['知识库']],
    ['settings', '/settings', ['模型']],
    ['admin-users', '/admin/users', ['用户管理', '新建账号']],
  ]

  let idx = 2
  for (const [name, route, keywords] of pages) {
    await goto(BASE + route)
    const text = await evaluate('document.body.innerText')
    const shot = await screenshot(`${String(idx++).padStart(2, '0')}-${name}`)
    const cardCount = await evaluate(`document.querySelectorAll('.ant-card, .ant-table').length`)
    const layout = await evaluate(`(() => ({
      overflowX: document.documentElement.scrollWidth - window.innerWidth,
      viewport: window.innerWidth,
      visibleBlocks: [...document.querySelectorAll('main *, .ant-card')].filter((e) => e.getBoundingClientRect().height > 0).length,
    }))()`)
    record(name, {
      route,
      ok: keywords.some((k) => text.includes(k)),
      hit: keywords.filter((k) => text.includes(k)),
      cards: cardCount,
      overflowX: layout.overflowX,
      chars: text.length,
      snippet: text.slice(0, 220).replace(/\s+/g, ' '),
      shot: path.basename(shot),
    })
  }

  // 4. 用户管理页结构探针（表格是否落在 .page > .surface.panel 里、操作列是否含删除）
  await goto(`${BASE}/admin/users`)
  const adminProbe = await evaluate(`(() => {
    const page = document.querySelector('.page');
    const panel = page && page.querySelector('.surface.panel');
    const table = panel && panel.querySelector('.ant-table');
    const cs = panel ? getComputedStyle(panel) : null;
    const rows = document.querySelectorAll('.ant-table-tbody tr.ant-table-row').length;
    const links = [...document.querySelectorAll('.row-actions a')].map((a) => a.textContent.trim());
    const firstRowLinks = [...(document.querySelectorAll('.row-actions')[0]?.querySelectorAll('a') || [])]
      .map((a) => a.getBoundingClientRect());
    const gaps = firstRowLinks.slice(1).map((r, i) => Math.round(r.left - firstRowLinks[i].right));
    const collapseBtn = document.querySelector('.header-collapse');
    const heading = document.querySelector('.header-heading');
    return {
      hasPageWrapper: Boolean(page),
      hasPanel: Boolean(panel),
      panelPadding: cs ? cs.padding : null,
      panelRadius: cs ? cs.borderRadius : null,
      panelWidth: panel ? Math.round(panel.getBoundingClientRect().width) : 0,
      tableWidth: table ? Math.round(table.getBoundingClientRect().width) : 0,
      rows,
      actions: links.slice(0, 6),
      hasDelete: links.includes('删除'),
      actionGaps: gaps,
      headerTitle: (document.querySelector('.page-title') || {}).textContent || '',
      collapseInHeader: Boolean(collapseBtn && heading && collapseBtn.closest('.app-header')),
      collapseBeforeTitle: Boolean(collapseBtn && heading && collapseBtn.getBoundingClientRect().right <= heading.getBoundingClientRect().left),
    };
  })()`)
  await screenshot('14-admin-probe')
  record('admin-probe', { ok: adminProbe.hasPanel && adminProbe.rows > 0 && adminProbe.hasDelete, ...adminProbe })

  // 4.1 侧栏折叠按钮：点一下应收到 72px，再点应回到 236px
  const siderWidth = () =>
    evaluate(`Math.round(document.querySelector('.app-sider').getBoundingClientRect().width)`)
  const widthExpanded = await siderWidth()
  await evaluate(`document.querySelector('.header-collapse').click(); true`)
  await sleep(700)
  const widthCollapsed = await siderWidth()
  await screenshot('15-sider-collapsed')
  await evaluate(`document.querySelector('.header-collapse').click(); true`)
  await sleep(700)
  const widthRestored = await siderWidth()
  record('sider-collapse', {
    ok: widthCollapsed === 72 && widthRestored === widthExpanded,
    widthExpanded,
    widthCollapsed,
    widthRestored,
  })

  // 4.2 工作区管理页：表格是否渲染、是否只有一行（内蒙浪潮）、进入/编辑/删除是否都在
  await goto(`${BASE}/admin/workspaces`)
  const wsProbe = await evaluate(`(() => {
    const rows = document.querySelectorAll('.ant-table-tbody tr.ant-table-row');
    const links = [...document.querySelectorAll('.row-actions a, .row-actions span')].map((e) => e.textContent.trim());
    return {
      rows: rows.length,
      firstCell: rows[0] ? rows[0].innerText.replace(/\\s+/g, ' ').slice(0, 40) : '',
      links: links.slice(0, 5),
      hasDelete: links.includes('删除'),
    };
  })()`)
  await screenshot('16-admin-workspaces')
  record('admin-workspaces', {
    ok: wsProbe.rows > 0 && wsProbe.hasDelete,
    ...wsProbe,
  })

  // 4.3 侧栏在矮视口下不应该溢出，且菜单区能滚动
  await send('Emulation.setDeviceMetricsOverride', {
    width: 1680, height: 640, deviceScaleFactor: 1, mobile: false,
  })
  await goto(`${BASE}/projects`)
  const siderProbe = await evaluate(`(() => {
    const sider = document.querySelector('.app-sider');
    const nav = document.querySelector('.sider-nav');
    const kids = sider && sider.querySelector('.ant-layout-sider-children');
    if (!sider || !nav) return { error: 'no sider' };
    const before = nav.scrollTop;
    nav.scrollTop = 400;
    const after = nav.scrollTop;
    nav.scrollTop = before;
    return {
      innerHeight: window.innerHeight,
      siderBottom: Math.round(sider.getBoundingClientRect().bottom),
      siderFits: sider.getBoundingClientRect().bottom <= window.innerHeight + 1,
      childrenFlex: kids ? getComputedStyle(kids).display : 'none',
      navClientHeight: nav.clientHeight,
      navScrollHeight: nav.scrollHeight,
      scrollable: nav.scrollHeight > nav.clientHeight,
      scrolledTo: after,
      menuOverflowHidden: getComputedStyle(nav).overflowY,
    };
  })()`)
  await screenshot('17-sider-short-viewport')
  record('sider-short-viewport', {
    ok: siderProbe.siderFits === true,
    ...siderProbe,
  })
  await send('Emulation.setDeviceMetricsOverride', {
    width: 1680, height: 1050, deviceScaleFactor: 1, mobile: false,
  })

  // 5. 看板页做一次真实交互：点开第一个任务卡片，看抽屉是否出现
  await goto(`${BASE}/projects/${projectId}`)
  const boardStats = await evaluate(`(() => ({
    columns: document.querySelectorAll('.kanban-column, .board-column').length,
    cards: document.querySelectorAll('.kanban-card').length,
    tabs: document.querySelectorAll('.ant-tabs-tab').length,
    progressBars: document.querySelectorAll('.ant-progress').length,
  }))()`)
  const clicked = await evaluate(`(() => {
    const el = document.querySelector('.kanban-card');
    if (!el) return 'no-card';
    el.click();
    return 'clicked';
  })()`)
  await sleep(1500)
  const drawerOpen = await evaluate(`!!document.querySelector('.ant-drawer-open, .ant-drawer-content')`)
  await screenshot('13-task-drawer')
  record('task-drawer', { ok: drawerOpen, clicked, drawerOpen, boardStats })

  // 5. 汇总
  const report = {
    checkedAt: new Date().toISOString(),
    browser: version.Browser,
    pages: results,
    consoleErrors,
    pageErrors,
  }
  fs.writeFileSync(path.resolve('logs/e2e-report.json'), JSON.stringify(report, null, 2))
  console.log(JSON.stringify({
    browser: version.Browser,
    pages: results.map((r) => `${r.ok ? 'PASS' : 'FAIL'} ${r.name} ${r.shot || ''} ${r.snippet?.slice(0, 80) || ''}`),
    consoleErrors: consoleErrors.slice(0, 10),
    pageErrors: pageErrors.slice(0, 10),
  }, null, 2))

  const failed = results.filter((r) => !r.ok).length
  console.log(`\nSUMMARY ${results.length - failed}/${results.length} passed, consoleErrors=${consoleErrors.length}, pageErrors=${pageErrors.length}`)

  ws.close()
  chrome.kill()
  try { execSync(`rmdir /s /q "${userDataDir}"`, { stdio: 'ignore' }) } catch { /* ignore */ }
  process.exit(failed === 0 ? 0 : 2)
}

main().catch(async (err) => {
  console.error('E2E FAILED:', err.message)
  try { fs.writeFileSync(path.resolve('logs/e2e-report.json'), JSON.stringify({ error: err.message, consoleErrors, pageErrors }, null, 2)) } catch { /* ignore */ }
  try { ws?.close() } catch { /* ignore */ }
  try { chrome.kill() } catch { /* ignore */ }
  process.exit(1)
})
