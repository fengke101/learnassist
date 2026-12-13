<script setup lang="ts">
import { computed, ref } from 'vue'
import AppIcon from '@/components/base/AppIcon.vue'
import { taskApi } from '@/api/modules/task'
import { useAsync } from '@/composables/useAsync'
import { errorText, toast } from '@/utils/feedback'
import type { TaskItem } from '@/types/models'

const expanded = ref(false)

const { data: tasks, loading } = useAsync<TaskItem[]>(() => taskApi.running(), [])

const running = computed(() => tasks.value.filter((t) => t.status === 'RUNNING'))
const primary = computed<TaskItem | null>(() => running.value[0] ?? null)

const cancelingId = ref<number | null>(null)

async function onCancel(t: TaskItem) {
  if (cancelingId.value != null) return
  cancelingId.value = t.id
  try {
    await taskApi.cancel(t.id)
    toast.success('任务已取消')
    tasks.value = tasks.value.filter((x) => x.id !== t.id)
  } catch (e) {
    toast.error(errorText(e))
  } finally {
    cancelingId.value = null
  }
}

const STATUS_TEXT: Record<TaskItem['status'], string> = {
  RUNNING: '进行中',
  PENDING: '排队中',
  DONE: '已完成',
  FAILED: '失败',
}

function toggleDrawer() {
  expanded.value = !expanded.value
}
</script>

<template>
  <footer class="taskbar" :class="{ 'is-empty': !tasks.length }">
    <template v-if="primary">
      <AppIcon name="refresh" :size="15" class="taskbar__spin" />
      <span class="taskbar__text">
        <b>{{ running.length }} 个任务进行中</b>
        · {{ primary.title }} 解析中 {{ primary.progress }}%
      </span>
      <div class="taskbar__bar">
        <i :style="{ width: primary.progress + '%' }" />
      </div>
    </template>

    <template v-else>
      <AppIcon name="check" :size="15" class="taskbar__idle" />
      <span class="taskbar__text">没有进行中的任务</span>
    </template>

    <div class="taskbar__right">
      <button class="taskbar__toggle" :title="expanded ? '收起' : '展开'" @click="toggleDrawer">
        <AppIcon :name="expanded ? 'chevron-down' : 'chevron-right'" :size="14" />
      </button>
    </div>

    <div v-if="expanded" class="drawer">
      <div class="drawer__head">
        <span class="drawer__title">后台任务</span>
        <span class="drawer__sub">{{ tasks.length }} 个</span>
      </div>

      <div v-if="loading" class="drawer__body">
        <div v-for="i in 2" :key="i" class="drawer__sk" />
      </div>

      <div v-else-if="!tasks.length" class="drawer__empty">当前没有后台任务</div>

      <div v-else class="drawer__body">
        <div v-for="t in tasks" :key="t.id" class="task">
          <div class="task__main">
            <div class="task__title">{{ t.title }}</div>
            <div class="task__meta">
              <span class="badge" :class="t.status === 'RUNNING' ? 'badge--doing' : 'badge--wait'">
                {{ STATUS_TEXT[t.status] }}
              </span>
              <span class="task__pct">{{ t.progress }}%</span>
            </div>
            <div class="task__bar"><i :style="{ width: t.progress + '%' }" /></div>
          </div>

          <button
            v-if="t.status === 'RUNNING' || t.status === 'PENDING'"
            class="btn btn--sm"
            :disabled="cancelingId === t.id"
            @click="onCancel(t)"
          >
            {{ cancelingId === t.id ? '取消中…' : '取消' }}
          </button>
        </div>
      </div>
    </div>
  </footer>
</template>

