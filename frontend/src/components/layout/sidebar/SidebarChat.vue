<script setup lang="ts">
import { computed } from 'vue'
import AppIcon from '@/components/base/AppIcon.vue'
import { conversationApi } from '@/api/modules/conversation'
import { useAsync } from '@/composables/useAsync'
import type { Conversation } from '@/types/models'

const { data: conversations, loading } = useAsync<Conversation[]>(() => conversationApi.list(), [])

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
  <button class="sn-new">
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
        <button v-for="(c, i) in g.items" :key="c.id" class="sn-item" :class="{ 'is-active': g.key === 'today' && i === 0 }">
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
