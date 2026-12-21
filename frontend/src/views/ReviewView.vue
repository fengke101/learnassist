<script setup lang="ts">
import { computed, onMounted, onUnmounted, ref } from 'vue'
import AppIcon from '@/components/base/AppIcon.vue'
import { reviewApi } from '@/api/modules/review'
import { useAsync } from '@/composables/useAsync'
import { useLayoutStore } from '@/stores/layout'
import { errorText, toast } from '@/utils/feedback'
import type { AnswerResult, ReviewItem, ReviewQuestion } from '@/types/models'

const layout = useLayoutStore()

// 答题需要专注，横向上不需要再挂一个 AI 面板
onMounted(() => layout.setAiAvailable(false))
onUnmounted(() => layout.setAiAvailable(true))

/* ---------------- 队列 ---------------- */
const {
  data: queue,
  loading: loadingQueue,
  error: queueError,
  reload: reloadQueue,
} = useAsync<ReviewItem[]>(() => reviewApi.queue('mastery'), [])

/* ---------------- 答题流程 ---------------- */
type Phase = 'idle' | 'loading' | 'answering' | 'feedback' | 'finished'

const phase = ref<Phase>('idle')
const index = ref(0)
const question = ref<ReviewQuestion | null>(null)
const selectedKey = ref('')
const result = ref<AnswerResult | null>(null)
const submitting = ref(false)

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
  selectedKey.value = key
}

async function submit() {
  if (!question.value || !selectedKey.value || submitting.value) return
  submitting.value = true
  try {
    const res = await reviewApi.answer(question.value.itemId, selectedKey.value)
    result.value = res
    records.value.push({
      itemId: question.value.itemId,
      name: currentItem.value?.name ?? '',
      correct: res.correct,
      chosen: selectedKey.value,
    })
    phase.value = 'feedback'
  } catch (e) {
    toast.error(errorText(e))
  } finally {
    submitting.value = false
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

/** 跳过当前题：不计入作答记录 */
function skipCurrent() {
  if (phase.value === 'idle' || phase.value === 'finished') return
  index.value += 1
  if (index.value >= total.value) phase.value = 'finished'
  else void loadQuestion(index.value)
}

function backToQueue() {
  phase.value = 'idle'
  question.value = null
  result.value = null
  selectedKey.value = ''
  void reloadQueue()
}

const optionClass = (key: string) => {
  if (phase.value === 'answering') return { 'is-picked': selectedKey.value === key }
  if (phase.value !== 'feedback' || !result.value) return {}
  if (key === result.value.correctKey) return { 'is-correct': true }
  if (key === selectedKey.value) return { 'is-wrong': true }
  return {}
}
</script>

<template>
  <div>
    <div class="page-head">
      <div>
        <h1 class="page-head__title">复习</h1>
        <p class="page-head__sub">
          <template v-if="phase === 'finished'">
            本轮结束 · 共 {{ answeredCount }} 题
          </template>
          <template v-else-if="phase !== 'idle'">
            第 {{ Math.min(index + 1, total) }} / {{ total }} 题
          </template>
          <template v-else-if="loadingQueue">正在加载复习队列…</template>
          <template v-else-if="total">{{ total }} 个知识点待复习</template>
          <template v-else>今天没有待复习的知识点</template>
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
          <button class="btn" :disabled="!total" @click="skipCurrent">跳过</button>
          <button class="btn btn--primary" :disabled="!total" @click="startReview">
            开始复习
          </button>
        </template>
      </div>
    </div>

    <!-- 进度 -->
    <div v-if="phase !== 'idle'" class="progress-block">
      <div class="progress-block__row">
        <span>第 {{ Math.min(index, total) }} / {{ total }} 个知识点</span>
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
            <div class="empty__ico"><AppIcon name="review" :size="24" /></div>
            <div class="empty__title">还没有待复习的内容</div>
            <div class="empty__desc">
              学完一份资料后，系统会按间隔重复给你排复习计划。<br />
              每个知识点会在你快要忘记的时候出现，而不是一次性刷完。
            </div>
            <RouterLink to="/docs" class="btn btn--primary">去上传资料</RouterLink>
          </div>

          <div v-else class="queue-list">
            <div v-for="(r, i) in queue" :key="r.id" class="queue-row">
              <span class="queue-row__idx">{{ i + 1 }}</span>
              <div class="queue-row__main">
                <div class="queue-row__name">{{ r.name }}</div>
                <div class="queue-row__meta">
                  <span v-if="r.subject" class="badge badge--wait">{{ r.subject }}</span>
                  <span v-if="r.mastery != null">掌握 {{ r.mastery }}%</span>
                  <span>第 {{ r.reviewCount }} 次</span>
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
            <span v-if="currentItem?.subject" class="badge badge--wait">{{ currentItem?.subject }}</span>
            <span class="quiz__kp">{{ currentItem?.name }}</span>
          </div>

          <div class="quiz__stem">{{ question?.stem }}</div>

          <div class="quiz__options">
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
                v-if="phase === 'feedback' && result && o.key === result.correctKey"
                name="check"
                :size="14"
                :stroke-width="3"
                class="opt__mark opt__mark--ok"
              />
              <AppIcon
                v-else-if="phase === 'feedback' && result && o.key === selectedKey && !result.correct"
                name="x"
                :size="14"
                :stroke-width="3"
                class="opt__mark opt__mark--bad"
              />
            </button>
          </div>

          <div v-if="phase === 'feedback' && result" class="feedback" :class="result.correct ? 'is-ok' : 'is-bad'">
            <div class="feedback__title">
              <AppIcon :name="result.correct ? 'check' : 'alert'" :size="14" :stroke-width="2.6" />
              {{ result.correct ? '答对了' : `答错了，正确答案是 ${result.correctKey}` }}
            </div>
            <div class="feedback__body">{{ result.explanation }}</div>
          </div>

          <div class="quiz__actions">
            <template v-if="phase === 'answering'">
              <button class="btn btn--primary" :disabled="!selectedKey || submitting" @click="submit">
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
</style>
