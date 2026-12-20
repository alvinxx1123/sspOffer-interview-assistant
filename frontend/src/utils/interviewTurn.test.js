import test from 'node:test'
import assert from 'node:assert/strict'

import { getLastQnA } from './interviewTurn.js'

test('以紧邻用户回答之前的面试官问题配对该轮问答', () => {
  const messages = [
    { role: 'assistant', content: 'Q1' },
    { role: 'user', content: 'A1' },
    { role: 'assistant', content: 'Q2' },
  ]
  assert.deepEqual(getLastQnA(messages), { question: 'Q1', answer: 'A1' })
})

test('没有作答时返回空题目和空回答', () => {
  assert.deepEqual(getLastQnA([{ role: 'assistant', content: 'Q1' }]), { question: '', answer: '' })
})
