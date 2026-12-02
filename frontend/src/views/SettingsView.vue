<script setup lang="ts">
import { ref } from 'vue'
import AppIcon from '@/components/base/AppIcon.vue'

const providers = [
  { key: 'deepseek', name: 'DeepSeek', host: 'api.deepseek.com' },
  { key: 'openai', name: 'OpenAI', host: 'api.openai.com' },
  { key: 'dashscope', name: '阿里通义', host: 'dashscope.aliyuncs.com' },
  { key: 'zhipu', name: '智谱 GLM', host: 'open.bigmodel.cn' },
  { key: 'moonshot', name: 'Moonshot', host: 'api.moonshot.cn' },
  { key: 'siliconflow', name: '硅基流动', host: 'api.siliconflow.cn' },
  { key: 'ollama', name: '本地 Ollama', host: 'localhost:11434' },
  { key: 'custom', name: '自定义', host: '' },
]

const picked = ref('deepseek')
const scope = ref<'chat' | 'embed' | 'asr'>('chat')
const baseUrl = ref('https://api.deepseek.com/v1')
const apiKey = ref('sk-9f2a1c7e4b8d3f6a0e5c2b9d')
</script>

<template>
  <div>
    <div class="page-head">
      <div>
        <h1 class="page-head__title">模型配置</h1>
        <p class="page-head__sub">使用你自己的 API Key。密钥加密存储，不会上传、不会写入日志。</p>
      </div>
      <div class="page-head__actions">
        <button class="btn btn--primary"><AppIcon name="plus" :size="14" />新增配置</button>
      </div>
    </div>

    <section class="card block">
      <div class="block__head">
        <span class="block__title">选择厂商</span>
        <span class="block__sub">选中后自动填写 Base URL</span>
      </div>
      <div class="providers">
        <button
          v-for="p in providers"
          :key="p.key"
          class="provider"
          :class="{ 'is-active': picked === p.key }"
          @click="picked = p.key"
        >
          <span class="provider__name">{{ p.name }}</span>
          <span class="provider__host">{{ p.host || '手动填写' }}</span>
        </button>
      </div>
    </section>

    <div class="cols">
      <section class="card block">
        <div class="block__head"><span class="block__title">连接参数</span></div>
        <div class="form">
          <label class="field">
            <span>配置名称</span>
            <input v-model="picked" class="input" />
          </label>

          <label class="field">
            <span>用途</span>
            <div class="seg">
              <button :class="{ 'is-active': scope === 'chat' }" @click="scope = 'chat'">对话</button>
              <button :class="{ 'is-active': scope === 'embed' }" @click="scope = 'embed'">向量</button>
              <button :class="{ 'is-active': scope === 'asr' }" @click="scope = 'asr'">语音</button>
            </div>
          </label>

          <label class="field">
            <span>Base URL</span>
            <input v-model="baseUrl" class="input input--mono" />
          </label>

          <label class="field">
            <span>API Key</span>
            <div class="key-wrap">
              <input v-model="apiKey" type="password" class="input input--mono" />
              <span class="key-badge"><AppIcon name="shield" :size="11" />已加密</span>
            </div>
            <small class="hint">密钥使用 AES-256-GCM 加密存储，仅在调用时于内存解密</small>
          </label>

          <label class="field">
            <span>模型</span>
            <select class="input"><option>deepseek-chat</option><option>deepseek-reasoner</option></select>
          </label>

          <div class="form__actions">
            <button class="btn">测试连接</button>
            <button class="btn btn--primary">保存配置</button>
          </div>
        </div>
      </section>

      <div class="col-right">
        <section class="card block">
          <div class="block__head">
            <span class="badge badge--ok">连接成功</span>
            <span class="block__sub block__sub--right">延迟 412 ms</span>
          </div>
          <div class="result">
            <div class="result__row"><span>可用模型</span><b>deepseek-chat、deepseek-reasoner</b></div>
            <div class="result__row"><span>最小调用</span><b>输入 12 / 输出 8 tokens</b></div>
            <div class="result__row"><span>试调用消耗</span><b>约 0.0001 元</b></div>
            <div class="result__caps">
              <span class="caps-label">能力探测</span>
              <div class="caps">
                <span class="badge badge--ok badge--plain">流式输出</span>
                <span class="badge badge--ok badge--plain">JSON 模式</span>
                <span class="badge badge--ok badge--plain">System 角色</span>
                <span class="badge badge--wait badge--plain">工具调用 未支持</span>
              </div>
            </div>
          </div>
        </section>

        <section class="card block">
          <div class="block__head">
            <span class="block__title">已配置的模型</span>
            <span class="block__sub">3 个</span>
          </div>
          <div class="models">
            <div class="model">
              <div class="model__ico"><AppIcon name="card" :size="14" /></div>
              <div class="model__main">
                <div class="model__name">我的 DeepSeek</div>
                <div class="model__meta">deepseek-chat · sk-****9f2a</div>
              </div>
              <span class="badge badge--ok">默认</span>
            </div>
            <div class="model">
              <div class="model__ico model__ico--alt"><AppIcon name="spark" :size="14" /></div>
              <div class="model__main">
                <div class="model__name">向量 · bge-m3</div>
                <div class="model__meta">BAAI/bge-m3 · 1024 维</div>
              </div>
              <span class="badge badge--ok">就绪</span>
            </div>
            <div class="model">
              <div class="model__ico model__ico--blue"><AppIcon name="microphone" :size="14" /></div>
              <div class="model__main">
                <div class="model__name">语音 · 通义听悟</div>
                <div class="model__meta">paraformer-v2 · sk-****3c7d</div>
              </div>
              <span class="badge badge--err">校验失败</span>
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

  &:hover {
    border-color: var(--line-2);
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
  grid-template-columns: 1.1fr 1fr;
  gap: 16px;
  align-items: start;
}

.col-right {
  display: flex;
  flex-direction: column;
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

    span {
      color: var(--muted);
    }

    b {
      font-weight: 550;
      color: var(--text);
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

  &__ico {
    width: 28px;
    height: 28px;
    border-radius: 7px;
    display: grid;
    place-items: center;
    background: var(--primary-soft);
    color: var(--primary);
    flex: 0 0 28px;

    &--alt {
      background: var(--blue-soft);
      color: var(--blue);
    }

    &--blue {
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
}
</style>
