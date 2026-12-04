<script setup lang="ts">
import { computed, onMounted, onUnmounted, reactive, ref, watch } from 'vue'
import AppIcon from '@/components/base/AppIcon.vue'
import { llmConfigApi } from '@/api/modules/llmConfig'
import { useAsync } from '@/composables/useAsync'
import { useLayoutStore } from '@/stores/layout'
import { errorText, toast } from '@/utils/feedback'
import type { ConnectionTestResult, LlmConfig, LlmScope, ProviderPreset } from '@/types/models'

const layout = useLayoutStore()
// 设置页是表单为主，右侧 AI 面板会挤压双列表单，直接收起
onMounted(() => layout.setAiAvailable(false))
onUnmounted(() => layout.setAiAvailable(true))

const { data: presets, loading: loadingPresets } = useAsync<ProviderPreset[]>(
  () => llmConfigApi.presets(),
  [],
)
const { data: configs, loading: loadingConfigs, reload: reloadConfigs } = useAsync<LlmConfig[]>(
  () => llmConfigApi.list(),
  [],
)

const picked = ref<string>('deepseek')
const form = reactive({
  name: '',
  scope: 'CHAT' as LlmScope,
  baseUrl: '',
  apiKey: '',
  model: '',
})

const pickedPreset = computed(() => presets.value.find((p) => p.key === picked.value) ?? null)

const modelOptions = computed(() => {
  const p = pickedPreset.value
  if (!p) return []
  return form.scope === 'EMBED' ? p.embedModels : p.chatModels
})

// 选厂商时自动带出 Base URL 与默认模型。
// immediate 让首屏也走一次：预设是异步加载的，等它到了要补填。
watch(
  [picked, () => form.scope, () => presets.value.length],
  () => {
    const p = pickedPreset.value
    if (!p) return
    form.baseUrl = p.baseUrl
    if (!form.name) form.name = p.name
    const models = form.scope === 'EMBED' ? p.embedModels : p.chatModels
    form.model = models[0] ?? ''
  },
  { immediate: true },
)

/* ---------------- 新增 / 编辑 / 保存 ---------------- */
const editingId = ref<number | null>(null)
const saving = ref(false)

function startCreate() {
  editingId.value = null
  form.name = ''
  form.apiKey = ''
  picked.value = 'deepseek'
}

function startEdit(c: LlmConfig) {
  editingId.value = c.id
  form.name = c.name
  form.scope = c.scope
  form.baseUrl = c.baseUrl
  form.model = c.model
  form.apiKey = ''
}

async function onSave() {
  if (!form.name.trim()) {
    toast.info('先给这套配置起个名字')
    return
  }
  if (!form.baseUrl.trim()) {
    toast.info('填写 Base URL')
    return
  }
  if (!form.model) {
    toast.info('选择或填写模型名')
    return
  }
  if (editingId.value == null && !form.apiKey.trim()) {
    toast.info('新建配置需要填写 API Key')
    return
  }
  saving.value = true
  try {
    await llmConfigApi.save(
      {
        name: form.name.trim(),
        scope: form.scope,
        baseUrl: form.baseUrl.trim(),
        apiKey: form.apiKey.trim() || undefined,
        model: form.model,
        isDefault: !configs.value.length,
      },
      editingId.value ?? undefined,
    )
    toast.success(editingId.value ? '配置已更新' : '配置已保存')
    form.apiKey = ''
    await reloadConfigs()
  } catch (e) {
    toast.error(errorText(e))
  } finally {
    saving.value = false
  }
}

async function onRemoveConfig(c: LlmConfig) {
  if (!window.confirm('确定删除配置「' + c.name + '」？')) return
  try {
    await llmConfigApi.remove(c.id)
    toast.success('已删除')
    await reloadConfigs()
  } catch (e) {
    toast.error(errorText(e))
  }
}

const testing = ref(false)
const testResult = ref<ConnectionTestResult | null>(null)
const testError = ref('')

async function onTest() {
  const target = configs.value.find((c) => c.isDefault) ?? configs.value[0]
  if (!target) {
    testError.value = '还没有可测试的配置，先保存一个'
    return
  }
  testing.value = true
  testError.value = ''
  try {
    testResult.value = await llmConfigApi.test(target.id)
  } catch (e) {
    testError.value = e instanceof Error ? e.message : '连接失败'
    testResult.value = null
  } finally {
    testing.value = false
  }
}

