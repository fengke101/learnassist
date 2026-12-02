<script setup lang="ts">
import { ref } from 'vue'
import AppIcon from '@/components/base/AppIcon.vue'
import { statsApi } from '@/api/modules/stats'
import { useAsync } from '@/composables/useAsync'
import type { OverviewStats } from '@/types/models'

type Range = '7d' | '30d' | 'all'
const range = ref<Range>('30d')
const ranges: { key: Range; label: string }[] = [
  { key: '7d', label: '7 天' },
  { key: '30d', label: '30 天' },
  { key: 'all', label: '全部' },
]

const { data: overview, loading } = useAsync<OverviewStats>(
  () => statsApi.overview(),
  { newDocsThisWeek: 0, totalChats: 0, independentRate: 0 },
)

const metrics = [
  { key: 'chats', label: '累计提问', value: () => String(overview.value.totalChats), unit: '次', icon: 'chat', cls: 'chat' },
  { key: 'rate', label: '独立完成率', value: () => String(overview.value.independentRate), unit: '%', icon: 'check', cls: 'ok' },
  { key: 'docs', label: '文档处理', value: () => String(overview.value.newDocsThisWeek), unit: '份', icon: 'docs', cls: 'doc' },
  { key: 'cost', label: '累计消耗', value: () => '0', unit: '元', icon: 'card', cls: 'cost' },
]
</script>

<template>
  <div>
    <div class="page-head">
      <div>
        <h1 class="page-head__title">学习统计</h1>
        <p class="page-head__sub">
          <template v-if="loading">正在汇总…</template>
          <template v-else>还没有足够的数据 · 学习 3 天后开始生成趋势</template>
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

    <section class="metrics">
      <div v-for="m in metrics" :key="m.key" class="metric">
        <div class="metric__ico" :class="'metric__ico--' + m.cls">
          <AppIcon :name="m.icon" :size="15" />
        </div>
        <div class="metric__main">
          <div class="metric__val">
            {{ loading ? '—' : m.value() }}<span>{{ m.unit }}</span>
          </div>
          <div class="metric__label">{{ m.label }}</div>
        </div>
      </div>
    </section>

    <section class="card chart-card">
      <div class="chart-card__head">
        <span class="chart-card__title">帮助强度 与 独立完成率</span>
        <div class="legend">
          <span class="legend__item"><i class="legend__line legend__line--primary" />独立完成率</span>
          <span class="legend__item"><i class="legend__line legend__line--dash" />求助次数</span>
        </div>
      </div>

      <div class="chart-empty">
        <svg class="chart-empty__axis" viewBox="0 0 680 210" preserveAspectRatio="none">
          <line x1="42" y1="10" x2="42" y2="180" stroke="var(--line)" stroke-width="1" />
          <line x1="42" y1="180" x2="660" y2="180" stroke="var(--line)" stroke-width="1" />
          <line x1="42" y1="138" x2="660" y2="138" stroke="var(--line)" stroke-width="1" stroke-dasharray="3 5" opacity="0.5" />
          <line x1="42" y1="95" x2="660" y2="95" stroke="var(--line)" stroke-width="1" stroke-dasharray="3 5" opacity="0.5" />
          <line x1="42" y1="52" x2="660" y2="52" stroke="var(--line)" stroke-width="1" stroke-dasharray="3 5" opacity="0.5" />
        </svg>

        <div class="chart-empty__body">
          <div class="chart-empty__ico"><AppIcon name="stats" :size="22" /></div>
          <div class="chart-empty__title">还没有可绘制的数据</div>
          <div class="chart-empty__desc">
            这张图会显示两条线：你的<b>求助次数</b>，和用完帮助后能<b>独立做对</b>的比例。<br />
            后者持续上升，才说明工具真的帮到了你。
          </div>
        </div>
      </div>
    </section>

    <div class="cols">
      <section class="card">
        <div class="block__head">
          <span class="block__title">知识点掌握度</span>
          <span class="block__sub">按薄弱排序</span>
        </div>
        <div class="empty empty--sm">
          <div class="empty__desc">复习过至少一个知识点后，这里会按掌握度列出薄弱项。</div>
        </div>
      </section>

      <section class="card">
        <div class="block__head">
          <span class="block__title">最近 7 天消耗</span>
          <span class="block__sub">0.00 元</span>
        </div>
        <div class="bars">
          <div v-for="d in ['一', '二', '三', '四', '五', '六', '日']" :key="d" class="bars__col">
            <div class="bars__bar" />
            <span class="bars__label">{{ d }}</span>
          </div>
        </div>
      </section>
    </div>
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
  }

  &__label {
    font-size: 10.5px;
    color: var(--muted);
    margin-top: 1px;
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
    font-size: 13.5px;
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

.chart-empty {
  position: relative;
  height: 250px;
  padding: 16px;

  &__axis {
    width: 100%;
    height: 100%;
    display: block;
  }

  &__body {
    position: absolute;
    inset: 0;
    display: flex;
    flex-direction: column;
    align-items: center;
    justify-content: center;
    gap: 8px;
    text-align: center;
    padding: 0 40px;
  }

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
  font-size: 13.5px;
  font-weight: 650;
  color: var(--text);
}

.block__sub {
  font-size: 11.5px;
  color: var(--muted);
  margin-left: auto;
}

.empty--sm {
  padding: 34px 24px;
}

.bars {
  display: grid;
  grid-template-columns: repeat(7, 1fr);
  align-items: end;
  gap: 8px;
  height: 128px;
  padding: 14px 16px 10px;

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
    height: 2px;
    border-radius: 2px;
    background: var(--sunken);
  }

  &__label {
    font-size: 10px;
    color: var(--muted-2);
  }
}
</style>
