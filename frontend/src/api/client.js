// 开发时若代理 404，可设置 VITE_API_BASE=http://127.0.0.1:8080/api 直接连后端
const API_BASE = import.meta.env.VITE_API_BASE || '/api'

import { getPassword, getPasswordAsync, clearPassword, setPassword } from '../utils/adminAuth'

async function doFetch(url, options, isModify) {
  let reqOpts = options
  if (isModify) {
    const p = getPassword()
    if (p) reqOpts = { ...options, headers: { ...(options.headers || {}), 'X-Admin-Password': p } }
  }
  let res = await fetch(url, reqOpts)
  if (isModify && res.status === 403) {
    clearPassword()
    const p = await getPasswordAsync()
    if (!p) throw new Error('需要管理员密码')
    // 重试时使用新对象并显式带上密码头，避免部分环境未正确发送自定义 header
    const retryOpts = { ...options, headers: { ...(options.headers || {}), 'X-Admin-Password': p } }
    res = await fetch(url, retryOpts)
    if (res.status === 403) {
      clearPassword()
      throw new Error('密码错误，请重试')
    }
    if (p) setPassword(p)
  }
  return res
}

async function request(path, options = {}, requireAuth = false) {
  const method = (options.method || 'GET').toUpperCase()
  const isModify = ['POST', 'PUT', 'DELETE', 'PATCH'].includes(method)
  const base = API_BASE.endsWith('/') ? API_BASE.slice(0, -1) : API_BASE
  const url = base.startsWith('http') ? `${base}${path}` : `${base}${path}`
  const opts = {
    headers: { 'Content-Type': 'application/json', ...options.headers },
    ...options,
  }
  const res = await doFetch(url, opts, isModify || requireAuth)
  if (!res.ok) {
    let msg = res.statusText
    try {
      const body = await res.clone().json()
      if (body?.message) msg = body.message
      else if (body?.error) msg = body.error
    } catch {}
    throw new Error(`${res.status} ${msg}`)
  }
  const text = await res.text()
  if (!text) return null
  try {
    return JSON.parse(text)
  } catch {
    return text
  }
}

async function upload(path, field, file) {
  const body = new FormData()
  body.append(field, file)
  return request(path, { method: 'POST', headers: {}, body })
}

function apiUrl(path) {
  return API_BASE.replace(/\/$/, '') + path
}

