<script setup lang="ts">
import { computed, ref } from 'vue'
import AppIcon from '@/components/base/AppIcon.vue'
import { taskApi } from '@/api/modules/task'
import { useAsync } from '@/composables/useAsync'
import type { TaskItem } from '@/types/models'

const expanded = ref(false)

const { data: tasks } = useAsync<TaskItem[]>(() => taskApi.running(), [])

const running = computed(() => tasks.value.filter((t) => t.status === 'RUNNING'))
const primary = computed<TaskItem | null>(() => running.value[0] ?? null)
</script>

<template>
  <footer class="taskbar">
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
      <button class="taskbar__toggle" :title="expanded ? '收起' : '展开'" @click="expanded = !expanded">
        <AppIcon :name="expanded ? 'chevron-down' : 'chevron-right'" :size="14" />
      </button>
    </div>
  </footer>
</template>

<style scoped lang="scss">
.taskbar {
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

@keyframes spin {
  to {
    transform: rotate(360deg);
  }
}
</style>
