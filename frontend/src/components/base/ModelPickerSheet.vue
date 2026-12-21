<script setup lang="ts">
import { computed, nextTick, ref, watch } from 'vue'
import AppIcon from '@/components/base/AppIcon.vue'
import type { ModelPickerGroup, ModelPickerItem } from '@/types/models'

const props = withDefaults(
  defineProps<{
    open: boolean
    title?: string
    groups: ModelPickerGroup[]
    searchPlaceholder?: string
    emptyText?: string
    /** 搜索词没有精确匹配时，允许把它当自定义模型名提交（设置页添加自定义模型） */
    allowCustom?: boolean
    customPrefix?: string
  }>(),
  {
    title: '选择模型',
    searchPlaceholder: '搜索模型…',
    emptyText: '暂无可选模型',
    allowCustom: false,
    customPrefix: '添加自定义模型',
  },
)

const emit = defineEmits<{
  (e: 'update:open', v: boolean): void
  (e: 'pick', item: ModelPickerItem): void
  (e: 'custom', name: string): void
}>()

const q = ref('')
const inputRef = ref<HTMLInputElement | null>(null)

watch(
  () => props.open,
  async (v) => {
    if (v) {
      q.value = ''
      await nextTick()
      inputRef.value?.focus()
    }
  },
)

const keyword = computed(() => q.value.trim())

const filtered = computed<ModelPickerGroup[]>(() => {
  const kw = keyword.value.toLowerCase()
  if (!kw) return props.groups
  return props.groups
    .map((g) => ({
      label: g.label,
      items: g.items.filter((it) =>
        `${it.label} ${it.sublabel ?? ''} ${g.label}`.toLowerCase().includes(kw),
      ),
    }))
    .filter((g) => g.items.length)
})

const exactMatch = computed(() => {
  const kw = keyword.value.toLowerCase()
  if (!kw) return true
  return props.groups.some((g) => g.items.some((it) => it.label.toLowerCase() === kw))
})

function close() {
  emit('update:open', false)
}

function pick(it: ModelPickerItem) {
  emit('pick', it)
}

function applyCustom() {
  const name = keyword.value
  if (!name) return
  emit('custom', name)
  q.value = ''
}

function onEnter() {
  const all = filtered.value.flatMap((g) => g.items)
  if (all.length === 1) {
    pick(all[0]!)
  } else if (props.allowCustom && !exactMatch.value && keyword.value) {
    applyCustom()
  }
}
</script>

<template>
  <Teleport to="body">
    <Transition name="msheet">
      <div v-if="open" class="msheet" role="dialog" aria-modal="true" @click.self="close">
        <div class="msheet__panel">
          <div class="msheet__head">
            <span class="msheet__title">{{ title }}</span>
            <button class="msheet__close" type="button" aria-label="关闭" @click="close">
              <AppIcon name="x" :size="16" />
            </button>
          </div>

          <label class="msheet__search">
            <AppIcon name="search" :size="14" />
            <input
              ref="inputRef"
              v-model="q"
              type="text"
              autocomplete="off"
              :placeholder="searchPlaceholder"
              @keydown.enter.prevent="onEnter"
            />
            <button v-if="q" class="msheet__clear" type="button" aria-label="清空" @click="q = ''">
              <AppIcon name="x" :size="11" />
            </button>
          </label>

          <div class="msheet__body">
            <slot name="top" />

            <div v-if="!filtered.length" class="msheet__empty">
              {{ keyword ? '没有匹配「' + keyword + '」的模型' : emptyText }}
            </div>

            <section v-for="g in filtered" :key="g.label" class="msheet__group">
              <div class="msheet__glabel">{{ g.label }}</div>
              <button
                v-for="it in g.items"
                :key="it.key"
                class="msheet__item"
                :class="{ 'is-selected': it.selected }"
                type="button"
                @click="pick(it)"
              >
                <span class="msheet__imain">
                  <span class="msheet__iname">{{ it.label }}</span>
                  <span v-if="it.sublabel" class="msheet__isub">{{ it.sublabel }}</span>
                </span>
                <span v-for="t in it.tags ?? []" :key="t" class="msheet__tag">{{ t }}</span>
                <AppIcon v-if="it.selected" name="check" :size="14" class="msheet__check" />
              </button>
            </section>

            <button
              v-if="allowCustom && keyword && !exactMatch"
              class="msheet__custom"
              type="button"
              @click="applyCustom"
            >
              <AppIcon name="plus" :size="13" />
              <span>{{ customPrefix }}「{{ keyword }}」</span>
            </button>

            <slot name="bottom" />
          </div>

          <div v-if="$slots.footer" class="msheet__foot">
            <slot name="footer" />
          </div>
        </div>
      </div>
    </Transition>
  </Teleport>
