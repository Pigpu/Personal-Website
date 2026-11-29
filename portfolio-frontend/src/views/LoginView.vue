<script setup lang="ts">
import { computed, onBeforeUnmount, ref, watch } from 'vue'
import axios from 'axios'
import { useI18n } from 'vue-i18n'
import FixedSiteBackground from '../components/FixedSiteBackground.vue'
import { authUi } from '../locales/auth'
import { applyUserProfile } from '../services/userSession'
import '../styles/life.css'

const { t, locale } = useI18n()
const copy = computed(() => authUi[locale.value === 'en' ? 'en' : locale.value === 'ja' ? 'ja' : 'zh'])
const isLogin = ref(true)
const submitting = ref(false)
const completing = ref(false)
const busy = computed(() => submitting.value || completing.value)
const form = ref({ username: '', password: '', captcha: '', uuid: '' })
const captchaImg = ref('')
const captchaLoading = ref(false)
const captchaFailed = ref(false)
const notice = ref<'login' | 'register' | 'error' | null>(null)
const message = ref({ title: '', content: '' })
const noticeDialog = ref<HTMLDialogElement | null>(null)
let transitionTimer: ReturnType<typeof setTimeout> | undefined
let disposed = false

const noticeTitle = computed(() => notice.value === 'login' ? t('login.successLoginTitle')
  : notice.value === 'register' ? t('login.successRegTitle') : message.value.title)
const noticeDescription = computed(() => notice.value === 'login' ? t('login.successLoginDesc')
  : notice.value === 'register' ? t('login.successRegDesc') : message.value.content)

watch(notice, (value) => {
  if (value && !noticeDialog.value?.open) noticeDialog.value?.showModal()
  else if (!value) noticeDialog.value?.close()
}, { flush: 'post' })

const showMessage = (title: string, content: string) => {
  message.value = { title, content }
  notice.value = 'error'
}

const fetchCaptcha = async () => {
  if (captchaLoading.value) return
  captchaLoading.value = true
  captchaFailed.value = false
  captchaImg.value = ''
  form.value.uuid = ''
  try {
    const response = await axios.get('/api/auth/captcha')
    if (disposed) return
    form.value.uuid = response.data.uuid
    captchaImg.value = response.data.img
  } catch {
    if (!disposed) captchaFailed.value = true
  } finally {
    if (!disposed) captchaLoading.value = false
  }
}

watch(isLogin, (login) => {
  if (!login) {
    form.value.captcha = ''
    fetchCaptcha()
  }
})

const handleSubmit = async () => {
  if (busy.value) return
  const login = isLogin.value
  if (!login && !form.value.captcha) {
    showMessage(t('login.captcha'), t('login.msgInputCaptcha'))
    return
  }
  submitting.value = true
  const payload = login ? { username: form.value.username, password: form.value.password } : { ...form.value }
  try {
    const response = await axios.post(login ? '/api/auth/login' : '/api/auth/register', payload)
    if (disposed) return
    completing.value = true
    if (login) {
      const { token, username, role, avatarUrl, createdAt } = response.data
      localStorage.setItem('token', token)
      localStorage.setItem('username', username)
      localStorage.setItem('user_role', role)
      applyUserProfile({ username, role, avatarUrl: avatarUrl || '', createdAt: createdAt || null })
      notice.value = 'login'
      transitionTimer = setTimeout(() => { window.location.href = '/' }, 1500)
    } else {
      notice.value = 'register'
      transitionTimer = setTimeout(() => {
        notice.value = null
        isLogin.value = true
        form.value.username = ''
        form.value.password = ''
        form.value.captcha = ''
        completing.value = false
      }, 1500)
    }
  } catch (error) {
    if (disposed) return
    const reason = axios.isAxiosError(error) ? error.response?.data : undefined
    const fallback = login ? t('login.errDefault') : copy.value.registerFailed
    const title = reason === '用户名已存在' ? t('login.errUsernameExist')
      : reason === '验证码错误' ? t('login.errCaptcha') : fallback
    const content = reason === '用户名已存在' ? t('login.errUsernameExistDesc')
      : reason === '验证码错误' ? t('login.errRetry') : fallback
    showMessage(title, content)
    if (!login) {
      fetchCaptcha()
      form.value.captcha = ''
    }
  } finally {
    if (!disposed) submitting.value = false
  }
}

