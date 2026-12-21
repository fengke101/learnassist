import MarkdownIt from 'markdown-it'

/**
 * 站内统一的 Markdown 渲染（AI 回复、产物内容、复习解析等）。
 *
 * - html: false —— 禁止原始 HTML，模型输出里的 <script>/标签不会被执行或注入；
 * - linkify: true —— 裸链接自动变成可点链接；
 * - breaks: true —— 保留模型输出里的单换行（列表/短句换行更自然）。
 *
 * 外链统一新窗口打开并补 rel=noopener noreferrer。
 */
const md = new MarkdownIt({ html: false, linkify: true, breaks: true })

const defaultLinkOpen =
  md.renderer.rules.link_open ??
  ((tokens, idx, options, _env, self) => self.renderToken(tokens, idx, options))

md.renderer.rules.link_open = (tokens, idx, options, env, self) => {
  const token = tokens[idx]
  if (token) {
    token.attrSet('target', '_blank')
    token.attrSet('rel', 'noopener noreferrer')
  }
  return defaultLinkOpen(tokens, idx, options, env, self)
}

/** 把 Markdown 文本渲染成可放入 v-html 的 HTML；空值返回空串，绝不原样输出 HTML */
export function renderMarkdown(text?: string | null): string {
  if (!text) return ''
  try {
    return md.render(String(text))
  } catch {
    return ''
  }
}
