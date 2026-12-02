<script setup lang="ts">
import { computed } from 'vue'
import AppIcon from '@/components/base/AppIcon.vue'
import { reviewApi } from '@/api/modules/review'
import { useAsync } from '@/composables/useAsync'
import type { ReviewItem } from '@/types/models'

const { data: queue, loading } = useAsync<ReviewItem[]>(() => reviewApi.queue(), [])

const total = computed(() => queue.value.length)
const done = 0
const progress = computed(() => (total.value ? Math.round((done / total.value) * 100) : 0))
</script>

<template>
  <div>
    <div class="page-head">
      <div>
        <h1 class="page-head__title">复习</h1>
        <p class="page-head__sub">
          <template v-if="loading">正在加载复习队列…</template>
          <template v-else-if="total">{{ total }} 个知识点待复习</template>
          <template v-else>今天没有待复习的知识点</template>
        </p>
      </div>
      <div class="page-head__actions">
        <button class="btn" :disabled="!total">跳过</button>
        <button class="btn" :disabled="!total">暂停</button>
      </div>
    </div>

    <div class="progress-block">
      <div class="progress-block__row">
        <span>第 {{ done }} / {{ total }} 个知识点</span>
        <span>已完成 {{ done }} 个 · 独立完成率 —</span>
      </div>
      <div class="pbar"><i :style="{ width: progress + '%' }" /></div>
    </div>

    <div class="cols">
      <section class="card">
        <div v-if="total" class="quiz">
          <!-- 有队列时由后续子组件填充答题卡 -->
        </div>

        <div v-else class="empty empty--lg">
          <div class="empty__ico"><AppIcon name="review" :size="24" /></div>
          <div class="empty__title">还没有待复习的内容</div>
          <div class="empty__desc">
            学完一份资料后，系统会按间隔重复给你排复习计划。<br />
            每个知识点会在你快要忘记的时候出现，而不是一次性刷完。
          </div>
          <RouterLink to="/docs" class="btn btn--primary">去上传资料</RouterLink>
        </div>
      </section>

      <aside class="col-right">
        <section class="card">
          <div class="block__head"><span class="block__title">本次复习</span></div>
          <div class="mini-stats">
            <div class="mini-stat">
              <div class="mini-stat__val">0</div>
              <div class="mini-stat__label">答对</div>
            </div>
            <div class="mini-stat">
              <div class="mini-stat__val">0</div>
              <div class="mini-stat__label">用了提示</div>
            </div>
            <div class="mini-stat">
              <div class="mini-stat__val">0</div>
              <div class="mini-stat__label">答错</div>
            </div>
          </div>
          <div class="block__foot">结束本轮后会生成一份复习报告</div>
        </section>

        <section class="card">
          <div class="block__head">
            <span class="block__title">接下来</span>
            <span class="block__sub">{{ total }} 个</span>
          </div>
          <div v-if="!total" class="empty empty--sm">
            <div class="empty__desc">队列是空的</div>
          </div>
          <div v-else class="queue">
            <div v-for="(r, i) in queue" :key="r.id" class="queue__item" :class="{ 'is-next': i === 0 }">
              <span class="queue__idx">{{ i + 1 }}</span>
              <span class="queue__name">{{ r.name }}</span>
              <span class="badge badge--wait">{{ r.subject }}</span>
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

.quiz {
  min-height: 320px;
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
    font-size: 20px;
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
</style>