onBeforeUnmount(() => {
  disposed = true
  clearTimeout(transitionTimer)
  noticeDialog.value?.close()
})
</script>

<template>
  <section class="life-scene auth-scene">
    <FixedSiteBackground :watermark="isLogin ? 'LOGIN' : 'REGISTER'" />
    <div class="auth-layout">
      <div class="auth-panel-wrap">
        <div class="auth-panel-shadow" aria-hidden="true"></div>
        <div class="auth-panel">
          <!-- Mode Switcher Strip -->
          <div class="auth-tabs" role="tablist" :aria-label="t('nav.login')">
            <button
              type="button"
              role="tab"
              :aria-selected="isLogin"
              :disabled="busy"
              @click="isLogin = true"
            >{{ t('login.btnLogin') }}</button>
            <button
              type="button"
              role="tab"
              :aria-selected="!isLogin"
              :disabled="busy"
              @click="isLogin = false"
            >{{ t('login.titleRegister') }}</button>
          </div>

          <header class="auth-header">
            <div class="auth-header-top">
              <span class="auth-eyebrow">{{ isLogin ? 'ACCESS // LOGIN' : 'ACCESS // REGISTER' }}</span>
              <div class="auth-mark" aria-hidden="true">
                <svg viewBox="0 0 32 32" fill="none" focusable="false">
                  <circle cx="16" cy="11" r="5" />
                  <path d="M6 27v-2a10 10 0 0 1 20 0v2" />
                </svg>
              </div>
            </div>
            <h1>{{ isLogin ? t('login.titleLogin') : t('login.titleRegister') }}</h1>
            <p>{{ isLogin ? t('login.descLogin') : t('login.descRegister') }}</p>
          </header>

          <form @submit.prevent="handleSubmit" :aria-busy="busy">
            <fieldset :disabled="busy" class="auth-fields">
              <div class="auth-field">
                <label for="auth-username">{{ t('login.username') }}</label>
                <input
                  id="auth-username"
                  v-model="form.username"
                  name="username"
                  type="text"
                  autocomplete="username"
                  autocapitalize="none"
                  :spellcheck="false"
                  required
                  :placeholder="t('login.placeholderUser')"
                />
              </div>

              <div class="auth-field">
                <label for="auth-password">{{ t('login.password') }}</label>
                <input
                  id="auth-password"
                  v-model="form.password"
                  name="password"
                  type="password"
                  :autocomplete="isLogin ? 'current-password' : 'new-password'"
                  required
                  :placeholder="t('login.placeholderPwd')"
                />
              </div>

              <div v-if="!isLogin" class="auth-field">
                <div class="auth-label-row">
                  <label for="auth-captcha">{{ t('login.captcha') }}</label>
                  <button type="button" class="auth-refresh" :disabled="captchaLoading" @click="fetchCaptcha">
                    <span aria-hidden="true">↻</span> {{ t('login.btnRefresh') }}
                  </button>
                </div>
                <div class="auth-captcha-row">
                  <input
                    id="auth-captcha"
                    v-model="form.captcha"
                    name="captcha"
                    type="text"
                    autocomplete="off"
                    autocapitalize="characters"
                    :spellcheck="false"
                    required
                    maxlength="4"
                    :placeholder="t('login.placeholderCaptcha')"
                  />
                  <button
                    type="button"
                    class="auth-captcha"
                    :disabled="captchaLoading"
                    :aria-label="copy.refreshCaptcha"
                    :title="copy.refreshCaptcha"
                    @click="fetchCaptcha"
                  >
                    <img v-if="captchaImg" :src="captchaImg" :alt="t('login.captcha')" />
                    <span v-else role="status">{{ captchaFailed ? copy.captchaFailed : t('login.loading') }}</span>
                  </button>
                </div>
              </div>

              <p v-if="!isLogin" class="auth-register-note">{{ copy.registerNote }}</p>

              <button type="submit" class="auth-submit" :disabled="busy || (!isLogin && captchaLoading)">
                <span>{{ busy ? copy.submitting : isLogin ? t('login.btnLogin') : t('login.btnRegister') }}</span>
                <svg v-if="!busy" viewBox="0 0 24 24" fill="none" aria-hidden="true" focusable="false">
                  <path d="M4 12h15m-6-6 6 6-6 6" />
                </svg>
                <span v-else class="auth-spinner" aria-hidden="true"></span>
              </button>
            </fieldset>
          </form>

          <footer class="auth-footer">
            <span>{{ isLogin ? t('login.noAccount') : t('login.hasAccount') }}</span>
            <button type="button" :disabled="busy" @click="isLogin = !isLogin">
              {{ isLogin ? t('login.toRegister') : t('login.toLogin') }}
            </button>
          </footer>
        </div>
      </div>
    </div>

    <Teleport to="body">
      <dialog
        ref="noticeDialog"
        class="life-dialog auth-dialog"
        aria-labelledby="auth-notice-title"
        aria-describedby="auth-notice-description"
        @cancel="notice = null"
        @close="notice = null"
      >
        <div class="life-dialog-content">
          <div class="auth-notice-top">
            <div class="auth-notice-mark" :class="{ 'auth-notice-mark--error': notice === 'error' }" aria-hidden="true">
              <svg viewBox="0 0 32 32" fill="none" focusable="false">
                <template v-if="notice === 'error'">
                  <circle cx="16" cy="16" r="11" /><path d="M16 9v8m0 5h.01" />
                </template>
                <template v-else>
                  <circle cx="16" cy="16" r="11" /><path d="m10 16 4 4 8-8" />
                </template>
              </svg>
            </div>
            <button
              v-if="notice === 'error'"
              type="button"
              class="life-dialog-close"
              :aria-label="copy.close"
              @click="notice = null"
            >×</button>
          </div>
          <h2 id="auth-notice-title">{{ noticeTitle }}</h2>
          <p id="auth-notice-description" class="life-dialog-note" role="status">{{ noticeDescription }}</p>
          <div v-if="notice === 'error'" class="life-dialog-actions">
            <button type="button" class="life-dialog-primary" @click="notice = null">{{ copy.confirm }}</button>
          </div>
          <div v-else class="auth-progress" aria-hidden="true"><span></span></div>
        </div>
      </dialog>
    </Teleport>
  </section>
