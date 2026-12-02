/**
 * 假数据集中存放。后端接口就绪后，把 .env 里 VITE_USE_MOCK 设为 false 即可整体停用，
 * 确认无用后直接删除本目录与 api/mock 引用。
 */
import type {
  ChatMessage,
  Conversation,
  Course,
  DocumentItem,
  LlmConfig,
  OverviewStats,
  ProviderPreset,
  ReviewItem,
  TaskItem,
  TodoItem,
} from '@/types/models'

export const MOCK_DOCUMENTS: DocumentItem[] = [
  { id: 1, title: '第3章 操作系统-进程调度.pdf', type: 'PDF', status: 'READY', pageCount: 42, chunkCount: 186, sizeBytes: 2202009, updatedAt: '今天 14:32' },
  { id: 2, title: '数据结构-红黑树课堂录音.m4a', type: 'AUDIO', status: 'PARSING', durationSec: 3480, progress: 62, sizeBytes: 65011712, updatedAt: '今天 13:08' },
  { id: 3, title: '线性代数-矩阵分解.pptx', type: 'PPTX', status: 'READY', pageCount: 28, chunkCount: 94, sizeBytes: 5662310, updatedAt: '昨天 20:18' },
  { id: 4, title: '概率论-大数定律.pdf', type: 'PDF', status: 'READY', pageCount: 36, chunkCount: 121, sizeBytes: 3355443, updatedAt: '昨天 16:05' },
  { id: 5, title: '计算机网络-TCP三次握手.docx', type: 'DOCX', status: 'READY', pageCount: 18, chunkCount: 63, sizeBytes: 1048576, updatedAt: '5月20日' },
  { id: 6, title: '英语-学术写作句型.pdf', type: 'PDF', status: 'FAILED', pageCount: 24, sizeBytes: 9123184, updatedAt: '5月19日' },
  { id: 7, title: '高等数学-级数收敛.pdf', type: 'PDF', status: 'READY', pageCount: 52, chunkCount: 214, sizeBytes: 4718592, updatedAt: '5月18日' },
  { id: 8, title: '物理-电磁感应板书.jpg', type: 'IMAGE', status: 'READY', chunkCount: 42, sizeBytes: 12582912, updatedAt: '5月18日' },
  { id: 9, title: '操作系统-内存管理.pptx', type: 'PPTX', status: 'PARSING', pageCount: 34, progress: 38, sizeBytes: 19487334, updatedAt: '今天 14:50' },
  { id: 10, title: '数据结构-图论算法.pdf', type: 'PDF', status: 'READY', pageCount: 48, chunkCount: 198, sizeBytes: 8388608, updatedAt: '5月17日' },
  { id: 11, title: '马克思主义原理-复习提纲.pdf', type: 'PDF', status: 'READY', pageCount: 30, chunkCount: 88, sizeBytes: 2516582, updatedAt: '5月16日' },
  { id: 12, title: '算法导论-动态规划录音.m4a', type: 'AUDIO', status: 'READY', durationSec: 2640, chunkCount: 152, sizeBytes: 44040192, updatedAt: '5月15日' },
  { id: 13, title: '操作系统-期末复习笔记.md', type: 'MARKDOWN', status: 'READY', chunkCount: 12, sizeBytes: 8192, updatedAt: '今天 09:20' },
]

export const MOCK_COURSES: Course[] = [
  { id: 1, name: '操作系统', docCount: 7 },
  { id: 2, name: '数据结构', docCount: 5 },
  { id: 3, name: '线性代数', docCount: 3 },
  { id: 4, name: '计算机网络', docCount: 4 },
  { id: 5, name: '概率论', docCount: 3 },
  { id: 6, name: '高等数学', docCount: 2 },
]

export const MOCK_CONVERSATIONS: Conversation[] = [
  { id: 1, title: '进程调度和线程调度的区别', sourceDoc: '第3章 操作系统.pdf', updatedAt: '今天 15:02', group: 'today' },
  { id: 2, title: '红黑树删除的三种情况', updatedAt: '今天 11:40', group: 'today' },
  { id: 3, title: '矩阵特征值怎么求', updatedAt: '今天 09:15', group: 'today' },
  { id: 4, title: 'TCP 三次握手为什么不能是两次', updatedAt: '昨天 21:30', group: 'yesterday' },
  { id: 5, title: '大数定律与中心极限定理', updatedAt: '昨天 20:10', group: 'yesterday' },
  { id: 6, title: '期末复习重点梳理', updatedAt: '5月20日', group: 'earlier' },
  { id: 7, title: '级数收敛判别法总结', updatedAt: '5月19日', group: 'earlier' },
  { id: 8, title: '进程同步与信号量', updatedAt: '5月18日', group: 'earlier' },
]

