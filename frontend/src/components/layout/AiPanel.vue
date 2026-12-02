<script setup lang="ts">
import { ref } from 'vue'
import AppIcon from '@/components/base/AppIcon.vue'
import { useLayoutStore } from '@/stores/layout'

const layout = useLayoutStore()
const draft = ref('')

interface Citation {
  doc: string
  anchor: string
}

interface DemoMsg {
  role: 'user' | 'ai'
  text: string
  level?: 'L1' | 'L2' | 'L3'
  citations?: Citation[]
  usage?: string
}

const messages: DemoMsg[] = [
  { role: 'user', text: '时间片轮转的时间片设多大合适？' },
  {
    role: 'ai',
    level: 'L2',
    text: '先想一个问题：时间片太大，它会退化成哪种算法？太小又会发生什么？',
    citations: [
      { doc: '第3章 操作系统', anchor: 'p.37' },
      { doc: '课堂录音', anchor: '12:35' },
    ],
    usage: '1,284 tokens · 约 0.0023 元',
  },
  { role: 'user', text: '太大了会变成先来先服务吧' },
  {
    role: 'ai',
    level: 'L1',
    text: '对。时间片过大 → 退化为 FCFS；过小 → 上下文切换开销压过收益，吞吐下降。经验值：略大于一次典型交互所需时间。',
    citations: [{ doc: '第3章 操作系统', anchor: 'p.38' }],
    usage: '842 tokens · 约 0.0015 元',
  },
]

const levelText: Record<string, string> = { L1: '直接解答', L2: '给你提示', L3: '引导思考' }
</script>

<template>
  <aside class="ai">
    <div class="ai__head">
      <span class="ai__title">AI 学习助手</span>
      <span class="ai__badge">L2 给提示</span>
      <button class="ai__collapse" title="收起 AI 面板" @click="layout.toggleAi()">
        <AppIcon name="chevron-right" :size="15" />
      </button>
    </div>

    <div class="ai__body">
      <div v-for="(m, i) in messages" :key="i" class="msg" :class="'msg--' + m.role">
        <div v-if="m.level" class="msg__level" :class="'lv-' + m.level">
          {{ m.level }} · {{ levelText[m.level] }}
        </div>
        <div class="msg__bubble">{{ m.text }}</div>
        <div v-if="m.citations?.length" class="msg__chips">
          <button v-for="(c, j) in m.citations" :key="j" class="chip">
            <AppIcon name="docs" :size="11" />
            {{ c.doc }} <em>{{ c.anchor }}</em>
          </button>
        </div>
        <div v-if="m.usage" class="msg__meta">{{ m.usage }}</div>
      </div>
    </div>

    <div class="ai__foot">
      <div class="ai__note">
        <AppIcon name="help" :size="11" />
        回答附带原文出处，可点击跳转
      </div>
      <div class="composer">
        <textarea v-model="draft" placeholder="问点什么…" rows="2" />
        <div class="composer__bar">
          <button class="composer__mode">
            <AppIcon name="spark" :size="11" />
            帮助强度：给提示
            <AppIcon name="chevron-down" :size="11" :stroke-width="2.5" />
          </button>
          <button class="composer__send" :disabled="!draft.trim()">
            <AppIcon name="send" :size="14" />
          </button>
        </div>
      </div>
    </div>
  </aside>
</template>

