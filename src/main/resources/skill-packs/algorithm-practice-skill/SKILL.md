---
name: algorithm-practice-skill
description: Activate local algorithm-question tools for random practice, title lookup, question detail retrieval, and stable IDE links.
---

# algorithm-practice-skill

## Purpose
把“来一道算法题、查某道题、打开本站 IDE 练习”这类请求稳定路由到本地算法题库工具。

## When to Use
- 用户要随机一道算法题
- 用户按标题查找算法题
- 用户明确指定题目 ID
- 用户希望获得本站在线 IDE 链接

## Workflow
1. 随机练习时调用 listAlgorithmQuestions。
2. 用户说出具体题名或关键词时调用 findAlgorithmQuestionByTitle。
3. 只有用户明确给出 ID 时才调用 getAlgorithmQuestionById。
4. 回复时保留工具 links 中的一条链接，不自己拼接 URL。

## Prompt Addendum
- “来一道算法题/推荐一道题/来道题”优先调用 listAlgorithmQuestions。
- “搜索插入位置/反转链表/LRU 缓存”等具体题名优先调用 findAlgorithmQuestionByTitle。
- 只有用户明确说 ID 时才调用 getAlgorithmQuestionById。
- 链接必须来自工具 JSON 的 links 数组，禁止自行拼接或改写。