</template>

<style scoped>
.auth-scene {
  display: grid;
  align-items: center;
}

.auth-layout {
  width: 100%;
  padding: calc(52px + var(--site-hud-clearance)) 24px 72px;
}

.auth-panel-wrap {
  position: relative;
  width: min(470px, 100%);
  margin: 0 auto;
  animation: p3-auth-in .36s cubic-bezier(.16, 1, .3, 1) both;
}

@keyframes p3-auth-in {
  from { opacity: 0; transform: translateY(12px); }
  to { opacity: 1; transform: translateY(0); }
}

/* Ink-black geometric shadow offset plate behind the auth console */
.auth-panel-shadow {
  position: absolute;
  inset: 10px -10px -10px 10px;
  z-index: 0;
  background: #040814;
  border: 1px solid rgb(92 201 255 / 20%);
  pointer-events: none;
}

.auth-panel {
  --site-focus: var(--p3-cyan);
  position: relative;
  z-index: 1;
  padding: 28px 36px 28px;
  color: var(--p3-paper);
  background: linear-gradient(155deg, rgb(7 20 52 / 94%) 0%, rgb(5 13 34 / 96%) 100%);
  backdrop-filter: blur(12px);
  border: 1px solid rgb(92 201 255 / 32%);
  border-top: 4px solid var(--p3-cyan);
  clip-path: polygon(0 0, calc(100% - 20px) 0, 100% 20px, 100% 100%, 0 100%);
  box-shadow: 0 22px 54px rgb(2 8 24 / 60%);
}

/* Mode Switcher Tabs */
.auth-tabs {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 8px;
  margin-bottom: 24px;
  padding: 4px;
  background: rgb(4 10 26 / 75%);
  border: 1px solid rgb(92 201 255 / 22%);
}

.auth-tabs button {
  border: 0;
  padding: 8px 12px;
  background: transparent;
  color: #a9ccf2;
  font-size: 0.82rem;
  font-weight: 700;
  letter-spacing: 0.05em;
  clip-path: polygon(6px 0, 100% 0, calc(100% - 6px) 100%, 0 100%);
  transition: background-color .14s ease, color .14s ease;
}

