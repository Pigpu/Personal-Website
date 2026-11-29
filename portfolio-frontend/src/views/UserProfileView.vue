<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { useI18n } from 'vue-i18n'
import axios from 'axios'
import FixedSiteBackground from '../components/FixedSiteBackground.vue'
import P3AvatarCropper from '../components/P3AvatarCropper.vue'
import { profileUi } from '../locales/profile'
import { siteLanguage } from '../services/homepage'
import {
  clearUserSession,
  daysSinceJoined,
  formatMemberNo,
  refreshUserSession,
  resetUserAvatar,
  uploadUserAvatar,
  userSession,
} from '../services/userSession'
import '../styles/life.css'

const router = useRouter()
const { locale } = useI18n()
const copy = computed(() => profileUi[siteLanguage(locale.value)])

const fileInputRef = ref<HTMLInputElement | null>(null)
const cropFile = ref<File | null>(null)
const dragOver = ref(false)
const uploading = ref(false)
const resetting = ref(false)
const loadError = ref('')
const statusMessage = ref('')
const errorMessage = ref('')

const logoutDialog = ref<HTMLDialogElement | null>(null)
const goodbyeDialog = ref<HTMLDialogElement | null>(null)
let redirectTimer: ReturnType<typeof setTimeout> | undefined

const isSignedIn = computed(() => Boolean(localStorage.getItem('token') && userSession.username))
const isAdmin = computed(() => userSession.role === 'ROLE_ADMIN')
const memberNo = computed(() => formatMemberNo(userSession.id))
const activeDays = computed(() => daysSinceJoined(userSession.createdAt))
const initialLetter = computed(() => (userSession.username || '?').charAt(0).toUpperCase())

const formattedJoinDate = computed(() => {
  if (!userSession.createdAt) return copy.value.unknownTime
  const d = new Date(userSession.createdAt)
  if (!Number.isFinite(d.getTime())) return copy.value.unknownTime
  const yyyy = d.getFullYear()
  const mm = String(d.getMonth() + 1).padStart(2, '0')
  const dd = String(d.getDate()).padStart(2, '0')
  const hh = String(d.getHours()).padStart(2, '0')
  const mi = String(d.getMinutes()).padStart(2, '0')
  return `${yyyy}.${mm}.${dd}  ${hh}:${mi}`
})

function extractError(cause: unknown, fallback: string): string {
  if (axios.isAxiosError(cause)) {
    const msg = typeof cause.response?.data?.message === 'string' ? cause.response.data.message.trim() : ''
    if (msg && [400, 401, 403, 502, 503].includes(cause.response?.status || 0)) return msg
  }
  return fallback
}

async function loadProfile() {
  loadError.value = ''
  if (!localStorage.getItem('token')) return
  const profile = await refreshUserSession(true)
  if (!profile && localStorage.getItem('token')) {
    loadError.value = copy.value.loadFailed
  }
}

function pickImageFile(file: File | undefined) {
  if (!file) return
  if (!file.type.startsWith('image/') && !/\.(webp|jpe?g|png|gif|avif)$/i.test(file.name)) {
    errorMessage.value = copy.value.avatarFailed
    return
  }
  errorMessage.value = ''
  statusMessage.value = ''
  cropFile.value = file
}

function onFileChange(event: Event) {
  const input = event.target as HTMLInputElement
  pickImageFile(input.files?.[0])
  input.value = ''
}

function onDropFile(event: DragEvent) {
  dragOver.value = false
  if (uploading.value || resetting.value) return
  pickImageFile(event.dataTransfer?.files?.[0])
}

function onPaste(event: ClipboardEvent) {
  if (!isSignedIn.value || uploading.value || resetting.value || cropFile.value) return
  const items = event.clipboardData?.items
  if (!items) return
  for (const item of Array.from(items)) {
    if (item.kind === 'file' && item.type.startsWith('image/')) {
      const f = item.getAsFile()
      if (f) {
        event.preventDefault()
        pickImageFile(f)
        return
      }
    }
  }
}

