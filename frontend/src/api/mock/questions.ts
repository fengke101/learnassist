/** 复习题库的假数据，按知识点 id 索引 */
import type { ReviewQuestion } from '@/types/models'

export const MOCK_QUESTIONS: Record<number, ReviewQuestion> = {
  1: {
    id: 101,
    itemId: 1,
    stem: '进程从「运行」转为「就绪」状态，最可能的原因是？',
    options: [
      { key: 'A', text: '进程请求 I/O 操作' },
      { key: 'B', text: '时间片用完或被更高优先级进程抢占' },
      { key: 'C', text: '进程执行完毕退出' },
      { key: 'D', text: '进程申请的内存不足' },
    ],
  },
  2: {
    id: 102,
    itemId: 2,
    stem: '红黑树的五条性质中，保证树高为 O(log n) 的关键是哪一条？',
    options: [
      { key: 'A', text: '每个节点非红即黑' },
      { key: 'B', text: '根节点是黑色' },
      { key: 'C', text: '从任一节点到其所有后代叶子节点的路径上，黑节点数目相同' },
      { key: 'D', text: '叶子节点（NIL）是黑色' },
    ],
  },
  3: {
    id: 103,
    itemId: 3,
    stem: '求矩阵 A 的特征值，需要求解的方程是？',
    options: [
      { key: 'A', text: '|A − λI| = 0' },
      { key: 'B', text: 'A·x = 0' },
      { key: 'C', text: '|A| = 1' },
      { key: 'D', text: 'Aᵀ = A' },
    ],
  },
  4: {
    id: 104,
    itemId: 4,
    stem: 'TCP 拥塞控制的四个阶段，正确的顺序是？',
    options: [
      { key: 'A', text: '拥塞避免 → 慢开始 → 快重传 → 快恢复' },
      { key: 'B', text: '快重传 → 慢开始 → 拥塞避免 → 快恢复' },
      { key: 'C', text: '慢开始 → 快恢复 → 拥塞避免 → 快重传' },
      { key: 'D', text: '慢开始 → 拥塞避免 → 快重传 → 快恢复' },
    ],
  },
}

export const MOCK_ANSWERS: Record<number, string> = {
  1: 'B',
  2: 'C',
  3: 'A',
  4: 'D',
}

export const MOCK_EXPLANATIONS: Record<number, string> = {
  1: '进程状态转换中，运行 → 就绪是因为时间片用完或被更高优先级抢占；运行 → 阻塞才是因为等待 I/O 或资源。两者触发条件不同。',
  2: '第五条性质保证最长路径不超过最短路径的两倍，是整个平衡性的根基。其余四条是颜色约束，本身不直接限制高度。',
  3: '特征值通过解 |A − λI| = 0 得到。注意这里是行列式为零，不是矩阵为零，也不是要求 A 对称。',
  4: '四阶段依次是：慢开始 → 拥塞避免 → 快重传 → 快恢复。其中快重传依赖收到三个重复 ACK 触发。',
}
