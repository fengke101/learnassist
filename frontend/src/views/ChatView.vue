<script setup lang="ts">
import { computed, nextTick, onMounted, onUnmounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import AppIcon from '@/components/base/AppIcon.vue'
import ModelPickerSheet from '@/components/base/ModelPickerSheet.vue'
import { conversationApi } from '@/api/modules/conversation'
import { embeddingModeApi } from '@/api/modules/misc'
import { embedText } from '@/utils/localEmbedding'
import { documentApi } from '@/api/modules/document'
import { presetApi, type Preset } from '@/api/modules/preset'
import { llmConfigApi } from '@/api/modules/llmConfig'
import { helpEventApi } from '@/api/modules/helpEvent'
import { useAsync } from '@/composables/useAsync'
import { renderMarkdown } from '@/utils/markdown'
import { useLayoutStore } from '@/stores/layout'
import { anchorToQuery, formatUsage, helpLevelText } from '@/utils/doc'
import { errorText, toast } from '@/utils/feedback'
import { artifactApi } from '@/api/modules/artifact'
import type {
  AiArtifact,
  AiToolAction,
  ChatMessage,
  Citation,
  Conversation,
  HelpLevel,
  LlmConfig,
  ModelPickerGroup,
  ModelPickerItem,
} from '@/types/models'

const route = useRoute()
const router = useRouter()
const layout = useLayoutStore()
const draft = ref('')

const SUGGESTIONS = [
  '进程调度和线程调度有什么区别？',
  '红黑树删除为什么分三种情况？',
  '时间片轮转的时间片设多大合适？',
]

onMounted(() => {
  layout.setAiAvailable(false)
  void loadChatLinks()
})
onUnmounted(() => layout.setAiAvailable(true))

/* ---------------- 会话列表 ---------------- */
const {
  data: conversations,
  loading: loadingConversations,
  reload: reloadConversations,
} = useAsync<Conversation[]>(() => conversationApi.list(), [])

const currentId = ref<number | null>(
  typeof route.query.conv === 'string' && route.query.conv ? Number(route.query.conv) : null,
)

watch(
  () => route.query.conv,
  (v) => {
    const id = typeof v === 'string' && v ? Number(v) : null
    if (id != null && id !== currentId.value) currentId.value = id
  },
)

/** 用户主动点了「新对话」：不要把 currentId 自动回填成第一个会话 */
const manualNew = ref(false)

watch(conversations, (list) => {
  if (!manualNew.value && currentId.value == null && list.length) {
    currentId.value = list[0]!.id
  }
})

// 侧栏点「新对话」时带 ?new=<时间戳>，这里清空并回到欢迎页
watch(
  () => route.query.new,
  (v) => {
    if (!v) return
    manualNew.value = true
    currentId.value = null
    localMessages.value = []
    draft.value = ''
    void router.replace({ path: '/chat' })
  },
)

const currentConversation = computed(
  () => conversations.value.find((c) => c.id === currentId.value) ?? null,
)

/* ---------------- 消息（带竞态保护） ---------------- */
const messages = ref<ChatMessage[]>([])
const loadingMessages = ref(false)
const messagesError = ref('')
const localMessages = ref<ChatMessage[]>([])
let reqSeq = 0

async function loadMessages() {
  const id = currentId.value
  if (id == null) {
    messages.value = []
    return
  }
  const seq = ++reqSeq
  loadingMessages.value = true
  messagesError.value = ''
  try {
    const res = await conversationApi.messages(id)
    if (seq !== reqSeq) return
    messages.value = res
  } catch (e) {
    if (seq !== reqSeq) return
    messagesError.value = errorText(e)
  } finally {
    if (seq === reqSeq) loadingMessages.value = false
  }
}

watch(
  currentId,
  () => {
    localMessages.value = []
    void loadMessages()
  },
  { immediate: true },
)

/* ---------------- 预设 ---------------- */
const { data: presets } = useAsync<Preset[]>(() => presetApi.list(), [])
const presetId = ref<number | null>(null)

const activePreset = computed(
  () => presets.value.find((p) => p.id === presetId.value) ?? null,
)

/** 预设指定了具体强度时，手动的帮助强度就不生效了 */
const helpLevelLocked = computed(
  () => activePreset.value != null && activePreset.value.helpLevel !== 'AUTO',
)

/** 帮助强度做成三段滑块：1=直接解答 2=给提示 3=引导思考 */
const HELP_ORDER: HelpLevel[] = ['L1', 'L2', 'L3']
const HELP_LABELS = ['直接解答', '给提示', '引导思考']
const HELP_HINTS = [
  '这次会把答案讲全',
  '只给方向和检查点，剩下自己想',
  '只反问，不给答案',
]

/**
 * 用户手选的帮助强度。null 表示没动过滑块，这时完全交给后端的干预规则链。
 *
 * <p>不默认成 L2：那样「用户没表态」和「用户选了给提示」就分不出来，
 * 「第一次提问该直接讲清楚」这类规则也就永远不生效了。
 */
const helpLevel = ref<HelpLevel | null>(null)

const helpLevelIndex = computed({
  get: () => Math.max(1, HELP_ORDER.indexOf(helpLevel.value ?? 'L2') + 1),
  set: (v: number) => {
    helpLevel.value = HELP_ORDER[Math.min(3, Math.max(1, v)) - 1]!
  },
})

const helpLevelLabel = computed(() =>
  helpLevel.value == null ? '跟随规则' : HELP_LABELS[helpLevelIndex.value - 1],
)
const helpLevelHint = computed(() =>
  helpLevel.value == null ? '按你的学习状态自动调节' : HELP_HINTS[helpLevelIndex.value - 1],
)

/* ---------------- 发送 ---------------- */
const sending = ref(false)
const bodyRef = ref<HTMLElement | null>(null)

/**
 * 输出方式：流式逐字出，整段等生成完再一次性显示。
 *
 * <p>默认流式——长回答干等十几秒是实打实的体验损失。但流式依赖 SSE 通道，
 * 遇到代理或网络把流掐断的环境，用户可以自己切回整段，而不是干看着失败。
 */
const STREAM_KEY = 'la-stream-mode'
const streamMode = ref(localStorage.getItem(STREAM_KEY) !== 'off')

function setStreamMode(on: boolean) {
  streamMode.value = on
  localStorage.setItem(STREAM_KEY, on ? 'on' : 'off')
}

/**
 * 模型正在调用的工具。
 *
 * <p>工具循环里每一轮都是一次完整模型调用，学生要等好几秒。
 * 与其干等，不如把"它在干什么"显示出来——这也是智能体相比管线的可见价值。
 */
const toolStatus = ref('')
/** 预生成/生成阶段提示（例如「正在优化你的提问…」） */
const phaseLine = ref('')
/** 流式过程中已经完成的工具操作；落库后的完整足迹在 m.toolTrace */
const liveActions = ref<AiToolAction[]>([])
const TOOL_LABELS: Record<string, string> = {
  search_more: '正在翻查资料…',
  check_mastery: '正在核对你的复习记录…',
  lookup_history: '正在回看你之前问过的问题…',
  list_documents: '正在查看你的资料清单…',
  list_todos: '正在查看你的待办…',
  get_weak_points: '正在查看你的薄弱知识点…',
  create_todos: '正在建立学习任务…',
  create_quiz: '正在出题并加入复习…',
  save_file: '正在生成学习文件…',
  summarize_document: '正在提炼文档总结…',
}

function onToolCall(name: string) {
  toolStatus.value = TOOL_LABELS[name] ?? '正在查证…'
  phaseLine.value = ''
}

/** 后端 SSE 的 ai 事件：阶段提示 / 回答计划 / 工具执行完成 */
function onAiEvent(raw: unknown) {
  if (!raw || typeof raw !== 'object') return
  const ev = raw as { type?: string; label?: string; name?: string; summary?: string; ok?: boolean }
  if (ev.type === 'phase') {
    phaseLine.value = ev.label ?? ''
    toolStatus.value = ''
    liveActions.value = []
  } else if (ev.type === 'plan') {
    phaseLine.value = '计划已生成，开始回答…'
  } else if (ev.type === 'action') {
    liveActions.value.push({ name: ev.name ?? '', label: ev.label, summary: ev.summary, ok: ev.ok })
  }
}

/* ---------------- AI 产物（查看 / 下载） ---------------- */
const artifactModal = ref<{ title: string; html: string } | null>(null)
const artifactLoading = ref<number | null>(null)
const KIND_LABEL: Record<string, string> = { file: '文件', summary: '总结', quiz: '练习卷' }

async function openArtifact(a: AiArtifact) {
  if (artifactLoading.value === a.id) return
  artifactLoading.value = a.id
  try {
    const full = await artifactApi.detail(a.id)
    artifactModal.value = {
      title: full.title + '.' + full.format,
      html: renderMarkdown(full.content ?? ''),
    }
  } catch (e) {
    toast.error(errorText(e))
  } finally {
    artifactLoading.value = null
  }
}

async function downloadArtifact(a: AiArtifact) {
  try {
    await artifactApi.download(a.id, a.title + '.' + a.format)
  } catch (e) {
    toast.error(errorText(e))
  }
}

function goReview() {
  void router.push('/review')
}

/* ---------------- 模型与推理等级（底部选择面板） ---------------- */
const CHAT_MODEL_KEY = 'la-chat-model'
const CHAT_LEGACY_ENDPOINT_KEY = 'la-chat-endpoint'
const THINKING_KEY = 'la-chat-thinking'

type ThinkingLevel = 'AUTO' | 'OFF' | 'HIGH' | 'MAX'
const THINKING_OPTIONS: { value: ThinkingLevel; label: string }[] = [
  { value: 'AUTO', label: '自动' },
  { value: 'OFF', label: '关闭' },
  { value: 'HIGH', label: '高' },
  { value: 'MAX', label: '最大' },
]
const THINKING_LABELS: Record<ThinkingLevel, string> = {
  AUTO: '自动',
  OFF: '关闭',
  HIGH: '高',
  MAX: '最大',
}

interface ModelChoice {
  endpointId: number
  modelKey: string
}

function readThinking(): ThinkingLevel {
  try {
    const v = localStorage.getItem(THINKING_KEY)
    return v === 'OFF' || v === 'HIGH' || v === 'MAX' ? v : 'AUTO'
  } catch {
    return 'AUTO'
  }
}

function readModelChoice(): ModelChoice | null {
  try {
    const raw = localStorage.getItem(CHAT_MODEL_KEY)
    if (!raw) return null
    const obj = JSON.parse(raw) as { endpointId?: unknown; modelKey?: unknown }
    const id = Number(obj?.endpointId)
    const key = typeof obj?.modelKey === 'string' ? obj.modelKey.trim() : ''
    if (Number.isFinite(id) && id > 0 && key) return { endpointId: id, modelKey: key }
  } catch {
    /* 忽略损坏的本地偏好 */
  }
  return null
}

function persistModelChoice(v: ModelChoice | null) {
  try {
    if (v) localStorage.setItem(CHAT_MODEL_KEY, JSON.stringify(v))
    else localStorage.removeItem(CHAT_MODEL_KEY)
  } catch {
    /* 忽略本地存储失败 */
  }
}

const chatLinks = ref<LlmConfig[]>([])
/** 选中的「链接 + 模型」；null = 默认链接的默认模型 */
const choice = ref<ModelChoice | null>(readModelChoice())
/** 推理等级：选择后随请求发给后端，映射到模型的思考开关/强度参数 */
const thinkingLevel = ref<ThinkingLevel>(readThinking())
/** 模型与推理等级选择面板 */
const modelSheetOpen = ref(false)

watch(choice, persistModelChoice, { deep: true })
watch(thinkingLevel, (v) => {
  try {
    localStorage.setItem(THINKING_KEY, v)
  } catch {
    /* 忽略本地存储失败 */
  }
})

/** 一条链接下的模型列表（兼容旧接口只有 model 字段的情况） */
function modelsOf(c: LlmConfig): { model: string; vision?: boolean; isDefault?: boolean }[] {
  if (c.models && c.models.length) return c.models
  return c.model ? [{ model: c.model, isDefault: true }] : []
}

/** 选择面板分组：每条 CHAT 链接一组，组内是它的全部模型（可挑任意模型，不只默认） */
const modelGroups = computed<ModelPickerGroup[]>(() => {
  const out: ModelPickerGroup[] = []
  for (const c of chatLinks.value) {
    const list = modelsOf(c)
    if (!list.length) continue
    out.push({
      label: c.name,
      items: list.map((m) => ({
        key: c.id + '::' + m.model,
        label: m.model,
        tags: [...(m.isDefault ? ['默认'] : []), ...(m.vision ? ['视觉'] : [])],
        // 没手选时高亮“默认链接的默认模型”，让面板里能看到当前生效的是哪一个
        selected: choice.value
          ? choice.value.endpointId === c.id && choice.value.modelKey === m.model
          : !!defaultLink.value &&
            defaultLink.value.id === c.id &&
            (modelsOf(defaultLink.value).find((x) => x.isDefault)?.model ?? defaultLink.value.model) ===
              m.model,
      })),
    })
  }
  return out
})

const selectedModel = computed(() => {
  if (!choice.value) return null
  const link = chatLinks.value.find((c) => c.id === choice.value!.endpointId)
  if (!link) return null
  const m = modelsOf(link).find((x) => x.model === choice.value!.modelKey)
  return m ? { link, model: m } : null
})
/** 没手选时展示默认链接的默认模型，让按钮上直接看到当前用的模型 */
const defaultLink = computed(() => chatLinks.value.find((c) => c.isDefault) ?? chatLinks.value[0] ?? null)
const pickerButtonText = computed(
  () => selectedModel.value?.model.model || defaultLink.value?.model || '选择模型',
)
const pickerButtonSub = computed(
  () => selectedModel.value?.link.name || (defaultLink.value ? '默认链接' : '未配置链接'),
)
const thinkingLabel = computed(() => THINKING_LABELS[thinkingLevel.value])

function onPickModel(it: ModelPickerItem) {
  const sep = it.key.indexOf('::')
  if (sep <= 0) return
  const id = Number(it.key.slice(0, sep))
  const modelKey = it.key.slice(sep + 2)
  if (!Number.isFinite(id) || id <= 0 || !modelKey) return
  choice.value = { endpointId: id, modelKey }
  modelSheetOpen.value = false
}

async function loadChatLinks() {
  try {
    const list = await llmConfigApi.list()
    chatLinks.value = list.filter((c) => c.scope === 'CHAT')
    // 兼容上一版只记了「链接 id」的偏好：迁移成该链接的默认模型
    try {
      const legacy = localStorage.getItem(CHAT_LEGACY_ENDPOINT_KEY)
      if (legacy && !localStorage.getItem(CHAT_MODEL_KEY)) {
        const id = Number(legacy)
        const link = chatLinks.value.find((c) => c.id === id)
        const def = link ? modelsOf(link).find((m) => m.isDefault)?.model ?? link.model : ''
        if (link && def) choice.value = { endpointId: link.id, modelKey: def }
      }
      localStorage.removeItem(CHAT_LEGACY_ENDPOINT_KEY)
    } catch {
      /* 忽略 */
    }
    // 已保存的模型被删掉/改名 → 回退到默认链接
    if (choice.value) {
      const link = chatLinks.value.find((c) => c.id === choice.value!.endpointId)
      if (!link || !modelsOf(link).some((m) => m.model === choice.value!.modelKey)) {
        choice.value = null
      }
    }
  } catch {
    chatLinks.value = []
  }
}

/* ---------------- 附件与提示 ---------------- */
const attachInput = ref<HTMLInputElement | null>(null)
const uploading = ref(false)

/** 有提问才谈得上"针对上一个问题给提示" */
const hasUserMessage = computed(() => displayMessages.value.some((m) => m.role === 'USER'))

function pickAttachment() {
  if (currentId.value == null) {
    toast.info('先开始一个对话，再给这个对话挂资料')
    return
  }
  attachInput.value?.click()
}

async function onAttachment(e: Event) {
  const input = e.target as HTMLInputElement
  const file = input.files?.[0]
  input.value = ''
  const cid = currentId.value
  if (!file || cid == null) return

  uploading.value = true
  try {
    // 复用文档库那套上传（解析走同一批 worker），再把它挂到当前会话
    const doc = await documentApi.upload(file)
    await conversationApi.attach(cid, doc.id)
    toast.success('已挂上「' + doc.title + '」，解析完成后问答就会用到它')
    await reloadConversations()
  } catch (err) {
    toast.error(errorText(err))
  } finally {
    uploading.value = false
  }
}

async function onHint() {
  const cid = currentId.value
  if (cid == null || sending.value) return
  sending.value = true
  try {
    const reply = await conversationApi.hint(cid)
    localMessages.value.push(reply)
    scrollToBottom()
  } catch (err) {
    toast.error(errorText(err))
  } finally {
    sending.value = false
  }
}

const displayMessages = computed<ChatMessage[]>(() => [...messages.value, ...localMessages.value])
const showWelcome = computed(
  () => !loadingMessages.value && !messagesError.value && displayMessages.value.length === 0,
)

function scrollToBottom() {
  void nextTick(() => {
    const el = bodyRef.value
    if (el) el.scrollTop = el.scrollHeight
  })
}

async function onSend() {
  const content = draft.value.trim()
  if (!content || sending.value) return

  // 没有会话时自动开一个——用户点了建议问题或直接输入，不该被"先建会话"拦住
  let cid = currentId.value
  if (cid == null) {
    try {
      const conv = await conversationApi.create()
      cid = conv.id
      manualNew.value = false
      currentId.value = conv.id
      // 写进 URL：侧栏据此刷新列表，刷新页面也能回到这个会话
      await router.replace({ path: '/chat', query: { conv: String(conv.id) } })
      await reloadConversations()
    } catch (e) {
      toast.error(errorText(e))
      return
    }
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
  scrollToBottom()

  try {
    if (streamMode.value) {
      await sendWithStream(cid, content)
    } else {
      const reply = await conversationApi.send(
        cid,
        content,
        helpLevel.value ?? undefined,
        presetId.value,
        choice.value?.endpointId ?? null,
        choice.value?.modelKey ?? null,
        thinkingLevel.value,
      )
      localMessages.value.push(reply)
    }
    scrollToBottom()
  } catch (e) {
    toast.error(errorText(e))
  } finally {
    sending.value = false
    phaseLine.value = ''
    toolStatus.value = ''
    liveActions.value = []
  }
}

/**
 * 流式发送：先插一条空助手消息，逐段往里追加，收到 done 再换成落库后的真实消息。
 *
 * <p>每段都要从数组里取回代理对象再改——直接改 push 进去的那个原始对象
 * 不会触发 Vue 的响应式更新，气泡会一直是空的。
 */
/**
 * 本地语义检索模式：发送前在浏览器里算问题的 384 维向量，随请求带给后端。
 * 其它模式（或算向量失败）返回 undefined——后端照常走哈希/外部端点/关键词。
 */
async function computeQueryVector(text: string): Promise<number[] | undefined> {
  try {
    if ((await embeddingModeApi.get()).mode !== 'semantic') return undefined
    return await embedText(text)
  } catch (e) {
    console.warn('本地语义向量计算失败，回退服务端检索：', e)
    return undefined
  }
}

async function sendWithStream(cid: number, content: string) {
  phaseLine.value = ''
  toolStatus.value = ''
  liveActions.value = []
  localMessages.value.push({
    id: -Date.now(),
    role: 'ASSISTANT',
    content: '',
    helpLevel: helpLevel.value ?? undefined,
    citations: [],
    createdAt: new Date().toISOString(),
  })
  const idx = localMessages.value.length - 1
  scrollToBottom()

  try {
    const queryVector = await computeQueryVector(content)
    const reply = await conversationApi.sendStream(
      cid,
      content,
      helpLevel.value ?? undefined,
      presetId.value,
      (delta) => {
        const target = localMessages.value[idx]
        if (!target) return
        target.content += delta
        toolStatus.value = ''
        scrollToBottom()
      },
      onToolCall,
      queryVector,
      onAiEvent,
      choice.value?.endpointId ?? null,
      choice.value?.modelKey ?? null,
      thinkingLevel.value,
    )
    toolStatus.value = ''
    phaseLine.value = ''
    liveActions.value = []
    localMessages.value.splice(idx, 1, reply)
  } catch (e) {
    // 已经吐了一半就留着并标注中断，比整条消失更诚实
    const target = localMessages.value[idx]
    if (target?.content) {
      target.content += '\n\n（生成中断）'
    } else {
      localMessages.value.splice(idx, 1)
    }
    throw e
  }
}

function onKeydown(e: KeyboardEvent) {
  if (e.key !== 'Enter' || e.shiftKey) return
  e.preventDefault()
  void onSend()
}

function useSuggestion(q: string) {
  draft.value = q
  void onSend()
}

/* ---------------- 答案反馈 ---------------- */
const feedbacked = ref<number[]>([])

async function onFeedback(m: ChatMessage, helpful: boolean) {
  if (feedbacked.value.includes(m.id)) return
  try {
    await helpEventApi.feedback({ messageId: m.id, helpful })
    feedbacked.value.push(m.id)
    toast.success(helpful ? '已记录：这次是独立想通的' : '已记录：会给你更详细的解释')
  } catch (e) {
    toast.error(errorText(e))
  }
}

/* ---------------- 证据锚点跳转 ---------------- */
function openCitation(c: Citation) {
  const q = anchorToQuery(c.anchor)
  void router.push({ path: '/docs/' + c.docId, query: q })
}
</script>
<template>
  <div class="chat">
    <div class="chat__head">
      <span class="chat__title">{{ currentConversation?.title ?? '选择或开始一个对话' }}</span>
      <span v-if="currentConversation?.sourceDoc" class="chip chip--static">
        <AppIcon name="docs" :size="11" />{{ currentConversation.sourceDoc }}
      </span>
      <div class="chat__mode">
        <span>预设</span>
        <select v-model="presetId" class="sel">
          <option :value="null">跟随规则</option>
          <option v-for="p in presets" :key="p.id" :value="p.id">{{ p.name }}</option>
        </select>
      </div>

      <button
        type="button"
        class="chat__pick"
        title="选择模型与推理等级"
        @click="modelSheetOpen = true"
      >
        <AppIcon name="spark" :size="12" class="chat__pick-ico" />
        <span class="chat__pick-text">{{ pickerButtonText }}</span>
        <span class="chat__pick-sub">{{ pickerButtonSub }}</span>
        <span class="chat__pick-level">{{ thinkingLabel }}</span>
        <AppIcon name="chevron-down" :size="12" class="chat__pick-caret" />
      </button>

      <div class="help-slider" :class="{ 'is-locked': helpLevelLocked }"
           :title="helpLevelLocked ? '当前预设已指定帮助强度，切换预设可恢复手动调节' : ''">
        <span class="help-slider__cap">帮助强度</span>
        <input
          v-model.number="helpLevelIndex"
          type="range"
          min="1"
          max="3"
          step="1"
          class="help-slider__range"
          :disabled="helpLevelLocked"
        />
        <span class="help-slider__label">{{ helpLevelLabel }}</span>
        <span class="help-slider__hint">{{ helpLevelHint }}</span>
      </div>
    </div>

    <div ref="bodyRef" class="chat__body">
      <div class="chat__inner">
        <div v-if="loadingMessages" class="loading-rows">
          <div v-for="i in 3" :key="i" class="sk sk--bubble" />
        </div>

        <div v-else-if="messagesError" class="state">
          <span>{{ messagesError }}</span>
          <button class="btn btn--sm" @click="loadMessages()">重试</button>
        </div>

        <div v-else-if="showWelcome" class="welcome">
          <div class="welcome__ico"><AppIcon name="chat" :size="24" /></div>
          <div class="welcome__title">
            {{ loadingConversations ? '正在加载…' : '开始一个新对话' }}
          </div>
          <div class="welcome__desc">
            从你卡住的地方问起，而不是"帮我总结一下"。<br />
            回答会附带原文出处，点击即可跳回去核对。
          </div>
          <div class="welcome__suggest">
            <button v-for="q in SUGGESTIONS" :key="q" class="sugg" @click="useSuggestion(q)">
              {{ q }}
            </button>
          </div>
        </div>

        <template v-else>
          <div
            v-for="m in displayMessages"
            :key="m.id"
            class="msg"
            :class="'msg--' + m.role.toLowerCase()"
          >
            <div v-if="m.helpLevel" class="msg__head">
              <span class="badge" :class="'badge--' + m.helpLevel.toLowerCase()">
                {{ m.helpLevel }} · {{ helpLevelText(m.helpLevel) }}
              </span>
              <span v-if="m.helpReason" class="msg__reason">{{ m.helpReason }}</span>
            </div>

            <details v-if="m.optimizedPrompt" class="msg__opt">
              <summary>已优化提问</summary>
              <div class="msg__opt-body">{{ m.optimizedPrompt }}</div>
            </details>

            <div v-if="m.plan && m.plan.steps && m.plan.steps.length" class="msg__plan">
              <div class="msg__plan-head">
                回答计划
                <span v-if="m.plan.goal" class="msg__plan-goal">{{ m.plan.goal }}</span>
              </div>
              <ol class="msg__plan-steps">
                <li v-for="(s, si) in m.plan.steps" :key="si">
                  {{ s.title }}<span v-if="s.detail" class="msg__plan-detail">：{{ s.detail }}</span>
                </li>
              </ol>
            </div>

            <div
              v-if="m.content"
              class="msg__bubble"
              :class="{ 'msg__bubble--md': m.role === 'ASSISTANT' }"
            >
              <div
                v-if="m.role === 'ASSISTANT'"
                class="md-body"
                v-html="renderMarkdown(m.content)"
              />
              <template v-else>{{ m.content }}</template>
            </div>
            <div v-else class="msg__bubble msg__bubble--typing"><i /><i /><i /></div>

            <div v-if="m.citations.length" class="msg__chips">
              <button
                v-for="c in m.citations"
                :key="c.chunkId"
                class="chip"
                @click="openCitation(c)"
              >
                <AppIcon name="docs" :size="11" />
                {{ c.docTitle }} <em>{{ c.anchor }}</em>
              </button>
            </div>

            <div v-if="m.toolTrace && m.toolTrace.length" class="msg__acts">
              <div v-for="(a, ai) in m.toolTrace" :key="ai" class="act" :class="{ 'act--fail': a.ok === false }">
                <span class="act__tick" :class="{ 'is-fail': a.ok === false }">{{ a.ok === false ? '✕' : '✓' }}</span>
                <span class="act__label">{{ a.label || a.name }}</span>
                <span v-if="a.summary" class="act__sum">{{ a.summary }}</span>
              </div>
            </div>

            <div v-if="m.artifacts && m.artifacts.length" class="msg__files">
              <div v-for="a in m.artifacts" :key="a.id" class="filecard">
                <AppIcon name="docs" :size="13" />
                <span class="filecard__name">{{ a.title }}.{{ a.format }}</span>
                <span class="filecard__kind">{{ KIND_LABEL[a.kind] ?? a.kind }}</span>
                <button
                  class="btn btn--sm btn--ghost"
                  :disabled="artifactLoading === a.id"
                  @click="openArtifact(a)"
                >
                  {{ artifactLoading === a.id ? '打开中…' : '查看' }}
                </button>
                <button class="btn btn--sm btn--ghost" @click="downloadArtifact(a)">下载</button>
                <button v-if="a.kind === 'quiz'" class="btn btn--sm btn--ghost" @click="goReview">去复习</button>
              </div>
            </div>

            <div v-if="m.tokenIn != null" class="msg__meta">{{ formatUsage(m) }}</div>

            <div
              v-if="m.role === 'ASSISTANT' && m.helpLevel === 'L2' && m.id > 0"
              class="msg__fb"
            >
              <template v-if="!feedbacked.includes(m.id)">
                <button class="btn btn--sm" @click="onFeedback(m, true)">这次我独立想通了 ✓</button>
                <button class="btn btn--sm" @click="onFeedback(m, false)">还是没懂，详细讲讲</button>
              </template>
              <span v-else class="msg__fb-done">已反馈，谢谢</span>
            </div>
          </div>

          <div v-if="sending && !streamMode" class="msg msg--assistant">
            <div class="msg__bubble msg__bubble--typing"><i /><i /><i /></div>
          </div>
        </template>

        <div v-if="sending" class="live">
          <span class="live__dot" />
          <span class="live__text">{{ phaseLine || toolStatus || '正在思考…' }}</span>
          <span v-for="(a, i) in liveActions" :key="i" class="live__act" :class="{ 'is-fail': a.ok === false }">{{ a.ok === false ? '✕' : '✓' }} {{ a.label || a.name }}</span>
        </div>
      </div>
    </div>

    <div class="chat__foot">
      <div class="chat__inner">
        <div class="composer">
          <textarea
            v-model="draft"
            rows="2"
            placeholder="继续问点什么…（Enter 发送，Shift+Enter 换行）"
            @keydown="onKeydown"
          />
          <div class="composer__bar">
            <button
              class="btn btn--sm btn--ghost"
              :disabled="uploading || sending"
              title="给这个对话挂一份资料，问答会优先基于它"
              @click="pickAttachment"
            >
              <AppIcon name="attach" :size="12" />{{ uploading ? '上传中…' : '附件' }}
            </button>
            <input ref="attachInput" type="file" hidden @change="onAttachment" />
            <button
              class="btn btn--sm btn--ghost"
              :disabled="sending || !hasUserMessage"
              title="针对上一个问题只要个方向，不给答案"
              @click="onHint"
            >
              <AppIcon name="spark" :size="12" />提示
            </button>
            <span class="composer__hint">帮助强度会随你的学习状态自动调节</span>
            <div
              class="seg"
              :title="
                streamMode ? '边生成边显示，首字更快' : '等整段生成完再显示，网络不稳时更保险'
              "
            >
              <button :class="{ 'is-on': streamMode }" @click="setStreamMode(true)">流式</button>
              <button :class="{ 'is-on': !streamMode }" @click="setStreamMode(false)">整段</button>
            </div>
            <button class="composer__send" :disabled="!draft.trim() || sending" @click="onSend">
              <AppIcon name="send" :size="14" />
            </button>
          </div>
        </div>
      </div>
    </div>

    <div v-if="artifactModal" class="amodal" @click.self="artifactModal = null">
      <div class="amodal__box">
        <div class="amodal__head">
          <span class="amodal__title">{{ artifactModal.title }}</span>
          <button class="btn btn--sm btn--ghost" @click="artifactModal = null">关闭</button>
        </div>
        <div class="amodal__body md-body" v-html="artifactModal.html" />
      </div>
    </div>

    <!-- 模型与推理等级选择面板：搜索 / 按链接分组的模型 / 推理等级 -->
    <ModelPickerSheet
      v-model:open="modelSheetOpen"
      title="模型与推理等级"
      :groups="modelGroups"
      search-placeholder="搜索模型…"
      empty-text="还没有可选的对话模型，请先到设置页添加模型链接"
      @pick="onPickModel"
    >
      <template #top>
        <div class="tune">
          <div class="tune__label">推理等级</div>
          <div class="tune__opts">
            <button
              v-for="t in THINKING_OPTIONS"
              :key="t.value"
              type="button"
              class="tune__opt"
              :class="{ 'is-active': thinkingLevel === t.value }"
              @click="thinkingLevel = t.value"
            >
              {{ t.label }}
            </button>
          </div>
          <div class="tune__hint">
            推理等级仅对支持思考参数的模型生效（如 DeepSeek）；选「自动」不额外传参数
          </div>
        </div>
      </template>
      <template #footer>
        <span class="sheet-hint">模型来自设置页的模型链接；点模型即切换，下次对话继续沿用</span>
      </template>
    </ModelPickerSheet>
  </div>
</template>

<style scoped lang="scss">
.chat {
  display: flex;
  flex-direction: column;
  height: 100%;
  min-height: 0;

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

    &--inline {
      margin-left: 0;
    }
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

  &--assistant &__bubble {
    background: var(--head-bg);
    border: 1px solid var(--line);
    color: var(--text);
    border-bottom-left-radius: 3px;
  }

  /* AI 回复按 Markdown 渲染（表格等可在气泡内横向滚动） */
  &__bubble--md {
    white-space: normal;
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

.state {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 10px;
  padding: 48px 20px;
  font-size: 12.5px;
  color: var(--muted);
}

.welcome {
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 9px;
  padding: 76px 24px;
  text-align: center;
  height: 100%;

  &__ico {
    width: 52px;
    height: 52px;
    border-radius: 14px;
    background: var(--sunken);
    color: var(--muted-2);
    display: grid;
    place-items: center;
    margin-bottom: 4px;
  }

  &__title {
    font-size: 15px;
    font-weight: 650;
    color: var(--text);
  }

  &__desc {
    font-size: 12px;
    color: var(--muted);
    line-height: 1.9;
    max-width: 420px;
  }

  &__suggest {
    display: flex;
    flex-wrap: wrap;
    gap: 7px;
    justify-content: center;
    margin-top: 8px;
    max-width: 520px;
  }
}

.sugg {
  font-size: 11.5px;
  padding: 7px 13px;
  border-radius: 16px;
  border: 1px solid var(--line-2);
  background: var(--card);
  color: var(--text-2);
  font-family: inherit;
  cursor: pointer;
  transition: 0.14s;

  &:hover {
    border-color: var(--primary);
    color: var(--primary);
    background: var(--primary-soft);
  }
}

.loading-rows {
  display: flex;
  flex-direction: column;
  gap: 14px;
}

.sk {
  background: linear-gradient(90deg, var(--sunken) 25%, var(--head-bg) 45%, var(--sunken) 65%);
  background-size: 220% 100%;
  animation: shimmer 1.5s ease-in-out infinite;
  border-radius: 10px;

  &--bubble {
    height: 52px;
    width: 70%;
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

/* ---- 新增交互元素的样式 ---- */
/* 输出方式切换：两个小按钮拼成一段，当前生效的一侧浮起来 */
.seg {
  display: inline-flex;
  flex: 0 0 auto;
  gap: 2px;
  padding: 2px;
  border-radius: 7px;
  background: var(--sunken);

  button {
    padding: 3px 8px;
    border: none;
    border-radius: 5px;
    background: transparent;
    font-family: inherit;
    font-size: 10.5px;
    line-height: 1.4;
    color: var(--muted);
    white-space: nowrap;
    cursor: pointer;
    transition: 0.14s;

    &:hover {
      color: var(--text);
    }

    &.is-on {
      background: var(--card);
      color: var(--primary);
      font-weight: 600;
      box-shadow: 0 1px 2px rgba(0, 0, 0, 0.07);
    }
  }
}

.chip--static {
  cursor: default;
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

/* 工具调用提示：小圆点呼吸 + 一句 "正在翻查资料…" */
.msg__tool {
  display: flex;
  align-items: center;
  gap: 6px;
  margin-top: 6px;
  padding-left: 2px;
  font-size: 11px;
  color: var(--muted-2);

  &::before {
    content: '';
    width: 5px;
    height: 5px;
    border-radius: 50%;
    background: var(--primary);
    animation: blink 1.2s infinite;
  }
}

.msg__fb {
  display: flex;
  gap: 6px;
  margin-top: 2px;
  align-items: center;
}

.msg__fb-done {
  font-size: 10.5px;
  color: var(--muted-2);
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

/* ---- 帮助强度滑块（借鉴问道苏格：滑动即可调，不用点开下拉） ---- */
.help-slider {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-left: 8px;
  padding: 3px 10px 3px 8px;
  border: 1px solid var(--line-2);
  border-radius: 20px;
  background: var(--card);

  &__cap {
    font-size: 11px;
    color: var(--muted);
    white-space: nowrap;
  }

  &__range {
    width: 78px;
    height: 4px;
    -webkit-appearance: none;
    appearance: none;
    background: var(--sunken);
    border-radius: 2px;
    outline: none;
    cursor: pointer;

    &::-webkit-slider-thumb {
      -webkit-appearance: none;
      appearance: none;
      width: 13px;
      height: 13px;
      border-radius: 50%;
      background: var(--primary);
      border: 2px solid var(--card);
      box-shadow: 0 1px 3px rgba(0, 0, 0, 0.18);
      cursor: pointer;
    }

    &:disabled {
      cursor: not-allowed;
      opacity: 0.5;
    }
  }

  &__label {
    font-size: 11.5px;
    font-weight: 600;
    color: var(--primary);
    white-space: nowrap;
    min-width: 48px;
  }

  &__hint {
    font-size: 10.5px;
    color: var(--muted-2);
    white-space: nowrap;
    max-width: 180px;
    overflow: hidden;
    text-overflow: ellipsis;
  }

  &.is-locked {
    opacity: 0.65;

    .help-slider__label {
      color: var(--muted);
    }
  }
}


/* 窄屏：头部原来是一行固定 46px（标题 + 资料 chip + 预设 + 帮助强度滑块），手机上会横向溢出 */
@media (max-width: 767.98px) {
  .chat__head {
    flex-wrap: wrap;
    height: auto;
    min-height: 46px;
    padding: 8px 12px;
    gap: 6px 8px;
  }

  .chat__title {
    max-width: calc(100vw - 110px);
  }

  .chat__mode {
    margin-left: 0;
  }

  .help-slider {
    margin-left: 0;
  }

  /* 窄屏放不下这句提示，保留 标签 + 滑块 + 当前档位 即可 */
  .help-slider__hint {
    display: none;
  }
}

/* ---------- AI 过程：优化提问 / 回答计划 / 操作足迹 / 产物卡片 / 实时阶段 ---------- */
.msg__opt {
  align-self: flex-start;
  max-width: 100%;
  margin: 4px 0 2px;
  font-size: 11px;
  color: var(--muted);

  summary {
    cursor: pointer;
    user-select: none;
    width: fit-content;
  }

  &-body {
    margin-top: 4px;
    padding: 5px 8px;
    border-radius: var(--r-sm);
    background: var(--sunken);
    color: var(--text-2);
    line-height: 1.5;
    white-space: pre-wrap;
  }
}

.msg__plan {
  align-self: flex-start;
  max-width: 100%;
  margin: 2px 0;
  padding: 8px 10px;
  border: 1px solid var(--line);
  border-left: 3px solid var(--primary);
  border-radius: var(--r-sm);
  background: var(--card);
  font-size: 11.5px;
  color: var(--text-2);

  &-head {
    display: flex;
    gap: 6px;
    align-items: baseline;
    font-weight: 650;
    color: var(--text);
    margin-bottom: 3px;
    min-width: 0;
  }

  &-goal {
    font-weight: 500;
    color: var(--muted);
    overflow: hidden;
    text-overflow: ellipsis;
    white-space: nowrap;
  }

  &-steps {
    margin: 0;
    padding-left: 18px;
    line-height: 1.6;
  }

  &-detail {
    color: var(--muted);
  }
}

.msg__acts {
  display: flex;
  flex-direction: column;
  gap: 3px;
  margin-top: 2px;
}

.act {
  display: flex;
  flex-wrap: wrap;
  gap: 4px;
  font-size: 11px;
  color: var(--text-2);
  min-width: 0;

  &__tick {
    color: var(--green);
    font-weight: 700;

    &.is-fail {
      color: var(--red);
    }
  }

  &--fail .act__label {
    color: var(--muted);
  }

  &__label {
    font-weight: 600;
    color: var(--text);
    white-space: nowrap;
  }

  &__sum {
    color: var(--muted);
    min-width: 0;
    word-break: break-word;
  }
}

.msg__files {
  display: flex;
  flex-direction: column;
  gap: 6px;
  margin-top: 4px;
}

.filecard {
  display: flex;
  align-items: center;
  gap: 7px;
  flex-wrap: wrap;
  padding: 7px 9px;
  border: 1px solid var(--line);
  border-radius: var(--r-sm);
  background: var(--card);
  font-size: 11.5px;
  color: var(--text);
  max-width: 100%;

  &__name {
    font-weight: 600;
    overflow: hidden;
    text-overflow: ellipsis;
    white-space: nowrap;
    max-width: 260px;
  }

  &__kind {
    font-size: 10px;
    color: var(--primary);
    background: var(--primary-soft);
    border: 1px solid var(--primary-soft2);
    border-radius: 4px;
    padding: 0 5px;
    line-height: 17px;
  }
}

.live {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 6px 10px;
  padding: 2px 2px 6px;
  font-size: 11.5px;
  color: var(--muted);

  &__dot {
    width: 6px;
    height: 6px;
    border-radius: 50%;
    background: var(--primary);
    animation: live-pulse 1.1s ease-in-out infinite;
  }

  &__text {
    color: var(--text-2);
  }

  &__act {
    color: var(--green);
    font-size: 11px;

    &.is-fail {
      color: var(--red);
    }
  }
}

@keyframes live-pulse {
  0%, 100% { opacity: 0.35; }
  50% { opacity: 1; }
}

/* 产物预览模态框（markdown-it html:false，不会执行原始 HTML） */
.amodal {
  position: fixed;
  inset: 0;
  z-index: 80;
  background: rgba(30, 26, 22, 0.42);
  display: flex;
  align-items: center;
  justify-content: center;
  padding: 24px;

  &__box {
    width: min(760px, 100%);
    max-height: min(78vh, 720px);
    display: flex;
    flex-direction: column;
    background: var(--card);
    border: 1px solid var(--line);
    border-radius: var(--r);
    box-shadow: var(--sh-2);
    overflow: hidden;
  }

  &__head {
    display: flex;
    align-items: center;
    gap: 10px;
    padding: 10px 14px;
    border-bottom: 1px solid var(--line);
    background: var(--head-bg);
  }

  &__title {
    flex: 1;
    min-width: 0;
    font-size: 13px;
    font-weight: 650;
    color: var(--text);
    overflow: hidden;
    text-overflow: ellipsis;
    white-space: nowrap;
  }

  &__body {
    flex: 1;
    min-height: 0;
    overflow-y: auto;
    padding: 16px 20px;
    font-size: 13px;
    color: var(--text);
    line-height: 1.7;

    :deep(h1), :deep(h2), :deep(h3) { margin: 0.7em 0 0.4em; font-weight: 700; line-height: 1.4; }
    :deep(h1) { font-size: 1.35em; }
    :deep(h2) { font-size: 1.2em; }
    :deep(h3) { font-size: 1.05em; }
    :deep(p) { margin: 0.5em 0; }
    :deep(ul), :deep(ol) { margin: 0.4em 0; padding-left: 1.4em; }
    :deep(code) { padding: 1px 4px; border-radius: 4px; background: var(--sunken); font-size: 0.92em; }
    :deep(pre) { padding: 10px 12px; border-radius: var(--r-sm); background: var(--sunken); overflow-x: auto; }
    :deep(pre code) { padding: 0; background: transparent; }
    :deep(blockquote) { margin: 0.5em 0; padding: 2px 10px; border-left: 3px solid var(--line-2); color: var(--text-2); }
    :deep(table) { border-collapse: collapse; width: 100%; margin: 0.6em 0; }
    :deep(th), :deep(td) { border: 1px solid var(--line); padding: 4px 7px; text-align: left; }
  }
}

@media (max-width: 767.98px) {
  .chat {
    &__body {
      padding: 14px 12px 8px;
    }

    &__foot {
      padding: 10px 12px calc(10px + env(safe-area-inset-bottom, 0px));
    }

    &__inner {
      gap: 14px;
    }
  }

  .msg__bubble {
    max-width: 94%;
    font-size: 13px;
  }

  .msg__plan-head {
    flex-wrap: wrap;
    row-gap: 2px;
  }

  .chat__mode .sel {
    max-width: 132px;
  }

  .msg__plan-goal {
    white-space: normal;
    font-weight: 500;
  }

  .msg--user .msg__bubble {
    max-width: 88%;
  }

  .composer {
    padding: 8px;

    textarea {
      font-size: 14px;
    }

    &__bar {
      flex-wrap: wrap;
      gap: 8px;
    }

    /* 手机一行放不下「附件 + 提示 + 说明 + 输出方式 + 发送」：
       这句说明在窄屏被挤成逐字竖排，把输入区撑到半屏高——直接隐藏 */
    &__hint {
      display: none;
    }

    &__send {
      width: var(--tap, 44px);
      height: var(--tap, 44px);
      margin-left: auto;
    }
  }

  .filecard__name { max-width: 150px; }
  .amodal { padding: 10px; }
  .amodal__box { max-height: 86vh; }
  .amodal__body { padding: 12px 12px; }
}
/* ---------- 对话页：模型与推理等级选择按钮 / 面板内推理等级 ---------- */
.chat__pick {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  max-width: 300px;
  height: 30px;
  padding: 0 10px;
  border: 1px solid var(--line);
  border-radius: 999px;
  background: var(--card);
  color: var(--text);
  font-size: 11.5px;
  font-family: inherit;
  cursor: pointer;
  white-space: nowrap;

  &:hover {
    border-color: var(--primary-soft2);
    background: var(--primary-soft);
  }
}

.chat__pick-ico {
  flex: 0 0 auto;
  color: var(--primary);
}

.chat__pick-text {
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  font-weight: 600;
}

.chat__pick-sub {
  min-width: 0;
  max-width: 92px;
  overflow: hidden;
  text-overflow: ellipsis;
  color: var(--muted);
  font-size: 10.5px;
}

.chat__pick-level {
  flex: 0 0 auto;
  color: var(--primary);
  font-weight: 700;
}

.chat__pick-caret {
  flex: 0 0 auto;
  color: var(--muted);
  transform: rotate(180deg);
}

@media (max-width: 767.98px) {
  .chat__pick {
    max-width: 216px;
  }

  .chat__pick-sub {
    display: none;
  }
}

.tune {
  margin: 2px 8px 8px;
  padding: 10px 10px 9px;
  border: 1px solid var(--line);
  border-radius: 12px;
  background: var(--sunken);
}

.tune__label {
  margin-bottom: 6px;
  font-size: 11px;
  font-weight: 600;
  color: var(--muted);
}

.tune__opts {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
}

.tune__opt {
  min-height: 34px;
  padding: 0 14px;
  border: 1px solid var(--line);
  border-radius: 999px;
  background: var(--card);
  color: var(--text-2);
  font-size: 12.5px;
  font-family: inherit;
  cursor: pointer;

  &.is-active {
    border-color: var(--primary);
    background: var(--primary-soft);
    color: var(--primary);
    font-weight: 700;
  }
}

.tune__hint {
  margin-top: 7px;
  font-size: 10.5px;
  color: var(--muted);
  line-height: 1.5;
}

.sheet-hint {
  flex: 1;
  font-size: 11px;
  color: var(--muted);
  line-height: 1.5;
}
</style>