export const api = {
  // 面经
  getCapabilities: () => request('/system/capabilities'),
  getCompanies: () => request('/interviews/companies'),
  getDepartments: (company) => request(`/interviews/companies/${encodeURIComponent(company)}/departments`),
  searchInterviews: (company, department) => {
    const params = new URLSearchParams({ company })
    if (department) params.append('department', department)
    return request(`/interviews/search?${params}`)
  },
  addExperiences: (experiences) =>
    request('/interviews/experiences', {
      method: 'POST',
      body: JSON.stringify(experiences),
    }),
  deleteExperience: (id) =>
    request('/interviews/experiences/delete', { method: 'POST', body: JSON.stringify({ id }) }),

  parseImage: (file) => upload('/interviews/parse-image', 'image', file),
  parseExperienceText: (text) =>
    request('/interviews/parse-text', {
      method: 'POST',
      body: JSON.stringify({ text }),
    }),
  getExperienceQuestions: (id) => request(`/interviews/experiences/${id}/questions`),
  getExperiencePractice: (id, questionId) =>
    request(`/interviews/experiences/${id}/practice${questionId ? `?questionId=${questionId}` : ''}`),
  createExperienceQuestion: (experienceId, question) =>
    request(`/interviews/experiences/${experienceId}/questions`, {
      method: 'POST',
      body: JSON.stringify(question),
    }),
  updateExperienceQuestion: (id, question) =>
    request(`/interviews/questions/${id}`, {
      method: 'PUT',
      body: JSON.stringify(question),
    }),
  deleteExperienceQuestion: (id) => request(`/interviews/questions/${id}`, { method: 'DELETE' }),
  favoriteExperienceQuestion: (id) =>
    request(`/interviews/questions/${id}/favorite`, { method: 'POST' }),

  generateQuestions: (company, department, resume, position = '', stage = '') =>
    request('/interviews/questions', {
      method: 'POST',
      body: JSON.stringify({ company, department, position, stage, resume }),
    }),
  /** 深挖问题 SSE 流式：onStep(阶段对象/文案)、onDelta(增量文本)、onResult(完整文本)、onError(错误信息) */
  generateQuestionsStream: async (company, department, resume, position, stage, { onStep, onDelta, onResult, onError }) => {
    const body = JSON.stringify({ company, department, position, stage, resume })
    const opts = { method: 'POST', headers: { 'Content-Type': 'application/json' }, body }
    let res
    try {
      res = await doFetch(apiUrl('/interviews/questions/stream'), opts, true)
    } catch (e) {
      onError?.(e?.message || '网络错误')
      throw e
    }
    if (!res || !res.ok) {
      const msg = res ? (res.status + ' ' + res.statusText) : '请求失败'
      let err = msg
      try {
        const json = await res?.json?.()
        if (json?.error) err = json.error
      } catch (_) {}
      onError?.(err)
      throw new Error(err)
    }
    const reader = res.body.getReader()
    const dec = new TextDecoder()
    let buf = ''
    let currentEvent = ''
    let dataLines = []
    const flushData = () => {
      if (!currentEvent || dataLines.length === 0) return
      const raw = dataLines.join('\n').replace(/^\[DONE\]\s*$/, '')
      if (currentEvent === 'step') {
        let parsed = raw
        try {
          parsed = JSON.parse(raw)
        } catch {}
        onStep?.(parsed)
      } else if (currentEvent === 'delta') onDelta?.(raw)
      else if (currentEvent === 'result') onResult?.(raw)
      else if (currentEvent === 'error') onError?.(raw.trim())
      dataLines = []
      currentEvent = ''
    }
    try {
      while (true) {
        const { done, value } = await reader.read()
        if (done) break
        buf += dec.decode(value, { stream: true })
        const lines = buf.split(/\n/)
        buf = lines.pop() || ''
        for (const line of lines) {
          if (line.startsWith('event:')) {
            flushData()
            currentEvent = line.slice(6).trim()
          } else if (line.startsWith('data:')) {
            dataLines.push(line.slice(5).replace(/^ /, ''))
          } else if (line.trim() === '') {
            flushData()
          }
        }
      }
      flushData()
      if (buf.startsWith('data:')) {
        dataLines.push(buf.slice(5).replace(/^ /, ''))
        if (currentEvent === 'result' || currentEvent === 'delta') flushData()
      }
    } finally {
      reader.releaseLock()
    }
  },
  createInterviewSession: (payload) =>
    request('/interviews/sessions', {
      method: 'POST',
      body: JSON.stringify(payload),
    }),
  getInterviewTurns: (sessionId) =>
    request(`/interviews/chat-sessions/${encodeURIComponent(sessionId)}/turns`),
  getTools: () => request('/tools'),
  getExternalMcpStatus: () => request('/external-mcp/status', {}, true),
  getExternalMcpTools: () => request('/external-mcp/tools', {}, true),
  getPendingMcpApprovals: (approvalToken) =>
    request('/mcp/approvals', { headers: { 'X-MCP-Approval': approvalToken || '' } }),
  approveMcpApproval: (approvalId, approvalToken) =>
    request(`/mcp/approvals/${encodeURIComponent(approvalId)}/approve`, {
      method: 'POST',
      headers: { 'X-MCP-Approval': approvalToken || '' },
    }),
  getSkillRoute: (message) => request(`/tools/route?message=${encodeURIComponent(message)}`),
  getAgentRuns: () => request('/agent-runs', {}, true),
  getLearningProgress: () => request('/interviews/learning-progress', {}, true),
  deleteLearningProgress: (id) =>
    request(`/interviews/learning-progress/${id}`, { method: 'DELETE' }),
  chatSession: (sessionId, userMessage, turnId, practice = {}) =>
    request('/interviews/chat-session', {
      method: 'POST',
      body: JSON.stringify({
        turnId: turnId || '',
        sessionId,
        userMessage,
        ...(practice?.questionId ? { questionId: String(practice.questionId) } : {}),
        ...(practice?.experienceId ? { experienceId: String(practice.experienceId) } : {}),
      }),
    }),
  retrySessionReport: (sessionId) =>
    request('/interviews/chat-session/report/retry', {
      method: 'POST',
      body: JSON.stringify({ sessionId }),
    }),
  endChatSession: (sessionId, questions, resume, company, department) =>
    request('/interviews/chat-session/end', {
      method: 'POST',
      body: JSON.stringify({ sessionId, questions: questions || '', resume: resume || '', company: company || '', department: department || '' }),
    }),

  // 多 Agent：答疑 / 追问 / 教练评分
  coachAnswer: (question, resume, company, department) =>
    request('/interviews/coach/answer', {
      method: 'POST',
      body: JSON.stringify({ question, resume: resume || '', company: company || '', department: department || '' }),
    }),
  coachFollowups: (question, answer, company, department) =>
    request('/interviews/coach/followups', {
      method: 'POST',
      body: JSON.stringify({ question, answer, company: company || '', department: department || '' }),
    }),
  coachEvaluate: (question, answer, resume, company, department) =>
    request('/interviews/coach/evaluate', {
      method: 'POST',
      body: JSON.stringify({ question, answer, resume: resume || '', company: company || '', department: department || '' }),
    }),

  getChatSessions: () => request('/interviews/chat-sessions'),
  getChatSession: (sessionId) => request(`/interviews/chat-sessions/${encodeURIComponent(sessionId)}`),
  getChatSessionById: (id) => request(`/interviews/chat-sessions/by-id/${id}`),
  deleteChatSession: (sessionId) =>
    request(`/interviews/chat-sessions/${encodeURIComponent(sessionId)}`, { method: 'DELETE' }),
  deleteChatSessionById: (id) =>
    request(`/interviews/chat-sessions/by-id/${id}`, { method: 'DELETE' }),
  chat: (query, company, department) =>
    request('/interviews/chat', {
      method: 'POST',
      body: JSON.stringify({ query, company, department }),
    }),
  /** 带 Function Calling 的对话：可查面经、题库、运行代码等 */
  chatWithTools: (message) =>
    request('/interviews/chat-with-tools', {
      method: 'POST',
      body: JSON.stringify({ message }),
    }),

  analyzeReplay: async (company, department, content) => {
    const controller = new AbortController()
    const timeout = setTimeout(() => controller.abort(), 180000)
    try {
      return await request('/replay/analyze', {
        method: 'POST',
        body: JSON.stringify({ company, department, content }),
        signal: controller.signal,
      })
    } finally {
      clearTimeout(timeout)
    }
  },
  saveReplay: (record) =>
    request('/replay/save', {
      method: 'POST',
      body: JSON.stringify(record),
    }),
  getReplayRecords: () => request('/replay/records'),
  deleteReplayRecord: (id) =>
    request(`/replay/records/${id}`, { method: 'DELETE' }),

  // 算法题
  getAlgorithms: (company, difficulty) => {
    const params = new URLSearchParams()
    if (company) params.append('company', company)
    if (difficulty) params.append('difficulty', difficulty)
    const qs = params.toString()
    return request(`/algorithms${qs ? '?' + qs : ''}`)
  },
  getAlgorithm: (id) => request(`/algorithms/${id}`),
  createAlgorithm: (question) =>
    request('/algorithms', {
      method: 'POST',
      body: JSON.stringify(question),
    }),
  updateAlgorithm: (id, question) =>
    request(`/algorithms/${id}`, {
      method: 'PUT',
      body: JSON.stringify(question),
    }),
  deleteAlgorithm: (id) =>
    request(`/algorithms/${id}`, { method: 'DELETE' }),

  // 简历
  uploadResume: async (file) => {
    const base = API_BASE.endsWith('/') ? API_BASE.slice(0, -1) : API_BASE
    const url = base.startsWith('http') ? `${base}/resumes/upload` : `${base}/resumes/upload`
    const fd = new FormData()
    fd.append('file', file)
    const res = await doFetch(url, { method: 'POST', headers: {}, body: fd }, true)
    if (!res.ok) {
      const err = await res.text()
      let msg = err
      try { const j = JSON.parse(err); msg = j?.error || err } catch (_) {}
      throw new Error(msg)
    }
    return res.json()
  },
  /** 带管理员密码下载简历（他人无法直接通过 URL 下载） */
  downloadResume: async (id) => {
    const base = API_BASE.endsWith('/') ? API_BASE.slice(0, -1) : API_BASE
    const url = base.startsWith('http') ? `${base}/resumes/${id}/download` : `${window.location.origin}${base}/resumes/${id}/download`
    const p = getPassword()
    let opts = { method: 'GET', headers: p ? { 'X-Admin-Password': p } : {} }
    let res = await doFetch(url, opts, true)
    if (res.status === 403) {
      clearPassword()
      const pw = await getPasswordAsync()
      if (!pw) throw new Error('需要管理员密码')
      res = await doFetch(url, { method: 'GET', headers: { 'X-Admin-Password': pw } }, true)
      if (res.status === 403) { clearPassword(); throw new Error('密码错误，请重试') }
      if (pw) setPassword(pw)
    }
    if (!res.ok) throw new Error(res.statusText)
    const blob = await res.blob()
    const disp = res.headers.get('Content-Disposition') || ''
    const m = disp.match(/filename\*?=(?:UTF-8'')?([^;\s]+)/i)
    const name = m ? decodeURIComponent(m[1].replace(/^"|"$/g, '')) : 'resume.pdf'
    const a = document.createElement('a')
    a.href = URL.createObjectURL(blob)
    a.download = decodeURIComponent(name)
    a.click()
    URL.revokeObjectURL(a.href)
  },
  /** 带管理员密码预览简历（他人无法直接通过 URL 预览） */
  previewResume: async (id) => {
    const base = API_BASE.endsWith('/') ? API_BASE.slice(0, -1) : API_BASE
    const url = base.startsWith('http') ? `${base}/resumes/${id}/preview` : `${window.location.origin}${base}/resumes/${id}/preview`
    const p = getPassword()
    let opts = { method: 'GET', headers: p ? { 'X-Admin-Password': p } : {} }
    let res = await doFetch(url, opts, true)
    if (res.status === 403) {
      clearPassword()
      const pw = await getPasswordAsync()
      if (!pw) throw new Error('需要管理员密码')
      res = await doFetch(url, { method: 'GET', headers: { 'X-Admin-Password': pw } }, true)
      if (res.status === 403) { clearPassword(); throw new Error('密码错误，请重试') }
      if (pw) setPassword(pw)
    }
    if (!res.ok) throw new Error(res.statusText)
    const blob = await res.blob()
    const u = URL.createObjectURL(blob)
    window.open(u, '_blank')
  },
  parseResume: (file) => upload('/resumes/parse', 'file', file),

  getResumes: () => request('/resumes', {}, true),
  getResume: (id) => request(`/resumes/${id}`, {}, true),
  setDefaultResume: (id) => request(`/resumes/${id}/default`, { method: 'POST' }),
  deleteResume: (id) =>
    request(`/resumes/${id}`, { method: 'DELETE' }),

  // 投递进度
  getApplications: () => request('/applications'),
  createApplication: (record) =>
    request('/applications', {
      method: 'POST',
      body: JSON.stringify(record),
    }),
  updateApplication: (id, record) =>
    request(`/applications/${id}`, {
      method: 'PUT',
      body: JSON.stringify(record),
    }),
  deleteApplication: (id) =>
    request(`/applications/${id}`, { method: 'DELETE' }),

  // 代码执行
  executeCode: (language, code, stdin, acmMode) =>
    request('/execute', {
      method: 'POST',
      body: JSON.stringify({ language, code, stdin, acmMode }),
    }),
}
