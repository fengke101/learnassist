<script setup lang="ts">
import { computed, onMounted, ref, watch } from 'vue'
import { useRouter } from 'vue-router'
import AppIcon from '@/components/base/AppIcon.vue'
import { healthApi } from '@/api/modules/health'
import { statsApi } from '@/api/modules/stats'
import { documentApi } from '@/api/modules/document'
import { reviewApi } from '@/api/modules/review'
import { useAsync } from '@/composables/useAsync'
import { useAuthStore } from '@/stores/auth'
import { docIcon, docKind, docMeta, formatTime, statusClass, statusText } from '@/utils/doc'
import { errorText, toast } from '@/utils/feedback'
import type { DocumentItem, OverviewStats, ReviewItem, ReviewSortKey } from '@/types/models'

const router = useRouter()
const auth = useAuthStore()
const backendOk = ref<boolean | null>(null)

/** 按时段给问候语，比写死"下午好"自然 */
const greeting = computed(() => {
  const h = new Date().getHours()
  if (h < 6) return '夜深了'
  if (h < 11) return '早上好'
  if (h < 13) return '中午好'
  if (h < 18) return '下午好'
  return '晚上好'
})

const { data: overview, loading: loadingOverview } = useAsync<OverviewStats>(
  () => statsApi.overview(),
  { newDocsThisWeek: 0, totalChats: 0, independentRate: 0 },
)

const {
  data: docPage,
  loading: loadingDocs,
  error: docsError,
  reload: reloadDocs,
} = useAsync(() => documentApi.list({ size: 6 }), {
  records: [] as DocumentItem[],
  total: 0,
  page: 1,
  size: 6,
})

const reviewSort = ref<ReviewSortKey>('mastery')
const {
  data: reviews,
  loading: loadingReviews,
  error: reviewsError,
  reload: reloadReviews,
} = useAsync<ReviewItem[]>(() => reviewApi.queue(reviewSort.value), [])

watch(reviewSort, () => {
  void reloadReviews()
})

const SORT_OPTIONS: { key: ReviewSortKey; label: string }[] = [
  { key: 'mastery', label: '按掌握度' },
  { key: 'interval', label: '按间隔' },
  { key: 'subject', label: '按学科' },
]

const statCards = computed(() => [
  {
    icon: 'docs',
    cls: 'doc',
    value: String(overview.value.newDocsThisWeek),
    unit: '',
    label: '本周新增资料',
    trend: overview.value.newDocsTrend ?? '',
    to: '/docs',
  },
  {
    icon: 'chat',
    cls: 'chat',
    value: String(overview.value.totalChats),
    unit: '',
    label: '累计问答',
    trend: overview.value.chatsTrend ?? '',
    to: '/chat',
  },
  {
    icon: 'check',
    cls: 'ok',
    value: String(overview.value.independentRate),
    unit: '%',
    label: '独立完成率',
    trend: overview.value.rateTrend ?? '',
    to: '/stats',
  },
])

const retryingId = ref<number | null>(null)

async function onRetry(d: DocumentItem) {
  if (retryingId.value != null) return
  retryingId.value = d.id
  try {
    await documentApi.retry(d.id)
    toast.success('已提交重新解析')
    await reloadDocs()
  } catch (e) {
    toast.error(errorText(e))
  } finally {
    retryingId.value = null
  }
}

function startLearning() {
  if (reviews.value.length) router.push('/review')
  else router.push('/docs')
}

function openDoc(d: DocumentItem) {
  router.push({ path: '/docs', query: { doc: String(d.id) } })
}

function openReview(r: ReviewItem) {
  router.push({ path: '/review', query: { item: String(r.id) } })
}

onMounted(async () => {
  try {
    const info = await healthApi.check()
    backendOk.value = info.status === 'UP'
  } catch {
    backendOk.value = false
  }
})
</script>

