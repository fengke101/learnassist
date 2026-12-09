import { registerViewer, getViewer, listViewers, hasViewer } from './registry'
import PdfCanvasViewer from './PdfCanvasViewer.vue'
import SlidesViewer from './SlidesViewer.vue'
import DocxRenderViewer from './DocxRenderViewer.vue'
import MarkdownViewer from './MarkdownViewer.vue'
import ImageViewer from './ImageViewer.vue'
import AudioViewer from './AudioViewer.vue'

/**
 * 查看器注册表。新增一种文档类型只要在这里多注册一行，
 * 阅读器、文档库、侧栏都会自动支持，不用改页面。
 */

registerViewer({
  type: 'PDF',
  label: 'PDF 阅读',
  component: PdfCanvasViewer,
  supportsPageAnchor: true,
  supportsTimeAnchor: false,
})

registerViewer({
  type: 'PPTX',
  label: '幻灯片',
  component: SlidesViewer,
  supportsPageAnchor: true,
  supportsTimeAnchor: false,
})

registerViewer({
  type: 'DOCX',
  label: 'Word 文档',
  component: DocxRenderViewer,
  supportsPageAnchor: false,
  supportsTimeAnchor: false,
})

registerViewer({
  type: 'MARKDOWN',
  label: '笔记',
  component: MarkdownViewer,
  supportsPageAnchor: false,
  supportsTimeAnchor: false,
})

registerViewer({
  type: 'IMAGE',
  label: '图片',
  component: ImageViewer,
  supportsPageAnchor: true,
  supportsTimeAnchor: false,
})

registerViewer({
  type: 'AUDIO',
  label: '课堂录音',
  component: AudioViewer,
  supportsPageAnchor: false,
  supportsTimeAnchor: true,
})

export { getViewer, listViewers, hasViewer, registerViewer }
export type { ViewerDefinition, ViewerProps } from './types'
