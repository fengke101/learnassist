<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import AppIcon from '@/components/base/AppIcon.vue'
import { useTheme } from '@/composables/useTheme'
import { useAuthStore } from '@/stores/auth'
import { useLayoutStore } from '@/stores/layout'
import { documentApi } from '@/api/modules/document'
import { courseApi } from '@/api/modules/course'
import { searchApi } from '@/api/modules/search'
import { errorText, toast } from '@/utils/feedback'
import type { SearchResultItem } from '@/types/models'

const route = useRoute()
const router = useRouter()
const { current, THEMES, apply, init } = useTheme()
const auth = useAuthStore()
const layout = useLayoutStore()

const emit = defineEmits<{ (e: 'open-ai'): void }>()

/** 移动端（<768px）顶栏放不下操作区，收进「更多」浮层 */
const moreOpen = ref(false)

/* ---------------- 头像菜单 ---------------- */
const userMenuOpen = ref(false)

async function onLogout() {
  userMenuOpen.value = false
  await auth.logout()
  toast.success('已退出登录')
  void router.push('/login')
}

function goProfile() {
  userMenuOpen.value = false
  void router.push('/profile')
}

function goLogin() {
  userMenuOpen.value = false
  void router.push('/login')
}

const contextTitle = computed(() => (route.meta.title as string) || '工作台')

/* ---------------- 主题面板 ---------------- */
const themeOpen = ref(false)
const themeWrap = ref<HTMLElement | null>(null)

function pickTheme(key: typeof THEMES[number]['key']) {
  apply(key)
  themeOpen.value = false
}

/* ---------------- 新建文档 ---------------- */
const creating = ref(false)

async function onCreate() {
  if (creating.value) return
  creating.value = true
  try {
    await documentApi.createBlank()
    toast.success('已新建一份空白文档')
    router.push('/docs')
  } catch (e) {
    toast.error(errorText(e))
  } finally {
    creating.value = false
  }
}

/* ---------------- 上传资料 ---------------- */
const fileInput = ref<HTMLInputElement | null>(null)
const uploading = ref(false)
const uploadPercent = ref(0)

function triggerUpload() {
  if (uploading.value) return
  fileInput.value?.click()
}

async function onFilePicked(ev: Event) {
  const input = ev.target as HTMLInputElement
  const file = input.files?.[0]
  input.value = ''
  if (!file) return

  uploading.value = true
  uploadPercent.value = 0
  try {
    await documentApi.upload(file, {
      onProgress: (p) => {
        uploadPercent.value = p
      },
    })
    toast.success(`《${file.name}》已上传，正在解析`)
  } catch (e) {
    toast.error(errorText(e))
  } finally {
    uploading.value = false
    uploadPercent.value = 0
  }
}

/* ---------------- 导入课程 ---------------- */
const courseOpen = ref(false)
const courseName = ref('')
const importing = ref(false)

async function onImportCourse() {
  const name = courseName.value.trim()
  if (!name) {
    toast.info('先填课程名称')
    return
  }
  importing.value = true
  try {
    await courseApi.importCourse({ name })
    toast.success(`课程「${name}」已导入`)
    courseName.value = ''
    courseOpen.value = false
  } catch (e) {
    toast.error(errorText(e))
  } finally {
    importing.value = false
  }
}

/* ---------------- 搜索 ---------------- */
const searchOpen = ref(false)
const keyword = ref('')
const searching = ref(false)
const results = ref<SearchResultItem[]>([])
let searchTimer: number | null = null

watch(keyword, (k) => {
  if (searchTimer) window.clearTimeout(searchTimer)
  const q = k.trim()
  if (!q) {
    results.value = []
    searching.value = false
    return
  }
  searching.value = true
  searchTimer = window.setTimeout(async () => {
    try {
      results.value = await searchApi.query(q)
    } catch {
      results.value = []
    } finally {
      searching.value = false
    }
  }, 260)
})

const TYPE_LABEL: Record<SearchResultItem['type'], string> = {
  DOCUMENT: '文档',
  CONVERSATION: '对话',
  KNOWLEDGE: '知识点',
}

function pickResult(r: SearchResultItem) {
  searchOpen.value = false
  keyword.value = ''
  results.value = []
  if (r.type === 'DOCUMENT') router.push({ path: '/docs', query: { doc: String(r.id) } })
  else if (r.type === 'CONVERSATION') router.push('/chat')
}

