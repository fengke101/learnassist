<script setup lang="ts">
import { computed, onMounted, onUnmounted, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import AppIcon from '@/components/base/AppIcon.vue'
import { courseApi } from '@/api/modules/course'
import { reviewApi } from '@/api/modules/review'
import { useLayoutStore } from '@/stores/layout'
import { errorText, toast } from '@/utils/feedback'
import { formatTime } from '@/utils/doc'
import { BANK_QUESTION_TYPES, questionTypeLabel } from '@/utils/question'
import type { Course, CourseDetail, QuestionType } from '@/types/models'

const route = useRoute()
const router = useRouter()
const layout = useLayoutStore()
onMounted(() => layout.setAiAvailable(false))
onUnmounted(() => layout.setAiAvailable(true))

const courses = ref<Course[]>([])
const loading = ref(true)
const loadError = ref('')
const selectedId = ref<number | null>(null)
const detail = ref<CourseDetail | null>(null)
const loadingDetail = ref(false)

const createName = ref('')
const creating = ref(false)

const genCount = ref(5)
/** 可选题型：单选/多选/判断/填空 + 简答/论述/算法，AI 轮流按这些题型出题 */
const genTypes = ref<QuestionType[]>(BANK_QUESTION_TYPES.map((t) => t.value))
const GEN_TYPE_OPTIONS = BANK_QUESTION_TYPES
const generating = ref(false)

function toggleGenType(t: QuestionType) {
  const at = genTypes.value.indexOf(t)
  if (at >= 0) {
    if (genTypes.value.length <= 1) {
      toast.info('至少保留一种题型')
      return
    }
    genTypes.value.splice(at, 1)
  } else {
    genTypes.value.push(t)
  }
}
const attachDocId = ref<number | ''>('')
const attachConvId = ref<number | ''>('')
const attaching = ref(false)
const busyItemId = ref<number | null>(null)

const candDocs = computed(() => detail.value?.candidates?.documents ?? [])
const candConvs = computed(() => detail.value?.candidates?.conversations ?? [])

function parseQueryId(): number | null {
  const raw = route.query.id
  const n = raw ? Number(raw) : NaN
  return Number.isFinite(n) && n > 0 ? n : null
}

async function loadDetail(id: number, silent = false) {
  if (!silent) loadingDetail.value = true
  try {
    const d = await courseApi.detail(id)
    if (selectedId.value === id) detail.value = d
  } catch (e) {
    if (!silent) toast.error(errorText(e))
  } finally {
    if (!silent) loadingDetail.value = false
  }
}

async function loadCourses(preferId?: number | null) {
  loading.value = true
  loadError.value = ''
  try {
    courses.value = await courseApi.list()
    const want = preferId !== undefined ? preferId : selectedId.value
    if (want != null && courses.value.some((c) => c.id === want)) {
      selectedId.value = want
    } else if (selectedId.value == null || !courses.value.some((c) => c.id === selectedId.value)) {
      selectedId.value = courses.value[0]?.id ?? null
    }
    if (selectedId.value != null) {
      await loadDetail(selectedId.value, true)
    } else {
      detail.value = null
    }
  } catch (e) {
    loadError.value = errorText(e)
    courses.value = []
    detail.value = null
  } finally {
    loading.value = false
  }
}

async function selectCourse(id: number) {
  if (selectedId.value === id && detail.value) return
  selectedId.value = id
  detail.value = null
  attachDocId.value = ''
  attachConvId.value = ''
  void router.replace({ path: '/courses', query: { id: String(id) } })
  await loadDetail(id)
}

async function onCreate() {
  const name = createName.value.trim()
  if (!name) {
    toast.info('先填课程名称，如「操作系统」')
    return
  }
  creating.value = true
  try {
    const d = await courseApi.create(name)
    createName.value = ''
    toast.success('课程「' + d.name + '」已创建，接着把资料和对话加进来')
    selectedId.value = d.id
    await loadCourses(d.id)
    void router.replace({ path: '/courses', query: { id: String(d.id) } })
  } catch (e) {
    toast.error(errorText(e))
  } finally {
    creating.value = false
  }
}

async function onRename() {
  const d = detail.value
  if (!d) return
  const name = window.prompt('新的课程名称', d.name)?.trim()
  if (!name || name === d.name) return
  try {
    detail.value = await courseApi.update(d.id, { name })
    await loadCourses(d.id)
    toast.success('课程已重命名')
  } catch (e) {
    toast.error(errorText(e))
  }
}

async function onRemoveCourse() {
  const d = detail.value
  if (!d) return
  if (!window.confirm('确定删除课程「' + d.name + '」？资料、对话与题库不会删除，会转为“未归课程”。')) return
  try {
    await courseApi.remove(d.id)
    toast.success('课程已删除（资料/对话/题库已转为未归课程）')
    selectedId.value = null
    detail.value = null
    await loadCourses(null)
    void router.replace({ path: '/courses' })
  } catch (e) {
    toast.error(errorText(e))
  }
}

async function onAttachDoc() {
  const d = detail.value
  if (!d || attachDocId.value === '') {
    toast.info('先选一份要加入的资料')
    return
  }
  attaching.value = true
  try {
    await courseApi.attachDocument(d.id, Number(attachDocId.value))
    attachDocId.value = ''
    toast.success('资料已加入课程资料组')
    await loadCourses(d.id)
  } catch (e) {
    toast.error(errorText(e))
  } finally {
    attaching.value = false
  }
}

async function onDetachDoc(docId: number) {
  const d = detail.value
  if (!d) return
  try {
    await courseApi.detachDocument(d.id, docId)
    toast.success('资料已移出课程（它的复习项转为未归课程）')
    await loadCourses(d.id)
  } catch (e) {
    toast.error(errorText(e))
  }
}

async function onAttachConv() {
  const d = detail.value
  if (!d || attachConvId.value === '') {
    toast.info('先选一段要加入的对话')
    return
  }
  attaching.value = true
  try {
    await courseApi.attachConversation(d.id, Number(attachConvId.value))
    attachConvId.value = ''
    toast.success('对话已加入课程对话组')
    await loadCourses(d.id)
  } catch (e) {
    toast.error(errorText(e))
  } finally {
    attaching.value = false
  }
}

async function onDetachConv(convId: number) {
  const d = detail.value
  if (!d) return
  try {
    await courseApi.detachConversation(d.id, convId)
    toast.success('对话已移出课程')
    await loadCourses(d.id)
  } catch (e) {
    toast.error(errorText(e))
  }
}

async function onGenerate() {
  const d = detail.value
  if (!d) return
  if (!d.documents.length) {
    toast.info('先把已解析的资料加入课程资料组，再生成复习题')
    return
  }
  generating.value = true
  try {
    const res = await reviewApi.generate(d.id, genCount.value, genTypes.value)
    const typeText = (res.types ?? genTypes.value).map((t) => questionTypeLabel(t)).join('/')
    const docText = res.sourceDocCount ? `从 ${res.sourceDocCount} 份资料` : '从课程资料'
    toast.success(
      `已${docText}生成 ${res.generated} 道新题（${typeText}），写入「${res.courseName}」题库` +
        (res.failed ? `（${res.failed} 道生成失败）` : ''),
    )
    await loadCourses(d.id)
  } catch (e) {
    toast.error(errorText(e))
  } finally {
    generating.value = false
  }
}

async function onRemoveItem(itemId: number) {
  if (!window.confirm('确定把这个知识点及题目移出课程题库？（作答记录中的对应题目也会删除）')) return
  busyItemId.value = itemId
  try {
    await reviewApi.removeItem(itemId)
    toast.success('已移出题库')
    if (detail.value) await loadCourses(detail.value.id)
  } catch (e) {
    toast.error(errorText(e))
  } finally {
    busyItemId.value = null
  }
}

function goReview() {
  if (!detail.value) return
  void router.push({ path: '/review', query: { course: String(detail.value.id) } })
}

onMounted(() => {
  void loadCourses(parseQueryId())
})
</script>

<template>
  <div class="courses">
    <div class="page-head">
      <div>
        <h1 class="page-head__title">课程</h1>
        <p class="page-head__sub">课程 = 资料组 + 对话组 + 题库；按课程复习，题目由 AI 根据课程资料生成</p>
      </div>
      <div class="page-head__actions">
        <RouterLink to="/papers" class="btn">
          <AppIcon name="card" :size="13" />出卷
        </RouterLink>
        <RouterLink to="/review" class="btn">
          <AppIcon name="review" :size="13" />去复习
        </RouterLink>
      </div>
    </div>

    <div class="course-layout">
      <aside class="card course-side">
        <div class="block__head">
          <span class="block__title">我的课程</span>
          <span class="block__sub">{{ courses.length }} 门</span>
        </div>
        <div class="cnew">
          <input
            v-model="createName"
            class="input"
            maxlength="60"
            placeholder="新课程名称，如：操作系统"
            @keyup.enter="onCreate"
          />
          <button class="btn btn--sm btn--primary" :disabled="creating || !createName.trim()" @click="onCreate">
            {{ creating ? '创建中…' : '新建课程' }}
          </button>
        </div>

        <div v-if="loading" class="cside-empty">正在加载课程…</div>
        <div v-else-if="loadError" class="cside-empty">
          <span>{{ loadError }}</span>
          <button class="btn btn--sm" @click="loadCourses()">重试</button>
        </div>
        <div v-else-if="!courses.length" class="cside-empty">
          还没有课程。先新建一门，再把资料和对话加进来。
        </div>
        <div v-else class="clist">
          <button
            v-for="c in courses"
            :key="c.id"
            type="button"
            class="citem"
            :class="{ 'is-active': c.id === selectedId }"
            @click="selectCourse(c.id)"
          >
            <span class="citem__top">
              <span class="citem__name">{{ c.name }}</span>
              <span class="citem__dot" :style="{ background: c.color || 'var(--primary)' }" />
            </span>
            <span class="citem__meta">资料 {{ c.docCount }} · 对话 {{ c.conversationCount ?? 0 }} · 题库 {{ c.itemCount ?? 0 }}</span>
            <span v-if="(c.dueCount ?? 0) > 0" class="citem__due">待复习 {{ c.dueCount }}</span>
          </button>
        </div>
      </aside>

      <section class="course-main">
        <div v-if="!selectedId" class="card empty empty--lg">
          <div class="empty__ico"><AppIcon name="folder" :size="24" /></div>
          <div class="empty__title">选一门课程开始</div>
          <div class="empty__desc">
            左边可以新建课程；课程里的资料组是出题来源，对话组记录相关的问答，题库是 AI 生成的复习题。
          </div>
        </div>

        <div v-else-if="loadingDetail && !detail" class="card empty empty--lg">
          <div class="spinner" />
          <div class="empty__desc">正在加载课程…</div>
        </div>

        <template v-else-if="detail">
          <div class="card chead">
            <div class="chead__main">
              <div class="chead__title">{{ detail.name }}</div>
              <div class="chead__stats">
                <span><b>{{ detail.docCount }}</b> 资料</span>
                <span><b>{{ detail.conversationCount ?? 0 }}</b> 对话</span>
                <span><b>{{ detail.itemCount ?? 0 }}</b> 题库</span>
                <span><b>{{ detail.masteryAvg ?? 0 }}%</b> 平均掌握度</span>
                <span v-if="detail.createdAt">创建于 {{ formatTime(detail.createdAt) }}</span>
              </div>
            </div>
            <div class="chead__actions">
              <button class="btn btn--primary btn--sm" @click="goReview">
                <AppIcon name="review" :size="12" />按这门课复习
              </button>
              <RouterLink :to="'/papers?course=' + detail.id" class="btn btn--sm">出卷</RouterLink>
              <button class="btn btn--sm" @click="onRename">重命名</button>
              <button class="btn btn--sm btn--ghost" @click="onRemoveCourse">删除课程</button>
            </div>
          </div>

          <div class="card block">
            <div class="block__head">
              <span class="block__title">资料组</span>
              <span class="block__sub">{{ detail.documents.length }} 份 · 解析完成的资料是 AI 出题来源</span>
            </div>
            <div class="cadd">
              <select v-model="attachDocId" class="input">
                <option value="">从资料库选择文档加入课程…</option>
                <option v-for="d in candDocs" :key="d.id" :value="d.id">
                  {{ d.title }}（{{
                    d.status === 'READY' ? '已解析' : d.status === 'FAILED' ? '解析失败' : '解析中'
                  }}{{ d.courseId ? ' · 已在其他课程' : '' }}）
                </option>
              </select>
              <button class="btn btn--sm" :disabled="attaching || attachDocId === '' || !candDocs.length" @click="onAttachDoc">
                加入资料组
              </button>
            </div>
            <div v-if="!detail.documents.length" class="cempty">
              还没有资料。把资料加入这里后，才能按课程生成复习题与复习。
              <RouterLink to="/docs" class="link-btn">去文档库上传 →</RouterLink>
            </div>
            <div v-else class="crow-list">
              <div v-for="doc in detail.documents" :key="doc.id" class="crow">
                <div class="crow__main">
                  <RouterLink :to="'/docs/' + doc.id" class="crow__name">{{ doc.title }}</RouterLink>
                  <div class="crow__meta">
                    <span class="badge" :class="doc.status === 'READY' ? 'badge--ok' : 'badge--wait'">
                      {{ doc.status === 'READY' ? '已解析' : doc.status === 'FAILED' ? '解析失败' : '解析中' }}
                    </span>
                    <span v-if="doc.docType">{{ doc.docType }}</span>
                    <span v-if="doc.chunkCount">{{ doc.chunkCount }} 个知识块</span>
                  </div>
                </div>
                <button class="crow__del" title="移出课程资料组" @click="onDetachDoc(doc.id)">
                  <AppIcon name="x" :size="12" />
                </button>
              </div>
            </div>
          </div>

          <div class="card block">
            <div class="block__head">
              <span class="block__title">对话组</span>
              <span class="block__sub">{{ detail.conversations.length }} 段 · 与这门课相关的对话</span>
            </div>
            <div class="cadd">
              <select v-model="attachConvId" class="input">
                <option value="">选择一段对话加入课程…</option>
                <option v-for="c in candConvs" :key="c.id" :value="c.id">
                  {{ c.title }}（{{ c.messageCount ?? 0 }} 条消息）
                </option>
              </select>
              <button class="btn btn--sm" :disabled="attaching || attachConvId === '' || !candConvs.length" @click="onAttachConv">
                加入对话组
              </button>
            </div>
            <div v-if="!detail.conversations.length" class="cempty">
              还没有对话。可以把在「对话」里围绕这门课资料问过的对话加进来。
            </div>
            <div v-else class="crow-list">
              <div v-for="c in detail.conversations" :key="c.id" class="crow">
                <div class="crow__main">
                  <span class="crow__name">{{ c.title }}</span>
                  <div class="crow__meta">
                    <span>{{ c.messageCount ?? 0 }} 条消息</span>
                    <span v-if="c.sourceDocTitle">基于《{{ c.sourceDocTitle }}》</span>
                    <span v-if="c.updatedAt">{{ formatTime(c.updatedAt) }}</span>
                  </div>
                </div>
                <button class="crow__del" title="移出课程对话组" @click="onDetachConv(c.id)">
                  <AppIcon name="x" :size="12" />
                </button>
              </div>
            </div>
          </div>

          <div class="card block">
            <div class="block__head">
              <span class="block__title">题库 · 复习题</span>
              <span class="block__sub">{{ detail.reviewItems.length }} 个知识点 · {{ detail.questionReadyCount ?? 0 }} 个已有 AI 生成题</span>
            </div>
            <div class="cgen">
              <div class="cgen__main">
                <span class="cgen__hint">
                  AI 会在课程的各份资料间公平轮流挑还没出过题的知识块现场出题（题目不是固定的，作答时还能「换一题」）；支持单选 / 多选 / 判断 / 填空 + 简答 / 论述 / 算法（主观题由 AI 判分）。
                </span>
                <div class="cgen__types">
                  <span class="cgen__types-label">题型</span>
                  <button
                    v-for="t in GEN_TYPE_OPTIONS"
                    :key="t.value"
                    type="button"
                    class="ctype"
                    :class="{ 'is-on': genTypes.includes(t.value) }"
                    :title="t.hint"
                    @click="toggleGenType(t.value)"
                  >
                    {{ t.label }}
                  </button>
                </div>
              </div>
              <div class="cgen__ops">
                <select v-model.number="genCount" class="input cgen__count">
                  <option :value="2">2 道</option>
                  <option :value="3">3 道</option>
                  <option :value="5">5 道</option>
                  <option :value="7">7 道</option>
                </select>
                <button class="btn btn--primary btn--sm" :disabled="generating || !detail.documents.length" @click="onGenerate">
                  {{ generating ? 'AI 出题中…' : '生成复习题' }}
                </button>
              </div>
            </div>
            <div v-if="!detail.documents.length" class="cempty">先把已解析的资料加入资料组，才能按资料 AI 出题。</div>
            <div v-else-if="loadingDetail" class="cempty">正在刷新题库…</div>
            <div v-else-if="!detail.reviewItems.length" class="cempty">
              题库还是空的。点上方「生成复习题」，AI 会按课程资料出题并加入这里。
            </div>
            <div v-else class="crow-list">
              <div v-for="it in detail.reviewItems" :key="it.id" class="crow">
                <div class="crow__main">
                  <span class="crow__name">{{ it.name }}</span>
                  <div class="crow__meta">
                    <span class="badge" :class="it.questionReady ? 'badge--ok' : 'badge--wait'">
                      {{ it.questionReady ? '已生成题' : '待首次出题' }}
                    </span>
                    <span v-if="it.questionType" class="badge badge--plain">{{ questionTypeLabel(it.questionType) }}</span>
                    <span>掌握 {{ it.mastery ?? 0 }}%</span>
                    <span>已复习 {{ it.reviewCount ?? 0 }} 次</span>
                    <span v-if="it.documentTitle">来源《{{ it.documentTitle }}》</span>
                  </div>
                </div>
                <button
                  class="crow__del"
                  :disabled="busyItemId === it.id"
                  title="从题库移除这个知识点"
                  @click="onRemoveItem(it.id)"
                >
                  <AppIcon name="x" :size="12" />
                </button>
              </div>
            </div>
          </div>
        </template>
      </section>
    </div>
  </div>
</template>

<style scoped lang="scss">
.course-layout {
  display: grid;
  grid-template-columns: 270px minmax(0, 1fr);
  gap: 16px;
  align-items: start;
}

.course-side {
  padding: 14px;
}

.course-main {
  min-width: 0;
}

.block {
  padding: 14px 16px;
  margin-top: 12px;
}

.block__head {
  display: flex;
  align-items: baseline;
  flex-wrap: wrap;
  gap: 4px 8px;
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

.cnew {
  display: flex;
  gap: 6px;
  margin-bottom: 10px;

  .input {
    flex: 1;
    min-width: 0;
  }

  .btn {
    flex: 0 0 auto;
  }
}

.clist {
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.citem {
  display: flex;
  flex-direction: column;
  gap: 3px;
  padding: 9px 10px;
  border: 1px solid var(--line);
  border-radius: 10px;
  background: var(--card);
  color: var(--text);
  font-family: inherit;
  text-align: left;
  cursor: pointer;

  &:hover {
    border-color: var(--line-2);
  }

  &.is-active {
    border-color: var(--primary);
    background: var(--primary-soft);
  }
}

.citem__top {
  display: flex;
  align-items: center;
  gap: 6px;
  width: 100%;
}

.citem__name {
  flex: 1;
  min-width: 0;
  font-size: 13px;
  font-weight: 650;
  overflow-wrap: anywhere;
}

.citem__dot {
  flex: 0 0 auto;
  width: 8px;
  height: 8px;
  border-radius: 50%;
}

.citem__meta {
  font-size: 11px;
  color: var(--muted);
}

.citem__due {
  font-size: 10.5px;
  font-weight: 600;
  color: var(--primary);
}

.cside-empty {
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  gap: 8px;
  padding: 12px 2px;
  font-size: 12px;
  line-height: 1.65;
  color: var(--muted);
}

.chead {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  flex-wrap: wrap;
  gap: 10px;
  padding: 14px 16px;
}

.chead__main {
  min-width: 0;
}

.chead__title {
  font-size: 17px;
  font-weight: 750;
  color: var(--text);
  overflow-wrap: anywhere;
}

.chead__stats {
  display: flex;
  flex-wrap: wrap;
  gap: 4px 14px;
  margin-top: 6px;
  font-size: 11.5px;
  color: var(--muted);

  b {
    color: var(--text);
  }
}

.chead__actions {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
}

.cadd {
  display: flex;
  gap: 8px;
  margin-bottom: 10px;

  .input {
    flex: 1;
    min-width: 0;
  }

  .btn {
    flex: 0 0 auto;
  }
}

.cempty {
  padding: 10px 2px;
  font-size: 12px;
  line-height: 1.7;
  color: var(--muted);
}

.crow-list {
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.crow {
  display: flex;
  align-items: flex-start;
  gap: 8px;
  padding: 9px 10px;
  border: 1px solid var(--line);
  border-radius: 10px;
  background: var(--card);
}

.crow__main {
  flex: 1;
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.crow__name {
  font-size: 12.5px;
  font-weight: 600;
  color: var(--text);
  overflow-wrap: anywhere;
  text-decoration: none;
}

.crow__meta {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 4px 8px;
  font-size: 11px;
  color: var(--muted);
}

.crow__del {
  flex: 0 0 auto;
  width: 28px;
  height: 28px;
  display: grid;
  place-items: center;
  border: 1px solid var(--line);
  border-radius: 8px;
  background: transparent;
  color: var(--muted);
  cursor: pointer;

  &:hover {
    color: var(--red);
    border-color: var(--red);
  }

  &:disabled {
    opacity: 0.5;
    cursor: default;
  }
}

.cgen {
  display: flex;
  align-items: center;
  justify-content: space-between;
  flex-wrap: wrap;
  gap: 10px;
  padding: 10px;
  margin-bottom: 10px;
  border: 1px dashed var(--line);
  border-radius: 10px;
  background: var(--sunken);
}

.cgen__main {
  flex: 1;
  min-width: 180px;
}

.cgen__hint {
  font-size: 11.5px;
  line-height: 1.6;
  color: var(--muted);
}

.cgen__ops {
  display: flex;
  align-items: center;
  gap: 6px;
  flex: 0 0 auto;
}

.cgen__count {
  width: 84px;
  height: 32px;
}

@media (max-width: 767.98px) {
  .course-layout {
    grid-template-columns: 1fr;
  }

  .clist {
    flex-direction: row;
    overflow-x: auto;
    padding-bottom: 2px;
  }

  .citem {
    flex: 0 0 auto;
    min-width: 156px;
    max-width: 220px;
  }

  .cadd {
    flex-wrap: wrap;

    .input {
      flex: 1 1 100%;
    }

    .btn {
      flex: 1 1 auto;
      justify-content: center;
    }
  }

  .chead__actions {
    width: 100%;

    .btn {
      flex: 1 1 auto;
      justify-content: center;
    }
  }

  .cgen__ops {
    width: 100%;

    .btn {
      flex: 1;
      justify-content: center;
    }
  }
}

/* ---------- 题库生成：题型多选 chips ---------- */
.cgen__types {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 6px;
  margin-top: 8px;
}

.cgen__types-label {
  font-size: 11px;
  color: var(--muted);
}

.ctype {
  display: inline-flex;
  align-items: center;
  min-height: 30px;
  padding: 0 12px;
  border: 1px solid var(--line);
  border-radius: 999px;
  background: var(--card);
  color: var(--text-2);
  font-size: 12px;
  font-family: inherit;
  cursor: pointer;

  &.is-on {
    border-color: var(--primary);
    background: var(--primary-soft);
    color: var(--primary);
    font-weight: 650;
  }
}
</style>