<style scoped lang="scss">
.ai {
  width: 380px;
  background: var(--card);
  border-left: 1px solid var(--line);
  display: flex;
  flex-direction: column;
  min-height: 0;

  &__head {
    flex: 0 0 44px;
    display: flex;
    align-items: center;
    gap: 7px;
    padding: 0 12px;
    border-bottom: 1px solid var(--line);
  }

  &__title {
    font-size: 12.5px;
    font-weight: 650;
    color: var(--text);
  }

  &__badge {
    font-size: 10.5px;
    font-weight: 600;
    padding: 2px 7px;
    border-radius: 20px;
    background: var(--amber-soft);
    color: var(--amber);
  }

  &__collapse {
    margin-left: auto;
    width: 26px;
    height: 26px;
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

  &__body {
    flex: 1;
    overflow-y: auto;
    padding: 14px 12px;
    display: flex;
    flex-direction: column;
    gap: 12px;
  }

  &__foot {
    flex: 0 0 auto;
    padding: 10px 12px 12px;
    border-top: 1px solid var(--line);
  }

  &__note {
    font-size: 10.5px;
    color: var(--muted);
    margin-bottom: 6px;
    display: flex;
    align-items: center;
    gap: 5px;
  }
}

.msg {
  display: flex;
  flex-direction: column;
  gap: 5px;

  &--user {
    align-items: flex-end;
  }

  &__level {
    font-size: 10.5px;
    font-weight: 600;
    padding: 2px 8px;
    border-radius: 20px;
    width: fit-content;

    &.lv-L1 {
      background: var(--green-soft);
      color: var(--green);
    }
    &.lv-L2 {
      background: var(--amber-soft);
      color: var(--amber);
    }
    &.lv-L3 {
      background: var(--blue-soft);
      color: var(--blue);
    }
  }

  &__bubble {
    padding: 9px 11px;
    border-radius: 10px;
    font-size: 12.5px;
    line-height: 1.65;
    max-width: 96%;
  }

  &--user &__bubble {
    background: var(--primary-soft);
    border: 1px solid var(--primary-soft2);
    color: var(--text);
    border-bottom-right-radius: 3px;
  }

  &--ai &__bubble {
    background: var(--head-bg);
    border: 1px solid var(--line);
    color: var(--text);
    border-bottom-left-radius: 3px;
  }

  &__chips {
    display: flex;
    flex-wrap: wrap;
    gap: 5px;
    margin-top: 2px;
  }

  &__meta {
    font-size: 10px;
    color: var(--muted-2);
  }
}

.chip {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  height: 21px;
  padding: 0 7px;
  border-radius: 5px;
  background: var(--primary-soft);
  border: 1px solid var(--primary-soft2);
  color: var(--primary);
  font-size: 10.5px;
  font-weight: 550;
  white-space: nowrap;
  cursor: pointer;
  font-family: inherit;

  em {
    font-style: normal;
    opacity: 0.75;
  }

  &:hover {
    background: var(--primary-soft2);
  }
}

.composer {
  border: 1px solid var(--line-2);
  border-radius: var(--r);
  background: var(--card);
  padding: 8px;

  &:focus-within {
    border-color: var(--primary);
    box-shadow: 0 0 0 3px var(--primary-soft);
  }

  textarea {
    width: 100%;
    border: none;
    outline: none;
    resize: none;
    font-family: inherit;
    font-size: 12.5px;
    line-height: 1.6;
    color: var(--text);
    background: transparent;

    &::placeholder {
      color: var(--muted-2);
    }
  }

  &__bar {
    display: flex;
    align-items: center;
    gap: 6px;
    margin-top: 6px;
  }

  &__mode {
    display: inline-flex;
    align-items: center;
    gap: 5px;
    height: 24px;
    padding: 0 8px;
    border-radius: 5px;
    border: 1px solid var(--line-2);
    background: var(--card);
    color: var(--text-2);
    font-size: 11px;
    font-family: inherit;
    cursor: pointer;

    &:hover {
      background: var(--hover-bg);
    }
  }

  &__send {
    margin-left: auto;
    width: 28px;
    height: 28px;
    border: none;
    border-radius: 7px;
    background: var(--primary);
    color: #fff;
    display: grid;
    place-items: center;
    cursor: pointer;

    &:disabled {
      opacity: 0.45;
      cursor: not-allowed;
    }

    &:not(:disabled):hover {
      background: var(--primary-d);
    }
  }
}
</style>