const scopeLabel: Record<LlmScope, string> = { CHAT: '对话', EMBED: '向量', ASR: '语音' }
</script>

<template>
  <div>
    <div class="page-head">
      <div>
        <h1 class="page-head__title">模型配置</h1>
        <p class="page-head__sub">使用你自己的 API Key。密钥加密存储，不会上传、不会写入日志。</p>
      </div>
      <div class="page-head__actions">
        <button class="btn btn--primary" @click="startCreate"><AppIcon name="plus" :size="14" />新增配置</button>
      </div>
    </div>

    <section id="set-provider" class="card block">
      <div class="block__head">
        <span class="block__title">选择厂商</span>
        <span class="block__sub">选中后自动填写 Base URL</span>
      </div>

      <div v-if="loadingPresets" class="providers">
        <div v-for="i in 8" :key="i" class="provider provider--skeleton"><span class="sk" /></div>
      </div>

      <div v-else class="providers">
        <button
          v-for="p in presets"
          :key="p.key"
          class="provider"
          :class="{ 'is-active': picked === p.key }"
          @click="picked = p.key"
        >
          <span class="provider__name">{{ p.name }}</span>
          <span class="provider__host">{{ p.baseUrl || '手动填写' }}</span>
        </button>
      </div>
    </section>

    <div class="cols">
      <section id="set-params" class="card block">
        <div class="block__head"><span class="block__title">连接参数</span></div>
        <div class="form">
          <label class="field">
            <span>配置名称</span>
            <input v-model="form.name" class="input" :placeholder="pickedPreset?.name ?? '给这套配置起个名'" />
          </label>

          <label class="field">
            <span>用途</span>
            <div class="seg">
              <button
                v-for="s in (['CHAT', 'EMBED', 'ASR'] as LlmScope[])"
                :key="s"
                :class="{ 'is-active': form.scope === s }"
                @click="form.scope = s"
              >
                {{ scopeLabel[s] }}
              </button>
            </div>
          </label>

          <label class="field">
            <span>Base URL</span>
            <input v-model="form.baseUrl" class="input input--mono" />
          </label>

          <label class="field">
            <span>API Key</span>
            <div class="key-wrap">
              <input v-model="form.apiKey" type="password" class="input input--mono" placeholder="sk-…" />
              <span class="key-badge"><AppIcon name="shield" :size="11" />已加密</span>
            </div>
            <small class="hint">密钥使用 AES-256-GCM 加密存储，仅在调用时于内存解密</small>
          </label>

          <label class="field">
            <span>模型</span>
            <select v-model="form.model" class="input">
              <option v-if="!modelOptions.length" value="">先选择厂商</option>
              <option v-for="m in modelOptions" :key="m" :value="m">{{ m }}</option>
            </select>
          </label>

          <div class="form__actions">
            <button class="btn" :disabled="testing" @click="onTest">
              {{ testing ? '测试中…' : '测试连接' }}
            </button>
            <button class="btn btn--primary" :disabled="saving" @click="onSave">
              {{ saving ? '保存中…' : editingId ? '更新配置' : '保存配置' }}
            </button>
          </div>

          <div v-if="testError" class="test-err">{{ testError }}</div>
        </div>
      </section>

      <div class="col-right">
        <section class="card block">
          <div class="block__head">
            <template v-if="testResult">
              <span class="badge" :class="testResult.ok ? 'badge--ok' : 'badge--err'">
                {{ testResult.ok ? '连接成功' : '连接失败' }}
              </span>
              <span class="block__sub block__sub--right">延迟 {{ testResult.latencyMs }} ms</span>
            </template>
            <template v-else>
              <span class="block__title">连接测试</span>
              <span class="block__sub block__sub--right">点左侧按钮开始</span>
            </template>
          </div>

          <div v-if="testResult" class="result">
            <div class="result__row"><span>可用模型</span><b>{{ testResult.models.join('、') }}</b></div>
            <div class="result__row">
              <span>最小调用</span><b>输入 {{ testResult.tokenIn }} / 输出 {{ testResult.tokenOut }} tokens</b>
            </div>
            <div class="result__row"><span>试调用消耗</span><b>约 {{ testResult.costEstimate }} 元</b></div>
            <div class="result__caps">
              <span class="caps-label">能力探测</span>
              <div class="caps">
                <span class="badge badge--plain" :class="testResult.capabilities.stream ? 'badge--ok' : 'badge--wait'">
                  流式输出
                </span>
                <span class="badge badge--plain" :class="testResult.capabilities.jsonMode ? 'badge--ok' : 'badge--wait'">
                  JSON 模式
                </span>
                <span class="badge badge--plain" :class="testResult.capabilities.systemRole ? 'badge--ok' : 'badge--wait'">
                  System 角色
                </span>
                <span class="badge badge--plain" :class="testResult.capabilities.toolCall ? 'badge--ok' : 'badge--wait'">
                  工具调用
                </span>
              </div>
            </div>
          </div>

          <div v-else class="empty">
            <div class="empty__ico"><AppIcon name="card" :size="22" /></div>
            <div class="empty__desc">保存配置后点「测试连接」，这里会显示延迟、可用模型与能力探测结果。</div>
          </div>
        </section>

        <section id="set-models" class="card block">
          <div class="block__head">
            <span class="block__title">已配置的模型</span>
            <span class="block__sub">{{ configs.length }} 个</span>
            <button class="block__refresh" @click="reloadConfigs()"><AppIcon name="refresh" :size="13" /></button>
          </div>

          <div v-if="loadingConfigs" class="models">
            <div v-for="i in 3" :key="i" class="model model--skeleton"><span class="sk" /></div>
          </div>

          <div v-else-if="!configs.length" class="empty">
            <div class="empty__ico"><AppIcon name="card" :size="22" /></div>
            <div class="empty__title">还没有配置任何模型</div>
            <div class="empty__desc">先在左边选一个厂商，填入自己的 API Key 并保存。</div>
          </div>

          <div v-else class="models">
            <div v-for="c in configs" :key="c.id" class="model" @click="startEdit(c)">
              <div class="model__ico" :class="'model__ico--' + c.scope.toLowerCase()">
                <AppIcon :name="c.scope === 'EMBED' ? 'spark' : c.scope === 'ASR' ? 'microphone' : 'card'" :size="14" />
              </div>
              <div class="model__main">
                <div class="model__name">{{ c.name }}</div>
                <div class="model__meta">
                  {{ c.model }} · {{ c.apiKeyMasked }}{{ c.dim ? ' · ' + c.dim + ' 维' : '' }}
                </div>
              </div>
              <span class="badge" :class="c.isDefault ? 'badge--ok' : 'badge--wait'">
                {{ c.isDefault ? '默认' : scopeLabel[c.scope] }}
              </span>
              <button class="model__del" title="删除这套配置" @click.stop="onRemoveConfig(c)">
                <AppIcon name="x" :size="12" />
              </button>
            </div>
          </div>
        </section>
      </div>
    </div>
  </div>
