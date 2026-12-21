<script setup lang="ts">
import { reactive, ref } from 'vue'
import AppIcon from '@/components/base/AppIcon.vue'
import { feedbackApi } from '@/api/modules/feedback'
import { errorText, toast } from '@/utils/feedback'
import type { FeedbackType } from '@/types/models'

/* ---------------- 快速上手 ---------------- */
const steps = [
  {
    icon: 'upload',
    title: '上传资料',
    desc: '课件、课堂录音、板书照片都行。系统会解析成可检索的知识块。',
    to: '/docs',
    action: '去文档库',
  },
  {
    icon: 'chat',
    title: '提问',
    desc: '从卡住的地方问起，而不是"帮我总结"。回答会带原文出处。',
    to: '/chat',
    action: '去对话',
  },
  {
    icon: 'review',
    title: '复习',
    desc: '系统按间隔重复排出复习计划，每个知识点在快忘记时出现。',
    to: '/review',
    action: '去复习',
  },
]

/* ---------------- 核心概念 ---------------- */
const concepts = [
  {
    icon: 'docs',
    title: '证据锚点',
    desc: 'AI 回答里的每个关键结论都挂着原文出处，点击芯片会跳到对应的 PDF 页码或录音时间点，可以直接核对。',
  },
  {
    icon: 'spark',
    title: '帮助强度',
    desc: '系统会按你的掌握情况决定给多少帮助：L1 直接解答、L2 给提示、L3 反问引导。不是为了刁难你，是为了让知识真的留在你这里。',
  },
  {
    icon: 'shield',
    title: '自带模型',
    desc: '你用自己的 API Key。资料不经过我们的服务器，密钥加密存储，只在调用时于内存中解密。',
  },
]

/* ---------------- 快捷键 ---------------- */
const shortcuts = [
  { keys: ['Enter'], desc: '在输入框内发送消息', ready: true },
  { keys: ['Shift', 'Enter'], desc: '输入换行', ready: true },
  { keys: ['Esc'], desc: '关闭当前弹层', ready: true },
  { keys: ['Ctrl', 'K'], desc: '全局搜索', ready: false },
  { keys: ['Ctrl', 'N'], desc: '新建对话', ready: false },
]

/* ---------------- 常见问题 ---------------- */
const faqs = [
  {
    q: '为什么回答里会有"我无法回答"？',
    a: '当检索不到足够相关的原文依据时，系统会选择拒答，而不是让模型自由发挥。这比编一个看起来合理的答案更安全。如果你想问的内容确实没有资料支撑，可以先上传对应材料。',
  },
  {
    q: '为什么有时候 AI 只给提示，不给答案？',
    a: '这是"帮助强度"机制。当你在同一个知识点上连续求助，或该知识点掌握度偏低时，系统会主动降为提示。你可以在设置里调整整体倾向，也可以在单次对话里手动切换。',
  },
  {
    q: 'API Key 安全吗？',
    a: '密钥用 AES-256-GCM 加密存储，只在发起请求时于内存中解密，不写入任何日志。我们不做中转，请求由服务端直接发往你选择的厂商。',
  },
  {
    q: '上传的文件去哪了？',
    a: '原始文件存在你自己的对象存储里，解析出的知识块存在本地数据库。你可以在设置里导出或彻底删除。',
  },
  {
    q: '支持哪些文件类型？',
    a: 'PDF、PPTX、DOCX、图片（板书照片）、音频（课堂录音），以及 Markdown 笔记。更多类型会陆续支持。',
  },
]

const openFaq = ref<number | null>(0)
function toggleFaq(i: number) {
  openFaq.value = openFaq.value === i ? null : i
}

/* ---------------- 反馈 ---------------- */
const form = reactive<{ type: FeedbackType; content: string; contact: string }>({
  type: 'suggestion',
  content: '',
  contact: '',
})
const submitting = ref(false)
const submitted = ref<{ ticketId: number; message: string } | null>(null)

async function onSubmit() {
  const content = form.content.trim()
  if (!content) {
    toast.info('先写点内容再提交')
    return
  }
  submitting.value = true
  try {
    const res = await feedbackApi.submit({
      type: form.type,
      content,
      contact: form.contact.trim() || undefined,
    })
    submitted.value = res
    form.content = ''
    form.contact = ''
    toast.success(res.message)
  } catch (e) {
    toast.error(errorText(e))
  } finally {
    submitting.value = false
  }
}

const TYPE_OPTIONS: { value: FeedbackType; label: string }[] = [
  { value: 'suggestion', label: '功能建议' },
  { value: 'bug', label: '问题反馈' },
  { value: 'other', label: '其他' },
]
</script>

