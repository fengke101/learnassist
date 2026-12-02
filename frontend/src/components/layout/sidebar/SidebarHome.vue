<script setup lang="ts">
import { computed, ref } from 'vue'
import { useRouter } from 'vue-router'
import AppIcon from '@/components/base/AppIcon.vue'
import { documentApi } from '@/api/modules/document'
import { todoApi } from '@/api/modules/todo'
import { useAsync } from '@/composables/useAsync'
import { docIcon } from '@/utils/doc'
import { errorText, toast } from '@/utils/feedback'
import type { DocumentItem, TodoItem } from '@/types/models'

const router = useRouter()

const { data: recent, loading: loadingRecent } = useAsync<DocumentItem[]>(
  () => documentApi.recent(6),
  [],
)

const todoOpen = ref(false)
const {
  data: todos,
  loading: loadingTodos,
  reload: reloadTodos,
} = useAsync<TodoItem[]>(() => todoApi.list(), [])

const pendingCount = computed(() => todos.value.filter((t) => !t.done).length)

const togglingId = ref<number | null>(null)

async function onToggleTodo(t: TodoItem) {
  if (togglingId.value != null) return
  togglingId.value = t.id
  try {
    await todoApi.toggle(t.id, !t.done)
    t.done = !t.done
  } catch (e) {
    toast.error(errorText(e))
  } finally {
    togglingId.value = null
  }
}

function openTodo() {
  todoOpen.value = !todoOpen.value
  if (todoOpen.value && !todos.value.length) void reloadTodos()
}

function openDoc(d: DocumentItem) {
  // 阅读器页面还没做，先跳文档库并带上 id
  router.push({ path: '/docs', query: { doc: String(d.id) } })
}
</script>

<template>
  <div class="sn-head">工作台</div>
  <div class="sn-body">
    <div class="sn-group">
      <div class="sn-label">常用入口</div>

      <RouterLink to="/docs" class="sn-item">
        <AppIcon name="plus" :size="15" />
        <span class="sn-item__ell">新建文档</span>
      </RouterLink>

      <RouterLink to="/review" class="sn-item">
        <AppIcon name="review" :size="15" />
        <span class="sn-item__ell">开始复习</span>
      </RouterLink>

      <button class="sn-item" :class="{ 'is-active': todoOpen }" @click="openTodo">
        <AppIcon name="check" :size="15" />
        <span class="sn-item__ell">今日待办</span>
        <span v-if="pendingCount" class="sn-item__time">{{ pendingCount }}</span>
        <AppIcon :name="todoOpen ? 'chevron-down' : 'chevron-right'" :size="12" />
      </button>

      <RouterLink to="/stats" class="sn-item">
        <AppIcon name="stats" :size="15" />
        <span class="sn-item__ell">学习报告</span>
      </RouterLink>
    </div>

    <div v-if="todoOpen" class="todo">
      <div v-if="loadingTodos" class="todo__loading">
        <span class="sk" v-for="i in 2" :key="i" />
      </div>

      <div v-else-if="!todos.length" class="todo__empty">今天没有待办</div>

      <template v-else>
        <label
          v-for="t in todos"
          :key="t.id"
          class="todo__item"
          :class="{ 'is-done': t.done, 'is-busy': togglingId === t.id }"
        >
          <input
            type="checkbox"
            :checked="t.done"
            :disabled="togglingId === t.id"
            @change="onToggleTodo(t)"
          />
          <span class="todo__title">{{ t.title }}</span>
        </label>
      </template>
    </div>

    <div class="sn-group">
      <div class="sn-label">最近打开</div>

      <template v-if="loadingRecent">
        <div v-for="i in 4" :key="i" class="sn-item sn-item--skeleton">
          <span class="sk" />
        </div>
      </template>

      <template v-else-if="!recent.length">
        <div class="sn-note">还没有打开过任何文档。</div>
      </template>

      <template v-else>
        <button v-for="d in recent" :key="d.id" class="sn-item" @click="openDoc(d)">
          <AppIcon :name="docIcon(d.type)" :size="15" />
          <span class="sn-item__ell">{{ d.title }}</span>
          <span class="sn-item__time">{{ d.updatedAt.replace('今天 ', '') }}</span>
        </button>
      </template>
    </div>
  </div>
</template>

<style scoped lang="scss">
.sn-item--skeleton {
  pointer-events: none;
}

.todo {
  margin: 0 8px 12px;
  padding: 8px;
  background: var(--head-bg);
  border: 1px solid var(--line);
  border-radius: 7px;

  &__loading {
    display: flex;
    flex-direction: column;
    gap: 8px;
    padding: 4px;
  }

  &__empty {
    padding: 6px 4px;
    font-size: 11.5px;
    color: var(--muted-2);
  }

  &__item {
    display: flex;
    align-items: center;
    gap: 7px;
    padding: 5px 4px;
    border-radius: 5px;
    cursor: pointer;

    &:hover {
      background: var(--hover-bg);
    }

    &.is-busy {
      opacity: 0.6;
      cursor: wait;
    }

    input {
      accent-color: var(--primary);
      cursor: pointer;
      flex: 0 0 auto;
    }
  }

  &__title {
    font-size: 11.5px;
    color: var(--text-2);
    line-height: 1.5;
  }

  &__item.is-done &__title {
    color: var(--muted-2);
    text-decoration: line-through;
  }
}

.sk {
  display: block;
  height: 10px;
  width: 70%;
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
