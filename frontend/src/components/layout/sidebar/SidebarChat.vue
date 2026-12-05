<script setup lang="ts">
import { computed, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import AppIcon from '@/components/base/AppIcon.vue'
import { conversationApi } from '@/api/modules/conversation'
import { useAsync } from '@/composables/useAsync'
import type { Conversation } from '@/types/models'

const route = useRoute()
const router = useRouter()

const { data: conversations, loading, reload } = useAsync<Conversation[]>(
  () => conversationApi.list(),
  [],
)

// 新建会话后 ChatView 会把 conv 写进 query，这里跟着刷新侧栏
watch(
  () => route.query.conv,
  (v, old) => {
    if (v && v !== old) void reload()
  },
)

/** 当前会话：优先吃 URL 上的 ?conv=，否则取第一条 */
const activeId = computed(() => {
  const q = route.query.conv
  if (typeof q === 'string' && q) return Number(q)
  return conversations.value[0]?.id ?? null
})

/** 带时间戳，保证在 /chat 页时也能触发 ChatView 的 watch */
function startNewChat() {
  void router.push({ path: '/chat', query: { new: String(Date.now()) } })
}

function pick(c: Conversation) {
  void router.replace({ path: '/chat', query: { conv: String(c.id) } })
}

const grouped = computed(() => {
  const order: Conversation['group'][] = ['today', 'yesterday', 'earlier']
  const label: Record<Conversation['group'], string> = {
    today: '今天',
    yesterday: '昨天',
    earlier: '更早',
  }
  return order
    .map((g) => ({ key: g, label: label[g], items: conversations.value.filter((c) => c.group === g) }))
    .filter((g) => g.items.length > 0)
})
</script>

<template>
  <div class="sn-head">对话</div>
  <button class="sn-new" @click="startNewChat">
    <AppIcon name="plus" :size="14" :stroke-width="2.2" />
    新对话
  </button>
  <div class="sn-body">
    <template v-if="loading">
      <div v-for="i in 5" :key="i" class="sn-item sn-item--skeleton"><span class="sk" /></div>
    </template>

    <template v-else-if="!conversations.length">
      <div class="sn-note">还没有对话记录。点上面的「新对话」开始。</div>
    </template>

    <template v-else>
      <div v-for="g in grouped" :key="g.key" class="sn-group">
        <div class="sn-label">{{ g.label }}</div>
        <button
          v-for="c in g.items"
          :key="c.id"
          class="sn-item"
          :class="{ 'is-active': c.id === activeId }"
          @click="pick(c)"
        >
          <span class="sn-item__ell">{{ c.title }}</span>
        </button>
      </div>
    </template>
  </div>
</template>

<style scoped lang="scss">
.sn-item--skeleton {
  pointer-events: none;
}

.sk {
  display: block;
  height: 10px;
  width: 72%;
  border-radius: 4px;
  background: linear-gradient(90deg, var(--sunken) 25%, var(--head-bg) 45%, var(--sunken) 65%);
  background-size: 220% 100%;
  animation: shimmer 1.5s ease-in-out infinite;
}

@keyframes shimmer {
  0% {
    background-position: 200% 0;
  }
  100% {
    background-position: -200% 0;
  }
}
</style>
