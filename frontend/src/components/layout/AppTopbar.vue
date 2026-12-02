<script setup lang="ts">
import { computed, ref, onMounted, onBeforeUnmount } from 'vue'
import { useRoute } from 'vue-router'
import AppIcon from '@/components/base/AppIcon.vue'
import { useTheme } from '@/composables/useTheme'

const route = useRoute()
const { current, THEMES, apply, init } = useTheme()

const themeOpen = ref(false)
const themeWrap = ref<HTMLElement | null>(null)

const contextTitle = computed(() => (route.meta.title as string) || '工作台')

function closeOnOutside(e: MouseEvent) {
  if (!themeOpen.value) return
  if (themeWrap.value && !themeWrap.value.contains(e.target as Node)) themeOpen.value = false
}

function pickTheme(key: typeof THEMES[number]['key']) {
  apply(key)
  themeOpen.value = false
}

onMounted(() => {
  init()
  document.addEventListener('click', closeOnOutside)
})

onBeforeUnmount(() => document.removeEventListener('click', closeOnOutside))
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

    <div class="actions">
      <button class="tbtn">
        <AppIcon name="plus" :size="14" :stroke-width="2.2" />
        新建
      </button>
      <button class="tbtn">
        <AppIcon name="upload" :size="14" />
        上传资料
      </button>
      <button class="tbtn">
        <AppIcon name="folder" :size="14" />
        导入课程
      </button>
    </div>

    <div class="tools">
      <div ref="themeWrap" class="theme">
        <button class="icon-btn" title="切换配色主题" @click.stop="themeOpen = !themeOpen">
          <AppIcon name="palette" :size="16" />
        </button>

        <div v-if="themeOpen" class="theme__pop">
          <div class="theme__title">配色主题</div>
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

      <button class="icon-btn" title="搜索"><AppIcon name="search" :size="16" /></button>
      <button class="icon-btn" title="帮助"><AppIcon name="help" :size="16" /></button>
      <div class="vsep" />
      <div class="avatar">董</div>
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
  z-index: 30;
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
    font-size: 13.5px;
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
  transition: background 0.14s, color 0.14s;

  &:hover {
    background: var(--hover-bg);
    color: var(--text);
  }
}

.tools {
  margin-left: auto;
  display: flex;
  align-items: center;
  gap: 4px;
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
}

.theme {
  position: relative;

  &__pop {
    position: absolute;
    right: 0;
    top: 34px;
    width: 216px;
    background: var(--card);
    border: 1px solid var(--line);
    border-radius: 10px;
    box-shadow: var(--sh-2);
    padding: 6px;
    z-index: 120;
  }

  &__title {
    font-size: 10px;
    color: var(--muted);
    padding: 6px 8px 7px;
    letter-spacing: 0.6px;
    font-weight: 600;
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
</style>
