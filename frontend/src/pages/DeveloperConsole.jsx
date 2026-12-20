import { useEffect, useState } from 'react'
import { api } from '../api/client'
import './DeveloperConsole.css'

function formatDate(value) {
  if (!value) return '-'
  try {
    return new Date(value).toLocaleString('zh-CN')
  } catch (_) {
    return String(value)
  }
}

export default function DeveloperConsole() {
  const [tools, setTools] = useState([])
  const [traces, setTraces] = useState([])
  const [message, setMessage] = useState('不要运行代码，只解释报错')
  const [route, setRoute] = useState(null)
  const [approvalToken, setApprovalToken] = useState(sessionStorage.getItem('mcpApprovalToken') || '')
  const [approvals, setApprovals] = useState([])
  const [approvalMessage, setApprovalMessage] = useState('')
  const [externalStatus, setExternalStatus] = useState(null)
  const [externalTools, setExternalTools] = useState([])
  const [error, setError] = useState('')

  useEffect(() => {
    api.getTools().then(setTools).catch(e => setError('工具列表加载失败: ' + (e?.message || '')))
    api.getAgentRuns().then(list => setTraces(Array.isArray(list) ? list : [])).catch(() => setTraces([]))
    api.getExternalMcpStatus().then(async (status) => {
      setExternalStatus(status)
      if (status?.enabled) {
        const list = await api.getExternalMcpTools().catch(() => [])
        setExternalTools(Array.isArray(list) ? list : [])
      }
    }).catch(() => setExternalStatus({ enabled: false, unavailable: true }))
  }, [])

  const loadApprovals = async () => {
    if (!approvalToken.trim()) {
      setApprovalMessage('请输入 MCP 审批令牌')
      return
    }
    sessionStorage.setItem('mcpApprovalToken', approvalToken.trim())
    setApprovalMessage('')
    try {
      const list = await api.getPendingMcpApprovals(approvalToken.trim())
      setApprovals(Array.isArray(list) ? list : [])
    } catch (e) {
      setApprovalMessage('加载待审批失败: ' + (e?.message || ''))
    }
  }

  const approve = async (approvalId) => {
    setApprovalMessage('')
    try {
      await api.approveMcpApproval(approvalId, approvalToken.trim())
      await loadApprovals()
    } catch (e) {
      setApprovalMessage('审批失败: ' + (e?.message || ''))
    }
  }

  const checkRoute = async () => {
    if (!message.trim()) return
    setError('')
    try {
      setRoute(await api.getSkillRoute(message.trim()))
    } catch (e) {
      setError('路由检查失败: ' + (e?.message || ''))
    }
  }

  return (
    <div className="developer-console">
      <h1>调试控制台</h1>
      <p className="page-desc">查看工具目录、Skill 路由原因和最近的 Agent Trace。普通用户界面不依赖此页面。</p>
      {error && <p className="developer-error" role="alert">{error}</p>}

      <section className="developer-section">
        <h2>工具目录（{tools.length}）</h2>
        <div className="developer-table-wrap">
          <table className="developer-table">
            <thead>
              <tr>
                <th>名称</th>
                <th>Scope</th>
                <th>权限</th>
                <th>高风险</th>
              </tr>
            </thead>
            <tbody>
              {tools.map(tool => (
                <tr key={tool.name}>
                  <td>{tool.name}</td>
                  <td>{tool.scope}</td>
                  <td>{tool.permission}</td>
                  <td>{tool.highRisk ? '需要审批' : '否'}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      </section>

      <section className="developer-section">
        <h2>Skill 路由检查</h2>
        <div className="developer-route-form">
          <input
            value={message}
            onChange={(e) => setMessage(e.target.value)}
            placeholder="输入一句用户请求"
          />
          <button type="button" className="btn-primary" onClick={checkRoute}>检查</button>
        </div>
        {route && (
          <div className="developer-route-result">
            <p><strong>技能：</strong>{route.skillIds?.join('、') || '无'}</p>
            <p><strong>工具范围：</strong>{route.toolScopes?.join('、') || '无'}</p>
            <p><strong>权限：</strong>{route.permissions?.join('、') || '无'}</p>
            <p><strong>激活原因：</strong>{route.reasons?.join('；') || '无'}</p>
          </div>
        )}
      </section>

      <section className="developer-section">
        <h2>MCP 待审批</h2>
        <p className="page-desc">审批令牌只保存在当前标签页会话中，不会写入构建产物。</p>
        <div className="developer-route-form">
          <input
            type="password"
            value={approvalToken}
            onChange={(e) => setApprovalToken(e.target.value)}
            placeholder="X-MCP-Approval 静态审批令牌"
          />
          <button type="button" className="btn-secondary" onClick={loadApprovals}>加载</button>
        </div>
        {approvalMessage && <p className="developer-error">{approvalMessage}</p>}
        {approvals.length > 0 ? (
          <div className="developer-table-wrap">
            <table className="developer-table">
              <thead>
                <tr>
                  <th>审批 ID</th>
                  <th>客户端</th>
                  <th>工具</th>
                  <th>到期时间</th>
                  <th>操作</th>
                </tr>
              </thead>
              <tbody>
                {approvals.map(item => (
                  <tr key={item.approvalId}>
                    <td className="developer-trace-id">{item.approvalId}</td>
                    <td>{item.principal}</td>
                    <td>{item.toolName}</td>
                    <td>{formatDate(item.expiresAt)}</td>
                    <td><button type="button" className="btn-primary btn-sm" onClick={() => approve(item.approvalId)}>审批</button></td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        ) : (
          <p className="page-desc">暂无待审批请求。</p>
        )}
      </section>

      <section className="developer-section">
        <h2>外部 MCP</h2>
        {externalStatus?.enabled ? (
          <>
            <p className="page-desc">已连接 {externalStatus.serverUrl}{externalStatus.endpoint}</p>
            {externalTools.length > 0 ? (
              <div className="developer-table-wrap">
                <table className="developer-table">
                  <thead>
                    <tr>
                      <th>工具</th>
                      <th>描述</th>
                    </tr>
                  </thead>
                  <tbody>
                    {externalTools.map(tool => (
                      <tr key={tool.name}>
                        <td>{tool.name}</td>
                        <td>{tool.description || tool.title || '-'}</td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
            ) : (
              <p className="page-desc">未发现工具或外部服务不可用。</p>
            )}
          </>
        ) : (
          <p className="page-desc">外部 MCP 客户端未启用。通过 EXTERNAL_MCP_ENABLED 和 EXTERNAL_MCP_URL 配置。</p>
        )}
      </section>

      <section className="developer-section">
        <h2>最近 Agent Trace（{traces.length}）</h2>
        {traces.length === 0 ? (
          <p className="page-desc">暂无运行记录。</p>
        ) : (
          <div className="developer-table-wrap">
            <table className="developer-table">
              <thead>
                <tr>
                  <th>时间</th>
                  <th>来源</th>
                  <th>阶段</th>
                  <th>状态</th>
                  <th>耗时</th>
                  <th>Trace ID</th>
                </tr>
              </thead>
              <tbody>
                {traces.slice(0, 20).map(trace => (
                  <tr key={`${trace.traceId}-${trace.id || ''}`}>
                    <td>{formatDate(trace.createdAt)}</td>
                    <td>{trace.surface || '-'}</td>
                    <td>{trace.phase || '-'}</td>
                    <td>{trace.status || '-'}</td>
                    <td>{trace.latencyMs != null ? `${trace.latencyMs}ms` : '-'}</td>
                    <td className="developer-trace-id">{trace.traceId}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </section>
    </div>
  )
}