<template>
  <div class="home">
    <header class="home__head">
      <div>
        <h1 class="home__title">{{ greeting }}，{{ auth.displayName }}</h1>
        <p class="home__sub">
          共 {{ docPage.total }} 份资料 · {{ reviews.length }} 个知识点待复习
        </p>
      </div>
      <div class="home__head-right">
        <span class="conn" :class="backendOk === false ? 'is-bad' : backendOk ? 'is-ok' : ''">
          <i />
          {{ backendOk === null ? '检测中' : backendOk ? '后端已连接' : '后端未连接' }}
        </span>
        <button class="btn btn--primary" @click="startLearning">
          <AppIcon name="send" :size="13" />
          开始学习
        </button>
      </div>
    </header>

    <section class="stats">
      <RouterLink v-for="s in statCards" :key="s.label" :to="s.to" class="stat">
        <div class="stat__ico" :class="'stat__ico--' + s.cls">
          <AppIcon :name="s.icon" :size="15" />
        </div>
        <div class="stat__main">
          <div class="stat__val" :class="{ 'is-skeleton': loadingOverview }">
            {{ loadingOverview ? '—' : s.value }}<span v-if="s.unit">{{ s.unit }}</span>
          </div>
          <div class="stat__label">{{ s.label }}</div>
        </div>
        <div v-if="s.trend && !loadingOverview" class="stat__trend">{{ s.trend }}</div>
      </RouterLink>
    </section>

    <section class="card">
      <div class="card__head">
        <span class="card__title">最近资料</span>
        <span class="card__sub">共 {{ docPage.total }} 份</span>
        <RouterLink to="/docs" class="card__link">查看全部 →</RouterLink>
      </div>

      <div v-if="loadingDocs" class="rows">
        <div v-for="i in 4" :key="i" class="row row--skeleton">
          <div class="sk sk--ico" />
          <div class="sk-lines">
            <div class="sk sk--line" />
            <div class="sk sk--line sk--short" />
          </div>
        </div>
      </div>

      <div v-else-if="docsError" class="state">
        <span>{{ docsError }}</span>
        <button class="btn btn--sm" @click="reloadDocs()">重试</button>
      </div>

      <div v-else-if="!docPage.records.length" class="state">
        <span>还没有任何资料</span>
        <RouterLink to="/docs" class="btn btn--sm btn--primary">上传第一份</RouterLink>
      </div>

      <div v-else class="rows">
        <div v-for="d in docPage.records" :key="d.id" class="row" @click="openDoc(d)">
          <div class="row__ico" :class="'row__ico--' + docKind(d.type)">
            <AppIcon :name="docIcon(d.type)" :size="15" />
          </div>
          <div class="row__main">
            <div class="row__name">{{ d.title }}</div>
            <div class="row__meta">
              <span>{{ docMeta(d) }}</span>
              <span>{{ formatTime(d.updatedAt) }}</span>
            </div>
            <div v-if="d.progress != null && d.status !== 'READY'" class="row__bar">
              <i :style="{ width: d.progress + '%' }" />
            </div>
          </div>
          <div class="row__right">
            <span class="badge" :class="'badge--' + statusClass(d)">{{ statusText(d) }}</span>
            <button
              v-if="d.status === 'FAILED'"
              class="btn btn--sm"
              :disabled="retryingId === d.id"
              @click.stop="onRetry(d)"
            >
              {{ retryingId === d.id ? '提交中…' : '重试' }}
            </button>
          </div>
        </div>
      </div>
    </section>

    <section class="card">
      <div class="card__head">
        <span class="card__title">待复习</span>
        <span v-if="reviews.length" class="count">{{ reviews.length }}</span>
        <select v-model="reviewSort" class="sel card__sub--right">
          <option v-for="o in SORT_OPTIONS" :key="o.key" :value="o.key">{{ o.label }}</option>
        </select>
      </div>

      <div v-if="loadingReviews" class="rows">
        <div v-for="i in 3" :key="i" class="row row--compact row--skeleton">
          <div class="sk sk--line" />
        </div>
      </div>

      <div v-else-if="reviewsError" class="state">
        <span>{{ reviewsError }}</span>
        <button class="btn btn--sm" @click="reloadReviews()">重试</button>
      </div>

      <div v-else-if="!reviews.length" class="state">
        <span>今天的复习队列已清空</span>
      </div>

      <div v-else class="rows">
        <div v-for="r in reviews" :key="r.id" class="row row--compact">
          <div class="row__main row__main--inline">
            <span class="row__name">{{ r.name }}</span>
            <span v-if="r.subject" class="badge badge--wait">{{ r.subject }}</span>
          </div>
          <div class="row__right">
            <span v-if="r.mastery != null" class="row__meta">掌握 {{ r.mastery }}%</span>
            <span class="row__meta">第 {{ r.reviewCount }} 次</span>
            <button class="btn btn--sm" @click="openReview(r)">复习</button>
          </div>
        </div>
      </div>
    </section>
  </div>