</template>

<style scoped lang="scss">
.block {
  margin-bottom: 16px;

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

  &__refresh {
    margin-left: auto;
    width: 24px;
    height: 24px;
    display: grid;
    place-items: center;
    border: none;
    border-radius: 5px;
    background: none;
    color: var(--muted);
    cursor: pointer;

    &:hover {
      background: var(--hover-bg);
      color: var(--text-2);
    }
  }
}

.providers {
  display: grid;
  grid-template-columns: repeat(4, 1fr);
  gap: 9px;
  padding: 12px 14px;
}

.provider {
  display: flex;
  flex-direction: column;
  gap: 2px;
  padding: 9px 11px;
  border: 1px solid var(--line);
  border-radius: 7px;
  background: var(--card);
  text-align: left;
  cursor: pointer;
  transition: 0.14s;

  &:not(.provider--skeleton):hover {
    border-color: var(--line-2);
  }

  &--skeleton {
    cursor: default;
    height: 52px;
    justify-content: center;
  }

  &.is-active {
    border-color: var(--primary);
    background: var(--primary-soft);
  }

  &__name {
    font-size: 12.5px;
    font-weight: 600;
    color: var(--text);
  }

  &.is-active &__name {
    color: var(--primary);
  }

  &__host {
    font-size: 10.5px;
    color: var(--muted);
    overflow: hidden;
    text-overflow: ellipsis;
    white-space: nowrap;
  }
}