async function handleCropConfirm(croppedFile: File) {
  uploading.value = true
  errorMessage.value = ''
  statusMessage.value = ''
  try {
    await uploadUserAvatar(croppedFile)
    cropFile.value = null
    statusMessage.value = copy.value.avatarSaved
  } catch (cause) {
    errorMessage.value = extractError(cause, copy.value.avatarFailed)
  } finally {
    uploading.value = false
  }
}

async function handleResetAvatar() {
  if (!userSession.avatarUrl || resetting.value || uploading.value) return
  resetting.value = true
  errorMessage.value = ''
  statusMessage.value = ''
  try {
    await resetUserAvatar()
    statusMessage.value = copy.value.avatarReset
  } catch (cause) {
    errorMessage.value = extractError(cause, copy.value.avatarFailed)
  } finally {
    resetting.value = false
  }
}

function openLogoutConfirm() {
  logoutDialog.value?.showModal()
}

function confirmLogout() {
  logoutDialog.value?.close()
  clearUserSession()
  goodbyeDialog.value?.showModal()
  redirectTimer = setTimeout(() => {
    goodbyeDialog.value?.close()
    void router.push('/').then(() => window.location.reload())
  }, 1200)
}

onMounted(() => {
  void loadProfile()
  window.addEventListener('paste', onPaste)
})

onBeforeUnmount(() => {
  window.removeEventListener('paste', onPaste)
  if (redirectTimer) clearTimeout(redirectTimer)
})
</script>

