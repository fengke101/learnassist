<script setup lang="ts">
import { computed, onMounted, onUnmounted, reactive, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import MarkdownIt from 'markdown-it'
import AppIcon from '@/components/base/AppIcon.vue'
import { courseApi } from '@/api/modules/course'
import { examPaperApi, type GeneratePaperPayload } from '@/api/modules/examPaper'
import { useLayoutStore } from '@/stores/layout'
import { errorText, toast } from '@/utils/feedback'
import { formatTime } from '@/utils/doc'
import { PAPER_QUESTION_TYPES } from '@/utils/question'
import type { Course, ExamPaperDetail, ExamPaperSummary, QuestionType } from '@/types/models'

const md = new MarkdownIt({ html: false, linkify: true, breaks: true })
const route = useRoute()
const router = useRouter()
const layout = useLayoutStore()
onMounted(() => layout.setAiAvailable(false))
onUnmounted(() => layout.setAiAvailable(true))

/* ---------------- 课程与出卷表单 ---------------- */
const courses = ref<Course[]>([])
const loadingCourses = ref(true)
const courseId = ref<number | ''>('')
const title = ref('')
const TYPE_OPTIONS = PAPER_QUESTION_TYPES
const counts = reactive<Record<QuestionType, number>>({
  SINGLE: 5,
  MULTI: 2,
  JUDGE: 3,
  FILL: 2,
  SHORT: 1,
  ESSAY: 0,
  ALGO: 0,
})

const totalQuestions = computed(() =>
  TYPE_OPTIONS.reduce((n, t) => n + (Number(counts[t.value]) || 0), 0),
)
const selectedCourse = computed(() => courses.value.find((c) => c.id === courseId.value) ?? null)

function adjust(type: QuestionType, delta: number) {
  counts[type] = Math.max(0, Math.min(15, (counts[type] || 0) + delta))
}

async function loadCourses() {
  loadingCourses.value = true
  try {
    courses.value = await courseApi.list()
    const want = Number(route.query.course)
    if (Number.isFinite(want) && courses.value.some((c) => c.id === want)) {
      courseId.value = want
    } else if (courseId.value === '' || !courses.value.some((c) => c.id === courseId.value)) {
      const firstWithDocs = courses.value.find((c) => (c.docCount || 0) > 0)
      courseId.value = firstWithDocs?.id ?? courses.value[0]?.id ?? ''
    }
  } catch {
    courses.value = []
  } finally {
    loadingCourses.value = false
  }
}

/* ---------------- 参考试卷（可选） ---------------- */
const referenceText = ref('')
const referenceTitle = ref('')
const referenceInput = ref<HTMLInputElement | null>(null)
const parsingReference = ref(false)

function pickReference() {
  if (parsingReference.value) return
  referenceInput.value?.click()
}

async function onReferencePicked(ev: Event) {
  const input = ev.target as HTMLInputElement
  const file = input.files?.[0]
  input.value = ''
  if (!file) return
  const okExt = /\.(pdf|docx?|pptx?|txt|md|markdown)$/i.test(file.name)
  if (!okExt) {
    toast.info('参考试卷支持 pdf / docx / doc / pptx / txt / md 文件，或直接粘贴文本')
    return
  }
  if (file.size > 15 * 1024 * 1024) {
    toast.info('参考试卷文件不能超过 15MB')
    return
  }
  parsingReference.value = true
  try {
    const res = await examPaperApi.parseReference(file)
    referenceText.value = res.text
    referenceTitle.value = res.title || res.filename
    toast.success('参考试卷已解析：' + res.filename + '（' + res.charCount + ' 字）')
  } catch (e) {
    toast.error(errorText(e))
  } finally {
    parsingReference.value = false
  }
}

function clearReference() {
  referenceText.value = ''
  referenceTitle.value = ''
}

/* ---------------- 生成试卷 ---------------- */
const generating = ref(false)

async function onGenerate() {
  if (courseId.value === '') {
    toast.info('先选择一门课程')
    return
  }
  if (!totalQuestions.value) {
    toast.info('至少选择一种题型并设置数量')
    return
  }
  const payload: GeneratePaperPayload = {
    courseId: Number(courseId.value),
    title: title.value.trim() || undefined,
    counts: { ...counts },
    referenceText: referenceText.value.trim() || undefined,
    referenceTitle: referenceText.value.trim() ? referenceTitle.value.trim() || undefined : undefined,
  }
  generating.value = true
  try {
    const paper = await examPaperApi.generate(payload)
    const st = statsOf(paper)
    toast.success(
      '已生成《' + paper.title + '》：' + st.questionCount + ' 题 · 满分 ' + st.totalScore + ' 分' +
        (st.failed ? '（有 ' + st.failed + ' 道生成失败）' : ''),
    )
    referenceText.value = ''
    referenceTitle.value = ''
    title.value = ''
    await loadPapers()
    openViewer(paper)
  } catch (e) {
    toast.error(errorText(e))
  } finally {
    generating.value = false
  }
}

/* ---------------- 我的试卷 ---------------- */
const papers = ref<ExamPaperSummary[]>([])
const loadingPapers = ref(false)
const listError = ref('')

async function loadPapers() {
  loadingPapers.value = true
  listError.value = ''
  try {
    papers.value = await examPaperApi.list()
  } catch (e) {
    listError.value = errorText(e)
    papers.value = []
  } finally {
    loadingPapers.value = false
  }
}

/* ---------------- 查看 / 下载 / 删除 ---------------- */
const viewerOpen = ref(false)
const currentPaper = ref<ExamPaperDetail | null>(null)
const paperTab = ref<'paper' | 'answer'>('paper')
const loadingPaper = ref(false)

function statsOf(p: { blueprint?: Record<string, unknown> }) {
  const bp = (p.blueprint ?? {}) as Record<string, unknown>
  return {
    questionCount: Number(bp.questionCount ?? 0),
    totalScore: Number(bp.totalScore ?? 0),
    durationMinutes: Number(bp.durationMinutes ?? 0),
    failed: Number(bp.failed ?? 0),
  }
}

const currentStats = computed(() => (currentPaper.value ? statsOf(currentPaper.value) : null))
const paperHtml = computed(() => {
  const p = currentPaper.value
  if (!p) return ''
  return md.render(paperTab.value === 'answer' ? p.answerContent : p.content)
})

function openViewer(detail: ExamPaperDetail) {
  currentPaper.value = detail
  paperTab.value = 'paper'
  viewerOpen.value = true
  void router.replace({ path: '/papers', query: { paper: String(detail.id) } })
}

async function openPaper(id: number) {
  if (currentPaper.value?.id === id && viewerOpen.value) return
  loadingPaper.value = true
  try {
    const detail = await examPaperApi.detail(id)
    openViewer(detail)
  } catch (e) {
    toast.error(errorText(e))
  } finally {
    loadingPaper.value = false
  }
}

function closeViewer() {
  viewerOpen.value = false
  currentPaper.value = null
  const query: Record<string, string> = {}
  if (route.query.course) query.course = String(route.query.course)
  void router.replace({ path: '/papers', query })
}

async function downloadPart(part: 'paper' | 'answer') {
  const p = currentPaper.value
  if (!p) return
  try {
    const base = p.title.replace(/[\\/:*?"<>|]/g, '_').slice(0, 60) || 'exam-paper'
    await examPaperApi.download(p.id, part, base + (part === 'answer' ? '-参考答案' : '') + '.md')
  } catch (e) {
    toast.error(errorText(e))
  }
}

async function onDeletePaper(p: ExamPaperSummary | ExamPaperDetail) {
  if (!window.confirm('确定删除试卷《' + p.title + '》？')) return
  try {
    await examPaperApi.remove(p.id)
    toast.success('试卷已删除')
    if (currentPaper.value?.id === p.id) closeViewer()
    await loadPapers()
  } catch (e) {
    toast.error(errorText(e))
  }
}

watch(
  () => route.query.paper,
  (v) => {
    const id = Number(v)
    if (Number.isFinite(id) && id > 0) {
      void openPaper(id)
    } else if (viewerOpen.value) {
      viewerOpen.value = false
      currentPaper.value = null
    }
  },
)

onMounted(() => {
  void loadCourses()
  void loadPapers()
  const pid = Number(route.query.paper)
  if (Number.isFinite(pid) && pid > 0) void openPaper(pid)
})
</script>

<template>
  <div class="papers">
    <div class="page-head">
      <div>
        <h1 class="page-head__title">出卷</h1>
        <p class="page-head__sub">
          按课程资料生成整张试卷（单选 / 多选 / 判断 / 填空 / 简答 / 论述 / 算法）；可选一份参考试卷，让 AI 参考它的题型风格、难度与表述
        </p>
      </div>
      <div class="page-head__actions">
        <RouterLink to="/courses" class="btn">课程管理</RouterLink>
        <RouterLink to="/review" class="btn">去复习</RouterLink>
      </div>
    </div>

    <div class="papers-layout">
      <!-- 出卷表单 -->
      <section class="card pform">
        <div class="block__head">
          <span class="block__title">出卷设置</span>
          <span class="block__sub">题目内容来自所选课程的已解析资料</span>
        </div>

        <label class="field">
          <span>课程</span>
          <select v-model="courseId" class="input" :disabled="loadingCourses || generating">
            <option v-if="!courses.length" value="">还没有课程</option>
            <option v-for="c in courses" :key="c.id" :value="c.id">
              {{ c.name }}（资料 {{ c.docCount }} · 题库 {{ c.itemCount ?? 0 }}）
            </option>
          </select>
          <small v-if="!loadingCourses && !courses.length" class="hint hint-warn">
            还没有课程：先到课程页新建课程并把解析完成的资料加入资料组。
            <RouterLink to="/courses" class="link-btn">去课程页 →</RouterLink>
          </small>
          <small v-else-if="selectedCourse && !selectedCourse.docCount" class="hint hint-warn">
            这门课程还没有资料：请先到课程页把已解析的资料加入资料组，否则无法出卷。
            <RouterLink :to="'/courses?id=' + selectedCourse.id" class="link-btn">去加入资料 →</RouterLink>
          </small>
        </label>

        <label class="field">
          <span>试卷标题（可选）</span>
          <input
            v-model="title"
            class="input"
            maxlength="120"
            :placeholder="selectedCourse ? selectedCourse.name + ' · 模拟试卷' : '默认：课程名 · 日期 模拟试卷'"
          />
        </label>

        <div class="field">
          <div class="ref-head">
            <span>参考试卷（可选）</span>
            <span class="ref-actions">
              <button type="button" class="btn btn--sm" :disabled="parsingReference || generating" @click="pickReference">
                <AppIcon name="upload" :size="12" />{{ parsingReference ? '解析中…' : '上传文件' }}
              </button>
              <button v-if="referenceText" type="button" class="btn btn--sm btn--ghost" :disabled="generating" @click="clearReference">
                清除
              </button>
            </span>
          </div>
          <input
            ref="referenceInput"
            type="file"
            accept=".pdf,.docx,.doc,.pptx,.ppt,.txt,.md,.markdown"
            style="display: none"
            @change="onReferencePicked"
          />
          <input
            v-if="referenceText"
            v-model="referenceTitle"
            class="input"
            maxlength="100"
            placeholder="参考试卷名称（可选，仅展示）"
          />
          <textarea
            v-model="referenceText"
            class="input ref-text"
            rows="4"
            maxlength="8000"
            :disabled="generating"
            placeholder="也可以直接粘贴参考试卷内容（比如题型分布、题目样例、分值、难度）；AI 会参考它的风格与难度，题目内容仍来自课程资料，题量按下面你选择的题型数量。"
          />
          <small class="hint">
            支持上传 pdf / docx / doc / pptx / txt / md（≤15MB）自动解析成文字；参考试卷只影响出题风格/难度/表述，不会照抄原题。
          </small>
        </div>

        <div class="field">
          <span>题型与数量</span>
          <div class="type-grid">
            <div v-for="t in TYPE_OPTIONS" :key="t.value" class="type-row" :class="{ 'is-on': counts[t.value] > 0 }">
              <div class="type-row__main">
                <span class="type-row__label">{{ t.label }}</span>
                <span class="type-row__hint">{{ t.hint }}</span>
              </div>
              <div class="stepper">
                <button type="button" :disabled="generating || counts[t.value] <= 0" :aria-label="'减少' + t.label" @click="adjust(t.value, -1)">−</button>
                <span class="stepper__val">{{ counts[t.value] }}</span>
                <button type="button" :disabled="generating || counts[t.value] >= 15" :aria-label="'增加' + t.label" @click="adjust(t.value, 1)">+</button>
              </div>
            </div>
          </div>
          <div class="gen-summary">
            共 <b>{{ totalQuestions }}</b> 题{{ totalQuestions ? ' · 生成约需 5~30 秒（取决于题型数量与模型）' : ' · 至少设置一种题型的数量' }}
          </div>
        </div>

        <button class="btn btn--primary gen-btn" :disabled="generating || courseId === '' || !totalQuestions" @click="onGenerate">
          {{ generating ? '正在出卷…（请稍候）' : '生成试卷' }}
        </button>
        <div class="gen-tip">
          试卷与参考答案分开保存，可查看/下载；简答 / 论述 / 算法题提供参考答案与评分要点（试卷不自动判分；加入复习题库后由 AI 判分）。
        </div>
      </section>

      <!-- 我的试卷 -->
      <section class="card plist">
        <div class="block__head">
          <span class="block__title">我的试卷</span>
          <span class="block__sub">{{ papers.length }} 份</span>
          <button class="block__refresh" title="刷新" @click="loadPapers()"><AppIcon name="refresh" :size="13" /></button>
        </div>

        <div v-if="loadingPapers" class="pempty">正在加载试卷…</div>
        <div v-else-if="listError" class="pempty">
          <span>{{ listError }}</span>
          <button class="btn btn--sm" @click="loadPapers()">重试</button>
        </div>
        <div v-else-if="!papers.length" class="pempty">
          还没有试卷。在左边选择课程与题型数量，点「生成试卷」；也可以先上传一份参考试卷。
        </div>
        <div v-else class="paper-list">
          <div v-for="p in papers" :key="p.id" class="paper-item">
            <div class="paper-item__main">
              <div class="paper-item__title">{{ p.title }}</div>
              <div class="paper-item__meta">
                <span v-if="p.courseName" class="badge badge--ok">{{ p.courseName }}</span>
                <span>{{ p.questionCount ?? 0 }} 题</span>
                <span>满分 {{ p.totalScore ?? 0 }} 分</span>
                <span v-if="p.durationMinutes">{{ p.durationMinutes }} 分钟</span>
                <span v-if="p.createdAt">{{ formatTime(p.createdAt) }}</span>
              </div>
              <div v-if="p.referenceTitle" class="paper-item__ref">参考试卷：{{ p.referenceTitle }}</div>
            </div>
            <div class="paper-item__ops">
              <button class="btn btn--sm" :disabled="loadingPaper" @click="openPaper(p.id)">查看</button>
              <button class="btn btn--sm btn--ghost" @click="onDeletePaper(p)">删除</button>
            </div>
          </div>
        </div>
      </section>
    </div>

    <!-- 试卷查看弹层 -->
    <div v-if="viewerOpen && currentPaper" class="pmodal" @click.self="closeViewer">
      <div class="pmodal__box">
        <div class="pmodal__head">
          <div class="pmodal__title-wrap">
            <div class="pmodal__title">{{ currentPaper.title }}</div>
            <div class="pmodal__meta">
              <span v-if="currentPaper.courseName" class="badge badge--ok">{{ currentPaper.courseName }}</span>
              <span v-if="currentStats">{{ currentStats.questionCount }} 题 · 满分 {{ currentStats.totalScore }} 分</span>
              <span v-if="currentStats && currentStats.durationMinutes">{{ currentStats.durationMinutes }} 分钟</span>
              <span v-if="currentPaper.referenceTitle">参考试卷：{{ currentPaper.referenceTitle }}</span>
              <span v-if="currentStats && currentStats.failed" class="meta-warn">{{ currentStats.failed }} 道未生成</span>
            </div>
          </div>
          <button class="pmodal__close" type="button" aria-label="关闭" @click="closeViewer">
            <AppIcon name="x" :size="16" />
          </button>
        </div>
        <div class="pmodal__bar">
          <div class="seg">
            <button :class="{ 'is-on': paperTab === 'paper' }" @click="paperTab = 'paper'">试卷</button>
            <button :class="{ 'is-on': paperTab === 'answer' }" @click="paperTab = 'answer'">参考答案与解析</button>
          </div>
          <div class="pmodal__ops">
            <button class="btn btn--sm" @click="downloadPart('paper')">下载试卷</button>
            <button class="btn btn--sm btn--ghost" @click="downloadPart('answer')">下载答案</button>
          </div>
        </div>
        <div class="pmodal__body paper-md" v-html="paperHtml" />
      </div>
    </div>
  </div>
</template>

<style scoped lang="scss">
.papers-layout {
  display: grid;
  grid-template-columns: minmax(0, 1.15fr) minmax(0, 0.85fr);
  gap: 16px;
  align-items: start;
}

.pform,
.plist {
  padding: 14px 16px;
  min-width: 0;
}

.block__head {
  display: flex;
  align-items: baseline;
  gap: 8px;
  margin-bottom: 10px;
}

.block__title {
  font-size: 14px;
  font-weight: 700;
  color: var(--text);
}

.block__sub {
  font-size: 11px;
  color: var(--muted);
}

.block__refresh {
  margin-left: auto;
  width: 28px;
  height: 28px;
  display: grid;
  place-items: center;
  border: 1px solid var(--line);
  border-radius: 8px;
  background: transparent;
  color: var(--muted);
  cursor: pointer;
}

.field {
  display: flex;
  flex-direction: column;
  gap: 5px;
  margin-bottom: 12px;

  > span {
    font-size: 12px;
    font-weight: 600;
    color: var(--text-2);
  }
}

.hint {
  font-size: 10.5px;
  color: var(--muted);
  line-height: 1.6;
}

.hint-warn {
  color: var(--amber, #b7791f);
}

.ref-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
}

.ref-actions {
  display: inline-flex;
  gap: 6px;
}

.ref-text {
  min-height: 92px;
  height: auto;
  padding: 8px 10px;
  line-height: 1.6;
  resize: vertical;
  font-family: inherit;
}

.type-grid {
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.type-row {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 7px 10px;
  border: 1px solid var(--line);
  border-radius: 10px;
  background: var(--card);

  &.is-on {
    border-color: var(--primary-soft2);
    background: var(--primary-soft);
  }
}

.type-row__main {
  flex: 1;
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: 1px;
}

.type-row__label {
  font-size: 12.5px;
  font-weight: 650;
  color: var(--text);
}

.type-row__hint {
  font-size: 10.5px;
  color: var(--muted);
  line-height: 1.45;
}

.stepper {
  flex: 0 0 auto;
  display: inline-flex;
  align-items: center;
  gap: 2px;
  border: 1px solid var(--line);
  border-radius: 999px;
  padding: 2px;
  background: var(--card);

  button {
    width: 30px;
    height: 30px;
    display: grid;
    place-items: center;
    border: 0;
    border-radius: 50%;
    background: transparent;
    color: var(--primary);
    font-size: 17px;
    line-height: 1;
    cursor: pointer;

    &:hover:not(:disabled) {
      background: var(--primary-soft);
    }

    &:disabled {
      color: var(--muted-2, var(--muted));
      opacity: 0.45;
      cursor: default;
    }
  }
}

.stepper__val {
  min-width: 22px;
  text-align: center;
  font-size: 13px;
  font-weight: 700;
  color: var(--text);
}

.gen-summary {
  font-size: 11.5px;
  color: var(--muted);
  line-height: 1.6;

  b {
    color: var(--primary);
  }
}

.gen-btn {
  width: 100%;
  height: 42px;
  margin-top: 10px;
  justify-content: center;
}

.gen-tip {
  margin-top: 8px;
  font-size: 10.5px;
  color: var(--muted);
  line-height: 1.6;
}

.pempty {
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  gap: 8px;
  padding: 14px 2px;
  font-size: 12px;
  line-height: 1.7;
  color: var(--muted);
}

.paper-list {
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.paper-item {
  display: flex;
  align-items: flex-start;
  gap: 8px;
  padding: 10px;
  border: 1px solid var(--line);
  border-radius: 10px;
  background: var(--card);
}

.paper-item__main {
  flex: 1;
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.paper-item__title {
  font-size: 13px;
  font-weight: 650;
  color: var(--text);
  overflow-wrap: anywhere;
}

.paper-item__meta {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 4px 8px;
  font-size: 11px;
  color: var(--muted);
}

.paper-item__ref {
  font-size: 10.5px;
  color: var(--muted);
  overflow-wrap: anywhere;
}

.paper-item__ops {
  flex: 0 0 auto;
  display: flex;
  flex-direction: column;
  gap: 5px;
}

.pmodal {
  position: fixed;
  inset: 0;
  z-index: 2600;
  display: flex;
  align-items: center;
  justify-content: center;
  padding: 18px;
  background: rgba(24, 20, 16, 0.46);
}

.pmodal__box {
  width: 100%;
  max-width: 860px;
  max-height: min(90vh, 900px);
  display: flex;
  flex-direction: column;
  background: var(--card);
  border-radius: 16px;
  box-shadow: 0 18px 60px rgba(0, 0, 0, 0.24);
  overflow: hidden;
}

.pmodal__head {
  flex: 0 0 auto;
  display: flex;
  align-items: flex-start;
  gap: 8px;
  padding: 14px 14px 8px 16px;
}

.pmodal__title-wrap {
  flex: 1;
  min-width: 0;
}

.pmodal__title {
  font-size: 15px;
  font-weight: 750;
  color: var(--text);
  overflow-wrap: anywhere;
}

.pmodal__meta {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 4px 8px;
  margin-top: 5px;
  font-size: 11px;
  color: var(--muted);
}

.meta-warn {
  color: var(--amber, #b7791f);
}

.pmodal__close {
  flex: 0 0 auto;
  width: 34px;
  height: 34px;
  display: grid;
  place-items: center;
  border: 0;
  border-radius: 8px;
  background: transparent;
  color: var(--muted);
  cursor: pointer;
}

.pmodal__bar {
  flex: 0 0 auto;
  display: flex;
  align-items: center;
  justify-content: space-between;
  flex-wrap: wrap;
  gap: 8px;
  padding: 0 16px 10px;
  border-bottom: 1px solid var(--line);
}

.pmodal__bar .seg {
  display: inline-flex;
  gap: 2px;
  padding: 2px;
  border-radius: 9px;
  background: var(--sunken);
}

.pmodal__bar .seg button {
  min-height: 30px;
  padding: 0 11px;
  border: 0;
  border-radius: 7px;
  background: transparent;
  color: var(--muted);
  font-size: 12px;
  font-family: inherit;
  cursor: pointer;
}

.pmodal__bar .seg button.is-on {
  background: var(--card);
  color: var(--primary);
  font-weight: 650;
  box-shadow: 0 1px 2px rgba(0, 0, 0, 0.08);
}

.pmodal__ops {
  display: flex;
  gap: 6px;
}

.pmodal__body {
  flex: 1;
  min-height: 0;
  overflow-y: auto;
  padding: 14px 18px 20px;
  font-size: 13px;
  line-height: 1.8;
  color: var(--text);
}

/* Markdown 试卷排版（v-html 内容需要 :deep） */
.paper-md :deep(h1) {
  font-size: 18px;
  font-weight: 750;
  margin: 2px 0 10px;
  line-height: 1.45;
}

.paper-md :deep(h2) {
  font-size: 14.5px;
  font-weight: 700;
  margin: 16px 0 8px;
  padding-bottom: 4px;
  border-bottom: 1px solid var(--line);
}

.paper-md :deep(blockquote) {
  margin: 0 0 10px;
  padding: 8px 10px;
  border-left: 3px solid var(--primary);
  border-radius: 0 8px 8px 0;
  background: var(--primary-soft);
  color: var(--text-2);
  font-size: 12px;
  line-height: 1.7;
}

.paper-md :deep(p) {
  margin: 6px 0;
}

.paper-md :deep(ol),
.paper-md :deep(ul) {
  margin: 4px 0 8px;
  padding-left: 22px;
}

.paper-md :deep(li) {
  margin: 3px 0;
  overflow-wrap: anywhere;
}

.paper-md :deep(hr) {
  border: 0;
  border-top: 1px dashed var(--line);
  margin: 12px 0;
}

.paper-md :deep(code) {
  padding: 1px 5px;
  border-radius: 4px;
  background: var(--sunken);
  font-size: 12px;
}

@media (max-width: 767.98px) {
  .papers-layout {
    grid-template-columns: 1fr;
  }

  .pmodal {
    padding: 8px;
  }

  .pmodal__box {
    max-height: calc(100vh - 16px);
    border-radius: 14px;
  }

  .pmodal__bar {
    padding: 0 12px 9px;
  }

  .pmodal__body {
    padding: 12px 14px 18px;
  }

  .paper-item {
    flex-wrap: wrap;
  }

  .paper-item__ops {
    flex-direction: row;
    width: 100%;
    justify-content: flex-end;
  }
}
</style>