<template>
  <div class="help">
    <div class="page-head">
      <div>
        <h1 class="page-head__title">帮助</h1>
        <p class="page-head__sub">三分钟了解这个工具怎么用，以及它为什么这样设计</p>
      </div>
    </div>

    <!-- 快速上手 -->
    <section id="start" class="card block">
      <div class="block__head"><span class="block__title">快速上手</span></div>
      <div class="steps">
        <div v-for="(s, i) in steps" :key="s.title" class="step">
          <div class="step__no">{{ i + 1 }}</div>
          <div class="step__ico"><AppIcon :name="s.icon" :size="16" /></div>
          <div class="step__main">
            <div class="step__title">{{ s.title }}</div>
            <div class="step__desc">{{ s.desc }}</div>
          </div>
          <RouterLink :to="s.to" class="btn btn--sm">{{ s.action }}</RouterLink>
        </div>
      </div>
    </section>

    <!-- 核心概念 -->
    <section id="concepts" class="card block">
      <div class="block__head"><span class="block__title">核心概念</span></div>
      <div class="concepts">
        <div v-for="c in concepts" :key="c.title" class="concept">
          <div class="concept__ico"><AppIcon :name="c.icon" :size="16" /></div>
          <div class="concept__title">{{ c.title }}</div>
          <div class="concept__desc">{{ c.desc }}</div>
        </div>
      </div>
    </section>

    <!-- 快捷键 -->
    <section id="shortcuts" class="card block">
      <div class="block__head">
        <span class="block__title">快捷键</span>
        <span class="block__sub">标注规划中的尚未实现</span>
      </div>
      <div class="shortcuts">
        <div v-for="s in shortcuts" :key="s.desc" class="shortcut" :class="{ 'is-pending': !s.ready }">
          <span class="shortcut__keys">
            <kbd v-for="k in s.keys" :key="k">{{ k }}</kbd>
          </span>
          <span class="shortcut__desc">{{ s.desc }}</span>
          <span v-if="!s.ready" class="shortcut__tag">规划中</span>
        </div>
      </div>
    </section>

    <!-- 常见问题 -->
    <section id="faq" class="card block">
      <div class="block__head"><span class="block__title">常见问题</span></div>
      <div class="faqs">
        <div v-for="(f, i) in faqs" :key="f.q" class="faq" :class="{ 'is-open': openFaq === i }">
          <button class="faq__q" @click="toggleFaq(i)">
            <span>{{ f.q }}</span>
            <AppIcon :name="openFaq === i ? 'chevron-down' : 'chevron-right'" :size="13" />
          </button>
          <div v-if="openFaq === i" class="faq__a">{{ f.a }}</div>
        </div>
      </div>
    </section>

    <!-- 反馈 -->
    <section id="feedback" class="card block">
      <div class="block__head">
        <span class="block__title">意见反馈</span>
        <span class="block__sub">遇到问题或有想法，都可以写在这里</span>
      </div>

      <div v-if="submitted" class="done">
        <div class="done__ico"><AppIcon name="check" :size="22" :stroke-width="2.6" /></div>
        <div class="done__title">已提交</div>
        <div class="done__desc">{{ submitted.message }}（单号 #{{ submitted.ticketId }}）</div>
        <button class="btn btn--sm" @click="submitted = null">再写一条</button>
      </div>

      <div v-else class="form">
        <div class="form__types">
          <button
            v-for="t in TYPE_OPTIONS"
            :key="t.value"
            class="tab"
            :class="{ 'is-active': form.type === t.value }"
            @click="form.type = t.value"
          >
            {{ t.label }}
          </button>
        </div>

        <textarea
          v-model="form.content"
          class="form__area"
          rows="4"
          placeholder="描述一下发生了什么，或者你希望有什么功能…"
        />

        <div class="form__row">
          <input v-model="form.contact" class="form__input" placeholder="联系方式（选填）" />
          <button class="btn btn--primary" :disabled="submitting || !form.content.trim()" @click="onSubmit">
            {{ submitting ? '提交中…' : '提交反馈' }}
          </button>
        </div>
      </div>
    </section>
  </div>
</template>

