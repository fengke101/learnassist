<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { healthApi, type HealthInfo } from '@/api/modules/health'

const loading = ref(true)
const info = ref<HealthInfo | null>(null)
const error = ref('')

onMounted(async () => {
  try {
    info.value = await healthApi.check()
  } catch (e) {
    error.value = e instanceof Error ? e.message : String(e)
  } finally {
    loading.value = false
  }
})
</script>

<template>
  <div class="home">
    <div class="home__card">
      <h1 class="home__title">学习助手 LearnAssist</h1>
      <p class="home__sub">AI 说的每句话都能点回原文；该自己思考时主动降为提示。</p>

      <div class="home__status">
        <span class="home__label">后端连通性</span>

        <div v-if="loading" class="home__row home__row--muted">检测中…</div>

        <div v-else-if="error" class="home__row home__row--error">
          <strong>未连接</strong>
          <span>{{ error }}</span>
          <span class="home__hint">确认后端已启动：<code>cd backend &amp;&amp; mvn spring-boot:run</code></span>
        </div>

        <div v-else-if="info" class="home__row home__row--ok">
          <strong>{{ info.status }}</strong>
          <span>{{ info.service }} · v{{ info.version }}</span>
        </div>
      </div>

      <div class="home__next">
        <p>下一步：按 <code>docs/01-前端落地技术文档.md</code> 搭出五区布局，再接 BYOK 配置页。</p>
      </div>
    </div>
  </div>
</template>

<style scoped lang="scss">
.home {
  min-height: 100vh;
  display: grid;
  place-items: center;
  padding: 32px;
  background: var(--bg);

  &__card {
    width: 100%;
    max-width: 560px;
    background: var(--card);
    border: 1px solid var(--line);
    border-radius: var(--r);
    box-shadow: var(--sh);
    padding: 28px 30px;
  }

  &__title {
    font-size: 20px;
    font-weight: 680;
    letter-spacing: -0.3px;
    color: var(--text);
  }

  &__sub {
    margin-top: 6px;
    font-size: 12.5px;
    color: var(--muted);
    line-height: 1.7;
  }

  &__status {
    margin-top: 22px;
    padding-top: 18px;
    border-top: 1px solid var(--line);
  }

  &__label {
    font-size: 11px;
    font-weight: 600;
    color: var(--muted);
    letter-spacing: 0.5px;
  }

  &__row {
    margin-top: 8px;
    display: flex;
    flex-direction: column;
    gap: 4px;
    font-size: 12.5px;
    padding: 11px 13px;
    border-radius: 7px;

    strong {
      font-weight: 650;
    }

    &--ok {
      background: var(--green-soft);
      color: var(--green);
    }

    &--error {
      background: var(--red-soft);
      color: var(--red);
    }

    &--muted {
      background: var(--hover-bg);
      color: var(--muted);
    }
  }

  &__hint {
    font-size: 11px;
    opacity: 0.85;
  }

  &__next {
    margin-top: 18px;
    font-size: 11.5px;
    color: var(--muted);
    line-height: 1.7;
  }
}

code {
  font-family: ui-monospace, Consolas, monospace;
  font-size: 11px;
  background: var(--sunken);
  padding: 1px 5px;
  border-radius: 4px;
}
</style>