function closePanels(e: MouseEvent) {
  const target = e.target as Node
  if (themeWrap.value && !themeWrap.value.contains(target)) themeOpen.value = false
  const el = e.target as HTMLElement
  if (!el.closest('.search-wrap')) searchOpen.value = false
  if (!el.closest('.course-wrap')) courseOpen.value = false
  if (!el.closest('.avatar-wrap')) userMenuOpen.value = false
  if (!el.closest('.actions')) moreOpen.value = false
}

onMounted(() => {
  init()
  document.addEventListener('click', closePanels)
})

onBeforeUnmount(() => {
  document.removeEventListener('click', closePanels)
  if (searchTimer) window.clearTimeout(searchTimer)
})
</script>

<template>
  <header class="topbar">
    <div class="brand">
      <div class="brand__mark">
        <AppIcon name="review" :size="15" :stroke-width="2.2" />
      </div>
      <span class="brand__name">LearnAssist</span>
    </div>

    <div class="vsep" />

    <div class="ctx">
      <span class="ctx__title">{{ contextTitle }}</span>
      <span class="ctx__dot" />
      <span class="ctx__save">已保存</span>
    </div>

    <div class="actions" :class="{ 'is-open': moreOpen }">
      <button class="tbtn" :disabled="creating" @click="onCreate">
        <AppIcon name="plus" :size="14" :stroke-width="2.2" />
        {{ creating ? '创建中…' : '新建' }}
      </button>

      <button class="tbtn" :disabled="uploading" @click="triggerUpload">
        <AppIcon name="upload" :size="14" />
        {{ uploading ? `上传中 ${uploadPercent}%` : '上传资料' }}
      </button>
      <input ref="fileInput" type="file" class="hidden-input" @change="onFilePicked" />

      <RouterLink to="/help" class="tbtn tbtn--mobile" @click="moreOpen = false">
        <AppIcon name="help" :size="14" />
        帮助中心
      </RouterLink>

      <div class="course-wrap">
        <button class="tbtn" @click.stop="courseOpen = !courseOpen">
          <AppIcon name="folder" :size="14" />
          导入课程
        </button>

        <div v-if="courseOpen" class="pop course-pop" @click.stop>
          <div class="pop__title">导入课程</div>
          <input
            v-model="courseName"
            class="pop__input"
            placeholder="课程名称，如「操作系统」"
            @keyup.enter="onImportCourse"
          />
          <div class="pop__actions">
            <button class="btn btn--sm" @click="courseOpen = false">取消</button>
            <button class="btn btn--sm btn--primary" :disabled="importing" @click="onImportCourse">
              {{ importing ? '导入中…' : '导入' }}
            </button>
          </div>
          <RouterLink
            to="/courses"
            style="display: block; margin-top: 8px; font-size: 11.5px; color: var(--primary)"
            @click="courseOpen = false"
          >管理全部课程 →</RouterLink>
        </div>
      </div>
    </div>

    <div class="tools">
      <div class="search-wrap">
        <div class="search" :class="{ 'is-open': searchOpen }">
          <AppIcon name="search" :size="15" class="search__ico" />
          <input
            v-model="keyword"
            class="search__input"
            placeholder="搜索文档、对话…"
            @focus="searchOpen = true"
          />
        </div>

        <div v-if="searchOpen" class="pop search-pop" @click.stop>
          <div v-if="searching" class="pop__hint">搜索中…</div>
          <div v-else-if="!keyword.trim()" class="pop__hint">输入关键词开始搜索</div>
          <div v-else-if="!results.length" class="pop__hint">没有找到相关内容</div>
          <template v-else>
            <button v-for="r in results" :key="r.type + r.id" class="result" @click="pickResult(r)">
              <span class="result__type">{{ TYPE_LABEL[r.type] }}</span>
              <span class="result__main">
                <span class="result__title">{{ r.title }}</span>
                <span v-if="r.snippet" class="result__snippet">{{ r.snippet }}</span>
              </span>
            </button>
          </template>
        </div>
      </div>

      <!-- 移动端专用：唤起 AI 面板抽屉 / 操作区浮层 -->
      <button
        v-if="layout.aiAvailable"
        type="button"
        class="icon-btn icon-btn--mobile"
        title="打开 AI 助手"
        @click="emit('open-ai')"
      >
        <AppIcon name="spark" :size="16" />
      </button>

      <button
        type="button"
        class="icon-btn icon-btn--mobile"
        title="更多操作"
        @click.stop="moreOpen = !moreOpen"
      >
        <AppIcon name="menu" :size="16" />
      </button>

      <div ref="themeWrap" class="theme">
        <button class="icon-btn" title="切换配色主题" @click.stop="themeOpen = !themeOpen">
          <AppIcon name="palette" :size="16" />
        </button>

        <div v-if="themeOpen" class="pop theme__pop" @click.stop>
          <div class="pop__title">配色主题</div>
          <button
            v-for="t in THEMES"
            :key="t.key"
            class="theme__opt"
            :class="{ 'is-active': current === t.key }"
            @click="pickTheme(t.key)"
          >
            <span class="theme__sw">
              <i v-for="(c, i) in t.swatch" :key="i" :style="{ background: c }" />
            </span>
            <span class="theme__label">
              {{ t.label }}
              <em>{{ t.desc }}</em>
            </span>
            <AppIcon v-if="current === t.key" name="check" :size="13" :stroke-width="3" class="theme__tick" />
          </button>
        </div>
      </div>

      <RouterLink to="/help" class="icon-btn icon-btn--help" title="帮助">
        <AppIcon name="help" :size="16" />
      </RouterLink>

      <div class="vsep" />

      <div class="avatar-wrap">
        <button
          class="avatar"
          :title="auth.isLoggedIn ? auth.displayName : '未登录'"
          @click.stop="userMenuOpen = !userMenuOpen"
        >
          {{ auth.initials }}
        </button>

        <div v-if="userMenuOpen" class="pop user-pop" @click.stop>
          <template v-if="auth.isLoggedIn">
            <div class="user-pop__head">
              <div class="user-pop__avatar">{{ auth.initials }}</div>
              <div class="user-pop__info">
                <div class="user-pop__name">{{ auth.displayName }}</div>
                <div class="user-pop__mail">{{ auth.user?.email || '未绑定邮箱' }}</div>
              </div>
            </div>
            <button class="user-pop__item" @click="goProfile">
              <AppIcon name="card" :size="14" />
              个人中心
            </button>
            <button class="user-pop__item user-pop__item--danger" @click="onLogout">
              <AppIcon name="chevron-right" :size="14" />
              退出登录
            </button>
          </template>

          <template v-else>
            <div class="user-pop__hint">当前未登录</div>
            <button class="user-pop__item" @click="goLogin">
              <AppIcon name="card" :size="14" />
              登录 / 注册
            </button>
          </template>
        </div>
      </div>
    </div>
  </header>
