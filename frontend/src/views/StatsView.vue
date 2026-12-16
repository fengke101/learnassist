<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { useRouter } from 'vue-router'
import AppIcon from '@/components/base/AppIcon.vue'
import LineChart from '@/components/charts/LineChart.vue'
import { statsApi, type UnderstandingData } from '@/api/modules/stats'
import { conceptApi, type ConceptDoc, type ConceptStat } from '@/api/modules/concept'
import { useAsync } from '@/composables/useAsync'
import type { StatsDetail, StatsRange } from '@/types/models'

const ranges: { key: StatsRange; label: string }[] = [
  { key: '7d', label: '7 天' },
  { key: '30d', label: '30 天' },
  { key: 'all', label: '全部' },
]

const router = useRouter()
const range = ref<StatsRange>('30d')

const {
  data: detail,
  loading,
  error,
  reload,
} = useAsync<StatsDetail>(() => statsApi.detail(range.value), {
  range: '30d',
  overview: { newDocsThisWeek: 0, totalChats: 0, independentRate: 0 },
  trend: [],
  mastery: [],
  cost: [],
  totalCost: 0,
  totalTokens: 0,
})

watch(range, () => {
  void reload()
})

const metrics = computed(() => [
  {
    key: 'chats',
    label: '累计提问',
    value: String(detail.value.overview.totalChats),
    unit: '次',
    icon: 'chat',
    cls: 'chat',
  },
  {
    key: 'rate',
    label: '独立完成率',
    value: String(detail.value.overview.independentRate),
    unit: '%',
    icon: 'check',
    cls: 'ok',
  },
  {
    key: 'docs',
    label: '新增资料',
    value: String(detail.value.overview.newDocsThisWeek),
    unit: '份',
    icon: 'docs',
    cls: 'doc',
  },
  {
    key: 'cost',
    label: '累计消耗',
    value: detail.value.totalCost.toFixed(2),
    unit: '元',
    icon: 'card',
    cls: 'cost',
  },
])

const hasTrend = computed(() => detail.value.trend.length > 1)

/* ---------------- 理解度曲线 ---------------- */
const {
  data: understanding,
  loading: loadingUnderstanding,
  reload: reloadUnderstanding,
} = useAsync<UnderstandingData>(
  () => statsApi.understanding(range.value),
  { range: '30d', points: [], total: 0, helpful: 0, resolved: 0, resolvedRate: 0 },
)

watch(range, () => void reloadUnderstanding())

/** 复用 LineChart：helpCount 当干预次数，independentRate 当独立复现率 */
const understandingPoints = computed(() =>
  understanding.value.points.map((p) => ({
    date: p.date,
    helpCount: p.total,
    independentRate: p.resolvedRate,
  })),
)

const hasUnderstanding = computed(() =>
  understanding.value.points.some((p) => p.total > 0),
)

/* ---------------- 概念脉络 ---------------- */
const {
  data: concepts,
  loading: loadingConcepts,
} = useAsync<ConceptStat[]>(() => conceptApi.list(24), [])

/** 展开中的概念及其相关文档 */
const openedConcept = ref<string | null>(null)
const conceptDocs = ref<ConceptDoc[]>([])
const loadingDocs = ref(false)

async function toggleConcept(c: ConceptStat) {
  if (openedConcept.value === c.concept) {
    openedConcept.value = null
    conceptDocs.value = []
    return
  }
  openedConcept.value = c.concept
  loadingDocs.value = true
  try {
    conceptDocs.value = await conceptApi.documents(c.concept)
  } catch {
    conceptDocs.value = []
  } finally {
    loadingDocs.value = false
  }
}

/** 柱状图最大高度基准 */
const maxCost = computed(() => Math.max(0.01, ...detail.value.cost.map((c) => c.cost)))

function barHeight(cost: number): string {
  const ratio = cost / maxCost.value
  return Math.max(4, Math.round(ratio * 100)) + 'px'
}
</script>