.cols {
  display: grid;
  grid-template-columns: minmax(0, 1.1fr) minmax(0, 1fr);
  gap: 16px;
  align-items: start;
}

.col-right {
  display: flex;
  flex-direction: column;
  min-width: 0;
}

.form {
  padding: 14px;
  display: flex;
  flex-direction: column;
  gap: 12px;

  &__actions {
    display: flex;
    gap: 8px;
    margin-top: 2px;
  }
}

.field {
  display: flex;
  flex-direction: column;
  gap: 4px;

  > span {
    font-size: 11.5px;
    color: var(--text-2);
  }
}

.input {
  height: 30px;
  padding: 0 10px;
  border: 1px solid var(--line-2);
  border-radius: var(--r-sm);
  background: var(--card);
  color: var(--text);
  font-size: 12.5px;
  font-family: inherit;
  outline: none;

  &:focus {
    border-color: var(--primary);
  }

  &--mono {
    font-family: ui-monospace, Consolas, monospace;
    font-size: 11.5px;
  }
}

.key-wrap {
  position: relative;

  .input {
    width: 100%;
    padding-right: 70px;
  }
}

.key-badge {
  position: absolute;
  right: 9px;
  top: 50%;
  transform: translateY(-50%);
  display: flex;
  align-items: center;
  gap: 3px;
  font-size: 10.5px;
  color: var(--green);
}

.hint {
  font-size: 10.5px;
  color: var(--muted);
}

.test-err {
  font-size: 11.5px;
  color: var(--red);
  background: var(--red-soft);
  padding: 8px 10px;
  border-radius: 6px;
}

.seg {
  display: flex;
  border: 1px solid var(--line-2);
  border-radius: var(--r-sm);
  overflow: hidden;
  height: 30px;

  button {
    flex: 1;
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

.result {
  padding: 12px 14px;
  display: flex;
  flex-direction: column;
  gap: 9px;

  &__row {
    display: flex;
    justify-content: space-between;
    font-size: 11.5px;
    gap: 12px;

    span {
      color: var(--muted);
      flex: 0 0 auto;
    }

    b {
      font-weight: 550;
      color: var(--text);
      text-align: right;
    }
  }

  &__caps {
    border-top: 1px solid var(--line);
    padding-top: 9px;
  }
}

.caps-label {
  font-size: 11px;
  color: var(--muted);
  display: block;
  margin-bottom: 6px;
}

.caps {
  display: flex;
  gap: 6px;
  flex-wrap: wrap;
}

.models {
  display: flex;
  flex-direction: column;
}

.model {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 10px 14px;
  border-bottom: 1px solid var(--line);

  &:last-child {
    border-bottom: none;
  }

  &--skeleton {
    height: 49px;
  }

  &__ico {
    width: 28px;
    height: 28px;
    border-radius: 7px;
    display: grid;
    place-items: center;
    background: var(--primary-soft);
    color: var(--primary);
    flex: 0 0 28px;

    &--embed {
      background: var(--blue-soft);
      color: var(--blue);
    }

    &--asr {
      background: var(--amber-soft);
      color: var(--amber);
    }
  }

  &__main {
    flex: 1;
    min-width: 0;
  }

  &__name {
    font-size: 12.5px;
    font-weight: 550;
    color: var(--text);
  }

  &__meta {
    font-size: 11px;
    color: var(--muted);
  }

  &__del {
    width: 22px;
    height: 22px;
    display: grid;
    place-items: center;
    border: none;
    border-radius: 5px;
    background: none;
    color: var(--muted-2);
    cursor: pointer;
    opacity: 0;
    transition: 0.14s;
    flex: 0 0 22px;

    &:hover {
      background: var(--red-soft);
      color: var(--red);
    }
  }
}

.model:hover .model__del {
  opacity: 1;
}

.sk {
  display: block;
  height: 10px;
  width: 60%;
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
