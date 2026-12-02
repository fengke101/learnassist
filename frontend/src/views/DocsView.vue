<script setup lang="ts">
import { ref } from 'vue'
import AppIcon from '@/components/base/AppIcon.vue'

const activeType = ref('全部')
const types = ['全部', 'PDF', '录音', '课件', '图片']

const docs = [
  { icon: 'docs', kind: 'pdf', name: '第3章 操作系统-进程调度.pdf', meta: '42 页', time: '今天 14:32', status: 'ok', statusText: '就绪' },
  { icon: 'microphone', kind: 'audio', name: '数据结构-红黑树课堂录音.m4a', meta: '58 分钟', time: '今天 13:08', status: 'doing', statusText: '解析中 62%', progress: 62 },
  { icon: 'monitor', kind: 'ppt', name: '线性代数-矩阵分解.pptx', meta: '28 页', time: '昨天 20:18', status: 'ok', statusText: '就绪' },
  { icon: 'docs', kind: 'pdf', name: '概率论-大数定律.pdf', meta: '36 页', time: '昨天 16:05', status: 'ok', statusText: '就绪' },
  { icon: 'docs', kind: 'pdf', name: '计算机网络-TCP三次握手.docx', meta: '18 页', time: '5月20日', status: 'ok', statusText: '就绪' },
  { icon: 'docs', kind: 'pdf', name: '英语-学术写作句型.pdf', meta: '24 页', time: '5月19日', status: 'err', statusText: '失败' },
  { icon: 'docs', kind: 'pdf', name: '高等数学-级数收敛.pdf', meta: '52 页', time: '5月18日', status: 'ok', statusText: '就绪' },
  { icon: 'image', kind: 'img', name: '物理-电磁感应板书.jpg', meta: '6 张', time: '5月18日', status: 'ok', statusText: '就绪' },
  { icon: 'monitor', kind: 'ppt', name: '操作系统-内存管理.pptx', meta: '34 页', time: '今天 14:50', status: 'doing', statusText: '解析中 38%', progress: 38 },
  { icon: 'docs', kind: 'pdf', name: '数据结构-图论算法.pdf', meta: '48 页', time: '5月17日', status: 'ok', statusText: '就绪' },
  { icon: 'docs', kind: 'pdf', name: '马克思主义原理-复习提纲.pdf', meta: '30 页', time: '5月16日', status: 'ok', statusText: '就绪' },
  { icon: 'microphone', kind: 'audio', name: '算法导论-动态规划录音.m4a', meta: '44 分钟', time: '5月15日', status: 'ok', statusText: '就绪' },
]
</script>

<template>
  <div>
    <div class="page-head">
      <div>
        <h1 class="page-head__title">文档库</h1>
        <p class="page-head__sub">共 24 份 · 3 份解析中 · 1 份需重试</p>
      </div>
      <div class="page-head__actions">
        <button class="btn">
          <AppIcon name="folder" :size="14" />
          新建文件夹
        </button>
        <button class="btn btn--primary">
          <AppIcon name="upload" :size="14" />
          上传资料
        </button>
      </div>
    </div>

    <div class="filters">
      <div class="filters__tabs">
        <button
          v-for="t in types"
          :key="t"
          class="tab"
          :class="{ 'is-active': activeType === t }"
          @click="activeType = t"
        >
          {{ t }}
        </button>
      </div>
      <select class="sel"><option>全部课程</option></select>
      <select class="sel"><option>全部状态</option></select>
      <div class="search">
        <AppIcon name="search" :size="13" />
        <input placeholder="搜索文件名…" />
      </div>
    </div>

    <div class="grid">
      <article v-for="d in docs" :key="d.name" class="doc">
        <div class="doc__top">
          <div class="doc__ico" :class="'doc__ico--' + d.kind">
            <AppIcon :name="d.icon" :size="15" />
          </div>
          <span class="badge" :class="'badge--' + d.status">{{ d.statusText }}</span>
        </div>
        <div class="doc__name">{{ d.name }}</div>
        <div v-if="d.progress" class="doc__bar"><i :style="{ width: d.progress + '%' }" /></div>
        <div class="doc__foot">
          <span>{{ d.meta }}</span>
          <span>{{ d.time }}</span>
        </div>
      </article>
    </div>
  </div>
</template>

<style scoped lang="scss">
.filters {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
  margin-bottom: 14px;
  padding: 10px 12px;
  background: var(--card);
  border: 1px solid var(--line);
  border-radius: var(--r);
  box-shadow: var(--sh);

  &__tabs {
    display: flex;
    gap: 6px;
    flex-wrap: wrap;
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
  transition: 0.14s;

  &:hover {
    background: var(--hover-bg);
  }

  &.is-active {
    background: var(--primary);
    border-color: var(--primary);
    color: #fff;
  }
}

.sel {
  height: 28px;
  padding: 0 10px;
  border-radius: var(--r-sm);
  border: 1px solid var(--line-2);
  background: var(--card);
  color: var(--text-2);
  font-size: 12px;
  font-family: inherit;
  cursor: pointer;
}

.search {
  display: flex;
  align-items: center;
  gap: 6px;
  height: 28px;
  padding: 0 10px;
  margin-left: auto;
  border-radius: var(--r-sm);
  border: 1px solid var(--line-2);
  background: var(--card);
  color: var(--muted);

  input {
    border: none;
    outline: none;
    background: transparent;
    font-family: inherit;
    font-size: 12px;
    color: var(--text);
    width: 170px;

    &::placeholder {
      color: var(--muted-2);
    }
  }
}

.grid {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(190px, 1fr));
  gap: 12px;
}

.doc {
  display: flex;
  flex-direction: column;
  gap: 8px;
  padding: 12px;
  min-height: 132px;
  background: var(--card);
  border: 1px solid var(--line);
  border-radius: var(--r);
  box-shadow: var(--sh);
  transition: 0.16s;
  cursor: pointer;

  &:hover {
    box-shadow: var(--sh-2);
    border-color: var(--line-2);
    transform: translateY(-1px);
  }

  &__top {
    display: flex;
    align-items: flex-start;
    justify-content: space-between;
    gap: 6px;
  }

  &__ico {
    width: 28px;
    height: 28px;
    border-radius: 7px;
    display: grid;
    place-items: center;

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

  &__name {
    font-size: 12.5px;
    font-weight: 600;
    line-height: 1.45;
    color: var(--text);
    display: -webkit-box;
    -webkit-line-clamp: 2;
    line-clamp: 2;
    -webkit-box-orient: vertical;
    overflow: hidden;
  }

  &__bar {
    height: 3px;
    border-radius: 3px;
    background: var(--sunken);
    overflow: hidden;

    i {
      display: block;
      height: 100%;
      background: var(--amber);
    }
  }

  &__foot {
    margin-top: auto;
    display: flex;
    align-items: center;
    justify-content: space-between;
    font-size: 11px;
    color: var(--muted);
    gap: 6px;
  }
}
</style>