.auth-tabs button:hover:not(:disabled) {
  color: #ffffff;
  background: rgb(23 65 156 / 48%);
}

.auth-tabs button[aria-selected="true"] {
  background: var(--p3-cyan);
  color: var(--p3-ink);
}

/* Header */
.auth-header {
  margin-bottom: 26px;
}

.auth-header-top {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  margin-bottom: 14px;
}

.auth-eyebrow {
  display: inline-block;
  padding: 2px 11px 2px 9px;
  background: rgb(14 40 99 / 90%);
  border-inline-start: 3px solid var(--p3-cyan);
  color: var(--p3-ice);
  font-family: var(--font-display);
  font-size: 0.9rem;
  font-weight: 900;
  font-style: italic;
  letter-spacing: 0.14em;
  clip-path: polygon(0 0, 100% 0, calc(100% - 7px) 100%, 0 100%);
}

.auth-mark {
  display: grid;
  place-items: center;
  width: 40px;
  height: 40px;
  color: var(--p3-cyan);
  background: rgb(11 33 84 / 75%);
  border: 1px solid rgb(61 229 255 / 45%);
  clip-path: polygon(6px 0, 100% 0, calc(100% - 6px) 100%, 0 100%);
}

.auth-mark svg,
.auth-notice-mark svg {
  width: 24px;
  height: 24px;
  stroke: currentColor;
  stroke-width: 1.65;
  stroke-linecap: round;
  stroke-linejoin: round;
}

.auth-header h1 {
  margin: 0;
  color: var(--p3-paper);
  font-size: 1.78rem;
  line-height: 1.3;
  letter-spacing: -0.03em;
  font-weight: 800;
}

.auth-header p {
  margin: 8px 0 0;
  color: #b7d7f8;
  font-size: 0.86rem;
  line-height: 1.8;
}

/* Form Fields */
.auth-fields {
  display: grid;
  gap: 20px;
  min-width: 0;
  margin: 0;
  padding: 0;
  border: 0;
}

.auth-field {
  min-width: 0;
}

.auth-field label {
  display: block;
  margin-bottom: 8px;
  color: var(--p3-ice);
  font-size: 0.78rem;
  font-weight: 700;
  letter-spacing: 0.05em;
}

.auth-field input {
  width: 100%;
  min-width: 0;
  min-height: 46px;
  padding: 11px 14px;
  color: var(--p3-paper);
  background: rgb(4 12 32 / 86%);
  border: 1px solid rgb(92 201 255 / 32%);
  font-size: 0.9rem;
  line-height: 1.6;
  transition: border-color .16s ease, background-color .16s ease;
}

.auth-field input::placeholder {
  color: #7ea3cc;
  opacity: 1;
}

.auth-field input:hover {
  border-color: rgb(92 201 255 / 58%);
}

.auth-field input:focus {
  border-color: var(--p3-cyan);
  background: rgb(7 18 46 / 96%);
  outline: 2px solid rgb(61 229 255 / 26%);
  outline-offset: 2px;
}

.auth-label-row {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  gap: 12px;
}

.auth-refresh {
  padding: 0 0 6px;
  color: var(--p3-cyan);
  background: transparent;
  border: 0;
  font-size: 0.76rem;
  font-weight: 600;
}

.auth-refresh:hover {
  color: #ffffff;
  text-decoration: underline;
  text-underline-offset: 4px;
}

.auth-captcha-row {
  display: grid;
  grid-template-columns: minmax(0, 1fr) 124px;
  gap: 10px;
}

/* Captcha Box stays crisp white so server-rendered code is always legible */
.auth-captcha {
  display: flex;
  align-items: center;
  justify-content: center;
  min-height: 46px;
  overflow: hidden;
  padding: 0;
  color: #162e57;
  background: #f8fbff;
  border: 1px solid rgb(92 201 255 / 55%);
}

.auth-captcha:hover {
  border-color: var(--p3-cyan);
}

.auth-captcha img {
  display: block;
  width: 100%;
  height: 46px;
  object-fit: contain;
}

