<script setup lang="ts">
import { ref } from 'vue'
import AppIcon from '@/components/base/AppIcon.vue'

const draft = ref('')

interface Msg {
  role: 'user' | 'ai'
  text: string
  level?: 'L1' | 'L2' | 'L3'
  reason?: string
  citations?: { doc: string; anchor: string }[]
  usage?: string
}

const messages: Msg[] = [
  { role: 'user', text: '进程调度和线程调度到底有什么区别？我老是搞混。' },
  {
    role: 'ai',
    level: 'L2',
    reason: '该知识点你近 3 次提问都用了提示，本次继续引导',
    text: '先从「切换的对象」想：进程切换要换什么？线程切换又要换什么？\n\n提示一句——一个涉及地址空间，一个不涉及。那么切换成本谁更高？差在哪？',
    citations: [
      { doc: '第3章 操作系统', anchor: 'p.14' },
      { doc: '第3章 操作系统', anchor: 'p.16' },
      { doc: '课堂录音', anchor: '08:22' },
    ],
    usage: '1,052 tokens · 约 0.0019 元',
  },
  { role: 'user', text: '进程切换要换页表，线程不用，所以线程更轻。' },
  {
    role: 'ai',
    level: 'L1',
    text: '对，抓住关键了。补充两点：\n\n① 进程切换要保存/恢复完整上下文（页表基址、寄存器组、内核栈），还要刷 TLB，代价高；线程切换同进程内只需换寄存器与栈指针，地址空间不变。\n\n② 因此同一进程内的线程切换通常比进程切换快一个数量级。',
    citations: [
      { doc: '第3章 操作系统', anchor: 'p.17' },
      { doc: '第3章 操作系统', anchor: 'p.19' },
    ],
    usage: '1,468 tokens · 约 0.0026 元',
  },
]

const levelText: Record<string, string> = { L1: '直接解答', L2: '给你提示', L3: '引导思考' }
</script>

<template>
  <div class="chat">
    <div class="chat__head">
      <span class="chat__title">进程调度和线程调度的区别</span>
      <span class="chip"><AppIcon name="docs" :size="11" />第3章 操作系统.pdf</span>
      <div class="chat__mode">
        <span>帮助强度</span>
        <select class="sel">
          <option>提示</option>
          <option>直答</option>
          <option>引导</option>
        </select>
      </div>
    </div>

    <div class="chat__body">
      <div class="chat__inner">
        <div v-for="(m, i) in messages" :key="i" class="msg" :class="'msg--' + m.role">
          <div v-if="m.level" class="msg__head">
            <span class="badge" :class="'badge--' + m.level.toLowerCase()">
              {{ m.level }} · {{ levelText[m.level] }}
            </span>
            <span v-if="m.reason" class="msg__reason">{{ m.reason }}</span>
          </div>
          <div class="msg__bubble">{{ m.text }}</div>
          <div v-if="m.citations?.length" class="msg__chips">
            <button v-for="(c, j) in m.citations" :key="j" class="chip">
              <AppIcon name="docs" :size="11" />
              {{ c.doc }} <em>{{ c.anchor }}</em>
            </button>
          </div>
          <div v-if="m.usage" class="msg__meta">{{ m.usage }}</div>
          <div v-if="m.role === 'ai' && m.level === 'L2'" class="msg__fb">
            <button class="btn btn--sm">这次我独立想通了 ✓</button>
            <button class="btn btn--sm">还是没懂，详细讲讲</button>
          </div>
        </div>
      </div>
    </div>

    <div class="chat__foot">
      <div class="chat__inner">
        <div class="composer">
          <textarea v-model="draft" rows="2" placeholder="继续问点什么…（Enter 发送，Shift+Enter 换行）" />
          <div class="composer__bar">
            <button class="btn btn--sm btn--ghost"><AppIcon name="attach" :size="12" />附件</button>
            <button class="btn btn--sm btn--ghost"><AppIcon name="spark" :size="12" />提示</button>
            <span class="composer__hint">帮助强度会随你的学习状态自动调节</span>
            <button class="composer__send" :disabled="!draft.trim()">
              <AppIcon name="send" :size="14" />
            </button>
          </div>
        </div>
      </div>
    </div>
  </div>
</template>

<style scoped lang="scss">
.chat {
  display: flex;
  flex-direction: column;
  height: 100%;
  margin: -20px -24px -28px;

  &__head {
    flex: 0 0 auto;
    height: 46px;
    display: flex;
    align-items: center;
    gap: 10px;
    padding: 0 18px;
    border-bottom: 1px solid var(--line);
    background: var(--card);
  }

  &__title {
    font-size: 13px;
    font-weight: 650;
    color: var(--text);
    white-space: nowrap;
    overflow: hidden;
    text-overflow: ellipsis;
    max-width: 240px;
  }

  &__mode {
    margin-left: auto;
    display: flex;
    align-items: center;
    gap: 5px;
    font-size: 11px;
    color: var(--muted);
    white-space: nowrap;
  }

  &__body {
    flex: 1;
    overflow-y: auto;
    padding: 20px 24px;
    min-height: 0;
  }

  &__inner {
    max-width: 720px;
    margin: 0 auto;
    display: flex;
    flex-direction: column;
    gap: 18px;
  }

  &__foot {
    flex: 0 0 auto;
    padding: 12px 24px 16px;
    border-top: 1px solid var(--line);
    background: var(--card);
  }
}

.sel {
  height: 26px;
  padding: 0 8px;
  border-radius: 5px;
  border: 1px solid var(--line-2);
  background: var(--card);
  color: var(--text-2);
  font-size: 11.5px;
  font-family: inherit;
  cursor: pointer;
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

.msg {
  display: flex;
  flex-direction: column;
  gap: 5px;

  &--user {
    align-items: flex-end;
  }

  &__head {
    display: flex;
    align-items: center;
    gap: 7px;
    flex-wrap: wrap;
  }

  &__reason {
    font-size: 10.5px;
    color: var(--muted);
  }

  &__bubble {
    padding: 10px 13px;
    border-radius: 10px;
    font-size: 12.5px;
    line-height: 1.75;
    max-width: 82%;
    white-space: pre-wrap;
  }

  &--user &__bubble {
    background: var(--primary-soft);
    border: 1px solid var(--primary-soft2);
    color: var(--text);
    border-bottom-right-radius: 3px;
    max-width: 78%;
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
  }

  &__meta {
    font-size: 10px;
    color: var(--muted-2);
  }

  &__fb {
    display: flex;
    gap: 6px;
    margin-top: 2px;
  }
}

.composer {
  border: 1px solid var(--line-2);
  border-radius: var(--r);
  background: var(--card);
  padding: 9px;
  transition: 0.14s;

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

  &__hint {
    margin-left: auto;
    font-size: 10.5px;
    color: var(--muted-2);
  }

  &__send {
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
