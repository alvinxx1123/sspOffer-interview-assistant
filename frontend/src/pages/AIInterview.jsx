import { useState, useEffect, useRef } from 'react'
import { createPortal } from 'react-dom'
import { useSearchParams } from 'react-router-dom'
import { api } from '../api/client'
import { generateTurnId, getLastQnA } from '../utils/interviewTurn'
import TurnList from '../components/interview/TurnList'
import './AIInterview.css'

const ACTIVE_SESSION_KEY = 'sspoffice_active_interview_session'

function generateSessionId() {
  return 'sess_' + Date.now() + '_' + Math.random().toString(36).slice(2, 11)
}

function parseJsonLike(value) {
  if (!value) return null
  if (typeof value === 'object') return value
  try {
    return JSON.parse(value)
  } catch {
    return null
  }
}

function formatPlainText(value) {
  return String(value || '')
    .replace(/\*\*/g, '')
    .replace(/\*/g, '')
    .replace(/^\s*[-•]\s*/gm, '1. ')
    .trim()
}

function normalizeThinkingStep(step) {
  if (!step) return null
  if (typeof step === 'string') {
    return { title: '处理中', detail: step, stage: 'general', status: 'completed' }
  }
  return {
    title: step.title || '处理中',
    detail: step.detail || '',
    stage: step.stage || 'general',
    status: step.status || 'completed',
  }
}

function renderList(items) {
  const list = Array.isArray(items) ? items.filter(Boolean) : []
  if (list.length === 0) return null
  return (
    <ol className="coach-list">
      {list.map((item, index) => (
        <li key={`${index}-${item}`}>{formatPlainText(item)}</li>
      ))}
    </ol>
  )
}

function PlanBlock({ plan }) {
  if (!plan) return null
  const items = Array.isArray(plan.items) ? plan.items : []
  return (
    <div className="coach-block">
      <div className="coach-title">结构化面试计划</div>
      {plan.summary && <div className="coach-text">{formatPlainText(plan.summary)}</div>}
      {plan.candidateProfile && <pre className="coach-pre">{formatPlainText(plan.candidateProfile)}</pre>}
      {items.length > 0 && (
        <div className="plan-list">
          {items.map((item) => (
            <div key={item.order} className="plan-item">
              <div className="plan-item-title">
                第 {item.order} 题 · {item.category || '通用'}
              </div>
              <div className="plan-item-question">{formatPlainText(item.question)}</div>
              {item.objective && <div className="plan-item-meta">考察目标：{formatPlainText(item.objective)}</div>}
              {Array.isArray(item.expectedSignals) && item.expectedSignals.length > 0 && (
                <div className="plan-item-meta">关键点：{item.expectedSignals.map(formatPlainText).join('；')}</div>
              )}
              {Array.isArray(item.followupDirections) && item.followupDirections.length > 0 && (
                <div className="plan-item-meta">追问方向：{item.followupDirections.map(formatPlainText).join('；')}</div>
              )}
            </div>
          ))}
        </div>
      )}
    </div>
  )
}

function StateBlock({ state }) {
  if (!state) return null
  const questionStates = Array.isArray(state.questionStates) ? state.questionStates : []
  return (
    <div className="coach-block">
      <div className="coach-title">面试状态轨迹</div>
      <div className="coach-text">
        当前模式：{state.mode || '-'} ｜ 当前题号：{state.currentQuestionOrder ?? '-'} ｜ 当前追问轮次：{state.currentFollowupRound ?? 0}
      </div>
      <div className="coach-text">
        最近一次用户意图：{state.lastUserIntent || '-'}
      </div>
      {Array.isArray(state.globalObservations) && state.globalObservations.length > 0 && (
        <>
          <div className="coach-subtitle">全局观察</div>
          {renderList(state.globalObservations)}
        </>
      )}
      {questionStates.length > 0 && (
        <div className="state-list">
          {questionStates.map((item) => (
            <div key={item.order} className="state-item">
              <div className="state-item-title">
                第 {item.order} 题 ｜ 已开始 {item.started ? '是' : '否'} ｜ 已完成 {item.completed ? '是' : '否'}
              </div>
              <div className="state-item-meta">
                追问轮次：{item.followupRounds ?? 0} ｜ 回答质量：{item.answerQuality || '-'} ｜ 最近评分信号：{item.lastOverallSignal || '-'}
              </div>
              {Array.isArray(item.lastMissingPoints) && item.lastMissingPoints.length > 0 && (
                <div className="state-item-meta">缺失点：{item.lastMissingPoints.map(formatPlainText).join('；')}</div>
              )}
              {Array.isArray(item.lastRecommendedFollowupFocus) && item.lastRecommendedFollowupFocus.length > 0 && (
                <div className="state-item-meta">建议追问：{item.lastRecommendedFollowupFocus.map(formatPlainText).join('；')}</div>
              )}
              {Array.isArray(item.observations) && item.observations.length > 0 && (
                <div className="state-item-meta">观察：{item.observations.map(formatPlainText).join('；')}</div>
              )}
            </div>
          ))}
        </div>
      )}
    </div>
  )
}

function ComparisonBlock({ comparison }) {
  if (!comparison) return null
  return (
    <div className="coach-block">
      <div className="coach-title">系统历史对比分析</div>
      <div className="coach-text">
        历史样本：{comparison.historySampleSize ?? 0} 场 ｜ 历史平均：{comparison.previousAverageOverall ?? '-'} ｜ 本场差值：{comparison.overallDelta >= 0 ? '+' : ''}{comparison.overallDelta ?? 0}
      </div>
      {comparison.summary && <pre className="coach-pre">{formatPlainText(comparison.summary)}</pre>}
      {renderList(comparison.improvedAreas) && (
        <>
          <div className="coach-subtitle">相比历史的进步</div>
          {renderList(comparison.improvedAreas)}
        </>
      )}
      {renderList(comparison.weakerAreas) && (
        <>
          <div className="coach-subtitle">相比历史的不足</div>
          {renderList(comparison.weakerAreas)}
        </>
      )}
      {renderList(comparison.stableAreas) && (
        <>
          <div className="coach-subtitle">保持稳定的方面</div>
          {renderList(comparison.stableAreas)}
        </>
      )}
      {renderList(comparison.reinforcementSuggestions) && (
        <>
          <div className="coach-subtitle">建议优先加强</div>
          {renderList(comparison.reinforcementSuggestions)}
        </>
      )}
    </div>
  )
}

