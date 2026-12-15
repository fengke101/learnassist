<script setup lang="ts">
import { computed, onMounted, onUnmounted, ref } from 'vue'
import AppIcon from '@/components/base/AppIcon.vue'
import { presetApi, type Preset, type PresetPackage } from '@/api/modules/preset'
import { useAsync } from '@/composables/useAsync'
import { useLayoutStore } from '@/stores/layout'
import { errorText, toast } from '@/utils/feedback'

// 工坊是一个浏览型页面，没有目录也没有对话，把两侧宽度让给卡片网格
const layout = useLayoutStore()
onMounted(() => {
  layout.setSidebarVisible(false)
  layout.setAiAvailable(false)
})
onUnmounted(() => {
  layout.setSidebarVisible(true)
  layout.setAiAvailable(true)
})

const { data: items, loading, error, reload } = useAsync<Preset[]>(() => presetApi.market(), [])

const OFFICIAL = 'LearnAssist 官方'

type Filter = 'all' | 'official' | 'community' | 'mine'
const filter = ref<Filter>('all')

const FILTERS: { key: Filter; label: string }[] = [
  { key: 'all', label: '全部' },
  { key: 'official', label: '官方' },
  { key: 'community', label: '社区' },
  { key: 'mine', label: '我的' },
]

const shown = computed(() => {
  const list = items.value
  switch (filter.value) {
    case 'official':
      return list.filter((p) => p.author === OFFICIAL)
    case 'community':
      return list.filter((p) => p.author !== OFFICIAL)
    case 'mine':
      return list.filter((p) => p.mine)
    default:
      return list
  }
})

/* ---------------- 安装 ---------------- */

const installing = ref<number | null>(null)

async function install(p: Preset) {
  if (installing.value != null) return
  installing.value = p.id
  try {
    // 导出一份完整包再导入，走的是和「分享文件」完全相同的路径，
    // 不用为工坊单独维护一套复制逻辑
    const pkg = await presetApi.exportPackage(p.id)
    const created = await presetApi.importPackage(pkg)
    toast.success('已安装「' + created.name + '」，去对话页的预设下拉里就能选到')
    await reload()
  } catch (e) {
    toast.error(errorText(e))
  } finally {
    installing.value = null
  }
}

/* ---------------- 发布 ---------------- */

async function togglePublish(p: Preset) {
  try {
    await presetApi.publish(p.id, !p.published)
    toast.success(p.published ? '已从工坊撤下' : '已发布到工坊')
    await reload()
  } catch (e) {
    toast.error(errorText(e))
  }
}

/* ---------------- 导入本地包 ---------------- */

const fileInput = ref<HTMLInputElement | null>(null)
const importing = ref(false)

function pickFile() {
  fileInput.value?.click()
}

async function onFile(e: Event) {
  const input = e.target as HTMLInputElement
  const file = input.files?.[0]
  input.value = ''
  if (!file) return

  importing.value = true
  try {
    const text = await file.text()
    let pkg: PresetPackage
    try {
      pkg = JSON.parse(text) as PresetPackage
    } catch {
      throw new Error('这个文件不是合法的 JSON')
    }
    if (!pkg || typeof pkg.name !== 'string' || !pkg.name.trim()) {
      throw new Error('这不像是一个预设包：缺少 name 字段')
    }
    const created = await presetApi.importPackage(pkg)
    toast.success('已导入「' + created.name + '」')
    await reload()
  } catch (e) {
    toast.error(errorText(e))
  } finally {
    importing.value = false
  }
}

/* ---------------- 展示辅助 ---------------- */

function levelText(p: Preset) {
  return p.helpLevel === 'AUTO' ? '跟随规则' : p.helpLevel
}

function levelHint(p: Preset) {
  return (
    { L1: '直接解答', L2: '给提示', L3: '引导思考', AUTO: '按学习状态自动调节' } as Record<string, string>
  )[p.helpLevel] ?? ''
}

function tagList(p: Preset) {
  return (p.tags ?? '')
    .split(',')
    .map((t) => t.trim())
    .filter(Boolean)
}
</script>

