<script setup lang="ts">
import { computed, onMounted, onUnmounted, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import AppIcon from '@/components/base/AppIcon.vue'
import { reviewApi } from '@/api/modules/review'
import { courseApi } from '@/api/modules/course'
import { useLayoutStore } from '@/stores/layout'
import { errorText, toast } from '@/utils/feedback'
import { renderMarkdown } from '@/utils/markdown'
import { normalizeQuestionType, questionTypeLabel } from '@/utils/question'
import type { AnswerResult, Course, QuestionType, ReviewItem, ReviewQuestion } from '@/types/models'

const layout = useLayoutStore()
const route = useRoute()
const router = useRouter()

// 答题需要专注，横向上不需要再挂一个 AI 面板
onMounted(() => layout.setAiAvailable(false))
onUnmounted(() => layout.setAiAvailable(true))

/* ---------------- 按课程复习 ---------------- */
const courses = ref<Course[]>([])
/** 当前选中的课程；null = 全部课程 */
const selectedCourseId = ref<number | null>(readCourseQuery())
const selectedCourse = computed(
  () => courses.value.find((c) => c.id === selectedCourseId.value) ?? null,
)

function readCourseQuery(): number | null {
  const raw = route.query.course
  const n = raw ? Number(raw) : NaN
  return Number.isFinite(n) && n > 0 ? n : null
}

async function loadCourses() {
  try {
    courses.value = await courseApi.list()
    if (
      selectedCourseId.value != null &&
      !courses.value.some((c) => c.id === selectedCourseId.value)
    ) {
      selectedCourseId.value = null
    }
  } catch {
    // 课程列表加载失败不阻断复习队列
  }
}

/* ---------------- 队列 ---------------- */
const queue = ref<ReviewItem[]>([])
const loadingQueue = ref(false)
const queueError = ref('')

async function reloadQueue() {
  loadingQueue.value = true
  queueError.value = ''
  try {
    queue.value = await reviewApi.queue('mastery', selectedCourseId.value)
  } catch (e) {
    queueError.value = errorText(e)
    queue.value = []
  } finally {
    loadingQueue.value = false
  }
}

function pickCourse(id: number | null) {
  if (phase.value !== 'idle') return
  if (selectedCourseId.value === id) return
  selectedCourseId.value = id
  records.value = []
  void router.replace({ path: '/review', query: id != null ? { course: String(id) } : {} })
  void reloadQueue()
  void loadCourses()
}

/* ---------------- 按课程 AI 出题 ---------------- */
const generating = ref(false)
const generateCount = ref(5)

async function onGenerate() {
  if (selectedCourseId.value == null) {
    toast.info('先在上方选择一门课程；还没有课程就去「课程管理」创建')
    return
  }
  if (generating.value) return
  generating.value = true
  try {
    const res = await reviewApi.generate(selectedCourseId.value, generateCount.value)
    const docText = res.sourceDocCount ? `从 ${res.sourceDocCount} 份资料` : '从课程资料'
    toast.success(
      `已${docText}生成 ${res.generated} 道新题，加入「${res.courseName}」题库`,
    )
    await Promise.all([loadCourses(), reloadQueue()])
  } catch (e) {
    toast.error(errorText(e))
  } finally {
    generating.value = false
  }
}

/* ---------------- 答题流程 ---------------- */
type Phase = 'idle' | 'loading' | 'answering' | 'feedback' | 'finished'

const phase = ref<Phase>('idle')
const index = ref(0)
const question = ref<ReviewQuestion | null>(null)
const selectedKey = ref('')
/** 多选题已选选项（有序按点击；提交时排序成字母串） */
const selectedKeys = ref<string[]>([])
/** 填空题 / 主观题（简答、论述、算法）文本作答 */
const fillAnswer = ref('')
const result = ref<AnswerResult | null>(null)
const submitting = ref(false)
const regenerating = ref(false)

interface Record {
  itemId: number
  name: string
  correct: boolean
  chosen: string
}
const records = ref<Record[]>([])

const total = computed(() => queue.value.length)
const currentItem = computed<ReviewItem | null>(() => queue.value[index.value] ?? null)
const progress = computed(() => (total.value ? Math.round((index.value / total.value) * 100) : 0))

/* ---------------- 题型（单选/多选/判断/填空 + 简答/论述/算法） ---------------- */
const qType = computed<QuestionType>(() => normalizeQuestionType(question.value?.type))
const isMulti = computed(() => qType.value === 'MULTI')
const isFill = computed(() => qType.value === 'FILL')
/** 主观题：简答 / 论述 / 算法（文本作答，由 AI 评分） */
const isSubjective = computed(() => ['SHORT', 'ESSAY', 'ALGO'].includes(qType.value))
const isTextAnswer = computed(() => isFill.value || isSubjective.value)
const qTypeText = computed(() => questionTypeLabel(question.value?.type ?? currentItem.value?.questionType))
const subjectivePlaceholder = computed(() => {
  switch (qType.value) {
    case 'ESSAY':
      return '在这里作答（论述题）：写清论点、论据/分析与结论，可结合资料举例…'
    case 'ALGO':
      return '在这里作答（算法题）：写出思路、关键步骤或伪代码，以及时间/空间复杂度…'
    default:
      return '在这里作答（简答题）：分点写清关键要点即可…'
  }
})
const correctKeyList = computed(() => (result.value?.correctKey ?? '').split('').filter(Boolean))
const canSubmit = computed(() => {
  if (!question.value) return false
  if (isTextAnswer.value) return fillAnswer.value.trim().length > 0
  if (isMulti.value) return selectedKeys.value.length > 0
  return !!selectedKey.value
})
/** 反馈里显示的正确答案：判断题转成 正确/错误，填空题显示参考答案 */
const correctAnswerText = computed(() => {
  if (!result.value) return ''
  if (isFill.value) return result.value.referenceAnswer || result.value.correctKey || ''
  if (qType.value === 'JUDGE') return result.value.correctKey === 'A' ? '正确' : '错误'
  return result.value.correctKey ?? ''
})

const answeredCount = computed(() => records.value.length)
const correctCount = computed(() => records.value.filter((r) => r.correct).length)
const wrongCount = computed(() => answeredCount.value - correctCount.value)
const independentRate = computed(() =>
  answeredCount.value ? Math.round((correctCount.value / answeredCount.value) * 100) : 0,
)

async function loadQuestion(i: number) {
  const item = queue.value[i]
  if (!item) {
    phase.value = 'finished'
    return
  }
  phase.value = 'loading'
  question.value = null
  selectedKey.value = ''
  selectedKeys.value = []
  fillAnswer.value = ''
  result.value = null
  try {
    question.value = await reviewApi.question(item.id)
    phase.value = 'answering'
  } catch (e) {
    toast.error(errorText(e))
    phase.value = 'idle'
  }
}

function startReview() {
  if (!total.value) return
  index.value = 0
  records.value = []
  void loadQuestion(0)
}

function pick(key: string) {
  if (phase.value !== 'answering') return
  if (isMulti.value) {
    const at = selectedKeys.value.indexOf(key)
    if (at >= 0) selectedKeys.value.splice(at, 1)
    else selectedKeys.value.push(key)
  } else {
    selectedKey.value = key
  }
}

async function submit() {
  if (!question.value || !canSubmit.value || submitting.value) return
  submitting.value = true
  try {
    const itemId = question.value.itemId
    let chosenKey: string | null = null
    let answerText: string | null = null
    let display = ''
    if (isTextAnswer.value) {
      answerText = fillAnswer.value.trim()
      display = answerText
    } else if (isMulti.value) {
      chosenKey = [...selectedKeys.value].sort().join('')
      display = chosenKey
    } else {
      chosenKey = selectedKey.value
      display = chosenKey
    }
    // 带上实际展示的题目 id：老题/新生成题并存时按这道题判分
    const res = await reviewApi.answer(itemId, chosenKey, answerText, question.value.id)
    result.value = res
    records.value.push({
      itemId,
      name: currentItem.value?.name ?? '',
      correct: res.correct,
      chosen: display,
    })
    phase.value = 'feedback'
  } catch (e) {
    toast.error(errorText(e))
  } finally {
    submitting.value = false
  }
}

/** 换一题：让后端按这个知识点的资料重新生成一道题（题目不是固定的） */
async function changeQuestion() {
  const item = currentItem.value
  if (!item || regenerating.value || phase.value !== 'answering') return
  regenerating.value = true
  try {
    const fresh = await reviewApi.regenerateQuestion(item.id)
    if (currentItem.value?.id === item.id && phase.value === 'answering') {
      question.value = fresh
      selectedKey.value = ''
      selectedKeys.value = []
      fillAnswer.value = ''
      toast.success('已按资料换了一道新题')
    }
  } catch (e) {
    toast.error(errorText(e))
  } finally {
    regenerating.value = false
  }
}

function next() {
  index.value += 1
  if (index.value >= total.value) {
    phase.value = 'finished'
  } else {
    void loadQuestion(index.value)
  }
}

function backToQueue() {
  phase.value = 'idle'
  index.value = 0
  question.value = null
  result.value = null
  selectedKey.value = ''
  selectedKeys.value = []
  fillAnswer.value = ''
  void Promise.all([loadCourses(), reloadQueue()])
}

function optionSelected(key: string) {
  return isMulti.value ? selectedKeys.value.includes(key) : selectedKey.value === key
}

function optionIsCorrect(key: string) {
  return correctKeyList.value.includes(key)
}

const optionClass = (key: string) => {
  if (phase.value === 'answering') return { 'is-picked': optionSelected(key) }
  if (phase.value !== 'feedback' || !result.value) return {}
  if (optionIsCorrect(key)) return { 'is-correct': true }
  if (optionSelected(key)) return { 'is-wrong': true }
  return {}
}

onMounted(() => {
  void loadCourses().then(() => reloadQueue())
})
</script>

<template>
  <div>
    <div class="page-head">
      <div>
        <h1 class="page-head__title">复习</h1>
        <p class="page-head__sub">
          <template v-if="phase === 'finished'">
            本轮结束 · 共 {{ answeredCount }} 题<template v-if="selectedCourse"> · {{ selectedCourse.name }}</template>
          </template>
          <template v-else-if="phase !== 'idle'">
            第 {{ Math.min(index + 1, total) }} / {{ total }} 题<template v-if="selectedCourse"> · {{ selectedCourse.name }}</template>
          </template>
          <template v-else-if="loadingQueue">正在加载复习队列…</template>
          <template v-else>
            <template v-if="selectedCourse">《{{ selectedCourse.name }}》· </template>
            <template v-if="total">{{ total }} 个知识点待复习</template>
            <template v-else>还没有待复习的知识点</template>
          </template>
        </p>
      </div>
      <div class="page-head__actions">
        <template v-if="phase === 'answering' || phase === 'feedback' || phase === 'loading'">
          <button class="btn" @click="backToQueue">退出本轮</button>
        </template>
        <template v-else-if="phase === 'finished'">
          <button class="btn" @click="backToQueue">返回队列</button>
          <button class="btn btn--primary" @click="startReview">再来一轮</button>
        </template>
        <template v-else>
          <RouterLink to="/courses" class="btn">课程管理</RouterLink>
          <RouterLink to="/papers" class="btn">出卷</RouterLink>
          <button
            class="btn"
            :disabled="generating || selectedCourseId == null"
            :title="selectedCourseId == null ? '先在上方选择一门课程' : '让 AI 按这门课程的资料生成新复习题'"
            @click="onGenerate"
          >
            {{ generating ? 'AI 出题中…' : '生成复习题' }}
          </button>
          <button class="btn btn--primary" :disabled="!total" @click="startReview">
            开始复习
          </button>
        </template>
      </div>
    </div>

    <!-- 按课程复习：课程 = 资料组 + 对话组 + 题库 -->
    <div class="course-bar">
      <span class="course-bar__label">按课程复习</span>
      <div class="course-bar__chips">
        <button
          type="button"
          class="cchip"
          :class="{ 'is-active': selectedCourseId == null }"
          :disabled="phase !== 'idle'"
          @click="pickCourse(null)"
        >
          全部课程
        </button>
        <button
          v-for="c in courses"
          :key="c.id"
          type="button"
          class="cchip"
          :class="{ 'is-active': selectedCourseId === c.id }"
          :disabled="phase !== 'idle'"
          @click="pickCourse(c.id)"
        >
          {{ c.name }}<span class="cchip__n">{{ c.itemCount ?? 0 }}</span>
        </button>
      </div>
      <RouterLink to="/courses" class="course-bar__manage">课程管理 →</RouterLink>
    </div>
    <div v-if="!courses.length && phase === 'idle' && !loadingQueue" class="course-tip">
      <AppIcon name="folder" :size="13" />
      <span>
        还没有课程：课程 = 资料组 + 对话组 + 题库。到课程页新建课程并加入资料后，就能按课程 AI 出题与复习。
      </span>
      <RouterLink to="/courses" class="link-btn">去创建课程 →</RouterLink>
    </div>

    <!-- 进度 -->
    <div v-if="phase !== 'idle'" class="progress-block">
      <div class="progress-block__row">
        <span>第 {{ Math.min(index + 1, total) }} / {{ total }} 个知识点</span>
        <span>已完成 {{ answeredCount }} 个 · 独立完成率 {{ independentRate }}%</span>
      </div>
      <div class="pbar"><i :style="{ width: progress + '%' }" /></div>
    </div>

    <div class="cols">
      <section class="card">
        <!-- 队列态 -->
        <div v-if="phase === 'idle'">
          <div v-if="loadingQueue" class="empty empty--lg">
            <div class="spinner" />
            <div class="empty__desc">正在加载复习队列…</div>
          </div>

          <div v-else-if="queueError" class="empty empty--lg">
            <div class="empty__ico"><AppIcon name="alert" :size="24" /></div>
            <div class="empty__title">加载失败</div>
            <div class="empty__desc">{{ queueError }}</div>
            <button class="btn" @click="reloadQueue()">重试</button>
          </div>

          <div v-else-if="!total" class="empty empty--lg">
            <div class="empty__ico"><AppIcon :name="selectedCourse ? 'folder' : 'review'" :size="24" /></div>
            <template v-if="selectedCourse">
              <div class="empty__title">「{{ selectedCourse.name }}」还没有待复习的知识点</div>
              <div class="empty__desc">
                题库是空的：让 AI 根据这门课程的资料生成复习题，再来按课程复习。<br />
                <template v-if="!selectedCourse.docCount">
                  这门课还没有资料，先去课程页把已解析的资料加入资料组。
                </template>
                <template v-else>
                  课程里已有 {{ selectedCourse.docCount }} 份资料，可以让 AI 生成新题。
                </template>
              </div>
              <div class="empty__acts">
                <button
                  class="btn btn--primary"
                  :disabled="generating || !selectedCourse.docCount"
                  @click="onGenerate"
                >
                  {{ generating ? 'AI 出题中…' : '从课程资料生成复习题' }}
                </button>
                <RouterLink :to="'/courses?id=' + selectedCourse.id" class="btn">
                  去课程页管理资料与题库
                </RouterLink>
              </div>
            </template>
            <template v-else>
              <div class="empty__title">还没有待复习的内容</div>
              <div class="empty__desc">
                复习题来自你的课程：先把资料加入课程，再让 AI 按课程资料出题。<br />
                每个知识点会在你快要忘记的时候出现，而不是一次性刷完。
              </div>
              <div class="empty__acts">
                <RouterLink to="/courses" class="btn btn--primary">去课程页创建课程</RouterLink>
                <RouterLink to="/docs" class="btn">去上传资料</RouterLink>
              </div>
            </template>
          </div>

          <div v-else class="queue-list">
            <div v-for="(r, i) in queue" :key="r.id" class="queue-row">
              <span class="queue-row__idx">{{ i + 1 }}</span>
              <div class="queue-row__main">
                <div class="queue-row__name">{{ r.name }}</div>
                <div class="queue-row__meta">
                  <span v-if="r.courseName" class="badge badge--ok">{{ r.courseName }}</span>
                  <span v-else class="badge badge--wait">未归课程</span>
                  <span v-if="r.questionType" class="badge badge--plain">{{ questionTypeLabel(r.questionType) }}</span>
                  <span v-if="r.subject && r.subject !== r.courseName">{{ r.subject }}</span>
                  <span v-if="r.mastery != null">掌握 {{ r.mastery }}%</span>
                  <span>第 {{ r.reviewCount }} 次</span>
                  <span v-if="r.questionReady === false" class="queue-row__pending">首次作答时 AI 现场出题</span>
                </div>
                <div v-if="r.documentTitle" class="queue-row__src">
                  来源：<span>《{{ r.documentTitle }}》</span>
                </div>
              </div>
            </div>
          </div>
        </div>

        <!-- 加载题目 -->
        <div v-else-if="phase === 'loading'" class="empty empty--lg">
          <div class="spinner" />
          <div class="empty__desc">正在出题…</div>
        </div>

        <!-- 答题 / 反馈 -->
        <div v-else-if="phase === 'answering' || phase === 'feedback'" class="quiz">
          <div class="quiz__head">
            <span v-if="currentItem?.courseName" class="badge badge--ok">{{ currentItem?.courseName }}</span>
            <span v-else-if="currentItem?.subject" class="badge badge--wait">{{ currentItem?.subject }}</span>
            <span class="quiz__kp">{{ currentItem?.name }}</span>
            <span class="qtype-badge">{{ qTypeText }}</span>
            <span v-if="currentItem?.documentTitle" class="quiz__src">来源《{{ currentItem.documentTitle }}》</span>
          </div>

          <div class="quiz__stem">{{ question?.stem }}</div>

          <!-- 主观题（简答 / 论述 / 算法）：文本作答，提交后 AI 对照参考答案与评分要点判分 -->
          <div v-if="isSubjective" class="quiz__fill quiz__fill--subj">
            <textarea
              v-model="fillAnswer"
              class="input quiz__fill-input quiz__fill-area"
              rows="5"
              :disabled="phase === 'feedback'"
              :placeholder="subjectivePlaceholder"
            />
            <div class="quiz__fill-hint">
              {{ phase === 'feedback' ? '已由 AI 对照参考答案与评分要点判分（满分 100，≥60 视为答对）' : '主观题：写清要点/步骤即可（支持 Markdown、伪代码），提交后由 AI 对照参考答案与评分要点评分' }}
            </div>
          </div>

          <!-- 填空题：输入答案，按参考答案判定 -->
          <div v-else-if="isFill" class="quiz__fill">
            <input
              v-model="fillAnswer"
              class="input quiz__fill-input"
              :disabled="phase === 'feedback'"
              placeholder="在这里填写答案（填空题）"
              autocomplete="off"
              @keyup.enter="phase === 'answering' && submit()"
            />
            <div class="quiz__fill-hint">
              {{ phase === 'feedback' ? '填空题按参考答案判定（同义写法也算对）' : '填空题：填写最核心的答案即可，按参考答案判定' }}
            </div>
          </div>

          <!-- 单选 / 多选 / 判断：选项作答 -->
          <div v-else class="quiz__options">
            <button
              v-for="o in question?.options ?? []"
              :key="o.key"
              class="opt"
              :class="optionClass(o.key)"
              :disabled="phase === 'feedback'"
              @click="pick(o.key)"
            >
              <span class="opt__key">{{ o.key }}</span>
              <span class="opt__text">{{ o.text }}</span>
              <AppIcon
                v-if="phase === 'feedback' && optionIsCorrect(o.key)"
                name="check"
                :size="14"
                :stroke-width="3"
                class="opt__mark opt__mark--ok"
              />
              <AppIcon
                v-else-if="phase === 'feedback' && optionSelected(o.key) && !optionIsCorrect(o.key)"
                name="x"
                :size="14"
                :stroke-width="3"
                class="opt__mark opt__mark--bad"
              />
            </button>
            <div v-if="isMulti && phase === 'answering'" class="quiz__multi-hint">
              多选题：可选多个选项，全部选对才算答对
            </div>
          </div>

          <div v-if="phase === 'feedback' && result" class="feedback" :class="result.correct ? 'is-ok' : 'is-bad'">
            <div class="feedback__title">
              <AppIcon :name="result.correct ? 'check' : 'alert'" :size="14" :stroke-width="2.6" />
              <template v-if="isSubjective">
                {{ (result.correct ? '答对了' : '未达标') + ' · AI 评分 ' + (result.score ?? 0) + ' 分' }}
              </template>
              <template v-else>
                {{ result.correct ? '答对了' : (isFill ? `答错了，参考答案：${correctAnswerText}` : `答错了，正确答案是 ${correctAnswerText}`) }}
              </template>
            </div>
            <template v-if="isSubjective">
              <template v-if="result.feedback">
                <div class="feedback__label">AI 评语</div>
                <div class="feedback__body md-body" v-html="renderMarkdown(result.feedback)" />
              </template>
              <template v-if="result.referenceAnswer">
                <div class="feedback__label">参考答案</div>
                <div class="feedback__body md-body" v-html="renderMarkdown(result.referenceAnswer)" />
              </template>
              <template v-if="result.explanation">
                <div class="feedback__label">评分要点 / 解析</div>
                <div class="feedback__body md-body" v-html="renderMarkdown(result.explanation)" />
              </template>
            </template>
            <div v-else class="feedback__body md-body" v-html="renderMarkdown(result.explanation)" />
          </div>

          <div class="quiz__actions">
            <template v-if="phase === 'answering'">
              <button
                class="btn btn--ghost"
                :disabled="regenerating || submitting"
                title="让 AI 按这个知识点的资料重新出一道题"
                @click="changeQuestion"
              >
                {{ regenerating ? '出题中…' : '换一题' }}
              </button>
              <button class="btn btn--primary" :disabled="!canSubmit || submitting" @click="submit">
                {{ submitting ? '判定中…' : '提交答案' }}
              </button>
            </template>
            <template v-else>
              <button class="btn btn--primary" @click="next">
                {{ index + 1 >= total ? '完成本轮' : '下一题' }}
              </button>
            </template>
          </div>
        </div>

        <!-- 本轮结束 -->
        <div v-else class="summary">
          <div class="summary__title">本轮复习完成</div>
          <div class="summary__stats">
            <div class="sm">
              <div class="sm__val">{{ answeredCount }}</div>
              <div class="sm__label">作答</div>
            </div>
            <div class="sm">
              <div class="sm__val is-ok">{{ correctCount }}</div>
              <div class="sm__label">答对</div>
            </div>
            <div class="sm">
              <div class="sm__val is-bad">{{ wrongCount }}</div>
              <div class="sm__label">答错</div>
            </div>
            <div class="sm">
              <div class="sm__val">{{ independentRate }}%</div>
              <div class="sm__label">独立完成率</div>
            </div>
          </div>

          <div class="summary__list">
            <div v-for="(r, i) in records" :key="i" class="summary__row">
              <AppIcon
                :name="r.correct ? 'check' : 'x'"
                :size="13"
                :stroke-width="2.8"
                :class="r.correct ? 'ok' : 'bad'"
              />
              <span class="summary__name">{{ r.name }}</span>
              <span class="summary__chosen">{{ r.correct ? '独立答对' : `选了 ${r.chosen}` }}</span>
            </div>
          </div>

          <div class="summary__actions">
            <button class="btn" @click="backToQueue">返回队列</button>
            <button class="btn btn--primary" @click="startReview">再来一轮</button>
          </div>
        </div>
      </section>

      <aside class="col-right">
        <section class="card">
          <div class="block__head"><span class="block__title">本次复习</span></div>
          <div class="mini-stats">
            <div class="mini-stat">
              <div class="mini-stat__val">{{ correctCount }}</div>
              <div class="mini-stat__label">答对</div>
            </div>
            <div class="mini-stat">
              <div class="mini-stat__val">{{ wrongCount }}</div>
              <div class="mini-stat__label">答错</div>
            </div>
            <div class="mini-stat">
              <div class="mini-stat__val">{{ independentRate }}%</div>
              <div class="mini-stat__label">独立完成率</div>
            </div>
          </div>
          <div class="block__foot">
            {{ answeredCount ? `已完成 ${answeredCount} / ${total}` : '结束本轮后会生成一份复习报告' }}
          </div>
        </section>

        <section class="card next-card" :class="{ 'next-card--dup': phase === 'idle' }">
          <div class="block__head">
            <span class="block__title">接下来</span>
            <span class="block__sub">{{ Math.max(0, total - index) }} 个</span>
          </div>
          <div v-if="!total" class="empty empty--sm">
            <div class="empty__desc">队列是空的</div>
          </div>
          <div v-else class="queue">
            <div
              v-for="(r, i) in queue"
              :key="r.id"
              class="queue__item"
              :class="{ 'is-next': i === index && phase !== 'finished', 'is-done': i < index }"
            >
              <span class="queue__idx">{{ i + 1 }}</span>
              <span class="queue__name">{{ r.name }}</span>
              <span v-if="r.subject" class="badge badge--wait">{{ r.subject }}</span>
            </div>
          </div>
        </section>
      </aside>
    </div>
  </div>
</template>

<style scoped lang="scss">
.progress-block {
  margin-bottom: 16px;

  &__row {
    display: flex;
    justify-content: space-between;
    font-size: 11px;
    color: var(--muted);
    margin-bottom: 5px;
  }
}

.pbar {
  height: 6px;
  border-radius: 3px;
  background: var(--sunken);
  overflow: hidden;

  i {
    display: block;
    height: 100%;
    border-radius: 3px;
    background: var(--primary);
    transition: width 0.3s;
  }
}

.cols {
  display: grid;
  grid-template-columns: minmax(0, 1fr) 300px;
  gap: 16px;
  align-items: start;
}

.col-right {
  display: flex;
  flex-direction: column;
  gap: 16px;
}

/* ---------- 队列列表 ---------- */
.queue-list {
  display: flex;
  flex-direction: column;
}

.queue-row {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 11px 14px;
  border-bottom: 1px solid var(--line);

  &:last-child {
    border-bottom: none;
  }

  &__idx {
    width: 18px;
    font-size: 11px;
    color: var(--muted-2);
    flex: 0 0 18px;
  }

  &__main {
    flex: 1;
    min-width: 0;
  }

  &__name {
    font-size: 12.5px;
    font-weight: 550;
    color: var(--text);
  }

  &__meta {
    display: flex;
    align-items: center;
    gap: 8px;
    margin-top: 3px;
    font-size: 10.5px;
    color: var(--muted);
  }
}

/* ---------- 答题 ---------- */
.quiz {
  padding: 24px 30px 26px;

  &__head {
    display: flex;
    align-items: center;
    gap: 8px;
    margin-bottom: 16px;
  }

  &__kp {
    font-size: 11.5px;
    color: var(--muted);
  }

  &__stem {
    font-size: 15px;
    font-weight: 550;
    line-height: 1.85;
    color: var(--text);
    margin-bottom: 20px;
  }

  &__options {
    display: flex;
    flex-direction: column;
    gap: 9px;
  }

  &__actions {
    display: flex;
    justify-content: flex-end;
    margin-top: 20px;
  }
}

.opt {
  display: flex;
  align-items: center;
  gap: 10px;
  width: 100%;
  padding: 11px 14px;
  border: 1px solid var(--line);
  border-radius: 7px;
  background: var(--card);
  text-align: left;
  cursor: pointer;
  font-family: inherit;
  transition: 0.14s;

  &:hover:not(:disabled) {
    border-color: var(--line-2);
    background: var(--hover-bg);
  }

  &:disabled {
    cursor: default;
  }

  &__key {
    width: 20px;
    height: 20px;
    border-radius: 50%;
    background: var(--hover-bg);
    color: var(--text-2);
    font-size: 11px;
    display: grid;
    place-items: center;
    flex: 0 0 20px;
  }

  &__text {
    flex: 1;
    font-size: 13px;
    color: var(--text);
    line-height: 1.65;
    word-break: normal;
  }

  &__mark {
    flex: 0 0 14px;

    &--ok {
      color: var(--green);
    }
    &--bad {
      color: var(--red);
    }
  }

  &.is-picked {
    border-color: var(--primary);
    background: var(--primary-soft);

    .opt__key {
      background: var(--primary);
      color: #fff;
    }
  }

  &.is-correct {
    border-color: var(--green);
    background: var(--green-soft);

    .opt__key {
      background: var(--green);
      color: #fff;
    }
  }

  &.is-wrong {
    border-color: var(--red);
    background: var(--red-soft);

    .opt__key {
      background: var(--red);
      color: #fff;
    }
  }
}

.feedback {
  margin-top: 18px;
  padding: 12px 14px;
  border-radius: 7px;

  &.is-ok {
    background: var(--green-soft);
    border: 1px solid var(--green-soft);

    .feedback__title {
      color: var(--green);
    }
  }

  &.is-bad {
    background: var(--red-soft);
    border: 1px solid var(--red-soft);

    .feedback__title {
      color: var(--red);
    }
  }

  &__title {
    display: flex;
    align-items: center;
    gap: 6px;
    font-size: 12.5px;
    font-weight: 650;
    margin-bottom: 6px;
  }

  &__label {
    margin: 9px 0 3px;
    font-size: 10.5px;
    font-weight: 650;
    color: var(--muted);
    letter-spacing: 0.02em;

    &:first-of-type {
      margin-top: 4px;
    }
  }

  &__body {
    font-size: 12px;
    line-height: 1.85;
    color: var(--text-2);
  }
}

/* ---------- 本轮结束 ---------- */
.summary {
  padding: 26px;

  &__title {
    font-size: 15px;
    font-weight: 680;
    color: var(--text);
    margin-bottom: 18px;
  }

  &__stats {
    display: grid;
    grid-template-columns: repeat(4, 1fr);
    border: 1px solid var(--line);
    border-radius: 8px;
    overflow: hidden;
    margin-bottom: 18px;
  }

  &__list {
    display: flex;
    flex-direction: column;
    margin-bottom: 18px;
  }

  &__row {
    display: flex;
    align-items: center;
    gap: 8px;
    padding: 8px 2px;
    border-bottom: 1px solid var(--line);
    font-size: 12px;

    &:last-child {
      border-bottom: none;
    }

    .ok {
      color: var(--green);
    }
    .bad {
      color: var(--red);
    }
  }

  &__name {
    flex: 1;
    color: var(--text);
    overflow: hidden;
    text-overflow: ellipsis;
    white-space: nowrap;
  }

  &__chosen {
    color: var(--muted);
    font-size: 11px;
  }

  &__actions {
    display: flex;
    gap: 8px;
    justify-content: flex-end;
  }
}

.sm {
  padding: 14px 8px;
  text-align: center;
  border-right: 1px solid var(--line);

  &:last-child {
    border-right: none;
  }

  &__val {
    font-size: 19px;
    font-weight: 700;
    color: var(--text);
    letter-spacing: -0.3px;

    &.is-ok {
      color: var(--green);
    }
    &.is-bad {
      color: var(--red);
    }
  }

  &__label {
    font-size: 10.5px;
    color: var(--muted);
    margin-top: 2px;
  }
}

/* ---------- 右侧 ---------- */
.block__head {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 11px 14px;
  border-bottom: 1px solid var(--line);
}

.block__title {
  font-size: var(--fs-body);
  font-weight: 650;
  color: var(--text);
}

.block__sub {
  font-size: 11.5px;
  color: var(--muted);
  margin-left: auto;
}

.block__foot {
  padding: 10px 14px;
  font-size: 11px;
  color: var(--muted);
  border-top: 1px solid var(--line);
}

.mini-stats {
  display: grid;
  grid-template-columns: repeat(3, 1fr);
}

.mini-stat {
  padding: 14px 8px;
  text-align: center;
  border-right: 1px solid var(--line);

  &:last-child {
    border-right: none;
  }

  &__val {
    font-size: 19px;
    font-weight: 700;
    letter-spacing: -0.4px;
    color: var(--text);
    line-height: 1.1;
  }

  &__label {
    font-size: 10.5px;
    color: var(--muted);
    margin-top: 2px;
  }
}

.queue {
  display: flex;
  flex-direction: column;

  &__item {
    display: flex;
    align-items: center;
    gap: 8px;
    padding: 9px 14px;
    border-bottom: 1px solid var(--line);

    &:last-child {
      border-bottom: none;
    }

    &.is-next {
      background: var(--primary-soft);
    }

    &.is-done {
      opacity: 0.55;
    }
  }

  &__idx {
    width: 16px;
    font-size: 10.5px;
    color: var(--muted-2);
    flex: 0 0 16px;
  }

  &__name {
    flex: 1;
    font-size: 12px;
    color: var(--text);
    overflow: hidden;
    text-overflow: ellipsis;
    white-space: nowrap;
  }
}

.empty--lg {
  padding: 64px 24px;

  .empty__title {
    font-size: 14.5px;
  }

  .empty__desc {
    max-width: 380px;
    line-height: 1.85;
  }
}

.empty--sm {
  padding: 26px 20px;
}

.spinner {
  width: 22px;
  height: 22px;
  border: 2px solid var(--line-2);
  border-top-color: var(--primary);
  border-radius: 50%;
  animation: spin 0.8s linear infinite;
}

@keyframes spin {
  to {
    transform: rotate(360deg);
  }
}

/* 窄屏：两栏（主区 + 300px 侧栏）在手机上会把主区挤成一条竖线，改成单列堆叠 */
@media (max-width: 767.98px) {
  .cols {
    grid-template-columns: minmax(0, 1fr);
    gap: 12px;
  }

  /* idle 时主卡已经是完整队列清单，右栏「接下来」是同一份列表的紧凑版，窄屏不重复展示 */
  .next-card--dup {
    display: none;
  }
}

/* ---------- 按课程复习：课程条 / 来源 / 换一题 ---------- */
.course-bar {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 8px;
  margin-bottom: 12px;
  padding: 10px 12px;
  border: 1px solid var(--line);
  border-radius: var(--r);
  background: var(--card);
}

.course-bar__label {
  flex: 0 0 auto;
  font-size: 11.5px;
  font-weight: 600;
  color: var(--muted);
}

.course-bar__chips {
  flex: 1;
  min-width: 0;
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 6px;
}

.cchip {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  min-height: 30px;
  padding: 0 11px;
  border: 1px solid var(--line);
  border-radius: 999px;
  background: var(--card);
  color: var(--text-2);
  font-size: 12px;
  font-family: inherit;
  cursor: pointer;
  white-space: nowrap;

  &:hover:not(:disabled) {
    border-color: var(--primary-soft2);
  }

  &.is-active {
    border-color: var(--primary);
    background: var(--primary-soft);
    color: var(--primary);
    font-weight: 650;
  }

  &:disabled {
    opacity: 0.6;
    cursor: default;
  }
}

.cchip__n {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  min-width: 18px;
  height: 17px;
  padding: 0 5px;
  border-radius: 9px;
  background: var(--sunken);
  color: var(--muted);
  font-size: 10px;
  font-weight: 500;
}

.cchip.is-active .cchip__n {
  background: var(--card);
  color: var(--primary);
}

.course-bar__manage {
  margin-left: auto;
  font-size: 11.5px;
  color: var(--primary);
  text-decoration: none;
  white-space: nowrap;
}

.course-tip {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 6px;
  margin-bottom: 12px;
  padding: 9px 12px;
  border: 1px dashed var(--line);
  border-radius: var(--r);
  background: var(--sunken);
  font-size: 11.5px;
  line-height: 1.6;
  color: var(--muted);
}

.empty__acts {
  display: flex;
  align-items: center;
  justify-content: center;
  flex-wrap: wrap;
  gap: 8px;
}

.queue-row__src {
  margin-top: 3px;
  font-size: 10.5px;
  color: var(--muted);
  line-height: 1.5;
  overflow-wrap: anywhere;
}

.queue-row__meta {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 4px 8px;
}

.queue-row__pending {
  color: var(--primary);
  font-size: 10.5px;
}

/* 课程/学科/次数这些短标签不要被拆成“操作 / 系统”两行 */
.queue-row__meta > span {
  white-space: nowrap;
}

.queue-row__meta > .queue-row__pending {
  white-space: normal;
}

.quiz__head {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 6px 8px;
  margin-bottom: 10px;

  .badge {
    flex: 0 0 auto;
  }
}

.quiz__kp {
  flex: 1 1 auto;
  min-width: 0;
  font-size: 12.5px;
  font-weight: 650;
  color: var(--text);
  overflow-wrap: anywhere;
}

.quiz__src {
  margin-left: auto;
  font-size: 10.5px;
  color: var(--muted);
  overflow-wrap: anywhere;
  text-align: right;
}

@media (max-width: 767.98px) {
  .course-bar {
    align-items: flex-start;
    padding: 9px 10px;
  }

  .course-bar__chips {
    flex-wrap: wrap;
    width: 100%;
    order: 3;
  }

  .course-bar__manage {
    order: 2;
    margin-left: 0;
  }

  .course-bar__label {
    order: 1;
  }

  .cchip {
    flex: 0 0 auto;
  }

  .quiz__head {
    align-items: flex-start;
  }

  .quiz__src {
    flex: 1 1 100%;
    margin-left: 0;
    text-align: left;
  }

  /* 待出题提示放不下时整行换到下一行，避免贴着右边缘溢出 */
  .queue-row__meta > .queue-row__pending {
    flex: 1 1 100%;
    white-space: normal;
  }
}

/* ---------- 多题型：题型徽标 / 填空输入 / 多选提示 ---------- */
.qtype-badge {
  flex: 0 0 auto;
  display: inline-flex;
  align-items: center;
  height: 18px;
  padding: 0 6px;
  border-radius: 5px;
  background: var(--sunken);
  color: var(--text-2);
  font-size: 10px;
  font-weight: 600;
  white-space: nowrap;
}

.quiz__fill {
  margin: 10px 0 4px;
}

.quiz__fill-input {
  width: 100%;
  height: 44px;
  font-size: 14px;
}

.quiz__fill-hint {
  margin-top: 6px;
  font-size: 10.5px;
  line-height: 1.5;
  color: var(--muted);
}

.quiz__multi-hint {
  margin-top: 2px;
  font-size: 10.5px;
  line-height: 1.5;
  color: var(--muted);
}

/* ---------- 主观题（简答 / 论述 / 算法）：多行作答框 ---------- */
.quiz__fill-area {
  display: block;
  min-height: 118px;
  height: auto;
  padding: 8px 10px;
  line-height: 1.7;
  font-size: 13px;
  font-family: inherit;
  resize: vertical;
  white-space: pre-wrap;
}

.quiz__fill--subj .quiz__fill-hint {
  line-height: 1.65;
}
</style>