</template>

<style scoped lang="scss">
.home {
  display: flex;
  flex-direction: column;
  gap: 16px;

  &__head {
    display: flex;
    align-items: flex-start;
    gap: 12px;
  }

  &__head-right {
    margin-left: auto;
    display: flex;
    align-items: center;
    gap: 10px;
  }

  &__title {
    font-size: 20px;
    font-weight: 680;
    letter-spacing: -0.2px;
    line-height: 1.3;
    color: var(--text);
    margin: 0;
  }

  &__sub {
    font-size: 12px;
    color: var(--muted);
    margin: 2px 0 0;
  }
}

.conn {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  font-size: 11px;
  color: var(--muted);
  padding: 3px 9px;
  border-radius: 20px;
  border: 1px solid var(--line);
  background: var(--card);

  i {
    width: 6px;
    height: 6px;
    border-radius: 50%;
    background: var(--muted-2);
  }

  &.is-ok i {
    background: var(--green);
  }

  &.is-bad {
    color: var(--red);
    border-color: var(--red-soft);
    background: var(--red-soft);

    i {
      background: var(--red);
    }
  }
}

.stats {
  display: grid;
  grid-template-columns: repeat(3, 1fr);
  gap: 12px;
}

.stat {
  position: relative;
  display: flex;
  align-items: center;
  gap: 9px;
  padding: 11px 12px;
  background: var(--card);
  border: 1px solid var(--line);
  border-radius: var(--r);
  box-shadow: var(--sh);
  text-decoration: none;
  color: inherit;
  transition: 0.16s;

  &:hover {
    border-color: var(--line-2);
    box-shadow: var(--sh-2);
    transform: translateY(-1px);
  }

  &__ico {
    width: 29px;
    height: 29px;
    border-radius: 8px;
    display: grid;
    place-items: center;
    flex: 0 0 29px;

    &--doc {
      background: var(--primary-soft);
      color: var(--primary);
    }
    &--chat {
      background: var(--amber-soft);
      color: var(--amber);
    }
    &--ok {
      background: var(--green-soft);
      color: var(--green);
    }
  }

  &__main {
    min-width: 0;
    flex: 1;
  }

  &__val {
    font-size: 19px;
    font-weight: 700;
    line-height: 1.15;
    letter-spacing: -0.3px;
    color: var(--text);

    span {
      font-size: 12px;
      color: var(--muted);
    }

    &.is-skeleton {
      color: var(--muted-2);
    }
  }

  &__label {
    font-size: 10.5px;
    color: var(--muted);
    margin-top: 1px;
  }

  &__trend {
    position: absolute;
    top: 7px;
    right: 9px;
    font-size: 10px;
    font-weight: 600;
    color: var(--green);
  }
}

.card {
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

    &--right {
      margin-left: auto;
    }
  }

  &__link {
    margin-left: auto;
    font-size: 12px;
    color: var(--primary);
    font-weight: 550;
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

  &:focus {
    outline: none;
    border-color: var(--primary);
  }
}

.count {
  font-size: 10.5px;
  font-weight: 600;
  padding: 1px 7px;
  border-radius: 20px;
  background: var(--primary-soft);
  color: var(--primary);
}

.rows {
  display: flex;
  flex-direction: column;
}