function ScoreBlock({ data, title = '评分', showComparison = false }) {
  if (!data || data.error) return data?.error ? <div className="coach-text">{data.error}</div> : null
  const scores = data.scores || {}
  return (
    <div className="coach-block">
      <div className="coach-title">{title}</div>
      <div className="coach-text">
        总分：{data.overall ?? '-'}
      </div>
      {Object.keys(scores).length > 0 && (
        <div className="coach-text">
          维度：正确性 {scores.correctness ?? '-'} / 深度 {scores.depth ?? '-'} / 结构 {scores.structure ?? '-'} / 表达 {scores.communication ?? '-'} / 风险意识 {scores.risk ?? '-'}
        </div>
      )}
      {data.summary && <pre className="coach-pre">{formatPlainText(data.summary)}</pre>}
      {renderList(data.strengths) && (
        <>
          <div className="coach-subtitle">亮点</div>
          {renderList(data.strengths)}
        </>
      )}
      {renderList(data.weaknesses) && (
        <>
          <div className="coach-subtitle">不足</div>
          {renderList(data.weaknesses)}
        </>
      )}
      {renderList(data.improvements) && (
        <>
          <div className="coach-subtitle">改进建议</div>
          {renderList(data.improvements)}
        </>
      )}
      {renderList(data.keyPointsMissing) && (
        <>
          <div className="coach-subtitle">缺失关键点</div>
          {renderList(data.keyPointsMissing)}
        </>
      )}
      {renderList(data.studyTopics) && (
        <>
          <div className="coach-subtitle">建议补强</div>
          {renderList(data.studyTopics)}
        </>
      )}
      {data.nextPractice?.items?.length > 0 && (
        <div className="next-practice">
          <div className="coach-subtitle">下一步练习建议</div>
          {data.nextPractice.summary && (
            <div className="coach-text">{formatPlainText(data.nextPractice.summary)}</div>
          )}
          <ol className="coach-list">
            {data.nextPractice.items.map(item => (
              <li key={`${item.order}-${item.topic}`}>
                <strong>{formatPlainText(item.topic)}</strong>
                ：{formatPlainText(item.action)}
              </li>
            ))}
          </ol>
        </div>
      )}
      {showComparison && <ComparisonBlock comparison={data.comparison} />}
    </div>
  )
}

function cleanHttpUrl(url) {
  const cleaned = String(url || '')
    .split('"')[0]
    .split("'")[0]
    .split('<')[0]
    .trim()
  try {
    const parsed = new URL(cleaned)
    return ['http:', 'https:'].includes(parsed.protocol) ? parsed.href : ''
  } catch {
    return ''
  }
}

