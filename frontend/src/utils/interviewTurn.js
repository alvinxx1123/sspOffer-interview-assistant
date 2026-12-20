export function generateTurnId() {
  if (globalThis.crypto?.randomUUID) return globalThis.crypto.randomUUID()
  return 'turn_' + Date.now() + '_' + Math.random().toString(36).slice(2, 11)
}

/**
 * 返回最近一次作答对应的题目。面试官追问通常出现在候选人回答之后，
 * 因此必须从最后一条用户消息向前找到紧邻它的面试官消息，不能取最后一条助手消息。
 */
export function getLastQnA(messages) {
  const list = Array.isArray(messages) ? messages : []
  let userIndex = -1
  for (let i = list.length - 1; i >= 0; i--) {
    if (list[i]?.role === 'user') {
      userIndex = i
      break
    }
  }
  if (userIndex < 0) return { question: '', answer: '' }
  let question = ''
  for (let i = userIndex - 1; i >= 0; i--) {
    if (list[i]?.role === 'assistant') {
      question = list[i].content || ''
      break
    }
  }
  return { question, answer: list[userIndex].content || '' }
}