</template>

<style scoped lang="scss">
.topbar {
  display: flex;
  align-items: center;
  gap: 14px;
  padding: 0 14px;
  background: var(--card);
  border-bottom: 1px solid var(--line);
  z-index: 60;
}

.brand {
  display: flex;
  align-items: center;
  gap: 8px;

  &__mark {
    width: 26px;
    height: 26px;
    border-radius: 7px;
    background: var(--primary);
    color: #fff;
    display: grid;
    place-items: center;
  }

  &__name {
    font-size: var(--fs-body);
    font-weight: 650;
    letter-spacing: 0.2px;
    color: var(--text);
  }
}

.vsep {
  width: 1px;
  height: 18px;
  background: var(--line-2);
}

.ctx {
  display: flex;
  align-items: center;
  gap: 7px;
  font-size: 12.5px;
  color: var(--text-2);

  &__dot {
    width: 6px;
    height: 6px;
    border-radius: 50%;
    background: var(--green);
    box-shadow: 0 0 0 3px var(--green-soft);
  }

  &__save {
    font-size: 11.5px;
    color: var(--muted);
  }
}

.actions {
  display: flex;
  align-items: center;
  gap: 6px;
  margin-left: 6px;
}

.tbtn {
  display: flex;
  align-items: center;
  gap: 6px;
  height: 30px;
  padding: 0 10px;
  border: none;
  border-radius: var(--r-sm);
  background: none;
  color: var(--text-2);
  font-size: 12.5px;
  font-family: inherit;
  cursor: pointer;
  white-space: nowrap;
  transition: background 0.14s, color 0.14s;

  &:hover:not(:disabled) {
    background: var(--hover-bg);
    color: var(--text);
  }

  &:disabled {
    opacity: 0.6;
    cursor: default;
  }
}

.hidden-input {
  display: none;
}

.tools {
  margin-left: auto;
  display: flex;
  align-items: center;
  gap: 6px;
}

