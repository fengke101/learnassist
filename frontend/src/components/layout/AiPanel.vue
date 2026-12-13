<script setup lang="ts">
import { computed, nextTick, ref, watch } from 'vue'
import { useRouter } from 'vue-router'
import AppIcon from '@/components/base/AppIcon.vue'
import { conversationApi } from '@/api/modules/conversation'
import { useAsync } from '@/composables/useAsync'
import { useLayoutStore } from '@/stores/layout'
import { anchorToQuery, formatUsage, helpLevelText } from '@/utils/doc'
import { errorText, toast } from '@/utils/feedback'
import type { ChatMessage, Citation, Conversation, HelpLevel } from '@/types/models'

/** 移动端以全屏抽屉方式打开（桌面忽略） */
const props = withDefaults(defineProps<{ drawer?: boolean }>(), { drawer: false })

const emit = defineEmits<{ (e: 'close'): void }>()

const router = useRouter()
const layout = useLayoutStore()
const draft = ref('')

/** 桌面是收起面板，移动端抽屉里是关闭整个抽屉 */
function onCollapse() {
  if (props.drawer) emit('close')
  else layout.toggleAi()
}

const { data: conversations } = useAsync<Conversation[]>(() => conversationApi.list(), [])

const activeConversation = computed<Conversation | null>(() => conversations.value[0] ?? null)

/* 消息只请求一次：由 watch 驱动，不再走 useAsync 的初始加载 */
const messages = ref<ChatMessage[]>([])
const loading = ref(true)
let reqSeq = 0

async function loadMessages() {
  const c = activeConversation.value
  if (!c) {
    messages.value = []
    loading.value = false
    return
  }
  const seq = ++reqSeq
  loading.value = true
  try {
    const res = await conversationApi.messages(c.id)
    if (seq !== reqSeq) return
    messages.value = res
  } catch {
    if (seq === reqSeq) messages.value = []
  } finally {
    if (seq === reqSeq) loading.value = false
  }
}

watch(activeConversation, () => void loadMessages(), { immediate: true })

/* ---------------- 帮助强度 ---------------- */
const HELP_LEVELS: { key: HelpLevel; label: string }[] = [
  { key: 'L1', label: '直接解答' },
  { key: 'L2', label: '给提示' },
  { key: 'L3', label: '引导思考' },
]
const helpLevel = ref<HelpLevel>((localStorage.getItem('la-help-level') as HelpLevel) || 'L2')

function pickHelp(level: HelpLevel) {
  helpLevel.value = level
  localStorage.setItem('la-help-level', level)
}

/* ---------------- 发送 ---------------- */
const sending = ref(false)
const localMessages = ref<ChatMessage[]>([])
const bodyRef = ref<HTMLElement | null>(null)

const displayMessages = computed<ChatMessage[]>(() => [...messages.value, ...localMessages.value])

function scrollToBottom() {
  void nextTick(() => {
    const el = bodyRef.value
    if (el) el.scrollTop = el.scrollHeight
  })
}

watch(displayMessages, scrollToBottom, { deep: true })
watch(sending, scrollToBottom)

async function onSend() {
  const content = draft.value.trim()
  if (!content || sending.value) return

  const conversationId = activeConversation.value?.id
  if (conversationId == null) {
    toast.info('后端接入后会在这里直接开一段新对话')
    return
  }

  localMessages.value.push({
    id: Date.now(),
    role: 'USER',
    content,
    citations: [],
    createdAt: new Date().toISOString(),
  })
  draft.value = ''
  sending.value = true

  try {
    const reply = await conversationApi.send(conversationId, content, helpLevel.value)
    localMessages.value.push(reply)
  } catch (e) {
    toast.error(errorText(e))
  } finally {
    sending.value = false
  }
}

function onKeydown(e: KeyboardEvent) {
  if (e.key !== 'Enter' || e.shiftKey) return
  e.preventDefault()
  void onSend()
}

