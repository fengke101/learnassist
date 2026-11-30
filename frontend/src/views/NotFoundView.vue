<template>
  <div class="nf">
    <div class="nf__code">404</div>
    <div class="nf__text">这个页面不存在</div>
    <router-link class="nf__link" to="/">回到工作台</router-link>
  </div>
</template>

<style scoped lang="scss">
.nf {
  min-height: 100vh;
  display: grid;
  place-content: center;
  gap: 10px;
  text-align: center;

  &__code {
    font-size: 46px;
    font-weight: 800;
    color: var(--line-2);
    letter-spacing: -2px;
  }

  &__text {
    font-size: 13px;
    color: var(--muted);
  }

  &__link {
    margin-top: 6px;
    font-size: 12.5px;
    color: var(--primary);
  }
}
</style>