<style scoped lang="scss">
.help {
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.block {
  &__head {
    display: flex;
    align-items: center;
    gap: 8px;
    padding: 11px 14px;
    border-bottom: 1px solid var(--line);
  }

  &__title {
    font-size: var(--fs-body);
    font-weight: 650;
    color: var(--text);
  }

  &__sub {
    font-size: 11.5px;
    color: var(--muted);
    margin-left: auto;
  }
}

/* 快速上手 */
.steps {
  display: flex;
  flex-direction: column;
}

.step {
  display: flex;
  align-items: center;
  gap: 12px;
  padding: 14px;
  border-bottom: 1px solid var(--line);

  &:last-child {
    border-bottom: none;
  }

  &__no {
    width: 20px;
    height: 20px;
    border-radius: 50%;
    background: var(--primary-soft);
    color: var(--primary);
    font-size: 11px;
    font-weight: 650;
    display: grid;
    place-items: center;
    flex: 0 0 20px;
  }

  &__ico {
    width: 32px;
    height: 32px;
    border-radius: 9px;
    background: var(--head-bg);
    color: var(--text-2);
    display: grid;
    place-items: center;
    flex: 0 0 32px;
  }

  &__main {
    flex: 1;
    min-width: 0;
  }

  &__title {
    font-size: 13px;
    font-weight: 600;
    color: var(--text);
  }

  &__desc {
    font-size: 11.5px;
    color: var(--muted);
    line-height: 1.7;
    margin-top: 2px;
  }
}

/* 核心概念 */
.concepts {
  display: grid;
  grid-template-columns: repeat(3, 1fr);
  gap: 1px;
  background: var(--line);

  .concept {
    background: var(--card);
    padding: 16px;
  }

  &__placeholder {
    display: none;
  }
}

.concept {
  &__ico {
    width: 32px;
    height: 32px;
    border-radius: 9px;
    background: var(--primary-soft);
    color: var(--primary);
    display: grid;
    place-items: center;
    margin-bottom: 10px;
  }

  &__title {
    font-size: 13px;
    font-weight: 650;
    color: var(--text);
    margin-bottom: 5px;
  }

  &__desc {
    font-size: 11.5px;
    color: var(--muted);
    line-height: 1.8;
  }
}

/* 快捷键 */
.shortcuts {
  display: flex;
  flex-direction: column;
}

.shortcut {
  display: flex;
  align-items: center;
  gap: 12px;
  padding: 9px 14px;
  border-bottom: 1px solid var(--line);
  font-size: 12px;

  &:last-child {
    border-bottom: none;
  }

  &.is-pending {
    opacity: 0.55;
  }

  &__keys {
    display: flex;
    gap: 4px;
    flex: 0 0 130px;
  }

  &__desc {
    flex: 1;
    color: var(--text-2);
  }

  &__tag {
    font-size: 10px;
    color: var(--muted);
    border: 1px solid var(--line-2);
    border-radius: 20px;
    padding: 1px 8px;
  }
}

kbd {
  display: inline-block;
  min-width: 22px;
  padding: 2px 6px;
  font-family: ui-monospace, Consolas, monospace;
  font-size: 10.5px;
  color: var(--text-2);
  background: var(--card);
  border: 1px solid var(--line-2);
  border-bottom-width: 2px;
  border-radius: 4px;
  text-align: center;
}

/* FAQ */
.faqs {
  display: flex;
  flex-direction: column;
}

.faq {
  border-bottom: 1px solid var(--line);

  &:last-child {
    border-bottom: none;
  }

  &__q {
    display: flex;
    align-items: center;
    gap: 8px;
    width: 100%;
    padding: 12px 14px;
    border: none;
    background: none;
    text-align: left;
    cursor: pointer;
    font-family: inherit;
    font-size: 12.5px;
    color: var(--text);
    font-weight: 550;

    span {
      flex: 1;
    }

    &:hover {
      background: var(--hover-bg);
    }
  }

  &__a {
    padding: 0 14px 14px 14px;
    font-size: 12px;
    line-height: 1.9;
    color: var(--muted);
  }
}

/* 反馈 */
.form {
  padding: 14px;
  display: flex;
  flex-direction: column;
  gap: 10px;

  &__types {
    display: flex;
    gap: 6px;
  }

  &__area {
    width: 100%;
    padding: 10px 12px;
    border: 1px solid var(--line-2);
    border-radius: var(--r-sm);
    background: var(--card);
    color: var(--text);
    font-family: inherit;
    font-size: 12.5px;
    line-height: 1.7;
    resize: vertical;
    outline: none;

    &:focus {
      border-color: var(--primary);
    }

    &::placeholder {
      color: var(--muted-2);
    }
  }

  &__row {
    display: flex;
    gap: 8px;
    align-items: center;
  }

  &__input {
    flex: 1;
    height: 30px;
    padding: 0 10px;
    border: 1px solid var(--line-2);
    border-radius: var(--r-sm);
    background: var(--card);
    color: var(--text);
    font-family: inherit;
    font-size: 12px;
    outline: none;

    &:focus {
      border-color: var(--primary);
    }

    &::placeholder {
      color: var(--muted-2);
    }
  }
}

.tab {
  height: 28px;
  padding: 0 12px;
  border-radius: 20px;
  border: 1px solid var(--line-2);
  background: var(--card);
  color: var(--text-2);
  font-size: 12px;
  font-weight: 550;
  cursor: pointer;
  font-family: inherit;

  &:hover {
    background: var(--hover-bg);
  }

  &.is-active {
    background: var(--primary);
    border-color: var(--primary);
    color: #fff;
  }
}

.done {
  padding: 34px 20px;
  text-align: center;

  &__ico {
    width: 46px;
    height: 46px;
    border-radius: 13px;
    background: var(--green-soft);
    color: var(--green);
    display: grid;
    place-items: center;
    margin: 0 auto 10px;
  }

  &__title {
    font-size: 14px;
    font-weight: 650;
    color: var(--text);
    margin-bottom: 4px;
  }

  &__desc {
    font-size: 12px;
    color: var(--muted);
    margin-bottom: 12px;
  }
}
/* 手机：三列概念卡片挤成细条文字，改单列；步骤行允许换行 */
@media (max-width: 767.98px) {
  .concepts {
    grid-template-columns: 1fr;
  }

  .step {
    flex-wrap: wrap;
    gap: 8px 10px;
  }

  .step .btn {
    margin-left: 52px;
  }
}
</style>
