/**
 * 文档内容的假数据。每种类型一份，用于验证阅读器对各类型的支持。
 * 后端就绪后由 /api/documents/{id}/content 返回同样结构，这里可整块删除。
 */
import type { DocumentContent } from '@/types/models'

/** 生成一张“板书”示意 SVG，避免依赖真实图片文件 */
function boardSvg(title: string, lines: string[], tone = '#f7f4ee'): string {
  const rows = lines
    .map(
      (line, i) =>
        `<text x="48" y="${120 + i * 42}" font-family="serif" font-size="20" fill="#2c2825">${line}</text>`,
    )
    .join('')
  const svg = `<svg xmlns="http://www.w3.org/2000/svg" width="800" height="460" viewBox="0 0 800 460">
    <rect width="800" height="460" fill="${tone}"/>
    <rect x="16" y="16" width="768" height="428" fill="none" stroke="#dcd4c7" stroke-width="2"/>
    <text x="48" y="72" font-family="serif" font-size="26" font-weight="700" fill="#a8352e">${title}</text>
    ${rows}
  </svg>`
  return `data:image/svg+xml;utf8,${encodeURIComponent(svg)}`
}

/** 生成一条像样的波形，避免每次渲染都随机跳动 */
function makeWaveform(seed = 7, n = 120): number[] {
  const out: number[] = []
  let x = seed
  for (let i = 0; i < n; i++) {
    x = (x * 9301 + 49297) % 233280
    const r = x / 233280
    const envelope = 0.45 + 0.55 * Math.abs(Math.sin(i / 11))
    out.push(Math.max(0.08, Math.min(1, r * envelope + 0.15)))
  }
  return out
}

/* ==================== 1. PDF：操作系统 ==================== */
const PDF_CONTENT: DocumentContent = {
  documentId: 1,
  docType: 'PDF',
  pages: [
    {
      pageNo: 1,
      title: '3.3 时间片轮转调度',
      blocks: [
        { kind: 'heading', level: 1, text: '3.3　时间片轮转调度' },
        {
          kind: 'paragraph',
          text: '时间片轮转调度（Round Robin，RR）是一种抢占式的调度算法。其基本思想是让就绪队列中的进程按到达顺序轮流获得一个固定的 CPU 时间片。时间片通常为 10～100 毫秒，用完而进程尚未结束时，该进程被强制剥夺处理机并重新排到就绪队列尾部。',
        },
        {
          kind: 'paragraph',
          highlight: true,
          text: '时间片长度的选择直接决定算法性能。若时间片过大，致使每个进程都能在一个时间片内完成，则 RR 退化为先来先服务（FCFS）；若时间片过小，进程切换过于频繁，上下文切换的开销将占去大部分 CPU 时间，导致系统吞吐量显著下降。',
        },
        {
          kind: 'paragraph',
          text: '相比 FCFS，RR 的优点是响应时间短、对交互式用户友好；代价是额外的上下文切换开销，并且对长作业与短作业一视同仁。',
        },
        { kind: 'formula', text: 'T = ( Σ(Cᵢ − Aᵢ) ) / n', caption: '公式 3-3　平均周转时间' },
      ],
    },
    {
      pageNo: 2,
      title: '进程调度示例',
      blocks: [
        { kind: 'heading', level: 2, text: '3.3.1　调度示例（q = 4）' },
        {
          kind: 'paragraph',
          text: '下表给出三个进程在时间片 q = 4 时的完成时间。注意 P1 服务时间为 8，需要两个时间片才能完成。',
        },
        {
          kind: 'table',
          head: ['进程', '到达时间', '服务时间', '完成时间'],
          rows: [
            ['P1', '0', '8', '12'],
            ['P2', '1', '4', '8'],
            ['P3', '2', '9', '21'],
          ],
        },
        {
          kind: 'list',
          ordered: false,
          items: [
            '时间片越大，越接近 FCFS，响应变慢',
            '时间片越小，切换越频繁，吞吐下降',
            '经验值：略大于一次典型交互所需时间',
          ],
        },
      ],
    },
    {
      pageNo: 3,
      title: '与优先级调度的比较',
      blocks: [
        { kind: 'heading', level: 2, text: '3.4　优先级调度' },
        {
          kind: 'quote',
          text: '优先级调度按进程的重要程度分配 CPU，而非按到达顺序。它解决了 RR 对紧急任务不友好的问题，但引入了饥饿。',
        },
        {
          kind: 'paragraph',
          text: '工程上常见的做法是「多级反馈队列」：高优先级队列用小时片保证响应，低优先级队列用大时间片保证吞吐。',
        },
      ],
    },
  ],
}