function renderInlineContent(line, keyPrefix) {
  const text = String(line || '')
  const pattern = /\[([^\]]+)\]\((https?:\/\/[^\s)]+)\)|(https?:\/\/[^\s<>"')\]\u4e00-\u9fa5,，。、]+)|\*\*(.+?)\*\*/g
  const nodes = []
  let lastIndex = 0
  let match
  while ((match = pattern.exec(text)) !== null) {
    if (match.index > lastIndex) {
      nodes.push(text.slice(lastIndex, match.index))
    }
    if (match[1] && match[2]) {
      const href = cleanHttpUrl(match[2])
      nodes.push(href ? (
        <a key={`${keyPrefix}-link-${match.index}`} href={href} target="_blank" rel="noopener noreferrer">
          {match[1]}
        </a>
      ) : match[0])
    } else if (match[3]) {
      const href = cleanHttpUrl(match[3])
      nodes.push(href ? (
        <a key={`${keyPrefix}-url-${match.index}`} href={href} target="_blank" rel="noopener noreferrer">
          {match[3]}
        </a>
      ) : match[0])
    } else if (match[4]) {
      nodes.push(<strong key={`${keyPrefix}-bold-${match.index}`}>{match[4]}</strong>)
    }
    lastIndex = pattern.lastIndex
  }
  if (lastIndex < text.length) {
    nodes.push(text.slice(lastIndex))
  }
  return nodes
}

/** 助手回复 → 安全渲染「Markdown + 纯 URL」，不生成 HTML 字符串。 */
function renderAssistantContent(content) {
  if (!content) return null
  let s = String(content)
  s = s.replace(/\u201C|\u201D|\u201E|\u201F|\u2033|\u2036|\uFF02/g, '"')
       .replace(/&quot;|&#34;|&amp;quot;/g, '"')
  return s.split('\n').map((line, index) => (
    <span key={`line-${index}`}>
      {index > 0 && <br />}
      {renderInlineContent(line, `line-${index}`)}
    </span>
  ))
}

function StructuredAssistantContent({ result, fallback, traceId }) {
  if (!result) {
    return <div className="chat-content markdown-like">{renderAssistantContent(fallback)}</div>
  }
  const links = Array.isArray(result.links) ? result.links.filter((l) => l?.url) : []
  const items = Array.isArray(result.items) ? result.items : []
  const text = (fallback || [result.message, result.text].filter(Boolean).join('\n\n')).trim()
  return (
    <div className="chat-content markdown-like structured-tool-output">
      {text && <div style={{ whiteSpace: 'pre-wrap' }}>{text}</div>}
      {items.length > 0 && (
        <ol className="tool-item-list">
          {items.map((item, index) => (
            <li key={index}>
              <span>{item.title || item.name || `结果 ${index + 1}`}</span>
              {item.difficulty && <span> · {item.difficulty}</span>}
              {item.count != null && <span> · {item.count}</span>}
              {item.summary && <div className="tool-item-summary">{item.summary}</div>}
            </li>
          ))}
        </ol>
      )}
      {links.length > 0 && (
        <div className="tool-link-list">
          {links.map((link, index) => (
            <a key={`${link.url}-${index}`} href={link.url} target="_blank" rel="noopener noreferrer">
              {link.label || link.url}
            </a>
          ))}
        </div>
      )}
      {traceId && <div className="tool-trace-id">trace: {traceId}</div>}
    </div>
  )
}

export default function AIInterview() {
  const [searchParams] = useSearchParams()
  const experienceIdParam = searchParams.get('experienceId')
  const questionIdParam = searchParams.get('questionId')
  const applicationIdParam = searchParams.get('applicationId')
  const [companies, setCompanies] = useState([])
  const [departments, setDepartments] = useState([])
  const [company, setCompany] = useState('')
  const [department, setDepartment] = useState('')
  const [position, setPosition] = useState('')
  const [stage, setStage] = useState('')
  const [resumeContent, setResumeContent] = useState('')
  const [savedResumes, setSavedResumes] = useState([])
  const [resumesLoaded, setResumesLoaded] = useState(false)
  const defaultResumeApplied = useRef(false)
  const [selectedResumeId, setSelectedResumeId] = useState('')
  const [saveResumeUpload, setSaveResumeUpload] = useState(true)
  const [interviewMode, setInterviewMode] = useState('QUICK')
  const [directMode, setDirectMode] = useState(false)
  const [practiceExperienceId, setPracticeExperienceId] = useState('')
  const [practiceQuestionId, setPracticeQuestionId] = useState('')
  const [questions, setQuestions] = useState('')
  const [sessionId, setSessionId] = useState('')
  const [sessionEnded, setSessionEnded] = useState(false)
  const [chatMessages, setChatMessages] = useState([])
  const [historySessions, setHistorySessions] = useState([])
  const [viewingSession, setViewingSession] = useState(null)
  const [loadingSession, setLoadingSession] = useState(false)
  const [viewingTurns, setViewingTurns] = useState([])
  const [learningProgress, setLearningProgress] = useState([])
  const [chatInput, setChatInput] = useState('')
  const [chatLoading, setChatLoading] = useState(false)
  const [chatError, setChatError] = useState('')
  const [chatHint, setChatHint] = useState('')
  const [pendingTurn, setPendingTurn] = useState(null)
  const [endingSession, setEndingSession] = useState(false)
  const [sessionReport, setSessionReport] = useState(null)
  const [sessionReportLoading, setSessionReportLoading] = useState(false)

  // 教练（多 Agent）：答疑 / 追问 / 评分
  const [coachAnswer, setCoachAnswer] = useState('')
  const [coachFollowups, setCoachFollowups] = useState('')
  const [coachEval, setCoachEval] = useState(null)
  const [coachLoading, setCoachLoading] = useState(false)

  const [loading, setLoading] = useState(false)
  const [thinkingSteps, setThinkingSteps] = useState([])
  const [parsingResume, setParsingResume] = useState(false)
  const [resumeMsg, setResumeMsg] = useState('')
  const chatEndRef = useRef(null)
  // 智能助手（Function Calling）：可查面经、题库、运行代码
  const [toolsInput, setToolsInput] = useState('')
  const [toolsMessages, setToolsMessages] = useState([])
  const [toolsLoading, setToolsLoading] = useState(false)

  const applySessionDetail = (detail) => {
    if (!detail) return
    setSessionId(detail.sessionId || '')
    setQuestions(detail.questions || '')
    setResumeContent(detail.resume || '')
    setCompany(detail.company || '')
    setDepartment(detail.department || '')
    setPosition(detail.position || '')
    setStage(detail.interviewStage || '')
    setInterviewMode(detail.interviewMode || 'QUICK')
    setPracticeExperienceId(detail.experienceId != null ? String(detail.experienceId) : '')
    setPracticeQuestionId(detail.questionId != null ? String(detail.questionId) : '')
    defaultResumeApplied.current = true
    if (detail.resumeId != null) {
      setSelectedResumeId(String(detail.resumeId))
      defaultResumeApplied.current = true
    }
    setChatMessages((Array.isArray(detail.messages) ? detail.messages : []).map(message => ({
      role: message.role,
      content: message.content,
    })))
    setSessionEnded(Boolean(detail.endedAt))
    setSessionReport(detail.reportJson || detail.reportStatus
      ? { ...detail, parsedReport: parseJsonLike(detail.reportJson) }
      : null)
    setSessionReportLoading(false)
    setPendingTurn(null)
    setChatError('')
    setChatHint('')
    setDirectMode(false)
    if (!detail.endedAt && detail.sessionId) {
      localStorage.setItem(ACTIVE_SESSION_KEY, detail.sessionId)
    }
  }

  useEffect(() => {
    api.getCompanies().then(setCompanies).catch(console.error)
    api.getResumes()
      .then(list => {
        setSavedResumes(Array.isArray(list) ? list : [])
        setResumesLoaded(true)
      })
      .catch(console.error)
    api.getLearningProgress()
      .then(list => setLearningProgress(Array.isArray(list) ? list : []))
      .catch(() => setLearningProgress([]))
  }, [])

  const removeWeakPoint = async (id) => {
    try {
      await api.deleteLearningProgress(id)
      setLearningProgress(prev => prev.filter(item => item.id !== id))
    } catch (e) {
      alert('删除学习记录失败：' + (e?.message || '请稍后重试'))
    }
  }

  useEffect(() => {
    if (!resumesLoaded || defaultResumeApplied.current || applicationIdParam) return
    defaultResumeApplied.current = true
    const resume = savedResumes.find(item => item.defaultResume)
    if (resume) {
      setSelectedResumeId(String(resume.id))
      setResumeContent(resume.content || '')
    }
  }, [resumesLoaded, savedResumes, applicationIdParam])

  useEffect(() => {
    if (!experienceIdParam) return undefined
    let active = true
    Promise.all([
      api.getExperiencePractice(experienceIdParam, questionIdParam),
      api.getResumes().catch(() => []),
    ])
      .then(async ([payload, resumes]) => {
        if (!active || !payload) return
        const sid = generateSessionId()
        const allResumes = Array.isArray(resumes) ? resumes : []
        const resume = allResumes.find(item => item.defaultResume)
        const resumeText = resume?.content || ''
        setCompany(payload.company || '')
        setDepartment(payload.department || '')
        setPosition(payload.position || '')
        setQuestions(payload.questionText || '')
        setResumeContent(resumeText)
        if (resume) {
          setSelectedResumeId(String(resume.id))
          defaultResumeApplied.current = true
        }
        setInterviewMode(questionIdParam ? 'FOCUS' : 'QUICK')
        setPracticeExperienceId(experienceIdParam || '')
        setPracticeQuestionId(questionIdParam || '')
        setSessionId(sid)
        setSessionEnded(false)
        setChatMessages([])
        setSessionReport(null)
        setSessionReportLoading(false)
        setThinkingSteps([])
        setDirectMode(true)
        try {
          await api.createInterviewSession({
            sessionId: sid,
            questions: payload.questionText || '',
            resume: resumeText,
            resumeId: resume?.id != null ? String(resume.id) : '',
            company: payload.company || '',
            department: payload.department || '',
            position: payload.position || '',
            stage: '',
            mode: questionIdParam ? 'FOCUS' : 'QUICK',
            experienceId: experienceIdParam || '',
            questionId: questionIdParam || '',
          })
          if (active) localStorage.setItem(ACTIVE_SESSION_KEY, sid)
        } catch (err) {
          if (active) {
            setSessionId('')
            setResumeMsg('保存面试配置失败: ' + (err?.message || ''))
          }
        }
      })
      .catch(err => setResumeMsg('加载面经练习失败: ' + (err?.message || '')))
    return () => { active = false }
  }, [experienceIdParam, questionIdParam])

  useEffect(() => {
    if (!applicationIdParam) return
    let active = true
    Promise.all([api.getApplications(), api.getResumes()])
      .then(([list, resumes]) => {
        if (!active) return
        const app = (Array.isArray(list) ? list : []).find(item => String(item.id) === String(applicationIdParam))
        if (!app) return
        setCompany(app.company || '')
        setDepartment(app.department || '')
        setPosition(app.position || '')
        setStage(app.status || '')
        setResumeMsg(`已从投递记录带入目标信息${app.status ? `，当前阶段：${app.status}` : ''}`)
        const allResumes = Array.isArray(resumes) ? resumes : []
        const resume = app.resumeId != null
          ? allResumes.find(item => String(item.id) === String(app.resumeId))
          : allResumes.find(item => item.defaultResume)
        if (resume) {
          setSelectedResumeId(String(resume.id))
          setResumeContent(resume.content || '')
        }
      })
      .catch(console.error)
    return () => { active = false }
  }, [applicationIdParam])

  useEffect(() => {
    if (!company.trim()) {
      setDepartments([])
      setDepartment('')
      return
    }
    api.getDepartments(company).then(setDepartments).catch(console.error)
  }, [company])

  useEffect(() => {
    if (experienceIdParam || applicationIdParam) return undefined
    const savedId = localStorage.getItem(ACTIVE_SESSION_KEY)
    if (!savedId) return undefined
    let active = true
    api.getChatSession(savedId)
      .then(detail => {
        if (!active || !detail) return
        if (detail.endedAt) {
          localStorage.removeItem(ACTIVE_SESSION_KEY)
          return
        }
        applySessionDetail(detail)
      })
      .catch(() => localStorage.removeItem(ACTIVE_SESSION_KEY))
    return () => { active = false }
  }, [])

  const generate = async () => {
    setLoading(true)
    localStorage.removeItem(ACTIVE_SESSION_KEY)
    setDirectMode(false)
    setPracticeExperienceId('')
    setPracticeQuestionId('')
    setQuestions('')
    setThinkingSteps([])
    setSessionId('')
    setSessionEnded(false)
    setChatMessages([])
    setSessionReport(null)
    setSessionReportLoading(false)
    setChatHint('')
    const nextSessionId = generateSessionId()
    setSessionId(nextSessionId)
    let generatedQuestions = ''
    try {
      await api.generateQuestionsStream(
        company || '',
        department || '',
        resumeContent || '',
        position || '',
        stage || '',
        {
          onStep: (step) => {
            const normalized = normalizeThinkingStep(step)
            if (!normalized) return
            setThinkingSteps((prev) => [...prev, normalized])
          },
          onDelta: (chunk) => {
            if (!chunk) return
            setQuestions((prev) => `${prev}${chunk}`)
          },
          onResult: (text) => {
            const nextQuestions = text || ''
            generatedQuestions = nextQuestions
            setQuestions(nextQuestions)
            setChatMessages([])
          },
          onError: (msg) => {
            setQuestions((prev) => prev || ('生成失败: ' + (msg || '请检查网络或后端配置')))
            setSessionId('')
          },
        }
      )
      if (generatedQuestions.trim()) {
        try {
          await api.createInterviewSession({
            sessionId: nextSessionId,
            questions: generatedQuestions,
            resume: resumeContent || '',
            resumeId: selectedResumeId || '',
            company: company || '',
            department: department || '',
            position: position || '',
            stage: stage || '',
            mode: interviewMode,
          })
          localStorage.setItem(ACTIVE_SESSION_KEY, nextSessionId)
        } catch (snapshotError) {
          console.error(snapshotError)
          setSessionId('')
          setResumeMsg('保存面试配置失败: ' + (snapshotError?.message || ''))
        }
      }
    } catch (e) {
      console.error(e)
      setSessionId('')
      setQuestions((prev) => prev || ('生成失败: ' + (e.message || '请检查网络或后端配置')))
    } finally {
      setLoading(false)
    }
  }

  const sendChat = async (retryMessage = null) => {
    const retrying = typeof retryMessage === 'string'
    const msg = retrying ? retryMessage.trim() : chatInput.trim()
    const turnId = retrying ? (pendingTurn?.turnId || generateTurnId()) : generateTurnId()
    if (!msg || chatLoading || !sessionId) return
    if (!retrying) {
      setChatInput('')
      setChatMessages((prev) => [...prev, { role: 'user', content: msg }])
      setPendingTurn(null)
    }
    setChatError('')
    if (!retrying) {
      const control = /(提示|答案|下一题|换题|结束|不会|暂时不知道)/.test(msg)
      setChatHint(msg.length < 12 && !control
        ? '回答较短，AI 可能难以评估；可以补充背景、方案、取舍和异常处理。'
        : '')
    }
    setChatLoading(true)
    try {
      const res = await api.chatSession(sessionId, msg, turnId, {
        questionId: practiceQuestionId,
        experienceId: practiceExperienceId,
      })
      const reply = res?.reply ?? (typeof res === 'string' ? res : '')
      setChatMessages((prev) => [...prev, { role: 'assistant', content: reply }])
      setPendingTurn(null)
      if (res?.ended) {
        setSessionEnded(true)
        localStorage.removeItem(ACTIVE_SESSION_KEY)
        pollSessionReport(sessionId)
      }
    } catch (e) {
      console.error(e)
      setChatError(e?.message || '回复失败，请重试')
      setPendingTurn({ message: msg, turnId })
    } finally {
      setChatLoading(false)
    }
  }

  const currentQnA = getLastQnA(chatMessages)

  const coachDoEvaluate = async () => {
    if (coachLoading) return
    const { question, answer } = currentQnA
    if (!question.trim() || !answer.trim()) return
    setCoachLoading(true)
    setCoachEval(null)
    try {
      const res = await api.coachEvaluate(question, answer, resumeContent || '', company || '', department || '')
      setCoachEval(parseJsonLike(res) || res || null)
    } catch (e) {
      console.error(e)
      setCoachEval({ error: e?.message || '评分失败' })
    } finally {
      setCoachLoading(false)
    }
  }

  const coachDoFollowups = async () => {
    if (coachLoading) return
    const { question, answer } = currentQnA
    if (!question.trim() || !answer.trim()) return
    setCoachLoading(true)
    setCoachFollowups('')
    try {
      const res = await api.coachFollowups(question, answer, company || '', department || '')
      setCoachFollowups(formatPlainText(res?.followups || ''))
    } catch (e) {
      console.error(e)
      setCoachFollowups('生成追问失败: ' + (e?.message || ''))
    } finally {
      setCoachLoading(false)
    }
  }

  const coachDoAnswer = async () => {
    if (coachLoading) return
    const { question } = currentQnA
    if (!question.trim()) return
    setCoachLoading(true)
    setCoachAnswer('')
    try {
      const res = await api.coachAnswer(question, resumeContent || '', company || '', department || '')
      setCoachAnswer(formatPlainText(res?.answer || ''))
    } catch (e) {
      console.error(e)
      setCoachAnswer('答疑失败: ' + (e?.message || ''))
    } finally {
      setCoachLoading(false)
    }
  }


  useEffect(() => {
    chatEndRef.current?.scrollIntoView({ behavior: 'smooth' })
  }, [chatMessages])

  const loadHistory = () => {
    api.getChatSessions()
      .then((data) => setHistorySessions(Array.isArray(data) ? data : []))
      .catch((e) => { console.error(e); setHistorySessions([]) })
  }

  useEffect(() => {
    loadHistory()
  }, [])

  const retryReport = async (sid) => {
    if (!sid) return
    try {
      await api.retrySessionReport(sid)
      if (sid === sessionId) {
        await pollSessionReport(sid)
      } else {
        const detail = await api.getChatSession(sid)
        setViewingSession(detail)
        loadHistory()
      }
    } catch (e) {
      alert('重新生成失败：' + (e?.message || '请稍后重试'))
    }
  }

  const pollSessionReport = async (sid) => {
    setSessionReportLoading(true)
    setSessionReport(null)
    for (let i = 0; i < 30; i++) {
      try {
        const detail = await api.getChatSession(sid)
        const terminal = ['COMPLETED', 'FAILED', 'INSUFFICIENT'].includes(detail?.reportStatus)
        const legacyDone = !detail?.reportStatus
          && (detail?.overallScore != null || detail?.reportSummary || detail?.reportJson)
        if (terminal || legacyDone) {
          setSessionReport({
            ...detail,
            parsedReport: parseJsonLike(detail?.reportJson),
          })
          setSessionReportLoading(false)
          loadHistory()
          return
        }
      } catch (e) {
        console.error('获取面试报告失败', e)
      }
      await new Promise((resolve) => setTimeout(resolve, 2000))
    }
    setSessionReport({ reportStatus: 'GENERATING' })
    setSessionReportLoading(false)
  }

  const endSession = async () => {
    if (!sessionId || sessionEnded || endingSession) return
    setSessionEnded(true)
    setEndingSession(true)
    const sid = sessionId
    try {
      await api.endChatSession(sid, questions, resumeContent, company, department)
      localStorage.removeItem(ACTIVE_SESSION_KEY)
      loadHistory()
      await pollSessionReport(sid)
    } catch (e) {
      console.error(e)
      setSessionEnded(false)
      alert('结束会话失败：' + (e?.message || '请重试'))
    } finally {
      setEndingSession(false)
    }
  }

  const sendToolsChat = async () => {
    const msg = toolsInput.trim()
    if (!msg || toolsLoading) return
    setToolsInput('')
    setToolsMessages((prev) => [...prev, { role: 'user', content: msg }])
    setToolsLoading(true)
    try {
      const res = await api.chatWithTools(msg)
      const reply = res?.reply ?? (typeof res === 'string' ? res : '')
      setToolsMessages((prev) => [...prev, { role: 'assistant', content: reply, structured: res?.structured || null, traceId: res?.traceId || '' }])
    } catch (e) {
      console.error(e)
      setToolsMessages((prev) => [...prev, { role: 'assistant', content: '回复失败: ' + (e.message || '') }])
    } finally {
      setToolsLoading(false)
    }
  }

  const viewSession = async (sess) => {
    if (!sess || (!sess.sessionId && sess.id == null)) return
    setViewingSession(null)
    setLoadingSession(true)
    try {
      let s
      if (sess.id != null && sess.id !== '') {
        s = await api.getChatSessionById(sess.id)
      } else if (sess.sessionId) {
        s = await api.getChatSession(sess.sessionId)
      } else {
        setLoadingSession(false)
        return
      }
      const detail = s || { ...sess, messages: [] }
      setViewingSession(detail)
      if (detail.sessionId) {
        api.getInterviewTurns(detail.sessionId)
          .then(list => setViewingTurns(Array.isArray(list) ? list : []))
          .catch(() => setViewingTurns([]))
      } else {
        setViewingTurns([])
      }
    } catch (e) {
      console.error('查看会话失败', e)
      setViewingSession({ ...sess, messages: [], _error: true })
    } finally {
      setLoadingSession(false)
    }
  }

  const continueSession = async (sess) => {
    if (!sess) return
    try {
      const detail = sess.id != null && sess.id !== ''
        ? await api.getChatSessionById(sess.id)
        : await api.getChatSession(sess.sessionId)
      if (!detail || detail.endedAt) {
        alert('这场面试已经结束，请查看报告或开始新面试。')
        return
      }
      applySessionDetail(detail)
      setViewingSession(null)
      setViewingTurns([])
      window.scrollTo({ top: 0, behavior: 'smooth' })
    } catch (e) {
      alert('继续面试失败：' + (e?.message || '请稍后重试'))
    }
  }

  const deleteSession = async (e, sess) => {
    e?.preventDefault?.()
    e?.stopPropagation?.()
    const target = sess ?? viewingSession
    if (!target) return
    if (!confirm('确定删除此会话？')) return
    try {
      if (target.id != null && target.id !== '') {
        await api.deleteChatSessionById(target.id)
      } else if (target.sessionId) {
        await api.deleteChatSession(target.sessionId)
      } else {
        alert('无法识别会话，删除失败')
        return
      }
      if (viewingSession && (String(viewingSession.id) === String(target.id) || viewingSession.sessionId === target.sessionId)) {
        setViewingSession(null)
      }
      loadHistory()
    } catch (err) {
      console.error('删除会话失败', err)
      alert('删除失败: ' + (err?.message || '请重试'))
    }
  }

  return (
    <div className="ai-interview">
      <h1>AI 面试模拟</h1>
      <p className="page-desc">根据目标公司/部门的面经数据，结合你的简历生成深挖问题</p>

      {learningProgress.some(item => item.weakCount > 0 || item.mediumCount > 0) && (
        <div className="weak-panel">
          <div className="weak-title">历史薄弱点</div>
          <div className="weak-list">
            {learningProgress
              .filter(item => item.weakCount > 0 || item.mediumCount > 0)
              .slice(0, 6)
              .map(item => (
                <span key={item.id} className="weak-chip">
                  {item.topic} · 待加强 {item.weakCount + item.mediumCount}
                  <button type="button" onClick={() => removeWeakPoint(item.id)} aria-label={`删除 ${item.topic} 学习记录`}>×</button>
                </span>
              ))}
          </div>
          <p className="weak-hint">下一次出题会参考这些薄弱点；删除错误记录后不再参与出题。</p>
        </div>
      )}

      <div className="form-section">
        <div className="form-row">
          <div className="form-group">
            <label>目标公司（可选，可自定义输入）</label>
            <input
              list="company-list"
              value={company}
              onChange={(e) => setCompany(e.target.value)}
              placeholder="如：字节跳动"
            />
            <datalist id="company-list">
              {companies.map((c) => (
                <option key={c} value={c} />
              ))}
            </datalist>
          </div>
          <div className="form-group">
            <label>部门（可选，可自定义输入）</label>
            <input
              list="department-list"
              value={department}
              onChange={(e) => setDepartment(e.target.value)}
              placeholder="如：基础架构"
            />
            <datalist id="department-list">
              {departments.map((d) => (
                <option key={d} value={d} />
              ))}
            </datalist>
          </div>
          <div className="form-group">
            <label>岗位（可选）</label>
            <input
              value={position}
              onChange={(e) => setPosition(e.target.value)}
              placeholder="如：后端开发"
            />
          </div>
          <div className="form-group">
            <label>面试阶段</label>
            <select value={stage} onChange={(e) => setStage(e.target.value)}>
              <option value="">未指定</option>
              <option value="笔试">笔试</option>
              <option value="一面">一面</option>
              <option value="二面">二面</option>
              <option value="三面">三面</option>
              <option value="HR面">HR面</option>
            </select>
          </div>
          <div className="form-group">
            <label>练习模式</label>
            <select value={interviewMode} onChange={(e) => setInterviewMode(e.target.value)}>
              <option value="QUICK">快速练习</option>
              <option value="FORMAL">正式模拟</option>
              <option value="FOCUS">专项训练</option>
            </select>
          </div>
        </div>
        <div className="resume-section">
          <label className="resume-section-label">简历（复用已保存简历、上传或直接输入）</label>
          {savedResumes.length > 0 && (
            <div className="form-group">
              <label>选择已保存的简历</label>
              <select
                value={selectedResumeId}
                onChange={(e) => {
                  const id = e.target.value
                  setSelectedResumeId(id)
                  const resume = savedResumes.find(item => String(item.id) === id)
                  if (resume) setResumeContent(resume.content || '')
                }}
              >
                <option value="">不使用已保存简历</option>
                {savedResumes.map(resume => (
                  <option key={resume.id} value={resume.id}>{resume.fileName || resume.name || `简历 ${resume.id}`}</option>
                ))}
              </select>
            </div>
          )}
          <label className="resume-save-option">
            <input
              type="checkbox"
              checked={saveResumeUpload}
              onChange={(e) => setSaveResumeUpload(e.target.checked)}
            />
            解析后保存到简历库，下次可直接复用
          </label>
          <label className="resume-upload-zone">
            <input
              type="file"
              accept=".pdf,image/*"
              onChange={async (e) => {
                const file = e.target.files?.[0]
                if (!file) return
                setParsingResume(true)
                setResumeMsg('')
                try {
                  if (saveResumeUpload) {
                    const saved = await api.uploadResume(file)
                    setResumeContent(saved.content || '')
                    setSelectedResumeId(saved.id != null ? String(saved.id) : '')
                    setSavedResumes(prev => [saved, ...prev.filter(item => item.id !== saved.id)])
                    setResumeMsg('解析完成并保存到简历库')
                  } else {
                    const { content } = await api.parseResume(file)
                    setResumeContent(content || '')
                    setSelectedResumeId('')
                    setResumeMsg('解析完成（仅本次使用）')
                  }
                } catch (err) {
                  setResumeMsg('解析失败: ' + (err.message || ''))
                } finally {
                  setParsingResume(false)
                  e.target.value = ''
                }
              }}
              disabled={parsingResume}
            />
            <span className="resume-upload-icon">📄</span>
            <span className="resume-upload-text">
              {parsingResume ? '解析中...' : '上传 PDF 或 图片解析'}
            </span>
          </label>
          {resumeMsg && <span className={`resume-msg ${resumeMsg.startsWith('解析失败') ? 'error' : ''}`}>{resumeMsg}</span>}
        </div>
        <div className="form-group">
          <label>简历内容</label>
          <textarea
            value={resumeContent}
            onChange={(e) => setResumeContent(e.target.value)}
            rows={8}
            placeholder="粘贴你的简历内容，AI 将根据简历和该公司面经生成针对性的深挖问题..."
          />
        </div>
        {directMode && questions && (
          <p className="resume-msg" role="status">已加载所选面经的题目，可直接开始作答；也可以继续生成新的题单。</p>
        )}
        <button className="btn-primary" onClick={generate} disabled={loading}>
          {loading ? '生成中...' : '生成深挖问题'}
        </button>
      </div>

      {(loading || thinkingSteps.length > 0) && (
        <div className="thinking-steps">
          <h3 className="thinking-title">思考过程</h3>
          <ul className="thinking-list">
            {thinkingSteps.map((step, i) => (
              <li key={i} className="thinking-step">
                <span className={`thinking-dot ${step.status === 'in_progress' ? 'thinking-dot-pulse' : ''}`} />
                <div className="thinking-step-body">
                  <div className="thinking-step-title">{step.title}</div>
                  {step.detail && <div className="thinking-step-detail">{step.detail}</div>}
                </div>
              </li>
            ))}
            {loading && thinkingSteps.length === 0 && (
              <li className="thinking-step">
                <span className="thinking-dot thinking-dot-pulse" />
                准备中…
              </li>
            )}
          </ul>
        </div>
      )}

      {questions && (
        <>
          <div className="questions-result">
            <h2>生成的面试问题</h2>
            {loading && (
              <div className="questions-streaming-tag">题单流式生成中...</div>
            )}
            <pre className="questions-text">{questions}</pre>
          </div>

          {sessionId && (
            <div className="chat-section">
              <div className="chat-header">
                <h2>与面试官探讨</h2>
                {!sessionEnded && (
                  <button className="btn-secondary btn-end-session" onClick={endSession} disabled={endingSession}>
                    {endingSession ? '结束中...' : '结束当前会话并评分'}
                  </button>
                )}
                {sessionEnded && <span className="session-ended-tag">会话已保存</span>}
              </div>
              <p className="chat-hint">上面已经一次性生成了整套题单，覆盖实习、项目、Java 八股和 AI/Agent/LLM 等方向。你可以按自己的节奏挑题作答；这里的面试官会基于你的回答继续深挖，不会再重新给整套题目。点击“结束当前会话并评分”后，再生成整场总结与分数。</p>
              {(interviewMode !== 'FORMAL' || sessionEnded) && (
                <div className="coach-panel">
                  <div className="coach-block">
                    <div className="coach-title">辅助功能</div>
                    <div className="coach-text">这些功能不会改变主流程，仅用于你在练习时查看当前回答点评、可继续深挖的问题和参考答案。</div>
                    <div className="coach-actions">
                      <button className="btn-secondary btn-sm" onClick={coachDoEvaluate} disabled={coachLoading || chatMessages.length < 2}>当前回答点评</button>
                      <button className="btn-secondary btn-sm" onClick={coachDoFollowups} disabled={coachLoading || chatMessages.length < 2}>查看可继续深挖点</button>
                      <button className="btn-secondary btn-sm" onClick={coachDoAnswer} disabled={coachLoading || chatMessages.length < 1}>查看参考答案</button>
                      {coachLoading && <span className="coach-loading">处理中...</span>}
                    </div>
                  </div>
                </div>
              )}
              {interviewMode === 'FORMAL' && !sessionEnded && (
                <p className="chat-hint">正式模拟模式中隐藏即时点评和参考答案，结束后统一查看。</p>
              )}
              {(sessionReportLoading || sessionReport) && (
                <div className="coach-panel">
                  {sessionReportLoading && (
                    <div className="coach-block">
                      <div className="coach-title">本场完整面试评价</div>
                      <div className="coach-text">正在整理本场完整面试表现，请稍候...</div>
                    </div>
                  )}
                  {sessionReport && (
                    <>
                      {sessionReport.reportStatus === 'FAILED' && (
                        <div className="coach-text">
                          报告生成失败：{sessionReport.reportError || '请稍后重试'}
                          <button type="button" className="btn-secondary btn-sm" onClick={() => retryReport(sessionId)}>重新生成</button>
                        </div>
                      )}
                      {sessionReport.reportStatus === 'INSUFFICIENT' && (
                        <div className="coach-text">尚无有效作答，未生成评分。</div>
                      )}
                      {sessionReport.reportStatus === 'GENERATING' && !sessionReport.parsedReport && (
                        <div className="coach-text">报告仍在生成，可稍后在历史会话中查看。</div>
                      )}
                      {sessionReport.parsedReport && (
                        <>
                          <ScoreBlock data={sessionReport.parsedReport} title="本场完整面试评价" />
                          <ComparisonBlock comparison={sessionReport.parsedReport?.comparison} />
                          <TurnList turns={sessionReport.parsedReport?.turns} />
                        </>
                      )}
                    </>
                  )}
                </div>
              )}
              {(interviewMode !== 'FORMAL' || sessionEnded) && (coachEval || coachFollowups || coachAnswer) && (
                <div className="coach-panel">
                  {coachEval && <ScoreBlock data={coachEval} title="当前回答点评" />}
                  {coachFollowups && (
                    <div className="coach-block">
                      <div className="coach-title">可继续深挖的问题</div>
                      <pre className="coach-pre">{formatPlainText(coachFollowups)}</pre>
                    </div>
                  )}
                  {coachAnswer && (
                    <div className="coach-block">
                      <div className="coach-title">参考答案</div>
                      <pre className="coach-pre">{formatPlainText(coachAnswer)}</pre>
                    </div>
                  )}
                </div>
              )}

              <div className="chat-messages">
                {chatMessages.map((m, i) => (
                  <div key={i} className={`chat-msg ${m.role}`}>
                    <span className="chat-role">{m.role === 'user' ? '你' : '面试官'}</span>
                    <div className="chat-content markdown-like">{renderAssistantContent(m.content)}</div>
                  </div>
                ))}
                {chatLoading && (
                  <div className="chat-msg assistant">
                    <span className="chat-role">面试官</span>
                    <span className="chat-loading">思考中...</span>
                  </div>
                )}
                {chatError && (
                  <div className="chat-error" role="alert">
                    <span>回复失败：{chatError}</span>
                    {pendingTurn && (
                      <button
                        type="button"
                        className="btn-secondary btn-sm"
                        onClick={() => sendChat(pendingTurn.message)}
                        disabled={chatLoading}
                      >
                        重试
                      </button>
                    )}
                  </div>
                )}
                <div ref={chatEndRef} />
              </div>
              {chatHint && <div className="chat-short-hint" role="status">{chatHint}</div>}
              {!sessionEnded && (
              <div className="chat-input-row">
                <textarea
                  className="chat-input"
                  value={chatInput}
                  onChange={(e) => setChatInput(e.target.value)}
                  onKeyDown={(e) => {
                    if (e.key === 'Enter' && !e.shiftKey) {
                      e.preventDefault()
                      sendChat()
                    }
                  }}
                  placeholder="输入你对某一道题的回答，或贴出题号后作答（Enter 发送，Shift+Enter 换行）"
                  rows={2}
                  disabled={chatLoading}
                />
                <button
                  className="btn-primary chat-send"
                  onClick={() => sendChat()}
                  disabled={chatLoading || !chatInput.trim()}
                >
                  继续面试
                </button>
              </div>
              )}
            </div>
          )}
        </>
      )}

      <div className="tools-section">
        <h2>智能助手（Function Calling v2）</h2>
        <p className="tools-hint">直接提问，助手可自动查面经、查题库、运行代码。例如：「查一下字节后端的面经」「给我一道中等难度的算法题」「运行这段 Java 代码：...」</p>
        <div className="tools-messages">
          {toolsMessages.map((m, i) => (
            <div key={i} className={`chat-msg ${m.role}`}>
              <span className="chat-role">{m.role === 'user' ? '你' : '助手'}</span>
              <StructuredAssistantContent result={m.structured} fallback={m.content} traceId={m.traceId} />
            </div>
          ))}
          {toolsLoading && (
            <div className="chat-msg assistant">
              <span className="chat-role">助手</span>
              <span className="chat-loading">思考中（可能正在调用工具）...</span>
            </div>
          )}
        </div>
        <div className="chat-input-row">
          <input
            type="text"
            className="tools-input"
            value={toolsInput}
            onChange={(e) => setToolsInput(e.target.value)}
            onKeyDown={(e) => e.key === 'Enter' && sendToolsChat()}
            placeholder="输入问题，如：查一下腾讯面经、给我一道算法题"
            disabled={toolsLoading}
          />
          <button className="btn-primary chat-send" onClick={sendToolsChat} disabled={toolsLoading || !toolsInput.trim()}>
            发送
          </button>
        </div>
      </div>

      <div className="history-section">
        <h2>历史会话</h2>
        <p className="history-hint">可查看往期面试探讨，供复习学习</p>
        {historySessions.length === 0 ? (
          <p className="history-empty">暂无历史会话</p>
        ) : (
          <ul className="history-list">
            {historySessions.map((s, idx) => {
              const q = (s.questions || '').replace(/\s+/g, ' ').trim()
              const preview = q.slice(0, 40)
              let dateStr = ''
              if (s.createdAt) {
                try {
                  const d = typeof s.createdAt === 'string' ? new Date(s.createdAt) : Array.isArray(s.createdAt) ? new Date(...s.createdAt) : new Date(s.createdAt)
                  if (!isNaN(d.getTime())) dateStr = d.toLocaleString('zh-CN', { month: '2-digit', day: '2-digit', hour: '2-digit', minute: '2-digit' })
                } catch (_) {}
              }
              const companyDept = [s.company || '通用', s.department || '技术'].filter(Boolean).join(' / ')
              const reportLabel = ['PENDING', 'GENERATING'].includes(s.reportStatus)
                ? '报告生成中'
                : s.reportStatus === 'FAILED'
                  ? '报告失败'
                  : s.reportStatus === 'INSUFFICIENT'
                    ? '尚无有效作答'
                    : ''
              const title = preview || companyDept || `会话 ${idx + 1}`
              const handleView = (e) => { e?.stopPropagation(); viewSession(s) }
              const handleContinue = (e) => { e?.stopPropagation(); continueSession(s) }
              const handleDelete = (e) => { e?.preventDefault(); e?.stopPropagation(); deleteSession(e, s) }
              return (
                <li key={s.id ?? s.sessionId ?? idx} className="history-item">
                  <div className="history-item-row">
                    <div
                      role="button"
                      tabIndex={0}
                      className="history-item-main"
                      onClick={handleView}
                      onKeyDown={(ev) => { if (ev.key === 'Enter') { ev.preventDefault(); handleView(ev); } }}
                    >
                      <span className="history-title">{dateStr ? `📅 ${dateStr}` : `#${idx + 1}`}</span>
                      <span className="history-meta">{companyDept}{reportLabel ? ` · ${reportLabel}` : ''}</span>
                      <span className="history-preview" title={q || title}>{preview ? `${preview}${q.length > 40 ? '...' : ''}` : title}</span>
                      <span className="history-arrow">查看 →</span>
                    </div>
                    {!s.endedAt && (
                      <button type="button" className="btn-secondary btn-sm history-continue" onClick={handleContinue}>
                        继续
                      </button>
                    )}
                    <button
                      type="button"
                      className="history-delete"
                      onClick={handleDelete}
                      title="删除"
                      aria-label="删除"
                    >
                      ×
                    </button>
                  </div>
                </li>
              )
            })}
          </ul>
        )}
      </div>

      {(viewingSession || loadingSession) &&
          createPortal(
            <div className="session-detail-modal" onClick={() => !loadingSession && setViewingSession(null)} role="dialog" aria-modal="true">
              <div className="session-detail-content" onClick={(e) => e.stopPropagation()}>
                <div className="session-detail-header">
                  <h3>会话详情</h3>
                  <span className="session-detail-actions">
                    {viewingSession && !viewingSession.endedAt && (
                      <button type="button" className="btn-secondary btn-sm" onClick={(ev) => { ev.stopPropagation(); continueSession(viewingSession); }}>继续面试</button>
                    )}
                    {(viewingSession?.sessionId || viewingSession?.id != null) && (
                      <button type="button" className="btn-delete-session" onClick={(ev) => { ev.stopPropagation(); deleteSession(ev, viewingSession); }}>删除</button>
                    )}
                    <button type="button" className="btn-close-modal" onClick={(ev) => { ev.stopPropagation(); setViewingSession(null); }}>×</button>
                  </span>
                </div>
                {loadingSession && !viewingSession && <p className="session-loading">加载中...</p>}
                {viewingSession?._error && <p className="session-empty-hint">加载失败，请重试</p>}
                {viewingSession && !viewingSession._error && viewingSession.questions && (
                  <div className="session-detail-questions">
                    <h4>本场面试问题</h4>
                    <pre>{viewingSession.questions}</pre>
                  </div>
                )}
                {viewingSession && !viewingSession._error && (
                  <div className="session-detail-messages">
                    <PlanBlock plan={parseJsonLike(viewingSession.planJson)} />
                    <StateBlock state={parseJsonLike(viewingSession.stateJson)} />
                    {(viewingSession.overallScore != null || viewingSession.reportSummary || viewingSession.reportJson) && (
                      <>
                        <ScoreBlock data={parseJsonLike(viewingSession.reportJson)} title="本场完整面试评价" />
                        <ComparisonBlock comparison={parseJsonLike(viewingSession.reportJson)?.comparison} />
                        {['FAILED', 'INSUFFICIENT'].includes(viewingSession.reportStatus) && (
                          <button
                            type="button"
                            className="btn-secondary btn-sm"
                            onClick={() => retryReport(viewingSession.sessionId)}
                          >
                            重新生成报告
                          </button>
                        )}
                      </>
                    )}
                    <TurnList turns={viewingTurns} />
                    <h4>问答记录</h4>
                    {(viewingSession.messages || []).length > 0 ? (
                      (viewingSession.messages || []).map((m, i) => (
                        <div key={i} className={`chat-msg ${m.role}`}>
                          <span className="chat-role">{m.role === 'user' ? '你' : '面试官'}</span>
                          <div className="chat-content markdown-like">{renderAssistantContent(m.content)}</div>
                        </div>
                      ))
                    ) : (
                      <p className="session-empty-hint">暂无问答</p>
                    )}
                  </div>
                )}
              </div>
            </div>,
            document.body
          )}
    </div>
  )
}
