import type { DocType } from '@/types/models'
import type { ViewerDefinition } from './types'

const registry = new Map<DocType, ViewerDefinition>()

/** 注册一个查看器。重复注册同类型会覆盖 */
export function registerViewer(def: ViewerDefinition) {
  registry.set(def.type, def)
}

export function getViewer(type: DocType): ViewerDefinition | undefined {
  return registry.get(type)
}

export function listViewers(): ViewerDefinition[] {
  return [...registry.values()]
}

/** 该类型是否已有可用查看器 */
export function hasViewer(type: DocType): boolean {
  return registry.has(type)
}
