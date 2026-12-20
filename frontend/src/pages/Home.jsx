import { useEffect, useState } from 'react'
import { api } from '../api/client'
import { Link } from 'react-router-dom'
import './Home.css'

const features = [
  { path: '/interviews', title: '面经搜索', desc: '按公司、部门检索整合的面经，支持多平台数据统一查看' },
  { path: '/ai-interview', title: 'AI 面试模拟', desc: '根据目标公司/部门面经，结合你的简历生成深挖问题' },
  { path: '/replay', title: '面试复盘', desc: '上传真实面经，AI 进行深度复盘分析，给出改进建议' },
  { path: '/ide', title: '在线 IDE', desc: '支持 Java、Python、Go 等 ACM 模式运行' },
]

export default function Home() {
  const [capabilities, setCapabilities] = useState(null)
  useEffect(() => {
    api.getCapabilities().then(setCapabilities).catch(() => setCapabilities({ offline: true }))
  }, [])
  return (
    <div className="home">
      <header className="hero">
        <img src="/logo.png" alt="sspOffer" className="hero-logo" />
        <h1>sspOffer面经助手</h1>
        <p className="hero-sub">互联网后端面试准备平台 · 面经整合 · AI 模拟 · 深度复盘 · 在线刷题</p>
      </header>
      <section aria-label="快速开始">
        {capabilities?.offline ? (
          <p role="status">暂时无法连接后端，请确认 Spring Boot 已启动。</p>
        ) : capabilities?.ai === false ? (
          <p role="status">当前为本地基础模式。可以录入面经、管理简历和投递。配置聊天模型密钥并重启后即可模拟面试。</p>
        ) : capabilities?.ai ? (
          <p>第一次使用？可直接开始模拟面试，公司、部门和简历均可选。</p>
        ) : null}
        <Link to="/resumes">管理简历和投递</Link>
      </section>
      <section className="features">
        {features.map((f) => (
          <Link key={f.path} to={f.path} className="feature-card">
            <h3>{f.title}</h3>
            <p>{f.desc}</p>
            <span className="arrow">→</span>
          </Link>
        ))}
      </section>
    </div>
  )
}
