<script setup lang="ts">
import { ref } from 'vue'
import AppIcon from '@/components/base/AppIcon.vue'

const expanded = ref(false)
const taskCount = 2
const progress = 62
</script>

<template>
  <footer class="taskbar">
    <AppIcon name="refresh" :size="15" class="taskbar__spin" />
    <span class="taskbar__text">
      <b>{{ taskCount }} 个任务进行中</b>
      · 数据结构-红黑树课堂录音 解析中 {{ progress }}%
    </span>

    <div class="taskbar__bar">
      <i :style="{ width: progress + '%' }" />
    </div>

    <div class="taskbar__right">
      <span class="taskbar__cost">累计消耗 <b>0.87</b> 元</span>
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

  &__cost {
    font-size: 11px;
    color: var(--muted);

    b {
      color: var(--text);
      font-weight: 600;
    }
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