</template>

<style scoped lang="scss">
.msheet {
  position: fixed;
  inset: 0;
  z-index: 3000;
  display: flex;
  align-items: flex-end;
  justify-content: center;
  background: rgba(24, 20, 16, 0.42);
}

.msheet__panel {
  width: 100%;
  max-width: 560px;
  max-height: min(84vh, 720px);
  display: flex;
  flex-direction: column;
  background: var(--card);
  border-radius: 18px 18px 0 0;
  box-shadow: 0 -8px 40px rgba(0, 0, 0, 0.2);
  overflow: hidden;
}

@media (min-width: 768px) {
  .msheet {
    align-items: center;
    padding: 24px;
  }

  .msheet__panel {
    max-height: min(82vh, 680px);
    border-radius: 16px;
  }
}

.msheet__head {
  flex: 0 0 auto;
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 14px 12px 6px 16px;
}

.msheet__title {
  font-size: 15px;
  font-weight: 700;
  color: var(--text);
}

.msheet__close {
  width: 34px;
  height: 34px;
  display: grid;
  place-items: center;
  border: 0;
  border-radius: 8px;
  background: transparent;
  color: var(--muted);
  cursor: pointer;
}

.msheet__search {
  flex: 0 0 auto;
  display: flex;
  align-items: center;
  gap: 8px;
  margin: 0 16px 8px;
  padding: 0 10px;
  height: 42px;
  border-radius: 10px;
  background: var(--sunken);
  color: var(--muted);

  input {
    flex: 1;
    min-width: 0;
    border: 0;
    outline: 0;
    background: transparent;
    color: var(--text);
    font-size: 14px;
    font-family: inherit;
  }
}

.msheet__clear {
  width: 24px;
  height: 24px;
  display: grid;
  place-items: center;
  border: 0;
  border-radius: 50%;
  background: transparent;
  color: var(--muted);
  cursor: pointer;
}

.msheet__body {
  flex: 1;
  min-height: 0;
  overflow-y: auto;
  -webkit-overflow-scrolling: touch;
  padding: 2px 8px 12px;
}

.msheet__empty {
  padding: 28px 12px;
  text-align: center;
  color: var(--muted);
  font-size: 13px;
  line-height: 1.6;
}

.msheet__glabel {
  padding: 10px 8px 4px;
  font-size: 11px;
  font-weight: 600;
  color: var(--muted);
  letter-spacing: 0.02em;
}

.msheet__item {
  width: 100%;
  min-height: 44px;
  display: flex;
  align-items: center;
  gap: 6px;
  padding: 8px 10px;
  border: 0;
  border-radius: 10px;
  background: transparent;
  color: var(--text);
  font-size: 14px;
  font-family: inherit;
  text-align: left;
  cursor: pointer;

  &:hover {
    background: var(--sunken);
  }

  &.is-selected {
    background: var(--primary-soft);
    color: var(--primary);
    font-weight: 600;
  }
}

.msheet__imain {
  flex: 1;
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: 1px;
}

.msheet__iname {
  overflow-wrap: anywhere;
  line-height: 1.35;
}

.msheet__isub {
  font-size: 11px;
  font-weight: 400;
  color: var(--muted);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.msheet__tag {
  flex: 0 0 auto;
  padding: 2px 6px;
  border-radius: 5px;
  background: var(--sunken);
  color: var(--text-2);
  font-size: 10px;
  font-weight: 500;
  white-space: nowrap;
}

.msheet__item.is-selected .msheet__tag {
  background: var(--card);
}

.msheet__check {
  flex: 0 0 auto;
  color: var(--primary);
}

.msheet__custom {
  width: calc(100% - 16px);
  min-height: 42px;
  margin: 8px;
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 6px;
  padding: 6px 10px;
  border: 1px dashed var(--line);
  border-radius: 10px;
  background: transparent;
  color: var(--primary);
  font-size: 13px;
  font-family: inherit;
  cursor: pointer;
  overflow-wrap: anywhere;
}

.msheet__foot {
  flex: 0 0 auto;
  display: flex;
  align-items: center;
  justify-content: flex-end;
  flex-wrap: wrap;
  gap: 8px;
  padding: 10px 16px calc(14px + env(safe-area-inset-bottom, 0px));
  border-top: 1px solid var(--line);
}

.msheet-enter-active,
.msheet-leave-active {
  transition: opacity 0.18s ease;
}

.msheet-enter-active .msheet__panel,
.msheet-leave-active .msheet__panel {
  transition: transform 0.22s ease;
}

.msheet-enter-from,
.msheet-leave-to {
  opacity: 0;
}

.msheet-enter-from .msheet__panel,
.msheet-leave-to .msheet__panel {
  transform: translateY(28px);
}
</style>