<template>
  <div class="life-scene profile-scene">
    <FixedSiteBackground watermark="STATUS" />

    <div class="life-page profile-page">
      <div class="profile-top">
        <router-link to="/" class="profile-back">
          <span aria-hidden="true">←</span>
          <span>{{ copy.backHome }}</span>
        </router-link>
      </div>

      <header class="life-header profile-header">
        <div>
          <p class="life-eyebrow">{{ copy.eyebrow }}</p>
          <h1 class="life-title">{{ copy.title }}</h1>
          <p class="life-subtitle">{{ copy.subtitle }}</p>
        </div>
      </header>

      <div v-if="!isSignedIn" class="life-state">
        <p>{{ copy.loginRequired }}</p>
        <router-link to="/login" class="life-action">{{ copy.goLogin }}</router-link>
      </div>

      <p v-else-if="userSession.loading && !userSession.loaded" class="life-state" role="status">{{ copy.loading }}</p>

      <div v-else-if="loadError" class="life-state" role="alert">
        <p>{{ loadError }}</p>
        <button type="button" class="life-action" @click="loadProfile">{{ copy.retry }}</button>
      </div>

      <section v-else class="status-grid" aria-label="User dossier">
        <!-- Left: P3R Portrait Stage -->
        <div
          class="portrait-panel"
          :class="{ 'is-dragover': dragOver }"
          @dragover.prevent="dragOver = true"
          @dragleave="dragOver = false"
          @drop.prevent="onDropFile"
        >
          <div class="portrait-blade" aria-hidden="true"></div>
          <div class="portrait-frame-wrap">
            <span class="portrait-bracket portrait-bracket--tl" aria-hidden="true"></span>
            <span class="portrait-bracket portrait-bracket--br" aria-hidden="true"></span>

            <button
              type="button"
              class="portrait-box"
              :disabled="uploading || resetting"
              :title="copy.changeAvatar"
              @click="fileInputRef?.click()"
            >
              <img
                v-if="userSession.avatarUrl"
                :src="userSession.avatarUrl"
                :alt="userSession.username"
                class="portrait-img"
              />
              <div v-else class="portrait-fallback" aria-hidden="true">
                <span>{{ initialLetter }}</span>
              </div>
              <span class="portrait-hover-cue">{{ copy.changeAvatar }}</span>
            </button>
          </div>

          <input
            ref="fileInputRef"
            type="file"
            accept="image/*"
            hidden
            @change="onFileChange"
          />

          <div class="portrait-actions">
            <button
              type="button"
              class="p3-btn-primary"
              :disabled="uploading || resetting"
              @click="fileInputRef?.click()"
            >
              {{ uploading ? copy.uploading : copy.changeAvatar }}
            </button>
            <button
              v-if="userSession.avatarUrl"
              type="button"
              class="p3-btn-ghost"
              :disabled="uploading || resetting"
              @click="handleResetAvatar"
            >
              {{ resetting ? copy.resetting : copy.resetAvatar }}
            </button>
          </div>

          <p class="portrait-hint">{{ copy.avatarHint }}</p>
          <p v-if="statusMessage" class="profile-msg profile-msg--ok" role="status">{{ statusMessage }}</p>
          <p v-if="errorMessage" class="profile-msg profile-msg--err" role="alert">{{ errorMessage }}</p>
        </div>

        <!-- Right: P3R Agent Dossier -->
        <div class="dossier-panel">
          <div class="dossier-identity">
            <div class="dossier-badges">
              <span class="dossier-no">{{ memberNo }}</span>
              <span class="dossier-role-tag" :class="{ 'is-admin': isAdmin }">
                {{ isAdmin ? `SEES // ${copy.hudAdmin}` : `SEES // ${copy.hudMember}` }}
              </span>
            </div>
            <h2 class="dossier-name">{{ userSession.username }}</h2>
          </div>

          <dl class="dossier-stats">
            <div class="dossier-stat-row">
              <dt>
                <span class="stat-code">JOINED</span>
                <span class="stat-label">{{ copy.joinedAt }}</span>
              </dt>
              <dd class="stat-value stat-value--mono">{{ formattedJoinDate }}</dd>
            </div>

            <div class="dossier-stat-row">
              <dt>
                <span class="stat-code">ACTIVE</span>
                <span class="stat-label">{{ copy.daysActive }}</span>
              </dt>
              <dd class="stat-value stat-value--day">
                <template v-if="activeDays !== null">
                  <em>DAY {{ String(activeDays).padStart(3, '0') }}</em>
                  <small>{{ activeDays }} {{ copy.dayUnit }}</small>
                </template>
                <span v-else>—</span>
              </dd>
            </div>

            <div class="dossier-stat-row">
              <dt>
                <span class="stat-code">CLEARANCE</span>
                <span class="stat-label">{{ copy.clearance }}</span>
              </dt>
              <dd class="stat-value">{{ isAdmin ? copy.roleAdmin : copy.roleMember }}</dd>
            </div>
          </dl>

          <footer class="dossier-footer">
            <button type="button" class="p3-btn-logout" @click="openLogoutConfirm">
              <span class="logout-code">LOGOUT</span>
              <span>{{ copy.logoutBtn }}</span>
            </button>
          </footer>
        </div>
      </section>
    </div>

    <P3AvatarCropper
      :file="cropFile"
      :busy="uploading"
      @cancel="cropFile = null"
      @confirm="handleCropConfirm"
    />

    <Teleport to="body">
      <dialog ref="logoutDialog" class="life-dialog" aria-labelledby="profile-logout-title" @click.self="logoutDialog?.close()">
        <div class="life-dialog-content">
          <header class="life-dialog-header">
            <h2 id="profile-logout-title">{{ copy.logoutTitle }}</h2>
          </header>
          <p class="life-dialog-note">{{ copy.logoutDesc }}</p>
          <footer class="life-dialog-actions">
            <button type="button" @click="logoutDialog?.close()">{{ copy.logoutCancel }}</button>
            <button type="button" class="life-dialog-danger" @click="confirmLogout">{{ copy.logoutConfirm }}</button>
          </footer>
        </div>
      </dialog>

      <dialog ref="goodbyeDialog" class="life-dialog" aria-labelledby="profile-goodbye-title">
        <div class="life-dialog-content">
          <header class="life-dialog-header">
            <h2 id="profile-goodbye-title">{{ copy.goodbyeTitle }}</h2>
          </header>
          <p class="life-dialog-note">{{ copy.goodbyeDesc }}</p>
        </div>
      </dialog>
    </Teleport>
  </div>
