// 假的 OpenAI 兼容模型服务，用于在没有真实 API Key 的情况下验证 AI 链路。
// 用法：node scripts/mock-llm.mjs   （监听 9911）
// 行为：
//   第 1 轮（未见 tool 消息）→ 返回 tool_calls: list_tasks
//   第 2 轮（见到 tool 结果）→ 流式返回一段中文结论
import http from 'node:http'
import fs from 'node:fs'
import path from 'node:path'

const PORT = Number(process.env.PORT || 9911)
const LOG = path.resolve('logs/mock-llm-paths.txt')

function readBody(req) {
  return new Promise((resolve, reject) => {
    let raw = ''
    req.on('data', (c) => (raw += c))
    req.on('end', () => {
      try { resolve(JSON.parse(raw || '{}')) } catch (e) { reject(e) }
    })
    req.on('error', reject)
  })
}

const server = http.createServer(async (req, res) => {
  // 记录请求路径，便于验证 baseUrl 规范化（/v1 会不会重复、/api 会不会残留）
  try {
    fs.mkdirSync(path.dirname(LOG), { recursive: true })
    fs.appendFileSync(LOG, `${req.method} ${req.url}\n`)
  } catch { /* ignore */ }

  if (req.url === '/health') {
    res.writeHead(200, { 'Content-Type': 'application/json' })
    res.end(JSON.stringify({ status: 'ok' }))
    return
  }

  // OpenAI 兼容的模型列表
  if (req.url.startsWith('/v1/models')) {
    res.writeHead(200, { 'Content-Type': 'application/json' })
    res.end(JSON.stringify({
      object: 'list',
      data: [
        { id: 'mock-model', object: 'model', owned_by: 'mock' },
        { id: 'gpt-oss:120b', object: 'model', owned_by: 'mock' },
        { id: 'glm-5.3-flash', object: 'model', owned_by: 'mock' },
      ],
    }))
    return
  }

  // Ollama 原生模型列表（只在 /v1/models 不可用时才会被访问到）
  if (req.url.startsWith('/api/tags')) {
    res.writeHead(200, { 'Content-Type': 'application/json' })
    res.end(JSON.stringify({ models: [{ name: 'mock-model:latest' }, { name: 'qwen2.5:14b' }] }))
    return
  }

  if (!req.url.includes('/chat/completions')) {
    res.writeHead(404, { 'Content-Type': 'application/json' })
    res.end(JSON.stringify({ error: { message: 'not found: ' + req.url } }))
    return
  }

  let body = {}
  try { body = await readBody(req) } catch { /* ignore */ }

  const messages = body.messages || []
  const hasToolResult = messages.some((m) => m.role === 'tool')
  const wantsStream = body.stream === true

  if (!hasToolResult) {
    const toolCallPayload = {
      id: 'chatcmpl-mock-1',
      object: 'chat.completion.chunk',
      created: Math.floor(Date.now() / 1000),
      model: body.model || 'mock-model',
      choices: [{
        index: 0,
        delta: {
          role: 'assistant',
          content: '',
          tool_calls: [{
            index: 0,
            id: 'call_mock_1',
            type: 'function',
            function: { name: 'list_tasks', arguments: '{"keyword":"","page":0,"size":5}' },
          }],
        },
        finish_reason: null,
      }],
    }
    if (!wantsStream) {
      res.writeHead(200, { 'Content-Type': 'application/json' })
      res.end(JSON.stringify({
        id: 'chatcmpl-mock-1',
        object: 'chat.completion',
        created: Math.floor(Date.now() / 1000),
        model: body.model || 'mock-model',
        choices: [{
          index: 0,
          message: {
            role: 'assistant',
            content: '',
            tool_calls: [{
              id: 'call_mock_1',
              type: 'function',
              function: { name: 'list_tasks', arguments: '{"keyword":"","page":0,"size":5}' },
            }],
          },
          finish_reason: 'tool_calls',
        }],
        usage: { prompt_tokens: 120, completion_tokens: 18, total_tokens: 138 },
      }))
      return
    }
    res.writeHead(200, {
      'Content-Type': 'text/event-stream',
      'Cache-Control': 'no-cache',
      Connection: 'keep-alive',
    })
    res.write(`data: ${JSON.stringify(toolCallPayload)}\n\n`)
    res.write(`data: ${JSON.stringify({
      id: 'chatcmpl-mock-1', object: 'chat.completion.chunk', created: 0, model: body.model,
      choices: [{ index: 0, delta: {}, finish_reason: 'tool_calls' }],
    })}\n\n`)
    res.write('data: [DONE]\n\n')
    res.end()
    return
  }

  // 第二轮：给结论
  const answer = '我查到当前工作区共有若干任务，其中 AST-3 已经逾期，建议优先处理；'
    + '另外 DMP 项目的接口联调任务本周到期。需要我把这些都指派给具体的人吗？'

  if (!wantsStream) {
    res.writeHead(200, { 'Content-Type': 'application/json' })
    res.end(JSON.stringify({
      id: 'chatcmpl-mock-2', object: 'chat.completion', created: 0, model: body.model,
      choices: [{ index: 0, message: { role: 'assistant', content: answer }, finish_reason: 'stop' }],
      usage: { prompt_tokens: 300, completion_tokens: 80, total_tokens: 380 },
    }))
    return
  }

  res.writeHead(200, {
    'Content-Type': 'text/event-stream',
    'Cache-Control': 'no-cache',
    Connection: 'keep-alive',
  })
  const chunks = answer.match(/[\s\S]{1,6}/g) || []
  for (const piece of chunks) {
    res.write(`data: ${JSON.stringify({
      id: 'chatcmpl-mock-2', object: 'chat.completion.chunk', created: 0, model: body.model,
      choices: [{ index: 0, delta: { content: piece }, finish_reason: null }],
    })}\n\n`)
    await new Promise((r) => setTimeout(r, 12))
  }
  res.write(`data: ${JSON.stringify({
    id: 'chatcmpl-mock-2', object: 'chat.completion.chunk', created: 0, model: body.model,
    choices: [{ index: 0, delta: {}, finish_reason: 'stop' }],
    usage: { prompt_tokens: 300, completion_tokens: 80, total_tokens: 380 },
  })}\n\n`)
  res.write('data: [DONE]\n\n')
  res.end()
})

server.listen(PORT, '127.0.0.1', () => {
  console.log(`mock LLM listening on http://127.0.0.1:${PORT}/v1`)
})
