<script setup lang="ts">
import { computed } from 'vue'
import { useRoute } from 'vue-router'
import AppIcon from '@/components/base/AppIcon.vue'

const route = useRoute()
const title = computed(() => (route.meta.title as string) || '页面')
</script>

<template>
  <div class="ph">
    <div class="page-head">
      <div>
        <h1 class="page-head__title">{{ title }}</h1>
        <p class="page-head__sub">这一页还没有开始做</p>
      </div>
    </div>

    <div class="card">
      <div class="empty">
        <div class="empty__ico"><AppIcon name="spark" :size="24" /></div>
        <div class="empty__title">{{ title }} 待开发</div>
        <div class="empty__desc">
          布局外壳已经就位，往中间填内容即可。参考
          <code>design/prototype/</code> 里对应的原型页面。
        </div>
        <button class="btn">查看设计规范</button>
      </div>
    </div>
  </div>
</template>

<style scoped lang="scss">
code {
  font-family: ui-monospace, Consolas, monospace;
  font-size: 11px;
  background: var(--sunken);
  padding: 1px 5px;
  border-radius: 4px;
}
</style>