<template>
  <div>
    <div class="page-head">
      <div>
        <h1 class="page-head__title">学习统计</h1>
        <p class="page-head__sub">
          <template v-if="loading">正在汇总…</template>
          <template v-else-if="!hasTrend">还没有足够的数据 · 学习 3 天后开始生成趋势</template>
          <template v-else>
            近 {{ detail.trend.length }} 天 · 累计 {{ detail.totalTokens.toLocaleString() }} tokens
          </template>
        </p>
      </div>
      <div class="page-head__actions">
        <div class="seg">
          <button
            v-for="r in ranges"
            :key="r.key"
            :class="{ 'is-active': range === r.key }"
            @click="range = r.key"
          >
            {{ r.label }}
          </button>
        </div>
        <button class="btn">导出报告</button>
      </div>
    </div>

    <div v-if="error" class="card">
      <div class="empty">
        <div class="empty__ico"><AppIcon name="alert" :size="24" /></div>
        <div class="empty__title">统计加载失败</div>
        <div class="empty__desc">{{ error }}</div>
        <button class="btn" @click="reload()">重试</button>
      </div>
    </div>

    <template v-else>
      <section id="stat-metrics" class="metrics">
        <div v-for="m in metrics" :key="m.key" class="metric">
          <div class="metric__ico" :class="'metric__ico--' + m.cls">
            <AppIcon :name="m.icon" :size="15" />
          </div>
          <div class="metric__main">
            <div class="metric__val" :class="{ 'is-skeleton': loading }">
              {{ loading ? '—' : m.value }}<span>{{ m.unit }}</span>
            </div>
            <div class="metric__label">{{ m.label }}</div>
          </div>
        </div>
      </section>

      <section id="stat-chart" class="card chart-card">
        <div class="chart-card__head">
          <span class="chart-card__title">帮助强度 与 独立完成率</span>
          <div class="legend">
            <span class="legend__item"><i class="legend__line legend__line--primary" />独立完成率</span>
            <span class="legend__item"><i class="legend__line legend__line--dash" />求助次数</span>
          </div>
        </div>

        <div v-if="loading" class="chart-skeleton" />
        <LineChart v-else-if="hasTrend" :points="detail.trend" :height="250" />
        <div v-else class="chart-empty">
          <div class="chart-empty__ico"><AppIcon name="stats" :size="22" /></div>
          <div class="chart-empty__title">还没有可绘制的数据</div>
          <div class="chart-empty__desc">
            这张图会显示两条线：你的<b>求助次数</b>，和用完帮助后能<b>独立做对</b>的比例。<br />
            后者持续上升，才说明工具真的帮到了你。
          </div>
        </div>
      </section>

      <div class="cols">
        <section id="stat-mastery" class="card">
          <div class="block__head">
            <span class="block__title">知识点掌握度</span>
            <span class="block__sub">按薄弱排序</span>
          </div>

          <div v-if="loading" class="block__body">
            <div v-for="i in 4" :key="i" class="sk-row" />
          </div>

          <div v-else-if="!detail.mastery.length" class="empty empty--sm">
            <div class="empty__desc">复习过至少一个知识点后，这里会按掌握度列出薄弱项。</div>
          </div>

          <div v-else class="mastery">
            <div v-for="m in detail.mastery" :key="m.name" class="mastery__row">
              <span class="mastery__name">{{ m.name }}</span>
              <span class="badge badge--wait">{{ m.subject }}</span>
              <div class="mastery__bar">
                <i :style="{ width: m.mastery + '%' }" :class="m.mastery < 60 ? 'is-weak' : ''" />
              </div>
              <span class="mastery__pct">{{ m.mastery }}%</span>
            </div>
          </div>
        </section>

        <section id="stat-cost" class="card">
          <div class="block__head">
            <span class="block__title">最近 7 天消耗</span>
            <span class="block__sub">{{ detail.totalCost.toFixed(2) }} 元</span>
          </div>

          <div v-if="loading" class="block__body">
            <div class="sk-row" />
          </div>

          <div v-else-if="!detail.cost.length" class="empty empty--sm">
            <div class="empty__desc">还没有产生消耗。</div>
          </div>

          <div v-else>
            <div class="bars">
              <div v-for="c in detail.cost" :key="c.day" class="bars__col" :title="`${c.day} · ${c.cost} 元`">
                <div class="bars__bar" :style="{ height: barHeight(c.cost) }" />
                <span class="bars__label">{{ c.day }}</span>
              </div>
            </div>
            <div class="bars__foot">
              本周 {{ detail.totalCost.toFixed(2) }} 元 · {{ detail.totalTokens.toLocaleString() }} tokens
            </div>
          </div>
        </section>
      </div>

      <!-- 理解度曲线 -->
      <section class="card chart-card">
        <div class="block__head">
          <span class="block__title">理解度曲线</span>
          <span class="block__sub block__sub--right">
            累计干预 {{ understanding.total }} 次 · 独立复现率 {{ understanding.resolvedRate }}%
          </span>
        </div>

        <div v-if="loadingUnderstanding" class="chart-skeleton" />
        <LineChart v-else-if="hasUnderstanding" :points="understandingPoints" :height="220" />
        <div v-else class="chart-empty">
          <div class="chart-empty__ico"><AppIcon name="review" :size="22" /></div>
          <div class="chart-empty__title">还没有可画的数据</div>
          <div class="chart-empty__desc">
            这张图回答的是「帮了之后真的学会了吗」，不是「帮了多少次」。<br />
            它需要两个数据点：你对回答的<b>有用性反馈</b>，以及之后复习时<b>是否独立做对</b>。
          </div>
        </div>
      </section>

      <!-- 概念脉络：同一术语在几份资料里出现过 -->
      <section class="card concept-card">
        <div class="block__head">
          <span class="block__title">概念脉络</span>
          <span class="block__sub">同一术语出现在几份资料里 · 点击展开</span>
        </div>

        <div v-if="loadingConcepts" class="concept-empty">正在统计…</div>
        <div v-else-if="!concepts.length" class="concept-empty">
          还没有可统计的概念。上传资料并解析后，系统会自动抽取术语。
        </div>

        <div v-else class="concepts">
          <div v-for="c in concepts" :key="c.concept" class="concept">
            <button class="concept__row" :class="{ 'is-open': openedConcept === c.concept }"
                    @click="toggleConcept(c)">
              <span class="concept__name">{{ c.concept }}</span>
              <span class="concept__count">{{ c.docCount }} 份</span>
            </button>
            <div v-if="openedConcept === c.concept" class="concept__docs">
              <div v-if="loadingDocs" class="concept__doc">加载中…</div>
              <button v-for="d in conceptDocs" :key="d.docId" class="concept__doc"
                      @click="router.push(`/docs/${d.docId}` + (d.firstPage ? `?page=${d.firstPage}` : ''))">
                {{ d.docTitle }}<span v-if="d.firstPage"> · p.{{ d.firstPage }}</span>
              </button>
              <div v-if="!loadingDocs && !conceptDocs.length" class="concept__doc">没有关联文档</div>
            </div>
          </div>
        </div>
      </section>
    </template>
  </div>