.auth-captcha span {
  padding: 4px 8px;
  font-size: 0.7rem;
  font-weight: 600;
  line-height: 1.45;
}

/* Primary P3R Submit Button */
.auth-submit {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 12px;
  width: 100%;
  min-height: 48px;
  margin-top: 6px;
  padding: 12px 20px;
  color: var(--p3-ink);
  background: var(--p3-paper);
  border: 0;
  font-size: 0.92rem;
  font-weight: 800;
  letter-spacing: 0.06em;
  clip-path: polygon(10px 0, 100% 0, calc(100% - 10px) 100%, 0 100%);
  transition: background-color .14s ease, color .14s ease, transform .14s cubic-bezier(.16, 1.25, .3, 1);
}

.auth-submit:hover:not(:disabled) {
  background: var(--p3-cyan);
  color: var(--p3-ink);
  transform: translateY(-2px);
}

.auth-submit svg {
  width: 18px;
  height: 18px;
  stroke: currentColor;
  stroke-width: 2.1;
  stroke-linecap: round;
  stroke-linejoin: round;
}

.auth-footer {
  display: flex;
  flex-wrap: wrap;
  align-items: baseline;
  justify-content: center;
  gap: 8px;
  margin-top: 26px;
  padding-top: 20px;
  border-top: 1px solid rgb(92 201 255 / 20%);
  font-size: 0.82rem;
  line-height: 1.8;
}

.auth-footer span {
  color: #a9cdf2;
}

.auth-footer button {
  padding: 0;
  color: var(--p3-cyan);
  background: transparent;
  border: 0;
  font-weight: 700;
  text-decoration: underline;
  text-underline-offset: 4px;
}

.auth-footer button:hover {
  color: #ffffff;
}

.auth-panel button {
  cursor: pointer;
}

.auth-panel button:disabled,
.auth-fields:disabled {
  opacity: .6;
  cursor: default;
}

/* Notice Dialog */
.auth-dialog {
  width: min(400px, calc(100% - 32px));
}

.auth-notice-top {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 16px;
  margin-bottom: 18px;
}

.auth-notice-mark {
  display: grid;
  place-items: center;
  width: 46px;
  height: 46px;
  color: #0e2c72;
  background: #dff0ff;
  clip-path: polygon(6px 0, 100% 0, calc(100% - 6px) 100%, 0 100%);
}

.auth-notice-mark--error {
  color: #b71c1c;
  background: #ffe8e6;
}

.auth-dialog p {
  margin: 12px 0 0;
}

.auth-dialog .life-dialog-close {
  margin: -6px -8px 0 0;
}

.auth-register-note {
  margin: -4px 0 4px;
  padding: 8px 12px;
  font-size: 0.75rem;
  line-height: 1.65;
  color: #355078;
  background: #eaf3ff;
  border-inline-start: 3px solid #1348bd;
}

.auth-progress {
  height: 3px;
  margin-top: 24px;
  overflow: hidden;
  background: #d8e6f7;
}

.auth-progress span {
  display: block;
  width: 100%;
  height: 100%;
  background: linear-gradient(90deg, #0e2c72, var(--p3-cyan));
  transform-origin: left;
  animation: auth-complete 1.5s linear both;
}

.auth-spinner {
  width: 16px;
  height: 16px;
  border: 2px solid rgb(6 10 20 / 28%);
  border-top-color: var(--p3-ink);
  border-radius: 50%;
  animation: auth-spin .8s linear infinite;
}

@keyframes auth-complete { from { transform: scaleX(0); } to { transform: scaleX(1); } }
@keyframes auth-spin { to { transform: rotate(360deg); } }

@media (max-width: 640px) {
  .auth-layout {
    padding: 28px 18px 48px;
  }
  .auth-panel-shadow {
    inset: 6px -6px -6px 6px;
  }
  .auth-panel {
    padding: 24px 20px 22px;
  }
  .auth-header h1 {
    font-size: 1.55rem;
  }
  .auth-captcha-row {
    grid-template-columns: minmax(0, 1fr) 108px;
    gap: 8px;
  }
}

@media (prefers-reduced-motion: reduce) {
  .auth-panel-wrap,
  .auth-spinner,
  .auth-progress span {
    animation: none;
  }
}
</style>
