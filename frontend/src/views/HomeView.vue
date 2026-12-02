<script setup lang="ts">
import { onMounted, ref } from 'vue'
import AppIcon from '@/components/base/AppIcon.vue'
import { healthApi } from '@/api/modules/health'

const backendOk = ref<boolean | null>(null)

const stats = [
  { icon: 'docs', cls: 'doc', value: '12', label: '本周新增资料', trend: '↑3' },
  { icon: 'chat', cls: 'chat', value: '248', label: '累计问答', trend: '↑12%' },
  { icon: 'check', cls: 'ok', value: '68', unit: '%', label: '独立完成率', trend: '↑8%' },
]

const files = [
  { icon: 'docs', kind: 'pdf', name: '第3章 操作系统-进程调度.pdf', meta: '42 页', time: '今天 14:32', status: 'ok', statusText: '就绪' },
  { icon: 'microphone', kind: 'audio', name: '数据结构-红黑树课堂录音.m4a', meta: '58 分钟', time: '今天 13:08', status: 'doing', statusText: '解析中 62%', progress: 62 },
  { icon: 'monitor', kind: 'ppt', name: '线性代数-矩阵分解.pptx', meta: '28 页', time: '昨天 20:18', status: 'ok', statusText: '就绪' },
  { icon: 'docs', kind: 'pdf', name: '概率论-大数定律.pdf', meta: '36 页', time: '昨天 16:05', status: 'ok', statusText: '就绪' },
  { icon: 'docs', kind: 'pdf', name: '计算机网络-TCP三次握手.docx', meta: '18 页', time: '5月20日', status: 'ok', statusText: '就绪' },
  { icon: 'docs', kind: 'pdf', name: '英语-学术写作句型.pdf', meta: '24 页', time: '5月19日', status: 'err', statusText: '失败' },
]

const reviews = [
  { name: '进程状态转换', subject: '操作系统', times: 4 },
  { name: '红黑树的五种性质', subject: '数据结构', times: 3 },
  { name: '特征值与特征向量', subject: '线性代数', times: 2 },
  { name: 'TCP 拥塞控制', subject: '计算机网络', times: 1 },
]

onMounted(async () => {
  try {
    await healthApi.check()
    backendOk.value = true
  } catch {
    backendOk.value = false
  }
})
</script>

<template>
  <div class="home">
    <header class="home__head">
      <div>
        <h1 class="home__title">下午好，董同学</h1>
        <p class="home__sub">5月22日 星期四 · 今天有 3 份资料待处理，2 个知识点待复习</p>
      </div>
      <div class="home__head-right">
        <span class="conn" :class="backendOk === false ? 'is-bad' : backendOk ? 'is-ok' : ''">
          <i />
          {{ backendOk === null ? '检测中' : backendOk ? '后端已连接' : '后端未连接' }}
        </span>
        <button class="btn btn--primary">
          <AppIcon name="send" :size="13" />
          开始学习
        </button>
      </div>
    </header>

    <section class="stats">
      <div v-for="s in stats" :key="s.label" class="stat">
        <div class="stat__ico" :class="'stat__ico--' + s.cls">
          <AppIcon :name="s.icon" :size="15" />
        </div>
        <div class="stat__main">
          <div class="stat__val">
            {{ s.value }}<span v-if="s.unit">{{ s.unit }}</span>
          </div>
          <div class="stat__label">{{ s.label }}</div>
        </div>
        <div class="stat__trend">{{ s.trend }}</div>
      </div>
    </section>

    <section class="card">
      <div class="card__head">
        <span class="card__title">最近资料</span>
        <span class="card__sub">共 24 份</span>
        <RouterLink to="/docs" class="card__link">查看全部 →</RouterLink>
      </div>
      <div class="rows">
        <div v-for="f in files" :key="f.name" class="row">
          <div class="row__ico" :class="'row__ico--' + f.kind">
            <AppIcon :name="f.icon" :size="15" />
          </div>
          <div class="row__main">
            <div class="row__name">{{ f.name }}</div>
            <div class="row__meta">
              <span>{{ f.meta }}</span>
              <span>{{ f.time }}</span>
            </div>
            <div v-if="f.progress" class="row__bar">
              <i :style="{ width: f.progress + '%' }" />
            </div>
          </div>
          <div class="row__right">
            <span class="badge" :class="'badge--' + f.status">{{ f.statusText }}</span>
            <button v-if="f.status === 'err'" class="btn btn--sm">重试</button>
          </div>
        </div>
      </div>
    </section>

    <section class="card">
      <div class="card__head">
        <span class="card__title">待复习</span>
        <span class="count">5</span>
        <span class="card__sub card__sub--right">按掌握度与间隔排序</span>
      </div>
      <div class="rows">
        <div v-for="r in reviews" :key="r.name" class="row row--compact">
          <div class="row__main row__main--inline">
            <span class="row__name">{{ r.name }}</span>
            <span class="badge badge--wait">{{ r.subject }}</span>
          </div>
          <div class="row__right">
            <span class="row__meta">第 {{ r.times }} 次</span>
            <button class="btn btn--sm">复习</button>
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
    font-size: 13.5px;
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

  &:last-child {
    border-bottom: none;
  }

  &:hover {
    background: var(--hover-bg);
  }

  &--compact {
    height: 44px;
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

</style>
