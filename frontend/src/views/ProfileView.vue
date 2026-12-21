<script setup lang="ts">
import { computed, nextTick, reactive, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import AppIcon from '@/components/base/AppIcon.vue'
import { authApi } from '@/api/modules/auth'
import { accountApi } from '@/api/modules/account'
import { useAuthStore } from '@/stores/auth'
import { useTheme } from '@/composables/useTheme'
import { errorText, toast } from '@/utils/feedback'
import type { HelpLevel } from '@/types/models'

const auth = useAuthStore()
const route = useRoute()
const router = useRouter()
const { current, THEMES, apply } = useTheme()

/* ---------------- 资料 ---------------- */
const profileForm = reactive({
  username: auth.user?.username ?? '',
  email: auth.user?.email ?? '',
})
const savingProfile = ref(false)

async function onSaveProfile() {
  const username = profileForm.username.trim()
  if (!username) {
    toast.info('用户名不能为空')
    return
  }
  savingProfile.value = true
  try {
    const updated = await authApi.updateProfile({
      username,
      email: profileForm.email.trim() || undefined,
    })
    auth.updateProfile({ username: updated.username, email: updated.email })
    toast.success('资料已更新')
  } catch (e) {
    toast.error(errorText(e))
  } finally {
    savingProfile.value = false
  }
}

/* ---------------- 改密码 ---------------- */
const pwdOpen = ref(false)

// 侧栏点「登录安全」时通过 query 打开改密码区
watch(
  () => route.query.section,
  async (v) => {
    if (v === 'security') {
      pwdOpen.value = true
      await nextTick()
      document.getElementById('profile-security')?.scrollIntoView({ behavior: 'smooth', block: 'start' })
    }
  },
  { immediate: true },
)
const pwdForm = reactive({ old: '', next: '', confirm: '' })
const savingPwd = ref(false)

const canSavePwd = computed(
  () => !!pwdForm.old && pwdForm.next.length >= 6 && pwdForm.next === pwdForm.confirm,
)

async function onChangePassword() {
  if (!canSavePwd.value || savingPwd.value) return
  savingPwd.value = true
  try {
    await authApi.changePassword(pwdForm.old, pwdForm.next)
    toast.success('密码已修改，请重新登录')
    pwdOpen.value = false
    pwdForm.old = ''
    pwdForm.next = ''
    pwdForm.confirm = ''
    await auth.logout()
    void router.push('/login')
  } catch (e) {
    toast.error(errorText(e))
  } finally {
    savingPwd.value = false
  }
}

/* ---------------- 偏好 ---------------- */
const HELP_OPTIONS: { key: HelpLevel; label: string; desc: string }[] = [
  { key: 'L1', label: '直答优先', desc: '先给答案，适合赶时间' },
  { key: 'L2', label: '提示优先', desc: '先给方向与检查点' },
  { key: 'L3', label: '引导优先', desc: '只反问，不给答案' },
]
const helpLevel = ref<HelpLevel>((localStorage.getItem('la-help-level') as HelpLevel) || 'L2')

function pickHelp(level: HelpLevel) {
  helpLevel.value = level
  localStorage.setItem('la-help-level', level)
  toast.success('已保存帮助强度偏好')
}

/* ---------------- 数据 ---------------- */
const clearing = ref(false)
const exporting = ref(false)
const deleting = ref(false)

async function onExport() {
  if (exporting.value) return
  exporting.value = true
  try {
    const res = await accountApi.exportData()
    toast.success('已生成导出包：' + res.summary)
  } catch (e) {
    toast.error(errorText(e))
  } finally {
    exporting.value = false
  }
}

async function onDeleteAccount() {
  if (deleting.value) return
  const pwd = window.prompt('注销会永久删除账号及全部数据。请输入密码确认：')
  if (!pwd) return
  deleting.value = true
  try {
    await accountApi.deleteAccount(pwd)
    toast.success('账号已注销')
    await auth.logout()
    void router.push('/login')
  } catch (e) {
    toast.error(errorText(e))
  } finally {
    deleting.value = false
  }
}

async function onClearLocal() {
  if (clearing.value) return
  if (!window.confirm('这会清空本机的对话缓存与偏好设置，账号数据不受影响。继续？')) return
  clearing.value = true
  try {
    localStorage.removeItem('la-help-level')
    localStorage.removeItem('la-docs-view')
    toast.success('本地缓存已清空')
    helpLevel.value = 'L2'
  } finally {
    clearing.value = false
  }
}

async function onLogout() {
  if (!window.confirm('确定要退出登录？')) return
  await auth.logout()
  toast.success('已退出登录')
  void router.push('/login')
}

const joinedAt = computed(() => {
  const raw = auth.user?.createdAt
  if (!raw) return '—'
  const d = new Date(raw)
  return Number.isNaN(d.getTime()) ? '—' : `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`
})
</script>

<template>
  <div class="profile">
    <div class="page-head">
      <div>
        <h1 class="page-head__title">个人中心</h1>
        <p class="page-head__sub">账号资料、登录安全与本地数据都在这里</p>
      </div>
    </div>

    <!-- 未登录兜底 -->
    <section v-if="!auth.isLoggedIn" class="card">
      <div class="empty empty--lg">
        <div class="empty__ico"><AppIcon name="card" :size="24" /></div>
        <div class="empty__title">还没有登录</div>
        <div class="empty__desc">登录后可以管理账号资料、修改密码与导出数据。</div>
        <RouterLink to="/login" class="btn btn--primary">去登录</RouterLink>
      </div>
    </section>

    <template v-else>
    <!-- 头部卡片 -->
    <section class="card hero">
      <div class="hero__avatar">{{ auth.initials }}</div>
      <div class="hero__main">
        <div class="hero__name">{{ auth.displayName }}</div>
        <div class="hero__meta">
          <span>{{ auth.user?.email || '未绑定邮箱' }}</span>
          <span>加入于 {{ joinedAt }}</span>
        </div>
      </div>
      <div class="hero__actions">
        <button class="btn btn--sm" @click="pwdOpen = true">修改密码</button>
        <button class="btn btn--sm" @click="onLogout">退出登录</button>
      </div>
    </section>

    <!-- 资料 -->
    <section id="profile-account" class="card block">
      <div class="block__head"><span class="block__title">账号资料</span></div>
      <div class="form">
        <label class="field">
          <span>用户名</span>
          <input v-model="profileForm.username" class="input" placeholder="2-20 个字符" />
        </label>
        <label class="field">
          <span>邮箱</span>
          <input v-model="profileForm.email" class="input" placeholder="用于找回密码" />
        </label>
        <div class="form__actions">
          <button class="btn btn--primary" :disabled="savingProfile" @click="onSaveProfile">
            {{ savingProfile ? '保存中…' : '保存资料' }}
          </button>
        </div>
      </div>
    </section>

    <!-- 修改密码 -->
    <section v-if="pwdOpen" id="profile-security" class="card block">
      <div class="block__head">
        <span class="block__title">修改密码</span>
        <button class="btn btn--sm" style="margin-left: auto" @click="pwdOpen = false">取消</button>
      </div>
      <div class="form">
        <label class="field">
          <span>当前密码</span>
          <input v-model="pwdForm.old" type="password" class="input" />
        </label>
        <label class="field">
          <span>新密码</span>
          <input v-model="pwdForm.next" type="password" class="input" placeholder="至少 6 位" />
        </label>
        <label class="field">
          <span>确认新密码</span>
          <input v-model="pwdForm.confirm" type="password" class="input" />
          <small v-if="pwdForm.confirm && pwdForm.next !== pwdForm.confirm" class="err">
            两次输入不一致
          </small>
        </label>
        <div class="form__actions">
          <button class="btn btn--primary" :disabled="!canSavePwd || savingPwd" @click="onChangePassword">
            {{ savingPwd ? '提交中…' : '确认修改' }}
          </button>
        </div>
      </div>
    </section>

    <!-- 偏好 -->
    <section id="profile-prefs" class="card block">
      <div class="block__head">
        <span class="block__title">默认帮助强度</span>
        <span class="block__sub">决定 AI 给答案的积极程度</span>
      </div>
      <div class="helps">
        <button
          v-for="h in HELP_OPTIONS"
          :key="h.key"
          class="help"
          :class="{ 'is-active': helpLevel === h.key }"
          @click="pickHelp(h.key)"
        >
          <div class="help__label">{{ h.label }}</div>
          <div class="help__desc">{{ h.desc }}</div>
        </button>
      </div>

      <div class="block__head" style="border-top: 1px solid var(--line)">
        <span class="block__title">外观主题</span>
      </div>
      <div class="themes">
        <button
          v-for="t in THEMES"
          :key="t.key"
          class="theme"
          :class="{ 'is-active': current === t.key }"
          @click="apply(t.key)"
        >
          <span class="theme__sw">
            <i v-for="(c, i) in t.swatch" :key="i" :style="{ background: c }" />
          </span>
          <span class="theme__label">{{ t.label }}</span>
          <AppIcon v-if="current === t.key" name="check" :size="13" :stroke-width="3" class="theme__tick" />
        </button>
      </div>
    </section>

    <!-- 数据 -->
    <section id="profile-data" class="card block">
      <div class="block__head"><span class="block__title">数据与隐私</span></div>
      <div class="datarows">
        <div class="datarow">
          <div>
            <div class="datarow__title">导出全部数据</div>
            <div class="datarow__desc">把文档、笔记、复习记录打包下载</div>
          </div>
          <button class="btn btn--sm" :disabled="exporting" @click="onExport">
            {{ exporting ? '打包中…' : '导出' }}
          </button>
        </div>
        <div class="datarow">
          <div>
            <div class="datarow__title">清空本地缓存</div>
            <div class="datarow__desc">移除本机的偏好设置与界面缓存，不影响账号数据</div>
          </div>
          <button class="btn btn--sm" :disabled="clearing" @click="onClearLocal">
            {{ clearing ? '处理中…' : '清空' }}
          </button>
        </div>
        <div class="datarow">
          <div>
            <div class="datarow__title">注销账号</div>
            <div class="datarow__desc">永久删除账号及全部数据，不可恢复</div>
          </div>
          <button class="btn btn--sm datarow__danger" :disabled="deleting" @click="onDeleteAccount">
            {{ deleting ? '处理中…' : '注销' }}
          </button>
        </div>
      </div>
    </section>
    </template>
  </div>
</template>

<style scoped lang="scss">
.profile {
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.hero {
  display: flex;
  align-items: center;
  gap: 14px;
  padding: 18px 20px;

  &__avatar {
    width: 52px;
    height: 52px;
    border-radius: 50%;
    background: var(--primary-soft);
    color: var(--primary);
    display: grid;
    place-items: center;
    font-size: 20px;
    font-weight: 700;
    flex: 0 0 52px;
  }

  &__main {
    flex: 1;
    min-width: 0;
  }

  &__name {
    font-size: 16px;
    font-weight: 680;
    color: var(--text);
  }

  &__meta {
    display: flex;
    gap: 10px;
    font-size: 11.5px;
    color: var(--muted);
    margin-top: 3px;
  }

  &__actions {
    display: flex;
    gap: 8px;
  }
}

.block {
  &__head {
    display: flex;
    align-items: center;
    gap: 8px;
    padding: 11px 14px;
    border-bottom: 1px solid var(--line);
  }

  &__title {
    font-size: var(--fs-body);
    font-weight: 650;
    color: var(--text);
  }

  &__sub {
    font-size: 11.5px;
    color: var(--muted);
    margin-left: auto;
  }
}

.form {
  padding: 14px;
  display: flex;
  flex-direction: column;
  gap: 12px;
  max-width: 420px;

  &__actions {
    display: flex;
    gap: 8px;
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
  height: 32px;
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

  &::placeholder {
    color: var(--muted-2);
  }
}

.err {
  font-size: 10.5px;
  color: var(--red);
}

.helps {
  display: grid;
  grid-template-columns: repeat(3, 1fr);
  gap: 9px;
  padding: 14px;
}

.help {
  padding: 12px;
  border: 1px solid var(--line);
  border-radius: 7px;
  background: var(--card);
  text-align: left;
  cursor: pointer;
  font-family: inherit;
  transition: 0.14s;

  &:hover {
    border-color: var(--line-2);
    background: var(--hover-bg);
  }

  &.is-active {
    border-color: var(--primary);
    background: var(--primary-soft);
  }

  &__label {
    font-size: 12.5px;
    font-weight: 600;
    color: var(--text);
    margin-bottom: 3px;
  }

  &.is-active &__label {
    color: var(--primary);
  }

  &__desc {
    font-size: 10.5px;
    color: var(--muted);
    line-height: 1.6;
  }
}

.themes {
  display: grid;
  grid-template-columns: repeat(4, 1fr);
  gap: 9px;
  padding: 14px;
}

.theme {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 9px 11px;
  border: 1px solid var(--line);
  border-radius: 7px;
  background: var(--card);
  cursor: pointer;
  font-family: inherit;
  transition: 0.14s;

  &:hover {
    border-color: var(--line-2);
  }

  &.is-active {
    border-color: var(--primary);
    background: var(--primary-soft);
  }

  &__sw {
    display: flex;
    width: 26px;
    height: 18px;
    border-radius: 4px;
    overflow: hidden;
    border: 1px solid var(--line-2);
    flex: 0 0 26px;

    i {
      flex: 1;
      display: block;
    }
  }

  &__label {
    flex: 1;
    font-size: 12px;
    color: var(--text);
    text-align: left;
  }

  &__tick {
    color: var(--primary);
    flex: 0 0 13px;
  }
}

.datarows {
  display: flex;
  flex-direction: column;
}

.empty--lg {
  padding: 60px 24px;

  .empty__title {
    font-size: 14.5px;
  }

  .empty__desc {
    max-width: 380px;
    line-height: 1.85;
    margin-bottom: 6px;
  }
}

.datarow {
  display: flex;
  align-items: center;
  gap: 12px;
  padding: 13px 14px;
  border-bottom: 1px solid var(--line);

  &:last-child {
    border-bottom: none;
  }

  > div:first-child {
    flex: 1;
    min-width: 0;
  }

  &__title {
    font-size: 12.5px;
    font-weight: 550;
    color: var(--text);
  }

  &__desc {
    font-size: 11px;
    color: var(--muted);
    margin-top: 2px;
  }

  &__danger {
    color: var(--red);
    border-color: var(--red-soft);

    &:hover {
      background: var(--red-soft);
    }
  }
}
/* 手机：用户卡片的头像+资料与两枚按钮分开两行，邮箱/加入时间不再被挤成竖排；主题两列 */
@media (max-width: 767.98px) {
  .profile {
    gap: 12px;
  }

  .hero {
    flex-wrap: wrap;
    padding: 14px;
    gap: 10px 12px;

    &__avatar {
      width: 44px;
      height: 44px;
      flex-basis: 44px;
      font-size: 17px;
    }

    &__name {
      font-size: 15px;
    }

    &__meta {
      flex-wrap: wrap;
      gap: 2px 10px;
    }

    &__actions {
      flex: 1 1 100%;
      justify-content: flex-end;
      flex-wrap: wrap;
      gap: 8px;
    }
  }

  .themes {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }
}
</style>
