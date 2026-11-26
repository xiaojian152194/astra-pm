// Markdown 渲染器自测：先由调用方用 esbuild 把 src/utils/markdown.ts 打成 logs/md.mjs
//   npx esbuild src/utils/markdown.ts --format=esm --outfile=../logs/md.mjs
//   node scripts/test-markdown.mjs
import path from 'node:path'
import { pathToFileURL } from 'node:url'

const mod = await import(pathToFileURL(path.resolve('logs/md.mjs')).href)
const { renderMarkdown } = mod

const source = [
  '# 结论',
  '',
  '本周**进度正常**，风险如下：',
  '',
  '- 接口联调延后',
  '- 测试环境不足',
  '',
  '1. 补压测',
  '2. 复核口径',
  '',
  '```sql',
  'select 1;',
  '```',
  '',
  '详见 [文档](https://example.com)',
].join('\n')

const html = renderMarkdown(source)
const tableSource = ['| 角色 | 定位 |', '|---|---|', '| **审核员** | 牵头 |', '| 维护员 | 录入 |'].join('\n')
const tableHtml = renderMarkdown(tableSource)

const checks = {
  heading: html.includes('<h3 class="md-h">结论</h3>'),
  bold: html.includes('<strong>进度正常</strong>'),
  unorderedList: html.includes('<ul class="md-list">'),
  orderedList: html.includes('<ol class="md-list">'),
  codeBlock: html.includes('<pre class="md-code-block">'),
  link: html.includes('<a class="md-link" href="https://example.com"'),
  xssEscaped: renderMarkdown('<script>alert(1)</script>').includes('&lt;script&gt;'),
  table: tableHtml.includes('<table class="md-table">'),
  tableHeader: tableHtml.includes('<th>角色</th>'),
  tableBoldCell: tableHtml.includes('<td><strong>审核员</strong></td>'),
  tableNoRawPipes: !tableHtml.includes('| 角色 |'),
  tableNoRawStars: !tableHtml.includes('**'),
  chineseOrderedList: renderMarkdown('1、第一条\n2、第二条').includes('<ol class="md-list">'),
  strayBoldMarker: !renderMarkdown('被截断的**加粗').includes('**'),
  empty: renderMarkdown('') === '',
}

console.log(JSON.stringify(checks, null, 2))
const failed = Object.entries(checks).filter(([, ok]) => !ok).map(([name]) => name)
console.log('ALL PASS:', failed.length === 0, failed.length ? `失败项：${failed.join(', ')}` : '')
process.exit(failed.length === 0 ? 0 : 1)
