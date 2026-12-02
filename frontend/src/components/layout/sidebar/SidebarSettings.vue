<script setup lang="ts">
import { ref } from 'vue'
import { useRouter } from 'vue-router'
import AppIcon from '@/components/base/AppIcon.vue'
import { scrollToSection } from '@/utils/scroll'
import { toast } from '@/utils/feedback'

const router = useRouter()

interface NavItem {
  icon: string
  label: string
  /** 页内锚点 */
  section?: string
  /** 跳转到其它页面 */
  to?: string
  /** 都没有时给一句提示 */
  hint?: string
}

const groups: { label: string; items: NavItem[] }[] = [
  {
    label: '模型',
    items: [
      { icon: 'card', label: '模型配置', section: 'set-provider' },
      { icon: 'spark', label: '帮助强度', to: '/profile' },
      { icon: 'microphone', label: '语音识别', hint: '语音识别配置待后端支持' },
    ],
  },
  {
    label: '通用',
    items: [
      { icon: 'palette', label: '外观主题', to: '/profile' },
      { icon: 'shield', label: '隐私与数据', to: '/profile' },
      { icon: 'upload', label: '导入导出', hint: '导入导出功能待后端支持' },
      { icon: 'help', label: '关于', to: '/help' },
    ],
  },
]

const active = ref('模型配置')

function onNavigate(it: NavItem) {
  active.value = it.label
  if (it.to) {
    void router.push(it.to)
    return
  }
  if (it.section && scrollToSection(it.section)) return
  if (it.hint) toast.info(it.hint)
}
</script>

<template>
  <div class="sn-head">设置</div>
  <div class="sn-body">
    <div v-for="g in groups" :key="g.label" class="sn-group">
      <div class="sn-label">{{ g.label }}</div>
      <button
        v-for="it in g.items"
        :key="it.label"
        class="sn-item"
        :class="{ 'is-active': active === it.label }"
        @click="onNavigate(it)"
      >
        <AppIcon :name="it.icon" :size="15" />
        <span class="sn-item__ell">{{ it.label }}</span>
      </button>
    </div>
  </div>
</template>