/* ==================== 2. PPTX：线性代数 ==================== */
const PPTX_CONTENT: DocumentContent = {
  documentId: 3,
  docType: 'PPTX',
  pages: [
    {
      pageNo: 1,
      title: '矩阵分解',
      blocks: [
        { kind: 'heading', level: 1, text: '矩阵分解' },
        { kind: 'paragraph', text: '线性代数 · 第 6 讲' },
        { kind: 'paragraph', text: '主讲：把一个复杂矩阵拆成几个简单矩阵的乘积，从而简化计算。' },
      ],
    },
    {
      pageNo: 2,
      title: '常见的三种分解',
      blocks: [
        { kind: 'heading', level: 2, text: '三种常用分解' },
        {
          kind: 'list',
          ordered: true,
          items: [
            'LU 分解：A = LU，适用于求解线性方程组',
            'QR 分解：A = QR，正交矩阵 + 上三角，用于最小二乘',
            'SVD：A = UΣVᵀ，对任意矩阵都成立，是 PCA 的核心',
          ],
        },
        { kind: 'paragraph', highlight: true, text: '考试重点：SVD 的几何意义——把线性变换拆成「旋转 → 拉伸 → 旋转」。' },
      ],
    },
    {
      pageNo: 3,
      title: 'SVD 的计算步骤',
      blocks: [
        { kind: 'heading', level: 2, text: 'SVD 计算步骤' },
        {
          kind: 'list',
          ordered: true,
          items: [
            '计算 AᵀA，求其特征值与特征向量',
            '特征向量单位化后组成 V',
            '奇异值 σᵢ = √λᵢ，按降序排列构成 Σ',
            '由 uᵢ = Avᵢ / σᵢ 求得 U',
          ],
        },
        { kind: 'formula', text: 'A = U Σ Vᵀ', caption: '奇异值分解' },
        { kind: 'paragraph', text: '注意：当 σᵢ = 0 时需要用正交补的方式补齐 U 的列。' },
      ],
    },
  ],
}

/* ==================== 3. DOCX：计算机网络 ==================== */
const DOCX_CONTENT: DocumentContent = {
  documentId: 5,
  docType: 'DOCX',
  pages: [
    {
      pageNo: 1,
      title: 'TCP 三次握手',
      blocks: [
        { kind: 'heading', level: 1, text: 'TCP 为什么需要三次握手' },
        {
          kind: 'paragraph',
          text: '三次握手的本质目的是：双方都能确认「自己的发送能力」和「对方的接收能力」都正常，并同步初始序列号。',
        },
        { kind: 'heading', level: 3, text: '两次为什么不够' },
        {
          kind: 'paragraph',
          text: '如果只有两次，服务端无法确认客户端是否收到了自己的 SYN-ACK。历史上滞留的连接请求会占用服务端资源——也就是所谓的「已失效的连接请求突然到达」。',
        },
        {
          kind: 'code',
          lang: 'text',
          text: 'Client                        Server\n  | -------- SYN seq=x --------> |\n  | <---- SYN+ACK seq=y ack=x+1 - |\n  | -------- ACK ack=y+1 -------> |',
        },
        {
          kind: 'quote',
          text: '一句话记忆：三次是为了让「双方都确认对方的收发能力」，而不是为了「确认连接成功」这么简单。',
        },
      ],
    },
    {
      pageNo: 2,
      title: '四次挥手与状态机',
      blocks: [
        { kind: 'heading', level: 2, text: '四次挥手' },
        {
          kind: 'paragraph',
          text: '关闭连接需要四次，是因为 TCP 是全双工的：一方发完数据后仍可以继续接收。FIN 只表示「我没有数据要发了」。',
        },
        {
          kind: 'table',
          head: ['阶段', '发起方状态', '接收方状态'],
          rows: [
            ['第一次挥手', 'FIN_WAIT_1', 'CLOSE_WAIT'],
            ['第二次挥手', 'FIN_WAIT_2', 'CLOSE_WAIT'],
            ['第三次挥手', 'TIME_WAIT', 'LAST_ACK'],
            ['第四次挥手', 'TIME_WAIT (2MSL)', 'CLOSED'],
          ],
        },
        { kind: 'paragraph', text: 'TIME_WAIT 等待 2MSL 的原因：保证最后一个 ACK 能到达，并让旧连接的报文在网络中消散。' },
      ],
    },
  ],
}

/* ==================== 4. IMAGE：物理板书 ==================== */
const IMAGE_CONTENT: DocumentContent = {
  documentId: 8,
  docType: 'IMAGE',
  pages: [],
  images: [
    boardSvg('电磁感应 · 法拉第定律', [
      'ε = − dΦ / dt',
      '',
      '① 磁通量变化产生感应电动势',
      '② 方向由楞次定律判定（阻碍变化）',
      '③ 线圈匝数 N 时：ε = −N · dΦ/dt',
    ]),
    boardSvg('楞次定律示意', [
      '磁铁 N 极插入线圈 →',
      '线圈上端感应出 N 极',
      '',
      '“来拒去留”',
      '',
      '感应电流的磁场总是阻碍引起它的磁通量变化',
    ], '#f6f2ea'),
    boardSvg('典型计算题', [
      '已知：B = 0.4 T，面积 S = 0.05 m²',
      '线圈 N = 100 匝，在 0.2 s 内',
      '磁场均匀减为零',
      '',
      '求：感应电动势 ε',
      '',
      '解：ε = N · ΔΦ/Δt = 100 × (0.4×0.05)/0.2 = 10 V',
    ], '#f4f7f4'),
  ],
}