.icon-btn {
  width: 30px;
  height: 30px;
  display: grid;
  place-items: center;
  border: none;
  border-radius: var(--r-sm);
  background: none;
  color: var(--text-2);
  cursor: pointer;
  transition: background 0.14s, color 0.14s;

  &:hover {
    background: var(--hover-bg);
    color: var(--text);
  }
}

.avatar-wrap {
  position: relative;
}

.avatar {
  width: 26px;
  height: 26px;
  border-radius: 50%;
  background: var(--primary-soft);
  color: var(--primary);
  display: grid;
  place-items: center;
  font-size: 11.5px;
  font-weight: 650;
  border: 1px solid var(--primary-soft2);
  cursor: pointer;
  font-family: inherit;

  &:hover {
    background: var(--primary-soft2);
  }
}

.user-pop {
  right: 0;
  width: 208px;
  padding: 6px;

  &__head {
    display: flex;
    align-items: center;
    gap: 9px;
    padding: 8px 8px 10px;
    border-bottom: 1px solid var(--line);
    margin-bottom: 6px;
  }

  &__avatar {
    width: 30px;
    height: 30px;
    border-radius: 50%;
    background: var(--primary-soft);
    color: var(--primary);
    display: grid;
    place-items: center;
    font-size: 12px;
    font-weight: 650;
    flex: 0 0 30px;
  }

  &__info {
    min-width: 0;
  }

  &__name {
    font-size: 12.5px;
    font-weight: 600;
    color: var(--text);
    overflow: hidden;
    text-overflow: ellipsis;
    white-space: nowrap;
  }

  &__mail {
    font-size: 10.5px;
    color: var(--muted);
    overflow: hidden;
    text-overflow: ellipsis;
    white-space: nowrap;
  }

  &__hint {
    padding: 8px;
    font-size: 11.5px;
    color: var(--muted-2);
  }

  &__item {
    display: flex;
    align-items: center;
    gap: 8px;
    width: 100%;
    padding: 8px;
    border: none;
    border-radius: 6px;
    background: none;
    color: var(--text-2);
    font-size: 12.5px;
    font-family: inherit;
    text-align: left;
    cursor: pointer;

    &:hover {
      background: var(--hover-bg);
      color: var(--text);
    }

    &--danger:hover {
      background: var(--red-soft);
      color: var(--red);
    }
  }
}

.pop {
  position: absolute;
  top: 36px;
  background: var(--card);
  border: 1px solid var(--line);
  border-radius: 10px;
  box-shadow: var(--sh-2);
  padding: 8px;
  z-index: 120;

  &__title {
    font-size: 10px;
    color: var(--muted);
    padding: 4px 6px 7px;
    letter-spacing: 0.6px;
    font-weight: 600;
  }

  &__input {
    width: 100%;
    height: 30px;
    padding: 0 9px;
    border: 1px solid var(--line-2);
    border-radius: 6px;
    background: var(--card);
    color: var(--text);
    font-size: 12.5px;
    font-family: inherit;
    outline: none;

    &:focus {
      border-color: var(--primary);
    }
  }

  &__actions {
    display: flex;
    justify-content: flex-end;
    gap: 6px;
    margin-top: 8px;
  }

  &__hint {
    padding: 12px 8px;
    font-size: 11.5px;
    color: var(--muted-2);
    text-align: center;
  }
}

.course-wrap {
  position: relative;
}

.course-pop {
  left: 0;
  width: 236px;
}

.search-wrap {
  position: relative;
}

.search {
  display: flex;
  align-items: center;
  gap: 6px;
  height: 30px;
  padding: 0 9px;
  width: 150px;
  border: 1px solid transparent;
  border-radius: var(--r-sm);
  color: var(--muted);
  transition: width 0.18s, border-color 0.18s, background 0.18s;

  &__ico {
    flex: 0 0 15px;
  }

  &__input {
    width: 100%;
    border: none;
    outline: none;
    background: transparent;
    font-family: inherit;
    font-size: 12.5px;
    color: var(--text);

    &::placeholder {
      color: var(--muted-2);
    }
  }

  &.is-open {
    width: 240px;
    border-color: var(--primary);
    background: var(--card);
    box-shadow: 0 0 0 3px var(--primary-soft);
  }
}

.search-pop {
  right: 0;
  width: 300px;
  max-height: 320px;
  overflow-y: auto;
}

