/**
 * 轻量 Markdown 渲染（无第三方依赖）。
 *
 * 先把整段 HTML 转义，再拼装标签，所以 v-html 是安全的；
 * 支持：标题、段落、有序/无序列表、行内代码、代码块、粗体、链接。
 * AI 助手与知识库问答共用这一份实现，避免两处渲染结果不一致。
 */

const ESCAPE_MAP: Record<string, string> = {
  '&': '&amp;',
  '<': '&lt;',
  '>': '&gt;',
  '"': '&quot;',
  "'": '&#39;',
}

export function escapeHtml(text: string): string {
  return text.replace(/[&<>"']/g, (ch) => ESCAPE_MAP[ch] ?? ch)
}

/** 行内格式：先切出行内代码，再处理链接与粗体 */
export function renderInline(text: string): string {
  return text
    .split(/(`[^`\n]+`)/g)
    .map((part) => {
      if (part.length > 2 && part.startsWith('`') && part.endsWith('`')) {
        return `<code class="md-code">${part.slice(1, -1)}</code>`
      }
      return part
        .replace(
          /\[([^\]\n]+)\]\((https?:\/\/[^\s)]+)\)/g,
          '<a class="md-link" href="$2" target="_blank" rel="noopener noreferrer">$1</a>',
        )
        .replace(/\*\*([^*\n]+)\*\*/g, '<strong>$1</strong>')
        .replace(/__([^_\n]+)__/g, '<strong>$1</strong>')
        // 模型输出被截断时可能留下未闭合的 ** 或 __，直接吞掉，避免正文里出现裸标记
        .replace(/\*\*/g, '')
        .replace(/__/g, '')
    })
    .join('')
}

/** 块级格式：标题 / 有序无序列表 / 段落 */
export function renderBlocks(text: string): string {
  const lines = text.split('\n')
  const out: string[] = []
  let listType: 'ul' | 'ol' | null = null
  let paragraph: string[] = []
  let tableRows: string[] = []

  const flushParagraph = (): void => {
    if (!paragraph.length) return
    out.push(`<p class="md-p">${renderInline(paragraph.join('<br>'))}</p>`)
    paragraph = []
  }
  const closeList = (): void => {
    if (!listType) return
    out.push(`</${listType}>`)
    listType = null
  }
  const isSeparatorRow = (cells: string[]): boolean =>
    cells.length > 0 && cells.every((cell) => /^:?-{2,}:?$/.test(cell.trim()))

  /** 把连续以 | 开头的行渲染成真正的表格（模型回答里很常见） */
  const flushTable = (): void => {
    if (!tableRows.length) return
    const rows = tableRows.map((row) =>
      row
        .replace(/^\s*\|/, '')
        .replace(/\|\s*$/, '')
        .split('|')
        .map((cell) => cell.trim()),
    )
    tableRows = []

    const hasHeader = rows.length >= 2 && isSeparatorRow(rows[1])
    const header = hasHeader ? rows[0] : null
    const body = (hasHeader ? rows.slice(2) : rows).filter((cells) => !isSeparatorRow(cells))
    if (!header && !body.length) return

    const parts: string[] = ['<div class="md-table-wrap"><table class="md-table">']
    if (header) {
      parts.push('<thead><tr>')
      header.forEach((cell) => parts.push(`<th>${renderInline(cell)}</th>`))
      parts.push('</tr></thead>')
    }
    parts.push('<tbody>')
    body.forEach((cells) => {
      parts.push('<tr>')
      cells.forEach((cell) => parts.push(`<td>${renderInline(cell)}</td>`))
      parts.push('</tr>')
    })
    parts.push('</tbody></table></div>')
    out.push(parts.join(''))
  }

  for (const line of lines) {
    const trimmed = line.trim()
    if (!trimmed) {
      flushParagraph()
      closeList()
      flushTable()
      continue
    }

    // 表格行：先攒起来，遇到非表格行再整体渲染
    if (trimmed.startsWith('|') && trimmed.endsWith('|')) {
      flushParagraph()
      closeList()
      tableRows.push(trimmed)
      continue
    }
    flushTable()

    const headingMatch = /^(#{1,6})\s+(.*)$/.exec(trimmed)
    if (headingMatch) {
      flushParagraph()
      closeList()
      const level = Math.min(headingMatch[1].length + 2, 5)
      out.push(`<h${level} class="md-h">${renderInline(headingMatch[2])}</h${level}>`)
      continue
    }

    const orderedMatch = /^(\d+)[.)、]\s*(.*)$/.exec(trimmed)
    if (orderedMatch) {
      flushParagraph()
      if (listType !== 'ol') {
        closeList()
        out.push('<ol class="md-list">')
        listType = 'ol'
      }
      out.push(`<li>${renderInline(orderedMatch[2])}</li>`)
      continue
    }

    const bulletMatch = /^[-*+]\s+(.*)$/.exec(trimmed)
    if (bulletMatch) {
      flushParagraph()
      if (listType !== 'ul') {
        closeList()
        out.push('<ul class="md-list">')
        listType = 'ul'
      }
      out.push(`<li>${renderInline(bulletMatch[1])}</li>`)
      continue
    }

    closeList()
    paragraph.push(trimmed)
  }

  flushParagraph()
  closeList()
  flushTable()
  return out.join('')
}

/** 完整渲染：代码块（```）按奇偶段切分，流式未闭合时也按代码块处理，避免闪烁 */
export function renderMarkdown(source: string): string {
  if (!source) return ''
  const escaped = escapeHtml(source.replace(/\r\n?/g, '\n'))
  return escaped
    .split(/```/)
    .map((segment, index) => {
      if (index % 2 === 0) return renderBlocks(segment)
      const lines = segment.replace(/^\n/, '').split('\n')
      const first = (lines[0] ?? '').trim()
      const body = /^[A-Za-z0-9+#._-]{1,20}$/.test(first) ? lines.slice(1) : lines
      return `<pre class="md-code-block"><code>${body.join('\n').replace(/\n$/, '')}</code></pre>`
    })
    .join('')
}