<style scoped lang="scss">
.taskbar {
  position: relative;
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 0 14px;
  background: var(--card);
  border-top: 1px solid var(--line);

  &__spin {
    color: var(--amber);
    animation: spin 2.4s linear infinite;
  }

  &__idle {
    color: var(--green);
  }

  &__text {
    font-size: 11.5px;
    color: var(--text-2);
    white-space: nowrap;
    overflow: hidden;
    text-overflow: ellipsis;

    b {
      font-weight: 600;
      color: var(--text);
    }
  }

  &__bar {
    width: 120px;
    flex: 0 0 auto;
    height: 4px;
    border-radius: 3px;
    background: var(--sunken);
    overflow: hidden;

    i {
      display: block;
      height: 100%;
      border-radius: 3px;
      background: var(--amber);
    }
  }

  &__right {
    margin-left: auto;
    display: flex;
    align-items: center;
    gap: 6px;
  }

  &__toggle {
    width: 24px;
    height: 24px;
    display: grid;
    place-items: center;
    border: none;
    border-radius: var(--r-sm);
    background: none;
    color: var(--text-2);
    cursor: pointer;

    &:hover {
      background: var(--hover-bg);
    }
  }
}

.drawer {
  position: absolute;
  right: 0;
  bottom: 36px;
  width: 420px;
  max-height: 320px;
  display: flex;
  flex-direction: column;
  background: var(--card);
  border: 1px solid var(--line);
  border-bottom: none;
  border-radius: 10px 10px 0 0;
  box-shadow: var(--sh-2);
  z-index: 90;

  &__head {
    display: flex;
    align-items: center;
    gap: 8px;
    padding: 10px 14px;
    border-bottom: 1px solid var(--line);
  }

  &__title {
    font-size: 12.5px;
    font-weight: 650;
    color: var(--text);
  }

  &__sub {
    font-size: 11px;
    color: var(--muted);
    margin-left: auto;
  }

  &__body {
    flex: 1;
    overflow-y: auto;
    padding: 8px 10px 12px;
    display: flex;
    flex-direction: column;
    gap: 8px;
  }

  &__empty {
    padding: 26px 14px;
    text-align: center;
    font-size: 11.5px;
    color: var(--muted-2);
  }

  &__sk {
    height: 46px;
    border-radius: 7px;
    background: linear-gradient(90deg, var(--sunken) 25%, var(--head-bg) 45%, var(--sunken) 65%);
    background-size: 220% 100%;
    animation: shimmer 1.5s ease-in-out infinite;
  }
}

.task {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 9px 10px;
  background: var(--head-bg);
  border: 1px solid var(--line);
  border-radius: 7px;

  &__main {
    flex: 1;
    min-width: 0;
  }

  &__title {
    font-size: 12px;
    color: var(--text);
    overflow: hidden;
    text-overflow: ellipsis;
    white-space: nowrap;
  }

  &__meta {
    display: flex;
    align-items: center;
    gap: 6px;
    margin-top: 3px;
  }

  &__pct {
    font-size: 10.5px;
    color: var(--muted);
  }

  &__bar {
    height: 3px;
    margin-top: 5px;
    border-radius: 3px;
    background: var(--sunken);
    overflow: hidden;

    i {
      display: block;
      height: 100%;
      background: var(--amber);
      transition: width 0.3s;
    }
  }
}

@keyframes spin {
  to {
    transform: rotate(360deg);
  }
}

@keyframes shimmer {
  0% {
    background-position: 200% 0;
  }
  100% {
    background-position: -200% 0;
  }
}
/* ============ 768px 以下：任务条压在底部 tab bar 上方 ============ */
@media (max-width: 767.98px) {
  .taskbar {
    gap: 6px;
    padding: 0 8px;

    /* 没有后台任务时整条收起，把屏幕高度还给正文（桌面仍保留状态条） */
    &.is-empty {
      display: none;
    }

    &__text {
      font-size: 11px;
    }

    &__bar {
      display: none;
    }

    &__toggle {
      width: var(--tap, 44px);
      height: var(--tap, 44px);
    }
  }

  /* 抽屉挂在任务条正上方，宽度铺满 */
  .drawer {
    left: 0;
    right: 0;
    bottom: 100%;
    width: auto;
    max-height: 50vh;
    border-radius: 10px 10px 0 0;
  }

  .task {
    padding: 10px;

    &__title {
      font-size: 13px;
    }

    &__bar {
      margin-top: 7px;
    }
  }
}
</style>
