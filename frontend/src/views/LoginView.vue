<script setup lang="ts">
import { computed, reactive, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import AppIcon from '@/components/base/AppIcon.vue'
import { useAuthStore } from '@/stores/auth'
import { authApi } from '@/api/modules/auth'
import { errorText, toast } from '@/utils/feedback'
import { isNativeApp } from '@/api/base'

const route = useRoute()
const router = useRouter()
const auth = useAuthStore()
const nativeApp = isNativeApp()

type Tab = 'login' | 'register' | 'reset'
const tab = ref<Tab>('login')

const TABS: { key: Tab; label: string }[] = [
  { key: 'login', label: '登录' },
  { key: 'register', label: '注册' },
  { key: 'reset', label: '找回密码' },
]

/* ---------------- 表单 ---------------- */
const loginForm = reactive({ username: '', password: '' })
const registerForm = reactive({ username: '', email: '', password: '', confirm: '' })
const resetForm = reactive({ target: '', code: '', password: '' })

const submitting = ref(false)
const codeSent = ref(false)

const canSubmitLogin = computed(() => !!loginForm.username.trim() && !!loginForm.password)
const canSubmitRegister = computed(
  () =>
    !!registerForm.username.trim() &&
    registerForm.password.length >= 6 &&
    registerForm.password === registerForm.confirm,
)
const canSubmitReset = computed(
  () => !!resetForm.target.trim() && resetForm.code.length === 6 && resetForm.password.length >= 6,
)

function goAfterAuth() {
  const redirect = typeof route.query.redirect === 'string' ? route.query.redirect : '/'
  void router.replace(redirect)
}

async function onLogin() {
  if (!canSubmitLogin.value || submitting.value) return
  submitting.value = true
  try {
    const user = await auth.login({
      username: loginForm.username.trim(),
      password: loginForm.password,
    })
    toast.success(`欢迎回来，${user.username}`)
    goAfterAuth()
  } catch (e) {
    toast.error(errorText(e))
  } finally {
    submitting.value = false
  }
}

async function onRegister() {
  if (!canSubmitRegister.value || submitting.value) return
  submitting.value = true
  try {
    const user = await auth.register({
      username: registerForm.username.trim(),
      email: registerForm.email.trim() || undefined,
      password: registerForm.password,
    })
    toast.success(`注册成功，${user.username}`)
    goAfterAuth()
  } catch (e) {
    toast.error(errorText(e))
  } finally {
    submitting.value = false
  }
}

async function onSendCode() {
  if (!resetForm.target.trim() || submitting.value) return
  submitting.value = true
  try {
    await authApi.sendResetCode(resetForm.target.trim())
    codeSent.value = true
    toast.success('验证码已发送（演示环境固定为 123456）')
  } catch (e) {
    toast.error(errorText(e))
  } finally {
    submitting.value = false
  }
}

async function onReset() {
  if (!canSubmitReset.value || submitting.value) return
  submitting.value = true
  try {
    await authApi.resetPassword(resetForm.target.trim(), resetForm.code, resetForm.password)
    toast.success('密码已重置，请用新密码登录')
    tab.value = 'login'
    loginForm.username = resetForm.target
  } catch (e) {
    toast.error(errorText(e))
  } finally {
    submitting.value = false
  }
}

function switchTab(t: Tab) {
  tab.value = t
  codeSent.value = false
}
</script>

<template>
  <div class="auth">
    <!-- 左侧品牌区 -->
    <aside class="auth__brand">
      <div class="auth__logo">
        <div class="auth__mark"><AppIcon name="review" :size="17" :stroke-width="2.2" /></div>
        <span>LearnAssist</span>
      </div>

      <div class="auth__pitch">
        <h1>AI 说的每句话<br />都能点回原文</h1>
        <p>课件、录音、板书、笔记——整理成一份能复习、能追溯、能纠错的知识流。</p>
      </div>

      <ul class="auth__points">
        <li><AppIcon name="check" :size="13" :stroke-width="3" />每条结论附带原文出处，点一下跳到第 37 页</li>
        <li><AppIcon name="check" :size="13" :stroke-width="3" />该自己思考时主动降为提示，不替你写答案</li>
        <li><AppIcon name="check" :size="13" :stroke-width="3" />用你自己的 API Key，资料不出本机</li>
      </ul>

      <div class="auth__foot">© 2026 LearnAssist</div>
    </aside>

    <!-- 右侧表单 -->
    <main class="auth__panel">
      <div class="auth__card">
        <div class="tabs">
          <button
            v-for="t in TABS"
            :key="t.key"
            class="tabs__item"
            :class="{ 'is-active': tab === t.key }"
            @click="switchTab(t.key)"
          >
            {{ t.label }}
          </button>
        </div>

        <!-- 登录 -->
        <template v-if="tab === 'login'">
          <label class="field">
            <span>用户名</span>
            <input
              v-model="loginForm.username"
              class="input"
              placeholder="输入用户名或学号"
              @keyup.enter="onLogin"
            />
          </label>

          <label class="field">
            <span>密码</span>
            <input
              v-model="loginForm.password"
              type="password"
              class="input"
              placeholder="输入密码"
              @keyup.enter="onLogin"
            />
          </label>

          <div class="row">
            <label class="check"><input type="checkbox" /> 记住我</label>
            <button class="link" @click="switchTab('reset')">忘记密码？</button>
          </div>

          <button class="btn btn--primary btn--block" :disabled="!canSubmitLogin || submitting" @click="onLogin">
            {{ submitting ? '登录中…' : '登录' }}
          </button>

          <div class="hint">
            还没有账号？<button class="link" @click="switchTab('register')">立即注册</button>
          </div>
        </template>

        <!-- 注册 -->
        <template v-else-if="tab === 'register'">
          <label class="field">
            <span>用户名</span>
            <input v-model="registerForm.username" class="input" placeholder="2-20 个字符" />
          </label>

          <label class="field">
            <span>邮箱<span class="optional">（选填）</span></span>
            <input v-model="registerForm.email" class="input" placeholder="用于找回密码" />
          </label>

          <label class="field">
            <span>密码</span>
            <input v-model="registerForm.password" type="password" class="input" placeholder="至少 6 位" />
          </label>

          <label class="field">
            <span>确认密码</span>
            <input v-model="registerForm.confirm" type="password" class="input" placeholder="再输一次" />
            <small v-if="registerForm.confirm && registerForm.password !== registerForm.confirm" class="err">
              两次输入的密码不一致
            </small>
          </label>

          <button
            class="btn btn--primary btn--block"
            :disabled="!canSubmitRegister || submitting"
            @click="onRegister"
          >
            {{ submitting ? '注册中…' : '创建账号' }}
          </button>

          <div class="hint">
            已有账号？<button class="link" @click="switchTab('login')">去登录</button>
          </div>
        </template>

        <!-- 找回密码 -->
        <template v-else>
          <label class="field">
            <span>用户名或邮箱</span>
            <input v-model="resetForm.target" class="input" placeholder="注册时填的用户名或邮箱" />
          </label>

          <label class="field">
            <span>验证码</span>
            <div class="code-row">
              <input v-model="resetForm.code" class="input" placeholder="6 位数字" maxlength="6" />
              <button class="btn btn--sm" :disabled="submitting" @click="onSendCode">
                {{ codeSent ? '重新发送' : '获取验证码' }}
              </button>
            </div>
          </label>

          <label class="field">
            <span>新密码</span>
            <input v-model="resetForm.password" type="password" class="input" placeholder="至少 6 位" />
          </label>

          <button
            class="btn btn--primary btn--block"
            :disabled="!canSubmitReset || submitting"
            @click="onReset"
          >
            {{ submitting ? '提交中…' : '重置密码' }}
          </button>

          <div class="hint">
            想起来了？<button class="link" @click="switchTab('login')">去登录</button>
          </div>
        </template>

        <div v-if="nativeApp" class="native-connect">
          <button class="link" type="button" @click="router.push('/mobile-connect')">扫码连接电脑 / 更换服务器</button>
        </div>

        <div class="demo">
          <b>演示说明</b>
          当前数据源为 mock 时，任意用户名密码都能登录；找回密码的验证码固定为
          <code>123456</code>。
        </div>
      </div>
    </main>
  </div>
</template>

<style scoped lang="scss">
.auth {
  display: grid;
  grid-template-columns: 1fr 1fr;
  height: 100vh;
  width: 100vw;

  &__brand {
    position: relative;
    display: flex;
    flex-direction: column;
    padding: 34px 40px;
    color: #fff;
    background: linear-gradient(150deg, #a8352e 0%, #8c2a24 55%, #6f211c 100%);
    overflow: hidden;

    &::after {
      content: '';
      position: absolute;
      right: -80px;
      bottom: -100px;
      width: 320px;
      height: 320px;
      border-radius: 50%;
      background: rgba(255, 255, 255, 0.05);
    }
  }

  &__logo {
    display: flex;
    align-items: center;
    gap: 9px;
    font-size: 14px;
    font-weight: 650;
    position: relative;
    z-index: 2;
  }

  &__mark {
    width: 30px;
    height: 30px;
    border-radius: 8px;
    background: rgba(255, 255, 255, 0.16);
    display: grid;
    place-items: center;
  }

  &__pitch {
    margin: 40px 0 26px;
    position: relative;
    z-index: 2;

    h1 {
      font-size: 28px;
      font-weight: 700;
      line-height: 1.35;
      letter-spacing: -0.6px;
      margin: 0 0 14px;
    }

    p {
      font-size: 13px;
      line-height: 1.8;
      color: rgba(255, 255, 255, 0.78);
      max-width: 380px;
      margin: 0;
    }
  }

  &__points {
    list-style: none;
    margin: 0;
    padding: 0;
    display: flex;
    flex-direction: column;
    gap: 11px;
    position: relative;
    z-index: 2;

    li {
      display: flex;
      align-items: flex-start;
      gap: 9px;
      font-size: 12px;
      line-height: 1.65;
      color: rgba(255, 255, 255, 0.85);

      svg {
        margin-top: 3px;
        opacity: 0.85;
        flex: 0 0 13px;
      }
    }
  }

  &__foot {
    margin-top: auto;
    font-size: 11px;
    color: rgba(255, 255, 255, 0.45);
    position: relative;
    z-index: 2;
  }

  &__panel {
    display: flex;
    align-items: center;
    justify-content: center;
    padding: 30px;
    background: var(--bg);
    overflow-y: auto;
  }

  &__card {
    width: 100%;
    max-width: 368px;
  }
}

.tabs {
  display: flex;
  gap: 22px;
  margin-bottom: 24px;

  &__item {
    padding: 0 0 8px;
    border: none;
    border-bottom: 2px solid transparent;
    background: none;
    font-size: 15px;
    font-weight: 600;
    color: var(--muted);
    cursor: pointer;
    font-family: inherit;

    &.is-active {
      color: var(--text);
      border-bottom-color: var(--primary);
    }
  }
}

.field {
  display: flex;
  flex-direction: column;
  gap: 5px;
  margin-bottom: 13px;

  > span {
    font-size: 11.5px;
    color: var(--text-2);
  }
}

.optional {
  color: var(--muted-2);
}

.input {
  height: 36px;
  padding: 0 11px;
  border: 1px solid var(--line-2);
  border-radius: var(--r-sm);
  background: var(--card);
  color: var(--text);
  font-size: 13px;
  font-family: inherit;
  outline: none;

  &:focus {
    border-color: var(--primary);
    box-shadow: 0 0 0 3px var(--primary-soft);
  }

  &::placeholder {
    color: var(--muted-2);
  }
}

.code-row {
  display: flex;
  gap: 8px;

  .input {
    flex: 1;
  }
}

.err {
  font-size: 10.5px;
  color: var(--red);
}

.row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin: 14px 0 16px;
  font-size: 11.5px;
}

.check {
  display: flex;
  align-items: center;
  gap: 6px;
  color: var(--text-2);
  cursor: pointer;

  input {
    accent-color: var(--primary);
  }
}

.link {
  border: none;
  background: none;
  padding: 0;
  color: var(--primary);
  font-size: inherit;
  font-family: inherit;
  cursor: pointer;

  &:hover {
    text-decoration: underline;
  }
}

.btn--block {
  width: 100%;
  height: 38px;
  font-size: 13px;
}

.hint {
  margin-top: 14px;
  text-align: center;
  font-size: 11.5px;
  color: var(--muted);
}

.demo {
  margin-top: 20px;
  padding: 10px 12px;
  background: var(--head-bg);
  border: 1px dashed var(--line-2);
  border-radius: 7px;
  font-size: 10.5px;
  line-height: 1.75;
  color: var(--muted);

  b {
    display: block;
    color: var(--text-2);
    margin-bottom: 2px;
    font-weight: 600;
  }

  code {
    font-family: ui-monospace, Consolas, monospace;
    background: var(--sunken);
    padding: 0 4px;
    border-radius: 3px;
  }
}


/* 窄屏：两栏（品牌区 + 表单）改单列，隐藏品牌区让表单占满 */
@media (max-width: 767.98px) {
  .auth {
    grid-template-columns: minmax(0, 1fr);
    height: auto;
    min-height: 100vh;
    width: 100%;
  }

  .auth__brand {
    display: none;
  }

  .auth__panel {
    align-items: flex-start;
    padding: 32px 20px;
  }
}
</style>