</template>

<style scoped>
.profile-page {
  display: flex;
  flex-direction: column;
  justify-content: center;
  min-height: calc(100svh - var(--site-topbar-height));
  width: min(1320px, calc(100% - clamp(48px, 6.2vw, 112px)));
  padding: clamp(22px, 3.4svh, 40px) 0 clamp(24px, 3.6svh, 40px);
}

.profile-top {
  margin-bottom: 14px;
}

.profile-back {
  display: inline-flex;
  align-items: center;
  gap: 8px;
  padding: 6px 14px;
  background: rgb(6 17 44 / 76%);
  border: 1px solid rgb(92 201 255 / 32%);
  color: var(--p3-ice);
  font-size: 0.78rem;
  font-weight: 700;
  text-decoration: none;
  clip-path: polygon(6px 0, 100% 0, calc(100% - 6px) 100%, 0 100%);
  transition: background-color .14s ease, color .14s ease;
}

.profile-back:hover {
  background: var(--p3-cyan);
  color: var(--p3-ink);
}

.profile-header {
  padding-bottom: 20px;
  margin-bottom: 24px;
}

.status-grid {
  display: grid;
  grid-template-columns: minmax(290px, 380px) minmax(0, 1fr);
  gap: clamp(24px, 3vw, 40px);
  align-items: stretch;
}

/* Left Portrait Stage */
.portrait-panel {
  position: relative;
  overflow: hidden;
  padding: 28px 24px 24px;
  background: linear-gradient(155deg, rgb(7 21 56 / 92%) 0%, rgb(4 13 36 / 94%) 100%);
  border: 1px solid rgb(92 201 255 / 32%);
  border-top: 4px solid var(--p3-cyan);
  clip-path: polygon(0 0, calc(100% - 18px) 0, 100% 18px, 100% 100%, 0 100%);
  box-shadow: 0 20px 50px rgb(2 8 24 / 52%);
  transition: border-color .16s ease, box-shadow .16s ease;
}

.portrait-panel.is-dragover {
  border-color: var(--p3-cyan);
  box-shadow: 0 0 0 2px rgb(61 229 255 / 55%), 0 20px 50px rgb(2 8 24 / 60%);
}

.portrait-blade {
  position: absolute;
  top: -12px;
  right: -24px;
  width: 170px;
  height: 150px;
  background: linear-gradient(145deg, rgb(31 112 255 / 34%) 0%, rgb(61 229 255 / 12%) 75%, transparent 100%);
  clip-path: polygon(32% 0, 100% 0, 100% 100%, 0 42%);
  pointer-events: none;
}

.portrait-frame-wrap {
  position: relative;
  width: 210px;
  height: 210px;
  margin: 6px auto 22px;
}

.portrait-bracket {
  position: absolute;
  width: 22px;
  height: 22px;
  border-color: var(--p3-cyan);
  border-style: solid;
  pointer-events: none;
  z-index: 2;
}

.portrait-bracket--tl { top: -8px; left: -8px; border-width: 3px 0 0 3px; }
.portrait-bracket--br { bottom: -8px; right: -8px; border-width: 0 3px 3px 0; }

.portrait-box {
  position: relative;
  display: block;
  width: 100%;
  height: 100%;
  padding: 0;
  border: 2px solid rgb(61 229 255 / 56%);
  background: #040d25;
  overflow: hidden;
  cursor: pointer;
  clip-path: polygon(10px 0, 100% 0, calc(100% - 10px) 100%, 0 100%);
  box-shadow: 0 16px 36px rgb(2 8 24 / 58%);
}