.row {
  display: flex;
  align-items: center;
  gap: 10px;
  height: 52px;
  padding: 0 14px;
  border-bottom: 1px solid var(--line);
  cursor: pointer;

  &:last-child {
    border-bottom: none;
  }

  &:not(.row--skeleton):hover {
    background: var(--hover-bg);
  }

  &--compact {
    height: 44px;
    cursor: default;
  }

  &--skeleton {
    pointer-events: none;
  }

  &__ico {
    width: 28px;
    height: 28px;
    border-radius: 7px;
    display: grid;
    place-items: center;
    flex: 0 0 28px;

    &--pdf {
      background: var(--red-soft);
      color: var(--red);
    }
    &--audio {
      background: var(--blue-soft);
      color: var(--blue);
    }
    &--ppt {
      background: var(--amber-soft);
      color: var(--amber);
    }
    &--img {
      background: var(--blue-soft);
      color: var(--blue);
    }
  }

  &__main {
    min-width: 0;
    flex: 1;

    &--inline {
      display: flex;
      align-items: center;
      gap: 8px;
    }
  }

  &__name {
    font-size: 12.5px;
    font-weight: 550;
    color: var(--text);
    overflow: hidden;
    text-overflow: ellipsis;
    white-space: nowrap;
  }

  &__meta {
    font-size: 11px;
    color: var(--muted);
    display: flex;
    gap: 8px;
  }

  &__bar {
    width: 120px;
    height: 3px;
    margin-top: 4px;
    border-radius: 3px;
    background: var(--sunken);
    overflow: hidden;

    i {
      display: block;
      height: 100%;
      background: var(--amber);
    }
  }

  &__right {
    display: flex;
    align-items: center;
    gap: 8px;
    flex: 0 0 auto;
  }
}

.state {
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 12px;
  padding: 40px 20px;
  font-size: 12.5px;
  color: var(--muted);
  text-align: center;
}

.sk {
  background: linear-gradient(90deg, var(--sunken) 25%, var(--head-bg) 45%, var(--sunken) 65%);
  background-size: 220% 100%;
  animation: shimmer 1.5s ease-in-out infinite;
  border-radius: 4px;

  &--ico {
    width: 28px;
    height: 28px;
    border-radius: 7px;
    flex: 0 0 28px;
  }

  &--line {
    height: 10px;
    width: 60%;
  }

  &--short {
    width: 32%;
    margin-top: 6px;
  }
}

.sk-lines {
  flex: 1;
}

@keyframes shimmer {
  0% {
    background-position: 200% 0;
  }
  100% {
    background-position: -200% 0;
  }
}

/* 手机：问候区与连接状态/开始学习换行排；KPI 三格收紧；待复习行改两行（名称一行、掌握/次数/按钮一行），
   名称不再被截成省略号 */
@media (max-width: 767.98px) {
  .home {
    gap: 12px;

    &__head {
      flex-wrap: wrap;
      gap: 8px 10px;
    }

    &__head > div:first-child {
      flex: 1 1 100%;
      min-width: 0;
    }

    &__head-right {
      margin-left: 0;
      flex: 1 1 100%;
      justify-content: space-between;
      flex-wrap: wrap;
      gap: 8px;
    }

    &__title {
      font-size: 18px;
    }
  }

  .conn {
    white-space: nowrap;
  }

  .home__head-right .btn {
    min-height: 38px;
  }

  .stats {
    gap: 8px;
  }

  .stat {
    padding: 9px 8px;
    gap: 6px;
    flex-wrap: wrap;

    &__ico {
      width: 22px;
      height: 22px;
      flex-basis: 22px;
      border-radius: 6px;
    }

    &__val {
      font-size: 17px;
    }

    &__label {
      font-size: 10px;
      line-height: 1.25;
    }

    &__trend {
      top: 5px;
      right: 6px;
      font-size: 9px;
    }
  }

  .card__head {
    flex-wrap: wrap;
    gap: 6px 8px;
  }

  .row {
    height: auto;
    min-height: 52px;
    padding: 9px 12px;

    &__name {
      white-space: normal;
      overflow: visible;
      text-overflow: clip;
    }

    &__meta {
      flex-wrap: wrap;
      gap: 2px 8px;
      font-size: 10.5px;
    }
  }

  .row--compact {
    flex-wrap: wrap;
    gap: 5px 8px;
    padding: 9px 12px;
  }

  .row--compact .row__main {
    flex: 1 1 100%;
  }

  .row--compact .row__right {
    width: 100%;
    justify-content: flex-start;
    gap: 8px;
  }

  .row--compact .row__right .btn {
    margin-left: auto;
  }
}
</style>