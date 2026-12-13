<script setup lang="ts">
import { computed, ref } from 'vue'
import { useRouter } from 'vue-router'
import AppIcon from '@/components/base/AppIcon.vue'
import { documentApi } from '@/api/modules/document'
import { useAsync } from '@/composables/useAsync'
import { useDocFilters } from '@/composables/useDocFilters'
import type { Course, DocumentItem } from '@/types/models'

const { data: courses, loading: loadingCourses } = useAsync<Course[]>(
  () => documentApi.courses(),
  [],
)

const { query, setQuery, clearAll, isActive } = useDocFilters()

const totalDocs = computed(() => courses.value.reduce((n, c) => n + c.docCount, 0))

/** 只看某状态时的高亮判断 */
function statusActive(status: 'PARSING' | 'FAILED') {
  return query.value.status === status
}

function pickCourse(id: number) {
  // 再点一次同一课程则取消筛选
  if (query.value.courseId === id) setQuery({ course: undefined })
  else setQuery({ course: String(id) })
}

function pickStatus(status: 'PARSING' | 'FAILED') {
  if (query.value.status === status) setQuery({ status: undefined })
  else setQuery({ status })
}

/* ------------------------------------------------------------------ 收藏 */

const router = useRouter()

/** 收藏分组是否展开。默认展开：有收藏就直接能看见 */
const favOpen = ref(true)

const { data: favorites, error: favoritesError, reload: reloadFavorites } = useAsync<
  DocumentItem[]
>(() => documentApi.favorites(), [])

/** 没收藏时按钮不点亮：展开也没有内容 */
const favViewOn = computed(() => favOpen.value && favorites.value.length > 0)

const favoriteTitle = computed(() => {
  if (!favorites.value.length) return '还没有收藏的文档'
  return favOpen.value ? '收起收藏' : '展开收藏'
})

async function toggleFavorites() {
  favOpen.value = !favOpen.value
  // 展开时顺手刷新，别让分组停在上次的数据
  if (favOpen.value) await reloadFavorites()
}

/** 正在取消收藏的文档 id，防止连点重复请求 */
const switching = ref(0)

/** 从收藏分组里取消收藏：直接摘掉这一项，分组空了会整组消失 */
async function unfavoriteFromList(doc: DocumentItem) {
  if (switching.value) return
  switching.value = doc.id
  try {
    await documentApi.unfavorite(doc.id)
    favorites.value = favorites.value.filter((d) => d.id !== doc.id)
  } catch (e) {
    favoritesError.value = e instanceof Error ? e.message : '取消收藏失败'
  } finally {
    switching.value = 0
  }
}

function openDoc(id: number) {
  void router.push({ name: 'reader', params: { id } })
}
</script>

<template>
  <div class="sn-head">
    <span>文档库</span>
  </div>

  <div class="sn-body">
    <div class="sn-group">
      <div class="sn-label">全部资料{{ totalDocs ? ` · ${totalDocs}` : '' }}</div>

      <button
        class="sn-item"
        :class="{ 'is-active': isActive({}) && !query.keyword }"
        @click="clearAll()"
      >
        <AppIcon name="folder" :size="15" />
        <span class="sn-item__ell">全部文档</span>
      </button>

      <button
        class="sn-item"
        :class="{ 'is-active': query.sort === 'updated' && !query.type && !query.status }"
        @click="setQuery({ sort: 'updated' })"
      >
        <AppIcon name="clock" :size="15" />
        <span class="sn-item__ell">最近上传</span>
      </button>

      <button
        class="sn-item"
        :class="{ 'is-active': favViewOn }"
        :title="favoriteTitle"
        :aria-pressed="favViewOn"
        @click="toggleFavorites"
      >
        <AppIcon name="spark" :size="15" :class="{ 'is-fav-on': favViewOn }" />
        <span class="sn-item__ell">已收藏</span>
        <span v-if="favorites.length" class="sn-item__time">{{ favorites.length }}</span>
      </button>
    </div>

    <!-- 收藏分组：没有收藏时整组不渲染 -->
    <div v-if="favorites.length && favOpen" class="sn-group">
      <div class="sn-label">收藏 · {{ favorites.length }}</div>

      <div
        v-for="d in favorites"
        :key="d.id"
        class="sn-item sn-item--fav"
        role="button"
        tabindex="0"
        :title="d.title"
        @click="openDoc(d.id)"
        @keydown.enter="openDoc(d.id)"
      >
        <button
          class="sn-fav"
          title="取消收藏"
          aria-label="取消收藏"
          :disabled="switching === d.id"
          @click.stop="unfavoriteFromList(d)"
        >
          <AppIcon name="spark" :size="15" />
        </button>
        <span class="sn-item__ell">{{ d.title }}</span>
      </div>
    </div>

    <div v-if="favoritesError" class="sn-note">{{ favoritesError }}</div>

    <div class="sn-group">
      <div class="sn-label">按课程</div>

      <template v-if="loadingCourses">
        <div v-for="i in 4" :key="i" class="sn-item sn-item--skeleton"><span class="sk" /></div>
      </template>

      <template v-else-if="!courses.length">
        <div class="sn-note">还没有课程。上传资料时会自动归入。</div>
      </template>

      <template v-else>
        <button
          v-for="c in courses"
          :key="c.id"
          class="sn-item"
          :class="{ 'is-active': query.courseId === c.id }"
          @click="pickCourse(c.id)"
        >
          <AppIcon name="review" :size="15" />
          <span class="sn-item__ell">{{ c.name }}</span>
          <span class="sn-item__time">{{ c.docCount }}</span>
        </button>
      </template>
    </div>

    <div class="sn-group">
      <div class="sn-label">状态</div>

      <button class="sn-item" :class="{ 'is-active': statusActive('PARSING') }" @click="pickStatus('PARSING')">
        <AppIcon name="refresh" :size="15" />
        <span class="sn-item__ell">处理队列</span>
      </button>

      <button class="sn-item" :class="{ 'is-active': statusActive('FAILED') }" @click="pickStatus('FAILED')">
        <AppIcon name="alert" :size="15" />
        <span class="sn-item__ell">需要重试</span>
      </button>
    </div>
  </div>
</template>

<style scoped lang="scss">
.sn-item--skeleton {
  pointer-events: none;
}

/* 收藏项：图标实心表示已收藏，点图标即取消 */
.sn-fav {
  display: grid;
  place-items: center;
  flex: 0 0 auto;
  width: 20px;
  height: 20px;
  padding: 0;
  border: none;
  border-radius: 4px;
  background: none;
  color: var(--primary);
  cursor: pointer;

  svg {
    fill: currentColor;
  }

  &:hover {
    background: var(--primary-soft);
  }

  &:disabled {
    opacity: 0.5;
    cursor: default;
  }
}

/* 已收藏时「已收藏」按钮的图标也点亮成实心 */
.is-fav-on {
  fill: currentColor;
}

.sk {
  display: block;
  height: 10px;
  width: 62%;
  border-radius: 4px;
  background: linear-gradient(90deg, var(--sunken) 25%, var(--head-bg) 45%, var(--sunken) 65%);
  background-size: 220% 100%;
  animation: shimmer 1.5s ease-in-out infinite;
}

@keyframes shimmer {
  0% {
    background-position: 200% 0;
  }
  100% {
    background-position: -200% 0;
  }
}
</style>