<template>
  <div class="ws">
    <header class="ws__head">
      <div>
        <h1 class="ws__title">创意工坊</h1>
        <p class="ws__sub">
          一套预设就是一套教学人格：提示词、请求参数、帮助强度打包在一起。
          装上就能在对话页直接选用，也可以把自己的导出去分享给别人。
        </p>
      </div>
      <button class="btn btn--sm" :disabled="importing" @click="pickFile">
        <AppIcon name="upload" :size="12" />{{ importing ? '导入中…' : '导入本地包' }}
      </button>
      <input ref="fileInput" type="file" accept=".json,application/json" hidden @change="onFile" />
    </header>

    <div class="ws__filters">
      <button
        v-for="f in FILTERS"
        :key="f.key"
        class="ws__filter"
        :class="{ 'is-on': filter === f.key }"
        @click="filter = f.key"
      >
        {{ f.label }}
      </button>
      <span class="ws__count">{{ shown.length }} 个包</span>
    </div>

    <div class="ws__body">
      <div v-if="loading" class="ws__grid">
        <div v-for="i in 6" :key="i" class="sk sk--card" />
      </div>

      <div v-else-if="error" class="state">
        <span>{{ error }}</span>
        <button class="btn btn--sm" @click="reload()">重试</button>
      </div>

      <div v-else-if="!shown.length" class="state">
        <AppIcon name="palette" :size="26" />
        <span>{{ filter === 'mine' ? '你还没有发布过预设包' : '这里还没有预设包' }}</span>
        <span class="ws__empty-hint">
          在设置页把自建预设发布出来，或导入一个别人给的 .json 包
        </span>
      </div>

      <div v-else class="ws__grid">
        <article v-for="p in shown" :key="p.id" class="pkg">
          <div class="pkg__top">
            <span class="badge" :class="'badge--' + p.helpLevel.toLowerCase()">{{ levelText(p) }}</span>
            <span v-if="p.mine" class="pkg__own">我的</span>
            <span class="pkg__ver">v{{ p.version ?? '1.0' }}</span>
          </div>

          <h3 class="pkg__name">{{ p.name }}</h3>
          <p class="pkg__desc">{{ p.description || '这个包没有写说明' }}</p>

          <div v-if="tagList(p).length" class="pkg__tags">
            <span v-for="t in tagList(p)" :key="t" class="chip chip--static">{{ t }}</span>
          </div>

          <div class="pkg__foot">
            <span class="pkg__meta">
              {{ p.author || '匿名' }} · {{ p.installCount ?? 0 }} 次安装
            </span>
            <button
              v-if="!p.mine"
              class="btn btn--sm btn--primary"
              :disabled="installing === p.id"
              @click="install(p)"
            >
              {{ installing === p.id ? '安装中…' : '安装' }}
            </button>
            <button v-else class="btn btn--sm" @click="togglePublish(p)">从工坊撤下</button>
          </div>

          <div class="pkg__hint">{{ levelHint(p) }}</div>
        </article>
      </div>
    </div>
  </div>
</template>

<style scoped lang="scss">
.ws {
  height: 100%;
  overflow-y: auto;
  padding: 26px 30px 40px;

  &__head {
    display: flex;
    align-items: flex-start;
    gap: 16px;
    margin-bottom: 20px;
  }

  &__title {
    font-size: 19px;
    font-weight: 700;
    color: var(--text);
    margin: 0 0 6px;
  }

  &__sub {
    font-size: 12px;
    line-height: 1.7;
    color: var(--muted);
    margin: 0;
    max-width: 620px;
  }

  &__head .btn {
    margin-left: auto;
    flex: 0 0 auto;
  }

  &__filters {
    display: flex;
    align-items: center;
    gap: 6px;
    margin-bottom: 16px;
  }

  &__filter {
    height: 26px;
    padding: 0 12px;
    border: 1px solid var(--line-2);
    border-radius: 13px;
    background: var(--card);
    color: var(--muted);
    font-family: inherit;
    font-size: 11.5px;
    cursor: pointer;
    transition: 0.14s;

    &:hover {
      color: var(--text);
    }

    &.is-on {
      background: var(--primary);
      border-color: var(--primary);
      color: #fff;
      font-weight: 600;
    }
  }

  &__count {
    margin-left: auto;
    font-size: 11px;
    color: var(--muted-2);
  }

  &__grid {
    display: grid;
    grid-template-columns: repeat(auto-fill, minmax(280px, 1fr));
    gap: 14px;
  }

  &__empty-hint {
    font-size: 11.5px;
    color: var(--muted-2);
  }
}

.pkg {
  display: flex;
  flex-direction: column;
  border: 1px solid var(--line);
  border-radius: var(--r);
  background: var(--card);
  padding: 14px 15px 12px;
  transition: 0.15s;

  &:hover {
    border-color: var(--line-2);
    box-shadow: 0 2px 10px rgba(44, 40, 37, 0.06);
  }

  &__top {
    display: flex;
    align-items: center;
    gap: 6px;
    margin-bottom: 8px;
  }

  &__own {
    font-size: 10px;
    color: var(--primary);
    border: 1px solid var(--primary-soft);
    background: var(--primary-soft);
    border-radius: 4px;
    padding: 1px 5px;
  }

  &__ver {
    margin-left: auto;
    font-size: 10px;
    color: var(--muted-2);
    font-variant-numeric: tabular-nums;
  }

  &__name {
    font-size: var(--fs-body);
    font-weight: 650;
    color: var(--text);
    margin: 0 0 5px;
  }

  &__desc {
    font-size: 11.5px;
    line-height: 1.65;
    color: var(--muted);
    margin: 0 0 10px;
    display: -webkit-box;
    -webkit-line-clamp: 2;
    -webkit-box-orient: vertical;
    overflow: hidden;
    min-height: 37px;
  }

  &__tags {
    display: flex;
    flex-wrap: wrap;
    gap: 4px;
    margin-bottom: 10px;

    .chip {
      font-size: 10px;
      padding: 1px 6px;
    }
  }

  &__foot {
    display: flex;
    align-items: center;
    gap: 8px;
    margin-top: auto;
    padding-top: 10px;
    border-top: 1px solid var(--line);
  }

  &__meta {
    flex: 1;
    font-size: 10.5px;
    color: var(--muted-2);
    overflow: hidden;
    text-overflow: ellipsis;
    white-space: nowrap;
  }

  &__hint {
    margin-top: 6px;
    font-size: 10px;
    color: var(--muted-2);
  }
}
</style>
