// Lê um comando JSON por linha e responde uma linha JSON. Você não precisa mudar este arquivo.
import { createInterface } from 'node:readline'
import { BusinessError, handle, reset } from './solution.ts'

createInterface({ input: process.stdin }).on('line', (line: string) => {
  if (!line.trim()) return
  const message = JSON.parse(line)
  let reply: Record<string, unknown> = { id: message.id, ok: true }
  try {
    if (message.op === 'reset') reset()
    else reply.data = handle(message.op, message.args ?? {}) ?? null
  } catch (error) {
    if (!(error instanceof BusinessError)) throw error
    reply = { id: message.id, ok: false, error: error.code }
  }
  process.stdout.write(JSON.stringify(reply) + '\n')
})