/* ---------------- 证据锚点跳转 ---------------- */
function openCitation(c: Citation) {
  const q = anchorToQuery(c.anchor)
  void router.push({ path: '/docs/' + c.docId, query: q })
}
</script>
<template>
  <aside class="ai" :class="{ 'is-open': drawer }">
    <div class="ai__head">
      <span class="ai__title">AI 学习助手</span>
      <span v-if="activeConversation" class="ai__badge">{{ activeConversation.title }}</span>
      <button
        class="ai__collapse"
        :title="drawer ? '关闭 AI 面板' : '收起 AI 面板'"
        @click="onCollapse"
      >
        <AppIcon :name="drawer ? 'x' : 'chevron-right'" :size="15" />
      </button>
    </div>

    <div ref="bodyRef" class="ai__body">
      <template v-if="loading">
        <div v-for="i in 3" :key="i" class="sk sk--bubble" />
      </template>

      <template v-else-if="!displayMessages.length">
        <div class="ai__empty">
          <div class="ai__empty-title">还没有对话</div>
          <div class="ai__empty-desc">传完资料后，在这里直接提问，回答会带原文出处。</div>
        </div>
      </template>

      <template v-else>
        <div
          v-for="m in displayMessages"
          :key="m.id"
          class="msg"
          :class="'msg--' + m.role.toLowerCase()"
        >
          <div v-if="m.helpLevel" class="msg__level" :class="'lv-' + m.helpLevel">
            {{ m.helpLevel }} · {{ helpLevelText(m.helpLevel) }}
          </div>
          <div class="msg__bubble">{{ m.content }}</div>
          <div v-if="m.citations.length" class="msg__chips">
            <button v-for="c in m.citations" :key="c.chunkId" class="chip" @click="openCitation(c)">
              <AppIcon name="docs" :size="11" />
              {{ c.docTitle }} <em>{{ c.anchor }}</em>
            </button>
          </div>
          <div v-if="m.tokenIn != null" class="msg__meta">{{ formatUsage(m) }}</div>
        </div>

        <div v-if="sending" class="msg msg--assistant">
          <div class="msg__bubble msg__bubble--typing">
            <i /><i /><i />
          </div>
        </div>
      </template>
    </div>

    <div class="ai__foot">
      <div class="ai__note">
        <AppIcon name="help" :size="11" />
        回答附带原文出处，可点击跳转
      </div>
      <div class="composer">
        <textarea
          v-model="draft"
          placeholder="问点什么…"
          rows="2"
          @keydown="onKeydown"
        />
        <div class="composer__bar">
          <div class="mode">
            <AppIcon name="spark" :size="11" />
            <select v-model="helpLevel" class="mode__sel" @change="pickHelp(helpLevel)">
              <option v-for="l in HELP_LEVELS" :key="l.key" :value="l.key">{{ l.label }}</option>
            </select>
          </div>
          <button class="composer__send" :disabled="!draft.trim() || sending" @click="onSend">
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

/* 768px ~ 1099px：AI 面板收窄到 300 */
@media (min-width: 768px) and (max-width: 1099.98px) {
  .ai {
    width: 300px;
  }
}

/* 768px 以下：AI 面板变成全屏抽屉，由顶栏按钮唤起 */
@media (max-width: 767.98px) {
  .ai {
    position: fixed;
    top: 0;
    right: 0;
    bottom: 0;
    left: auto;
    z-index: 150;
    width: 100%;
    max-width: 100vw;
    transform: translateX(100%);
    transition: transform 0.24s ease;

    &.is-open {
      transform: none;
    }

    &__head {
      flex: 0 0 48px;
      padding: 0 8px 0 14px;
    }

    &__collapse {
      width: var(--tap, 44px);
      height: var(--tap, 44px);
      flex: 0 0 var(--tap, 44px);
    }

    &__body {
      padding: 14px;
    }

    &__foot {
      padding: 10px 12px calc(12px + var(--safe-b, 0px));
    }
  }

  /* 内联引用 chip 用 36px 折中：再高会把消息气泡撑得很难读 */
  .chip {
    min-height: 36px;
    height: auto;
    padding: 0 10px;
    font-size: 11.5px;
  }

  .composer {
    textarea {
      font-size: 14px;
    }

    &__send {
      width: var(--tap, 44px);
      height: var(--tap, 44px);
    }
  }

  .mode {
    height: var(--tap, 44px);

    &__sel {
      height: 100%;
      font-size: 13px;
    }
  }
}

@media (prefers-reduced-motion: reduce) {
  .ai {
    transition: none;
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

  &__bubble--typing {
    display: flex;
    align-items: center;
    gap: 4px;
    height: 34px;

    i {
      width: 5px;
      height: 5px;
      border-radius: 50%;
      background: var(--muted-2);
      animation: blink 1.2s infinite;

      &:nth-child(2) {
        animation-delay: 0.2s;
      }
      &:nth-child(3) {
        animation-delay: 0.4s;
      }
    }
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

@keyframes blink {
  0%,
  80%,
  100% {
    opacity: 0.3;
  }
  40% {
    opacity: 1;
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

.mode {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  height: 24px;
  padding: 0 6px 0 8px;
  border-radius: 5px;
  border: 1px solid var(--line-2);
  background: var(--card);
  color: var(--text-2);
  font-size: 11px;

  &__sel {
    border: none;
    outline: none;
    background: transparent;
    color: var(--text-2);
    font-family: inherit;
    font-size: 11px;
    cursor: pointer;
    padding-right: 2px;
  }
}

.mode__sel {
  border: none;
  outline: none;
  background: transparent;
  color: var(--text-2);
  font-family: inherit;
  font-size: 11px;
  cursor: pointer;
  padding-right: 2px;
}

.chip {
  &:hover {
    background: var(--primary-soft2);
  }
}

.msg__bubble--typing {
  display: flex;
  align-items: center;
  gap: 4px;
  height: 34px;

  i {
    width: 5px;
    height: 5px;
    border-radius: 50%;
    background: var(--muted-2);
    animation: blink 1.2s infinite;

    &:nth-child(2) {
      animation-delay: 0.2s;
    }
    &:nth-child(3) {
      animation-delay: 0.4s;
    }
  }
}

@keyframes blink {
  0%,
  80%,
  100% {
    opacity: 0.3;
  }
  40% {
    opacity: 1;
  }
}
</style>