.portrait-img {
  display: block;
  width: 100%;
  height: 100%;
  object-fit: cover;
}

.portrait-fallback {
  display: grid;
  place-items: center;
  width: 100%;
  height: 100%;
  background:
    repeating-linear-gradient(-45deg, rgb(61 229 255 / 8%) 0 8px, transparent 8px 18px),
    linear-gradient(145deg, #103a96 0%, #071946 100%);
  color: var(--p3-paper);
  font-family: var(--font-display);
  font-size: 5rem;
  font-weight: 900;
  font-style: italic;
}

.portrait-hover-cue {
  position: absolute;
  inset: auto 0 0 0;
  padding: 9px 10px;
  background: rgb(4 12 34 / 86%);
  color: var(--p3-cyan);
  font-size: 0.78rem;
  font-weight: 800;
  letter-spacing: 0.06em;
  opacity: 0;
  transform: translateY(6px);
  transition: opacity .16s ease, transform .16s ease;
}

.portrait-box:hover .portrait-hover-cue,
.portrait-box:focus-visible .portrait-hover-cue {
  opacity: 1;
  transform: translateY(0);
}

.portrait-actions {
  display: flex;
  justify-content: center;
  gap: 10px;
  flex-wrap: wrap;
  margin-bottom: 16px;
}

.p3-btn-primary,
.p3-btn-ghost {
  padding: 9px 18px;
  font-size: 0.84rem;
  font-weight: 800;
  border: 1px solid rgb(92 201 255 / 45%);
  clip-path: polygon(7px 0, 100% 0, calc(100% - 7px) 100%, 0 100%);
  cursor: pointer;
  transition: background-color .14s ease, color .14s ease, border-color .14s ease;
}

.p3-btn-primary {
  background: var(--p3-cyan);
  border-color: var(--p3-cyan);
  color: var(--p3-ink);
}

.p3-btn-primary:hover:not(:disabled) {
  background: var(--p3-paper);
  border-color: var(--p3-paper);
}

.p3-btn-ghost {
  background: rgb(8 24 64 / 82%);
  color: var(--p3-ice);
}

.p3-btn-ghost:hover:not(:disabled) {
  background: rgb(22 58 140 / 90%);
  color: #ffffff;
}

.p3-btn-primary:disabled,
.p3-btn-ghost:disabled {
  opacity: 0.5;
  cursor: default;
}

.portrait-hint {
  margin: 0;
  font-size: 0.76rem;
  line-height: 1.75;
  color: #9ec8ee;
  text-align: center;
}

.profile-msg {
  margin: 14px 0 0;
  padding: 9px 13px;
  font-size: 0.8rem;
  line-height: 1.6;
  border-inline-start: 3px solid var(--p3-cyan);
  background: rgb(8 26 70 / 88%);
  color: #dff4ff;
}

.profile-msg--err {
  border-inline-start-color: var(--p3-vermilion);
  background: rgb(74 16 26 / 84%);
  color: #ffd8d4;
}

/* Right Dossier Panel */
.dossier-panel {
  display: flex;
  flex-direction: column;
  justify-content: space-between;
  padding: clamp(24px, 3vw, 36px);
  background: linear-gradient(148deg, rgb(7 21 56 / 90%) 0%, rgb(4 13 36 / 94%) 100%);
  border: 1px solid rgb(92 201 255 / 30%);
  border-inline-start: 5px solid var(--p3-cyan);
  clip-path: polygon(0 0, calc(100% - 20px) 0, 100% 20px, 100% 100%, 0 100%);
  box-shadow: 0 20px 50px rgb(2 8 24 / 52%);
}

.dossier-badges {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;
  margin-bottom: 10px;
}

.dossier-no {
  padding: 3px 10px;
  background: rgb(6 17 44 / 92%);
  border: 1px solid rgb(92 201 255 / 42%);
  color: var(--p3-cyan);
  font-family: var(--font-display);
  font-size: 0.86rem;
  font-weight: 800;
  letter-spacing: 0.1em;
  clip-path: polygon(5px 0, 100% 0, calc(100% - 5px) 100%, 0 100%);
}

.dossier-role-tag {
  padding: 3px 12px;
  background: var(--p3-paper);
  color: var(--p3-ink);
  font-family: var(--font-display);
  font-size: 0.84rem;
  font-weight: 900;
  letter-spacing: 0.08em;
  clip-path: polygon(6px 0, 100% 0, calc(100% - 6px) 100%, 0 100%);
}

.dossier-role-tag.is-admin {
  background: var(--p3-vermilion);
  color: #ffffff;
}

.dossier-name {
  margin: 0 0 24px;
  font-size: clamp(1.85rem, 3.2vw, 2.6rem);
  font-weight: 900;
  letter-spacing: -0.01em;
  color: var(--p3-paper);
  line-height: 1.15;
  word-break: break-word;
}

.dossier-stats {
  display: flex;
  flex-direction: column;
  gap: 12px;
  margin: 0 0 28px;
}

.dossier-stat-row {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 16px;
  padding: 14px 18px;
  background: linear-gradient(96deg, rgb(12 36 92 / 72%) 0%, rgb(6 19 52 / 64%) 100%);
  border: 1px solid rgb(92 201 255 / 22%);
  border-inline-start: 4px solid var(--p3-cyan);
  clip-path: polygon(0 0, calc(100% - 10px) 0, 100% 100%, 0 100%);
}

.dossier-stat-row dt {
  display: flex;
  flex-direction: column;
  gap: 2px;
}

.stat-code {
  font-family: var(--font-display);
  font-size: 0.72rem;
  font-weight: 800;
  letter-spacing: 0.14em;
  color: var(--p3-cyan);
}

.stat-label {
  font-size: 0.86rem;
  font-weight: 700;
  color: #cfe7ff;
}

.stat-value {
  margin: 0;
  font-size: 1rem;
  font-weight: 800;
  color: var(--p3-paper);
  text-align: right;
}

.stat-value--mono {
  font-family: var(--font-display);
  font-size: 1.18rem;
  letter-spacing: 0.05em;
}

.stat-value--day {
  display: inline-flex;
  align-items: baseline;
  gap: 10px;
}

.stat-value--day em {
  font-family: var(--font-display);
  font-size: 1.45rem;
  font-weight: 900;
  font-style: italic;
  color: var(--p3-cyan);
  letter-spacing: 0.04em;
}

.stat-value--day small {
  font-size: 0.78rem;
  color: #a9d3f8;
}

.dossier-footer {
  display: flex;
  justify-content: flex-end;
  padding-top: 18px;
  border-top: 1px solid rgb(92 201 255 / 20%);
}

.p3-btn-logout {
  display: inline-flex;
  align-items: center;
  gap: 10px;
  padding: 11px 24px;
  border: 1px solid rgb(242 38 19 / 75%);
  background: linear-gradient(115deg, #c91f14 0%, #92120b 100%);
  color: #ffffff;
  font-size: 0.9rem;
  font-weight: 800;
  clip-path: polygon(10px 0, 100% 0, calc(100% - 10px) 100%, 0 100%);
  cursor: pointer;
  box-shadow: 0 10px 26px rgb(160 18 12 / 36%);
  transition: transform .14s ease, background .14s ease;
}

.p3-btn-logout:hover {
  background: var(--p3-vermilion);
  transform: translateX(3px);
}

.logout-code {
  font-family: var(--font-display);
  font-size: 0.88rem;
  font-weight: 900;
  letter-spacing: 0.12em;
  opacity: 0.9;
}

@media (max-width: 860px) {
  .status-grid {
    grid-template-columns: 1fr;
  }
  .dossier-stat-row {
    flex-direction: column;
    align-items: flex-start;
  }
  .stat-value {
    text-align: left;
  }
}
</style>
