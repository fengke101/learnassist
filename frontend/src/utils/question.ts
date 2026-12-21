import type { QuestionType } from '@/types/models'

export interface QuestionTypeOption {
  value: QuestionType
  label: string
  hint: string
}

/** 题库/复习支持的客观题型（AI 出题、换一题、作答判分都支持） */
export const BANK_QUESTION_TYPES: QuestionTypeOption[] = [
  { value: 'SINGLE', label: '单选', hint: '单项选择题（4 个选项，1 个正确）' },
  { value: 'MULTI', label: '多选', hint: '多项选择题（至少 2 个正确项，全对才得分）' },
  { value: 'JUDGE', label: '判断', hint: '判断题（正确 / 错误）' },
  { value: 'FILL', label: '填空', hint: '填空题（按参考答案判定，支持同义写法）' },
]

/** 出卷支持的题型（多一个简答题：给参考答案，不自动判分） */
export const PAPER_QUESTION_TYPES: QuestionTypeOption[] = [
  ...BANK_QUESTION_TYPES,
  { value: 'SHORT', label: '简答', hint: '简答题（提供参考答案与评分要点）' },
]

const ALL: QuestionType[] = ['SINGLE', 'MULTI', 'JUDGE', 'FILL', 'SHORT']

/** 归一化题型：不认识的一律按单选（兼容旧题没有 type 字段） */
export function normalizeQuestionType(raw?: string | null): QuestionType {
  const s = String(raw ?? '').trim().toUpperCase()
  return (ALL as string[]).includes(s) ? (s as QuestionType) : 'SINGLE'
}

/** 短标签：单选 / 多选 / 判断 / 填空 / 简答 */
export function questionTypeLabel(raw?: string | null): string {
  switch (normalizeQuestionType(raw)) {
    case 'MULTI':
      return '多选'
    case 'JUDGE':
      return '判断'
    case 'FILL':
      return '填空'
    case 'SHORT':
      return '简答'
    default:
      return '单选'
  }
}
