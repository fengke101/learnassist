<script setup lang="ts">
import type { ContentBlock } from '@/types/models'

defineProps<{ blocks: ContentBlock[] }>()

/** 公式里的斜体片段用简单包裹处理，避免引入 MathJax */
function isFormula(b: ContentBlock): b is Extract<ContentBlock, { kind: 'formula' }> {
  return b.kind === 'formula'
}
</script>

<template>
  <div class="blocks">
    <template v-for="(b, i) in blocks" :key="i">
      <h1 v-if="b.kind === 'heading' && b.level === 1" class="blocks__h1">{{ b.text }}</h1>
      <h2 v-else-if="b.kind === 'heading' && b.level === 2" class="blocks__h2">{{ b.text }}</h2>
      <h3 v-else-if="b.kind === 'heading' && b.level === 3" class="blocks__h3">{{ b.text }}</h3>

      <p v-else-if="b.kind === 'paragraph'" class="blocks__p" :class="{ 'is-hl': b.highlight }">
        {{ b.text }}
      </p>

      <blockquote v-else-if="b.kind === 'quote'" class="blocks__quote">{{ b.text }}</blockquote>

      <pre v-else-if="b.kind === 'code'" class="blocks__code"><code>{{ b.text }}</code></pre>

      <ul v-else-if="b.kind === 'list' && !b.ordered" class="blocks__ul">
        <li v-for="(it, j) in b.items" :key="j">{{ it }}</li>
      </ul>
      <ol v-else-if="b.kind === 'list' && b.ordered" class="blocks__ol">
        <li v-for="(it, j) in b.items" :key="j">{{ it }}</li>
      </ol>

      <div v-else-if="b.kind === 'table'" class="blocks__table">
        <table>
          <thead>
            <tr><th v-for="(h, j) in b.head" :key="j">{{ h }}</th></tr>
          </thead>
          <tbody>
            <tr v-for="(r, j) in b.rows" :key="j">
              <td v-for="(c, k) in r" :key="k">{{ c }}</td>
            </tr>
          </tbody>
        </table>
      </div>

      <div v-else-if="isFormula(b)" class="blocks__formula">
        <div class="blocks__formula-body">{{ b.text }}</div>
        <div v-if="b.caption" class="blocks__formula-caption">{{ b.caption }}</div>
      </div>
    </template>
  </div>
</template>

<style scoped lang="scss">
/* 阅读区一律白纸黑字，不跟随主题——这是“纸”，不是界面 */
.blocks {
  color: #332e29;

  &__h1 {
    font-size: 20px;
    font-weight: 700;
    line-height: 1.45;
    letter-spacing: -0.2px;
    margin: 0 0 16px;
  }

  &__h2 {
    font-size: 16px;
    font-weight: 680;
    line-height: 1.5;
    margin: 26px 0 12px;
  }

  &__h3 {
    font-size: 14px;
    font-weight: 650;
    margin: 20px 0 10px;
  }

  &__p {
    font-size: var(--fs-body);
    line-height: 2;
    margin: 0 0 13px;
    text-indent: 2em;
    text-align: justify;
    /* 后端切块时用 \n 分段，HTML 默认会把换行折叠成空格，段落就挤成一坨了 */
    white-space: pre-wrap;

    &.is-hl {
      background: #fdf2c4;
      border: 1px solid #efd98d;
      border-radius: 3px;
      padding: 9px 11px;
      text-indent: 2em;
      margin: 0 0 13px;
    }
  }

  &__quote {
    margin: 0 0 14px;
    padding: 9px 13px;
    border-left: 3px solid #d8d0c2;
    background: #faf8f4;
    color: #5b544c;
    font-size: 13px;
    line-height: 1.9;
  }

  &__code {
    margin: 0 0 14px;
    padding: 12px 14px;
    background: #f7f6f3;
    border: 1px solid #e8e3d9;
    border-radius: 4px;
    overflow-x: auto;
    font-family: ui-monospace, Consolas, 'Fira Code', monospace;
    font-size: 12px;
    line-height: 1.7;
    color: #3a3530;
    white-space: pre;
  }

  &__ul,
  &__ol {
    margin: 0 0 14px;
    padding-left: 22px;
    font-size: var(--fs-body);
    line-height: 1.95;

    li {
      margin-bottom: 5px;
    }
  }

  &__table {
    margin: 0 0 16px;
    overflow-x: auto;

    table {
      width: 100%;
      border-collapse: collapse;
      font-size: 12.5px;
    }

    th {
      text-align: left;
      font-weight: 650;
      padding: 7px 10px;
      border-bottom: 1.5px solid #ccc5b8;
      color: #4a443c;
      background: #faf8f4;
    }

    td {
      padding: 7px 10px;
      border-bottom: 1px solid #ece7de;
    }

    tr:last-child td {
      border-bottom: none;
    }
  }

  &__formula {
    margin: 0 0 16px;
    padding: 12px 14px;
    background: #faf8f4;
    border: 1px solid #e9e3da;
    border-radius: 3px;
    text-align: center;
  }

  &__formula-body {
    font-family: Georgia, 'Times New Roman', serif;
    font-size: 15px;
    font-style: italic;
    color: #332e29;
  }

  &__formula-caption {
    margin-top: 6px;
    font-size: 10.5px;
    color: #948c82;
    font-style: normal;
  }
}
</style>