</template>

<style scoped lang="scss">
.seg {
  display: flex;
  border: 1px solid var(--line-2);
  border-radius: var(--r-sm);
  overflow: hidden;
  height: 30px;

  button {
    padding: 0 11px;
    border: none;
    background: var(--card);
    color: var(--text-2);
    font-size: 11.5px;
    font-family: inherit;
    cursor: pointer;
    white-space: nowrap;

    &.is-active {
      background: var(--primary-soft);
      color: var(--primary);
      font-weight: 600;
    }
  }
}

.metrics {
  display: grid;
  grid-template-columns: repeat(4, 1fr);
  gap: 12px;
  margin-bottom: 16px;
}

.metric {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 12px;
  background: var(--card);
  border: 1px solid var(--line);
  border-radius: var(--r);
  box-shadow: var(--sh);

  &__ico {
    width: 30px;
    height: 30px;
    border-radius: 8px;
    display: grid;
    place-items: center;
    flex: 0 0 30px;

    &--chat {
      background: var(--amber-soft);
      color: var(--amber);
    }
    &--ok {
      background: var(--green-soft);
      color: var(--green);
    }
    &--doc {
      background: var(--primary-soft);
      color: var(--primary);
    }
    &--cost {
      background: var(--blue-soft);
      color: var(--blue);
    }
  }

  &__val {
    font-size: 19px;
    font-weight: 700;
    line-height: 1.15;
    letter-spacing: -0.3px;
    color: var(--text);

    span {
      font-size: 11.5px;
      color: var(--muted);
      margin-left: 2px;
      font-weight: 500;
    }

    &.is-skeleton {
      color: var(--muted-2);
    }
  }

  &__label {
    font-size: 10.5px;
    color: var(--muted);
    margin-top: 1px;
    white-space: nowrap;
  }
}

.chart-card {
  margin-bottom: 16px;

  &__head {
    display: flex;
    align-items: center;
    gap: 8px;
    padding: 12px 16px;
    border-bottom: 1px solid var(--line);
  }

  &__title {
    font-size: var(--fs-body);
    font-weight: 650;
    color: var(--text);
  }
}

.legend {
  margin-left: auto;
  display: flex;
  align-items: center;
  gap: 14px;
  font-size: 11px;
  color: var(--muted);

  &__item {
    display: flex;
    align-items: center;
    gap: 5px;
  }

  &__line {
    width: 14px;
    height: 2px;
    border-radius: 2px;
    display: block;

    &--primary {
      background: var(--primary);
    }

    &--dash {
      background: none;
      border-top: 1.5px dashed var(--muted-2);
      height: 0;
    }
  }
}

.chart-skeleton {
  height: 250px;
  margin: 16px;
  border-radius: 8px;
  background: linear-gradient(90deg, var(--sunken) 25%, var(--head-bg) 45%, var(--sunken) 65%);
  background-size: 220% 100%;
  animation: shimmer 1.5s ease-in-out infinite;
}

