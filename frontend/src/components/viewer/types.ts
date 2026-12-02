import type { Component } from 'vue'
import type { DocType, DocumentContent, ReaderAnchor } from '@/types/models'

/** 所有查看器组件的统一 props */
export interface ViewerProps {
  content: DocumentContent
  anchor?: ReaderAnchor
}

/** 查看器定义。新增一种文档类型 = 写一个组件 + 注册一次 */
export interface ViewerDefinition {
  type: DocType
  /** 侧栏/工具栏上显示的名字 */
  label: string
  component: Component
  /** 是否支持按页码定位 */
  supportsPageAnchor: boolean
  /** 是否支持按时间定位 */
  supportsTimeAnchor: boolean
}
