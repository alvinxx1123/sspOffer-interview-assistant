export default function TurnList({ turns }) {
  if (!Array.isArray(turns) || turns.length === 0) return null
  return (
    <div className="turn-list">
      <h4>逐题记录</h4>
      {turns.map((turn, index) => (
        <div key={turn.id ?? turn.turnId ?? index} className="turn-item">
          <div className="turn-question">
            <span className="turn-order">{turn.questionOrder || index + 1}</span>
            {turn.question || '未记录题目'}
          </div>
          <div className="turn-answer">
            <span>回答</span>
            <pre>{turn.answer || ''}</pre>
          </div>
          {turn.assistantReply && (
            <div className="turn-reply">
              <span>面试官反馈</span>
              <pre>{turn.assistantReply}</pre>
            </div>
          )}
          {turn.assessmentJson && turn.assessmentJson !== '{}' && (
            <div className="turn-assessed">已记录本题评分</div>
          )}
        </div>
      ))}
    </div>
  )
}