/** 按会话 id 存消息。真实实现由接口返回。 */
export const MOCK_MESSAGES: Record<number, ChatMessage[]> = {
  1: [
    {
      id: 101,
      role: 'USER',
      content: '进程调度和线程调度到底有什么区别？我老是搞混。',
      citations: [],
      createdAt: '2026-05-22T15:00:00+08:00',
    },
    {
      id: 102,
      role: 'ASSISTANT',
      content:
        '先从「切换的对象」想：进程切换要换什么？线程切换又要换什么？\n\n提示一句——一个涉及地址空间，一个不涉及。那么切换成本谁更高？差在哪？',
      helpLevel: 'L2',
      helpReason: '该知识点你近 3 次提问都用了提示，本次继续引导',
      citations: [
        { chunkId: 201, docId: 1, docTitle: '第3章 操作系统', anchor: 'p.14' },
        { chunkId: 202, docId: 1, docTitle: '第3章 操作系统', anchor: 'p.16' },
        { chunkId: 203, docId: 2, docTitle: '课堂录音', anchor: '08:22' },
      ],
      tokenIn: 812,
      tokenOut: 240,
      costEstimate: 0.0019,
      createdAt: '2026-05-22T15:00:08+08:00',
    },
    {
      id: 103,
      role: 'USER',
      content: '进程切换要换页表，线程不用，所以线程更轻。',
      citations: [],
      createdAt: '2026-05-22T15:01:20+08:00',
    },
    {
      id: 104,
      role: 'ASSISTANT',
      content:
        '对，抓住关键了。补充两点：\n\n① 进程切换要保存/恢复完整上下文（页表基址、寄存器组、内核栈），还要刷 TLB，代价高；线程切换同进程内只需换寄存器与栈指针，地址空间不变。\n\n② 因此同一进程内的线程切换通常比进程切换快一个数量级。',
      helpLevel: 'L1',
      citations: [
        { chunkId: 204, docId: 1, docTitle: '第3章 操作系统', anchor: 'p.17' },
        { chunkId: 205, docId: 1, docTitle: '第3章 操作系统', anchor: 'p.19' },
      ],
      tokenIn: 1180,
      tokenOut: 288,
      costEstimate: 0.0026,
      createdAt: '2026-05-22T15:01:35+08:00',
    },
  ],
}

/** AI 侧栏在没有具体会话时的推荐对话 */
export const MOCK_ASSISTANT_PREVIEW: ChatMessage[] = MOCK_MESSAGES[1]

export const MOCK_REVIEWS: ReviewItem[] = [
  { id: 1, name: '进程状态转换', subject: '操作系统', reviewCount: 4, mastery: 92, dueLabel: '今天' },
  { id: 2, name: '红黑树的五种性质', subject: '数据结构', reviewCount: 3, mastery: 74, dueLabel: '今天' },
  { id: 3, name: '特征值与特征向量', subject: '线性代数', reviewCount: 2, mastery: 61, dueLabel: '明天' },
  { id: 4, name: 'TCP 拥塞控制', subject: '计算机网络', reviewCount: 1, mastery: 45, dueLabel: '明天' },
]

export const MOCK_OVERVIEW: OverviewStats = {
  newDocsThisWeek: 12,
  totalChats: 248,
  independentRate: 68,
  newDocsTrend: '↑3',
  chatsTrend: '↑12%',
  rateTrend: '↑8%',
}

export const MOCK_TODOS: TodoItem[] = [
  { id: 1, title: '复习「进程状态转换」', done: false, source: '第3章 操作系统', dueLabel: '今天' },
  { id: 2, title: '整理第3章笔记', done: false, source: '第3章 操作系统', dueLabel: '今天' },
  { id: 3, title: '提问红黑树删除', done: true, source: '数据结构', dueLabel: '昨天' },
]

export const MOCK_TASKS: TaskItem[] = [
  { id: 1, title: '数据结构-红黑树课堂录音', status: 'RUNNING', progress: 62 },
  { id: 2, title: '操作系统-内存管理.pptx', status: 'RUNNING', progress: 38 },
]

export const MOCK_PROVIDER_PRESETS: ProviderPreset[] = [
  { key: 'deepseek', name: 'DeepSeek', baseUrl: 'https://api.deepseek.com/v1', chatModels: ['deepseek-chat', 'deepseek-reasoner'], embedModels: [] },
  { key: 'openai', name: 'OpenAI', baseUrl: 'https://api.openai.com/v1', chatModels: ['gpt-4o-mini', 'gpt-4o'], embedModels: ['text-embedding-3-small', 'text-embedding-3-large'] },
  { key: 'dashscope', name: '阿里通义', baseUrl: 'https://dashscope.aliyuncs.com/compatible-mode/v1', chatModels: ['qwen-plus', 'qwen-max'], embedModels: ['text-embedding-v3'] },
  { key: 'zhipu', name: '智谱 GLM', baseUrl: 'https://open.bigmodel.cn/api/paas/v4', chatModels: ['glm-4-plus', 'glm-4-flash'], embedModels: ['embedding-3'] },
  { key: 'moonshot', name: 'Moonshot', baseUrl: 'https://api.moonshot.cn/v1', chatModels: ['moonshot-v1-8k', 'moonshot-v1-32k'], embedModels: [] },
  { key: 'siliconflow', name: '硅基流动', baseUrl: 'https://api.siliconflow.cn/v1', chatModels: ['Qwen/Qwen2.5-7B-Instruct'], embedModels: ['BAAI/bge-m3'] },
  { key: 'ollama', name: '本地 Ollama', baseUrl: 'http://localhost:11434/v1', chatModels: ['qwen2.5:7b'], embedModels: ['bge-m3'] },
  { key: 'custom', name: '自定义', baseUrl: '', chatModels: [], embedModels: [] },
]

export const MOCK_LLM_CONFIGS: LlmConfig[] = [
  { id: 1, name: '我的 DeepSeek', scope: 'CHAT', baseUrl: 'https://api.deepseek.com/v1', apiKeyMasked: 'sk-****9f2a', model: 'deepseek-chat', isDefault: true },
  { id: 2, name: '向量 · bge-m3', scope: 'EMBED', baseUrl: 'https://api.siliconflow.cn/v1', apiKeyMasked: 'sk-****4b8d', model: 'BAAI/bge-m3', dim: 1024, isDefault: true },
  { id: 3, name: '语音 · 通义听悟', scope: 'ASR', baseUrl: 'https://dashscope.aliyuncs.com/api/v1', apiKeyMasked: 'sk-****3c7d', model: 'paraformer-v2', isDefault: false },
]
