<script setup lang="ts">
import { ref } from 'vue'
import { useRouter } from 'vue-router'
import AppIcon from '@/components/base/AppIcon.vue'
import { useAuthStore } from '@/stores/auth'
import { scrollToSection } from '@/utils/scroll'
import { toast } from '@/utils/feedback'

const auth = useAuthStore()
const router = useRouter()

interface NavItem {
  icon: string
  label: string
  section: string
  /** 需要用 query 触发额外行为 */
  query?: string
}

const items: NavItem[] = [
  { icon: 'card', label: '账号资料', section: 'profile-account' },
  { icon: 'shield', label: '登录安全', section: 'profile-security', query: 'security' },
  { icon: 'spark', label: '偏好设置', section: 'profile-prefs' },
  { icon: 'folder', label: '数据与隐私', section: 'profile-data' },
]

const active = ref('profile-account')

function onNavigate(it: NavItem) {
  active.value = it.section
  if (it.query) {
    void router.replace({ path: '/profile', query: { section: it.query } })
  } else {
    void router.replace({ path: '/profile' })
    scrollToSection(it.section)
  }
}

async function onLogout() {
  if (!window.confirm('确定要退出登录？')) return
  await auth.logout()
  toast.success('已退出登录')
  void router.push('/login')
}
</script>

<template>
  <div class="sn-head">个人中心</div>
  <div class="sn-body">
    <div class="me">
      <div class="me__avatar">{{ auth.initials }}</div>
      <div class="me__info">
        <div class="me__name">{{ auth.displayName }}</div>
        <div class="me__mail">{{ auth.user?.email || '未绑定邮箱' }}</div>
      </div>
    </div>

    <div class="sn-group">
      <div class="sn-label">设置</div>
      <button
        v-for="it in items"
        :key="it.label"
        class="sn-item"
        :class="{ 'is-active': active === it.section }"
        @click="onNavigate(it)"
      >
        <AppIcon :name="it.icon" :size="15" />
        <span class="sn-item__ell">{{ it.label }}</span>
      </button>
    </div>

    <div class="sn-group">
      <div class="sn-label">其它</div>
      <RouterLink to="/settings" class="sn-item">
        <AppIcon name="settings" :size="15" />
        <span class="sn-item__ell">模型配置</span>
      </RouterLink>
      <RouterLink to="/help" class="sn-item">
        <AppIcon name="help" :size="15" />
        <span class="sn-item__ell">帮助</span>
      </RouterLink>
    </div>

    <button class="sn-item sn-item--logout" @click="onLogout">
      <AppIcon name="chevron-right" :size="15" />
      <span class="sn-item__ell">退出登录</span>
    </button>
  </div>
</template>

<style scoped lang="scss">
.me {
  display: flex;
  align-items: center;
  gap: 9px;
  margin: 8px 8px 14px;
  padding: 10px 11px;
  background: var(--head-bg);
  border: 1px solid var(--line);
  border-radius: 7px;

  &__avatar {
    width: 32px;
    height: 32px;
    border-radius: 50%;
    background: var(--primary-soft);
    color: var(--primary);
    display: grid;
    place-items: center;
    font-size: 13px;
    font-weight: 700;
    flex: 0 0 32px;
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
}

.sn-item--logout {
  color: var(--red);

  &:hover {
    background: var(--red-soft);
  }
}
</style>