/* ==================== 5. AUDIO：红黑树录音 ==================== */
const AUDIO_CONTENT: DocumentContent = {
  documentId: 2,
  docType: 'AUDIO',
  pages: [],
  durationMs: 3480_000,
  waveform: makeWaveform(),
  transcript: [
    { id: 1, startMs: 0, endMs: 62_000, text: '今天我们讲红黑树。先回顾一下二叉搜索树的退化问题——如果插入顺序有序，树会退化成链表。' },
    { id: 2, startMs: 62_000, endMs: 148_000, text: '红黑树用五种性质的约束来保证树高是 O(log n)。这五条性质一定要背下来，考试必考。' },
    { id: 3, startMs: 148_000, endMs: 232_000, text: '第一，每个节点非红即黑；第二，根节点是黑的；第三，每个叶子节点（NIL）是黑的。', cited: true },
    { id: 4, startMs: 232_000, endMs: 316_000, text: '第四，如果一个节点是红的，那么它的两个子节点都是黑的——也就是说不能有连续两个红节点。', cited: true },
    { id: 5, startMs: 316_000, endMs: 402_000, text: '第五，对每个节点，从该节点到其所有后代叶子节点的简单路径上，黑节点数目相同。这一条是保证平衡的关键。' },
    { id: 6, startMs: 402_000, endMs: 486_000, text: '接下来看插入。插入的节点初始都染成红色，因为染红只会违反第四条，修复起来比违反第五条简单。' },
    { id: 7, startMs: 486_000, endMs: 575_000, text: '插入后如果父节点是黑的，直接结束；如果父节点是红的，就要分三种情况讨论，核心手段是变色和旋转。' },
    { id: 8, startMs: 575_000, endMs: 660_000, text: '情况一，叔叔节点是红的：父节点和叔叔节点染黑，祖父染红，然后以祖父为当前节点继续向上检查。' },
    { id: 9, startMs: 660_000, endMs: 748_000, text: '情况二，叔叔是黑的且当前节点是右孩子：对父节点左旋，转成情况三。' },
    { id: 10, startMs: 748_000, endMs: 836_000, text: '情况三，叔叔是黑的且当前节点是左孩子：父节点染黑、祖父染红，然后对祖父右旋。' },
    { id: 11, startMs: 836_000, endMs: 928_000, text: '这里有个容易错的点：左旋右旋一定要配合变色，只旋转不变色，性质还是被破坏的。' },
    { id: 12, startMs: 928_000, endMs: 1020_000, text: '删除比插入复杂，因为删除黑色节点会破坏第五条性质，需要双黑节点的概念来修复。' },
    { id: 13, startMs: 1020_000, endMs: 1112_000, text: '删除也分四种情况，原理同样是通过变色和旋转，把双黑往上推，直到根节点或者遇到红节点。' },
    { id: 14, startMs: 1112_000, endMs: 1200_000, text: '好，下面我们做两道题，第一道是判断给定的树是否是合法的红黑树。' },
  ],
}

/* ==================== 6. MARKDOWN：笔记（验证扩展性） ==================== */
const MARKDOWN_CONTENT: DocumentContent = {
  documentId: 13,
  docType: 'MARKDOWN',
  pages: [
    {
      pageNo: 1,
      title: '操作系统期末复习笔记',
      blocks: [
        { kind: 'heading', level: 1, text: '操作系统 · 期末复习笔记' },
        { kind: 'heading', level: 2, text: '一、进程与线程' },
        {
          kind: 'list',
          ordered: false,
          items: [
            '进程 = 资源分配的基本单位；线程 = CPU 调度的基本单位',
            '进程切换要换页表、刷 TLB；同进程内线程切换不用',
            '因此同进程内线程切换通常快一个数量级',
          ],
        },
        { kind: 'heading', level: 2, text: '二、调度算法对比' },
        {
          kind: 'table',
          head: ['算法', '是否抢占', '优点', '缺点'],
          rows: [
            ['FCFS', '否', '简单、公平', '短作业等待久'],
            ['SJF', '否', '平均周转最短', '长作业饥饿'],
            ['RR', '是', '响应快', '切换开销'],
            ['多级反馈', '是', '兼顾响应与吞吐', '参数难调'],
          ],
        },
        { kind: 'quote', text: '关键的对比维度只有三个：是否抢占、平均周转时间、响应时间。' },
        { kind: 'heading', level: 2, text: '三、死锁的四个必要条件' },
        { kind: 'list', ordered: true, items: ['互斥', '持有并等待', '不可剥夺', '循环等待'] },
        { kind: 'paragraph', highlight: true, text: '打破循环等待是最常用的策略——给所有资源编号，只允许按序申请。' },
      ],
    },
  ],
}

/** 所有内容按文档 id 索引 */
export const MOCK_CONTENTS: Record<number, DocumentContent> = {
  1: PDF_CONTENT,
  2: AUDIO_CONTENT,
  3: PPTX_CONTENT,
  5: DOCX_CONTENT,
  8: IMAGE_CONTENT,
  13: MARKDOWN_CONTENT,
}