.result {
  display: flex;
  align-items: flex-start;
  gap: 8px;
  width: 100%;
  padding: 7px 8px;
  border: none;
  border-radius: 6px;
  background: none;
  text-align: left;
  cursor: pointer;
  font-family: inherit;

  &:hover {
    background: var(--hover-bg);
  }

  &__type {
    flex: 0 0 auto;
    font-size: 10px;
    font-weight: 600;
    color: var(--primary);
    background: var(--primary-soft);
    padding: 1px 6px;
    border-radius: 4px;
    margin-top: 1px;
  }

  &__main {
    min-width: 0;
    display: flex;
    flex-direction: column;
    gap: 1px;
  }

  &__title {
    font-size: 12px;
    color: var(--text);
    overflow: hidden;
    text-overflow: ellipsis;
    white-space: nowrap;
  }

  &__snippet {
    font-size: 10.5px;
    color: var(--muted);
  }
}

.theme {
  position: relative;

  &__pop {
    right: 0;
    width: 216px;
  }

  &__opt {
    display: flex;
    align-items: center;
    gap: 9px;
    width: 100%;
    padding: 7px 8px;
    border: none;
    border-radius: 6px;
    background: none;
    text-align: left;
    cursor: pointer;
    font-family: inherit;

    &:hover {
      background: var(--hover-bg);
    }

    &.is-active {
      background: var(--primary-soft);
    }
  }

  &__sw {
    display: flex;
    width: 27px;
    height: 18px;
    border-radius: 4px;
    overflow: hidden;
    border: 1px solid var(--line-2);
    flex: 0 0 27px;

    i {
      flex: 1;
      display: block;
    }
  }

  &__label {
    flex: 1;
    font-size: 12px;
    font-weight: 550;
    line-height: 1.35;
    color: var(--text);

    em {
      display: block;
      font-style: normal;
      font-size: 10px;
      color: var(--muted);
      font-weight: 400;
      margin-top: 1px;
    }
  }

  &__tick {
    color: var(--primary);
    flex: 0 0 13px;
  }
}
/* 移动端专用按钮，桌面上不出现 */
.icon-btn--mobile,
.tbtn--mobile {
  display: none;
}

/* ============ 768px 以下：顶栏只留 品牌标 / 搜索 / AI / 更多 / 头像 ============ */
@media (max-width: 767.98px) {
  .topbar {
    position: relative;
    gap: 8px;
    padding: 0 8px;
  }

  /* 页面标题各页自己有 page-head，顶栏这块在手机上是纯占位 */
  .brand__name,
  .ctx,
  .vsep,
  .theme,
  .icon-btn--help {
    display: none;
  }

  .search-wrap {
    flex: 1 1 auto;
    min-width: 0;
  }

  .search,
  .search.is-open {
    width: 100%;
    height: 36px;
  }

  /* 搜索结果直接铺满屏宽，别挂在窄输入框上 */
  .search-pop {
    position: fixed;
    left: 8px;
    right: 8px;
    top: 52px;
    width: auto;
    max-height: 60vh;
  }

  .tools {
    gap: 4px;
  }

  .icon-btn {
    width: var(--tap, 44px);
    height: var(--tap, 44px);
  }

  .icon-btn--mobile {
    display: grid;
  }

  .tbtn--mobile {
    display: flex;
  }

  .avatar {
    width: var(--tap, 44px);
    height: var(--tap, 44px);
    font-size: 13px;
  }

  /* 新建 / 上传资料 / 导入课程 收进「更多」浮层，省下顶栏宽度 */
  .actions {
    position: absolute;
    top: calc(100% + 4px);
    right: 8px;
    left: 8px;
    margin-left: 0;
    display: none;
    flex-direction: column;
    align-items: stretch;
    gap: 2px;
    padding: 6px;
    background: var(--card);
    border: 1px solid var(--line);
    border-radius: 10px;
    box-shadow: var(--sh-2);
    z-index: 130;

    &.is-open {
      display: flex;
    }

    .tbtn {
      width: 100%;
      height: var(--tap, 44px);
      justify-content: flex-start;
      padding: 0 10px;
      font-size: var(--fs-body);
    }
  }

  .course-wrap {
    width: 100%;
  }

  /* 浮层里不再弹出二级浮层，直接内联展开 */
  .course-pop {
    position: static;
    width: 100%;
    margin-top: 6px;
    box-shadow: none;
  }
}
</style>
