<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import AppIcon from '@/components/base/AppIcon.vue'
import { conversationApi } from '@/api/modules/conversation'
import { useAsync } from '@/composables/useAsync'
import { useLayoutStore } from '@/stores/layout'
import { formatUsage, helpLevelText } from '@/utils/doc'
import type { ChatMessage, Conversation } from '@/types/models'

const layout = useLayoutStore()
const draft = ref('')

const { data: conversations } = useAsync<Conversation[]>(() => conversationApi.list(), [])

const activeConversation = computed<Conversation | null>(() => conversations.value[0] ?? null)

const { data: messages, loading } = useAsync<ChatMessage[]>(
  () =>
    activeConversation.value
      ? conversationApi.messages(activeConversation.value.id)
      : Promise.resolve([]),
  [],
)

watch(activeConversation, (c) => {
  if (c) void conversationApi.messages(c.id).then((m) => (messages.value = m))
})
</script>

<template>
  <aside class="ai">
    <div class="ai__head">
      <span class="ai__title">AI 学习助手</span>
      <span v-if="activeConversation" class="ai__badge">{{ activeConversation.title }}</span>
      <button class="ai__collapse" title="收起 AI 面板" @click="layout.toggleAi()">
        <AppIcon name="chevron-right" :size="15" />
      </button>
    </div>

    <div class="ai__body">
      <template v-if="loading">
        <div v-for="i in 3" :key="i" class="sk sk--bubble" />
      </template>

      <template v-else-if="!messages.length">
        <div class="ai__empty">
          <div class="ai__empty-title">还没有对话</div>
          <div class="ai__empty-desc">传完资料后，在这里直接提问，回答会带原文出处。</div>
        </div>
      </template>

      <template v-else>
        <div v-for="m in messages" :key="m.id" class="msg" :class="'msg--' + m.role.toLowerCase()">
          <div v-if="m.helpLevel" class="msg__level" :class="'lv-' + m.helpLevel">
            {{ m.helpLevel }} · {{ helpLevelText(m.helpLevel) }}
          </div>
          <div class="msg__bubble">{{ m.content }}</div>
          <div v-if="m.citations.length" class="msg__chips">
            <button v-for="c in m.citations" :key="c.chunkId" class="chip">
              <AppIcon name="docs" :size="11" />
              {{ c.docTitle }} <em>{{ c.anchor }}</em>
            </button>
          </div>
          <div v-if="m.tokenIn != null" class="msg__meta">{{ formatUsage(m) }}</div>
        </div>
      </template>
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
    flex: 0 0 auto;
  }

  &__badge {
    font-size: 10.5px;
    color: var(--muted);
    overflow: hidden;
    text-overflow: ellipsis;
    white-space: nowrap;
    min-width: 0;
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
    flex: 0 0 26px;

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

  &__empty {
    text-align: center;
    padding: 30px 10px;
  }

  &__empty-title {
    font-size: 12.5px;
    font-weight: 600;
    color: var(--text);
    margin-bottom: 5px;
  }

  &__empty-desc {
    font-size: 11.5px;
    color: var(--muted);
    line-height: 1.7;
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
    white-space: pre-wrap;
  }

  &--user &__bubble {
    background: var(--primary-soft);
    border: 1px solid var(--primary-soft2);
    color: var(--text);
    border-bottom-right-radius: 3px;
  }

  &--assistant &__bubble {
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

.sk {
  background: linear-gradient(90deg, var(--sunken) 25%, var(--head-bg) 45%, var(--sunken) 65%);
  background-size: 220% 100%;
  animation: shimmer 1.5s ease-in-out infinite;
  border-radius: 10px;

  &--bubble {
    height: 48px;
    width: 80%;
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