.chart-empty {
  height: 250px;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 8px;
  text-align: center;
  padding: 0 40px;

  &__ico {
    width: 44px;
    height: 44px;
    border-radius: 12px;
    background: var(--sunken);
    color: var(--muted-2);
    display: grid;
    place-items: center;
  }

  &__title {
    font-size: 13px;
    font-weight: 600;
    color: var(--text);
  }

  &__desc {
    font-size: 11.5px;
    color: var(--muted);
    line-height: 1.8;
    max-width: 460px;

    b {
      font-weight: 600;
      color: var(--text-2);
    }
  }
}

.cols {
  display: grid;
  grid-template-columns: 1.35fr 1fr;
  gap: 16px;
}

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

.block__body {
  padding: 12px 14px;
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.mastery {
  padding: 10px 14px 14px;
  display: flex;
  flex-direction: column;
  gap: 9px;

  &__row {
    display: flex;
    align-items: center;
    gap: 9px;
  }

  &__name {
    width: 108px;
    flex: 0 0 108px;
    font-size: 12px;
    color: var(--text);
    overflow: hidden;
    text-overflow: ellipsis;
    white-space: nowrap;
  }

  &__bar {
    flex: 1;
    height: 5px;
    border-radius: 3px;
    background: var(--sunken);
    overflow: hidden;

    i {
      display: block;
      height: 100%;
      border-radius: 3px;
      background: var(--green);

      &.is-weak {
        background: var(--amber);
      }
    }
  }

  &__pct {
    width: 32px;
    text-align: right;
    font-size: 11px;
    color: var(--muted);
    font-variant-numeric: tabular-nums;
  }
}

.bars {
  display: grid;
  grid-template-columns: repeat(7, 1fr);
  align-items: end;
  gap: 8px;
  height: 152px;
  padding: 14px 16px 4px;

  &__col {
    display: flex;
    flex-direction: column;
    align-items: center;
    justify-content: flex-end;
    height: 100%;
    gap: 6px;
  }

  &__bar {
    width: 100%;
    max-width: 22px;
    border-radius: 3px;
    background: var(--primary);
    opacity: 0.75;
    transition: height 0.3s;
  }

  &__label {
    font-size: 10px;
    color: var(--muted-2);
  }

  &__foot {
    padding: 8px 16px 12px;
    font-size: 10.5px;
    color: var(--muted);
    text-align: center;
    border-top: 1px solid var(--line);
    margin-top: 2px;
  }
}

.sk-row {
  height: 12px;
  border-radius: 4px;
  background: linear-gradient(90deg, var(--sunken) 25%, var(--head-bg) 45%, var(--sunken) 65%);
  background-size: 220% 100%;
  animation: shimmer 1.5s ease-in-out infinite;
}

.empty--sm {
  padding: 34px 24px;
}

@keyframes shimmer {
  0% {
    background-position: 200% 0;
  }
  100% {
    background-position: -200% 0;
  }
}

/* ---- 概念脉络 ---- */
.concept-card {
  margin-top: 16px;
}

.concept-empty {
  padding: 28px 16px;
  text-align: center;
  font-size: 11.5px;
  color: var(--muted-2);
  line-height: 1.8;
}

.concepts {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(220px, 1fr));
  gap: 1px;
  background: var(--line);
}

.concept {
  background: var(--card);

  &__row {
    display: flex;
    align-items: center;
    gap: 8px;
    width: 100%;
    padding: 9px 13px;
    border: none;
    background: none;
    font-family: inherit;
    cursor: pointer;
    text-align: left;

    &:hover {
      background: var(--hover-bg);
    }

    &.is-open {
      background: var(--primary-soft);
    }
  }

  &__name {
    flex: 1;
    font-size: 12.5px;
    color: var(--text);
    overflow: hidden;
    text-overflow: ellipsis;
    white-space: nowrap;
  }

  &__count {
    font-size: 10.5px;
    color: var(--muted);
    flex: 0 0 auto;
  }

  &__docs {
    padding: 2px 0 8px;
    background: var(--head-bg);
  }

  &__doc {
    display: block;
    width: 100%;
    padding: 5px 13px 5px 24px;
    border: none;
    background: none;
    font-family: inherit;
    font-size: 11px;
    color: var(--text-2);
    text-align: left;
    cursor: pointer;
    overflow: hidden;
    text-overflow: ellipsis;
    white-space: nowrap;

    &:hover {
      color: var(--primary);
      background: var(--hover-bg);
    }
  }
}


/* 窄屏：4 列 KPI 改 2 列；两栏（知识点掌握度 + 最近 7 天）改单列，避免右栏被裁到屏幕外 */
@media (max-width: 767.98px) {
  .metrics {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }

  .cols {
    grid-template-columns: minmax(0, 1fr);
  }
}
</style>