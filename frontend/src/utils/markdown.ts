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
    })
    .join('')
}

/** 块级格式：标题 / 有序无序列表 / 段落 */
export function renderBlocks(text: string): string {
  const lines = text.split('\n')
  const out: string[] = []
  let listType: 'ul' | 'ol' | null = null
  let paragraph: string[] = []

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

  for (const line of lines) {
    const trimmed = line.trim()
    if (!trimmed) {
      flushParagraph()
      closeList()
      continue
    }

    const headingMatch = /^(#{1,6})\s+(.*)$/.exec(trimmed)
    if (headingMatch) {
      flushParagraph()
      closeList()
      const level = Math.min(headingMatch[1].length + 2, 5)
      out.push(`<h${level} class="md-h">${renderInline(headingMatch[2])}</h${level}>`)
      continue
    }

    const orderedMatch = /^(\d+)[.)]\s+(.*)$/.exec(trimmed)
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

    // 表格行：不做完整表格解析，但保留可读性（用等宽字体展示）
    if (trimmed.startsWith('|') && trimmed.endsWith('|')) {
      flushParagraph()
      closeList()
      out.push(`<div class="md-table-line">${escapeHtml(trimmed)}</div>`)
      continue
    }

    closeList()
    paragraph.push(trimmed)
  }

  flushParagraph()
  closeList()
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
