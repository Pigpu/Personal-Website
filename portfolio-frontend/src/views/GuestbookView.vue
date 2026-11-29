<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import axios from 'axios'
import FixedSiteBackground from '../components/FixedSiteBackground.vue'
import { guestbookUi } from '../locales/guestbook'
import { siteLanguage } from '../services/homepage'
import {
  canSubmitGuestbookMessage,
  CHECKIN_DAY_STORAGE_KEY,
  countMessageChars,
  deleteGuestbookMessage,
  fetchGuestbook,
  floorNumberForIndex,
  GUESTBOOK_MAX_LENGTH,
  hasCheckedInToday,
  localCalendarDayKey,
  postGuestbookMessage,
  triggerGuestbookCheckIn,
} from '../services/guestbook'
import type { GuestbookMessage } from '../services/guestbook'
import { refreshUserSession, safeAvatarUrl, userSession } from '../services/userSession'
import '../styles/life.css'

const { locale } = useI18n()
const copy = computed(() => guestbookUi[siteLanguage(locale.value)])

const loading = ref(true)
const loadError = ref('')
const checkInCount = ref(0)
const messages = ref<GuestbookMessage[]>([])

const checkedInToday = ref(false)
const checkingIn = ref(false)
const checkInBurst = ref(false)
const checkInToast = ref('')
const checkInError = ref('')

const draft = ref('')
const posting = ref(false)
const postError = ref('')

const deleteDialog = ref<HTMLDialogElement | null>(null)
const pendingDeleteId = ref<number | null>(null)
const deleting = ref(false)
const deleteError = ref('')

const isSignedIn = computed(() => Boolean(localStorage.getItem('token') && userSession.username))
const isAdmin = computed(() => userSession.role === 'ROLE_ADMIN' || localStorage.getItem('user_role') === 'ROLE_ADMIN')
const currentInitial = computed(() => (userSession.username || '?').charAt(0).toUpperCase())
const charCount = computed(() => countMessageChars(draft.value))
const canPost = computed(() => !posting.value && canSubmitGuestbookMessage(draft.value))
const formattedCheckInCount = computed(() => checkInCount.value.toLocaleString('en-US'))

function readStoredCheckInDay(): string {
  try {
    return localStorage.getItem(CHECKIN_DAY_STORAGE_KEY) || ''
  } catch {
    return ''
  }
}

function saveCheckInToday() {
  try {
    localStorage.setItem(CHECKIN_DAY_STORAGE_KEY, localCalendarDayKey())
  } catch { /* Storage optional. */ }
}

function formatDateTime(value: string | null): string {
  if (!value) return ''
  const d = new Date(value)
  if (!Number.isFinite(d.getTime())) return ''
  const yyyy = d.getFullYear()
  const mm = String(d.getMonth() + 1).padStart(2, '0')
  const dd = String(d.getDate()).padStart(2, '0')
  const hh = String(d.getHours()).padStart(2, '0')
  const mi = String(d.getMinutes()).padStart(2, '0')
  return `${yyyy}.${mm}.${dd} ${hh}:${mi}`
}

function canDelete(msg: GuestbookMessage): boolean {
  if (!isSignedIn.value) return false
  return isAdmin.value || msg.username === userSession.username
}

async function loadBoard() {
  loading.value = true
  loadError.value = ''
  try {
    const data = await fetchGuestbook()
    checkInCount.value = data.checkInCount
    messages.value = data.messages
  } catch {
    loadError.value = copy.value.loadFailed
  } finally {
    loading.value = false
  }
}

async function handleCheckIn() {
  if (checkingIn.value || checkedInToday.value) return
  checkingIn.value = true
  checkInError.value = ''
  try {
    const nextCount = await triggerGuestbookCheckIn()
    checkInCount.value = nextCount
    checkedInToday.value = true
    saveCheckInToday()
    checkInBurst.value = false
    requestAnimationFrame(() => { checkInBurst.value = true })
    checkInToast.value = copy.value.checkInLoggedToast
    setTimeout(() => { checkInBurst.value = false }, 900)
  } catch {
    checkInError.value = copy.value.checkInFailed
  } finally {
    checkingIn.value = false
  }
}

async function handlePost() {
  if (!isSignedIn.value || !canPost.value) return
  posting.value = true
  postError.value = ''
  try {
    const created = await postGuestbookMessage(draft.value)
    messages.value = [created, ...messages.value]
    draft.value = ''
  } catch (cause) {
    if (axios.isAxiosError(cause)) {
      const msg = typeof cause.response?.data?.message === 'string' ? cause.response.data.message.trim() : ''
      postError.value = msg || copy.value.postFailed
    } else {
      postError.value = copy.value.postFailed
    }
  } finally {
    posting.value = false
  }
}

function onComposerKeydown(event: KeyboardEvent) {
  if ((event.ctrlKey || event.metaKey) && event.key === 'Enter') {
    event.preventDefault()
    void handlePost()
  }
}

function openDeleteModal(msg: GuestbookMessage) {
  if (!canDelete(msg)) return
  pendingDeleteId.value = msg.id
  deleteError.value = ''
  deleteDialog.value?.showModal()
}

function closeDeleteModal() {
  if (deleting.value) return
  deleteDialog.value?.close()
  pendingDeleteId.value = null
}

async function confirmDelete() {
  if (pendingDeleteId.value === null || deleting.value) return
  deleting.value = true
  deleteError.value = ''
  try {
    const targetId = pendingDeleteId.value
    await deleteGuestbookMessage(targetId)
    messages.value = messages.value.filter(item => item.id !== targetId)
    deleteDialog.value?.close()
    pendingDeleteId.value = null
  } catch {
    deleteError.value = copy.value.deleteFailed
  } finally {
    deleting.value = false
  }
}

onMounted(() => {
  checkedInToday.value = hasCheckedInToday(readStoredCheckInDay())
  void refreshUserSession()
  void loadBoard()
})
</script>

<template>
  <div class="life-scene board-scene">
    <FixedSiteBackground watermark="BOARD" />

    <div class="life-page board-page">
      <header class="life-header board-header">
        <div>
          <p class="life-eyebrow">{{ copy.eyebrow }}</p>
          <h1 class="life-title">{{ copy.title }}</h1>
          <p class="life-subtitle">{{ copy.subtitle }}</p>
        </div>

        <!-- Compact Header "I Was Here" Check-In Widget (No Login Needed) -->
        <aside class="checkin-widget" :aria-label="copy.checkInTitle" :title="copy.checkInDesc">
          <div class="checkin-btn-wrap" :class="{ 'is-burst': checkInBurst }">
            <span class="checkin-ripple" aria-hidden="true"></span>
            <span v-if="checkInBurst" class="checkin-plus-one" aria-hidden="true">+1</span>
            <button
              type="button"
              class="checkin-btn"
              :class="{ 'is-done': checkedInToday }"
              :disabled="checkingIn || checkedInToday"
              @click="handleCheckIn"
            >
              <svg class="checkin-icon" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">
                <path v-if="checkedInToday" d="M20 6 9 17l-5-5" />
                <template v-else>
                  <path d="M12 21s-6.5-5.6-6.5-11a6.5 6.5 0 1 1 13 0c0 5.4-6.5 11-6.5 11Z" />
                  <circle cx="12" cy="10" r="2.3" />
                </template>
              </svg>
              <span>{{ checkingIn ? copy.checkInBusy : checkedInToday ? copy.checkInDoneBtn : copy.checkInBtn }}</span>
            </button>
          </div>

          <div class="checkin-counter" :class="{ 'is-bump': checkInBurst }" aria-live="polite">
            <strong class="checkin-count-num">{{ formattedCheckInCount }}</strong>
            <span class="checkin-count-label">{{ copy.checkInCounterLabel }}</span>
          </div>

          <p v-if="checkInToast" class="checkin-toast" role="status">{{ checkInToast }}</p>
          <p v-if="checkInError" class="checkin-error" role="alert">{{ checkInError }}</p>
        </aside>
      </header>

      <!-- Message Composer -->
      <section class="board-composer-wrap" :aria-label="copy.composerTitle">
        <form v-if="isSignedIn" class="board-composer" @submit.prevent="handlePost">
          <div class="composer-user">
            <div class="board-avatar" aria-hidden="true">
              <img v-if="userSession.avatarUrl" :src="userSession.avatarUrl" alt="" />
              <span v-else>{{ currentInitial }}</span>
            </div>
            <div class="composer-user-meta">
              <strong>{{ userSession.username }}</strong>
              <span v-if="isAdmin" class="board-owner-tag">{{ copy.ownerBadge }}</span>
            </div>
          </div>

          <div class="composer-input-area">
            <textarea
              v-model="draft"
              rows="2"
              :maxlength="GUESTBOOK_MAX_LENGTH"
              :placeholder="copy.composerPlaceholder"
              :disabled="posting"
              @keydown="onComposerKeydown"
            />
            <div class="composer-bar">
              <span class="composer-hint">{{ copy.composerHint }}</span>
              <div class="composer-right">
                <span class="composer-counter" :class="{ 'is-warn': charCount >= 85, 'is-over': charCount > GUESTBOOK_MAX_LENGTH }">
                  {{ charCount }} / {{ GUESTBOOK_MAX_LENGTH }}
                </span>
                <button type="submit" class="composer-submit" :disabled="!canPost">
                  {{ posting ? copy.composerSubmitting : copy.composerSubmit }}
                </button>
              </div>
            </div>
            <p v-if="postError" class="composer-error" role="alert">{{ postError }}</p>
          </div>
        </form>

        <div v-else class="board-login-bar">
          <p>{{ copy.loginPrompt }}</p>
          <router-link to="/login" class="life-action">{{ copy.loginBtn }} ↗</router-link>
        </div>
      </section>

      <!-- Messages Wall -->
      <section class="board-wall-section" aria-labelledby="board-wall-title">
        <header class="board-wall-head">
          <h2 id="board-wall-title">{{ copy.listTitle }}</h2>
          <span class="board-wall-badge">{{ messages.length }} {{ copy.listCountUnit }}</span>
        </header>

        <p v-if="loading" class="life-state" role="status">{{ copy.loading }}</p>
        <div v-else-if="loadError" class="life-state" role="alert">
          <p>{{ loadError }}</p>
          <button type="button" class="life-action" @click="loadBoard">{{ copy.retry }}</button>
        </div>
        <p v-else-if="!messages.length" class="life-state">{{ copy.empty }}</p>

        <div v-else class="board-grid">
          <article v-for="(msg, index) in messages" :key="msg.id" class="board-card">
            <div class="board-card-top">
              <div class="board-avatar" aria-hidden="true">
                <img v-if="safeAvatarUrl(msg.avatarUrl)" :src="safeAvatarUrl(msg.avatarUrl)" alt="" />
                <span v-else>{{ (msg.username || '?').charAt(0).toUpperCase() }}</span>
              </div>

              <div class="board-card-author">
                <div class="board-card-name-row">
                  <strong>{{ msg.username || copy.anonymous }}</strong>
                  <span v-if="msg.role === 'ROLE_ADMIN'" class="board-owner-tag">{{ copy.ownerBadge }}</span>
                </div>
                <time class="board-card-date" :datetime="msg.createdAt || undefined">{{ formatDateTime(msg.createdAt) }}</time>
              </div>

              <div class="board-card-right">
                <span class="board-floor">#{{ String(floorNumberForIndex(messages.length, index)).padStart(3, '0') }}</span>
                <button
                  v-if="canDelete(msg)"
                  type="button"
                  class="board-del-btn"
                  @click="openDeleteModal(msg)"
                >{{ copy.deleteBtn }}</button>
              </div>
            </div>

            <p class="board-card-body">{{ msg.content }}</p>
          </article>
        </div>
      </section>
    </div>

    <Teleport to="body">
      <dialog ref="deleteDialog" class="life-dialog" aria-labelledby="gb-del-title" @click.self="closeDeleteModal">
        <div class="life-dialog-content">
          <header class="life-dialog-header">
            <h2 id="gb-del-title">{{ copy.deleteTitle }}</h2>
          </header>
          <p class="life-dialog-note">{{ copy.deleteDesc }}</p>
          <p v-if="deleteError" class="life-dialog-error" role="alert">{{ deleteError }}</p>
          <footer class="life-dialog-actions">
            <button type="button" :disabled="deleting" @click="closeDeleteModal">{{ copy.deleteCancel }}</button>
            <button type="button" class="life-dialog-danger" :disabled="deleting" @click="confirmDelete">
              {{ deleting ? copy.deleting : copy.deleteConfirm }}
            </button>
          </footer>
        </div>
      </dialog>
    </Teleport>
  </div>
</template>

<style scoped>
.board-page {
  width: min(1320px, calc(100% - clamp(48px, 6.2vw, 112px)));
}

.board-header {
  margin-bottom: 26px;
}

/* =====================================================================
   COMPACT HEADER "I WAS HERE" CHECK-IN WIDGET
   ===================================================================== */
.checkin-widget {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 8px;
  min-width: 220px;
  padding: 13px 20px 11px;
  background: linear-gradient(132deg, rgb(7 22 58 / 86%) 0%, rgb(5 15 40 / 88%) 100%);
  border: 1px solid rgb(92 201 255 / 34%);
  border-inline-start: 4px solid var(--p3-cyan);
  clip-path: polygon(0 0, calc(100% - 14px) 0, 100% 14px, 100% 100%, 0 100%);
  box-shadow: 0 12px 30px rgb(2 8 24 / 42%);
  flex-shrink: 0;
}

.checkin-btn-wrap {
  position: relative;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 100%;
}

.checkin-ripple {
  position: absolute;
  inset: -4px;
  border: 2px solid var(--p3-cyan);
  opacity: 0;
  pointer-events: none;
  clip-path: polygon(10px 0, 100% 0, calc(100% - 10px) 100%, 0 100%);
}

.checkin-btn-wrap.is-burst .checkin-ripple {
  animation: p3-checkin-ripple .72s cubic-bezier(.16, 1, .3, 1) forwards;
}

.checkin-plus-one {
  position: absolute;
  top: -16px;
  right: 6px;
  font-family: var(--font-display);
  font-size: 1.3rem;
  font-weight: 900;
  font-style: italic;
  color: var(--p3-cyan);
  text-shadow: 0 2px 12px rgb(61 229 255 / 70%);
  pointer-events: none;
  animation: p3-float-up .85s ease-out forwards;
}

.checkin-btn {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  gap: 8px;
  width: 100%;
  min-width: 184px;
  padding: 10px 22px;
  border: 1.5px solid var(--p3-cyan);
  background: linear-gradient(112deg, var(--p3-cyan) 0%, #8ff4ff 100%);
  color: var(--p3-ink);
  font-size: 0.92rem;
  font-weight: 900;
  letter-spacing: 0.06em;
  clip-path: polygon(10px 0, 100% 0, calc(100% - 10px) 100%, 0 100%);
  box-shadow: 0 8px 22px rgb(61 229 255 / 26%);
  cursor: pointer;
  transition: transform .15s cubic-bezier(.16, 1.25, .3, 1), background .15s ease, box-shadow .15s ease;
}

.checkin-btn:hover:not(:disabled) {
  background: var(--p3-paper);
  border-color: var(--p3-paper);
  transform: translateY(-1px);
  box-shadow: 0 10px 26px rgb(61 229 255 / 38%);
}

.checkin-btn:active:not(:disabled) {
  transform: scale(0.97);
}

.checkin-btn.is-done {
  background: rgb(11 32 82 / 86%);
  border-color: rgb(61 229 255 / 44%);
  color: var(--p3-cyan);
  box-shadow: none;
  cursor: default;
}

.checkin-icon {
  width: 17px;
  height: 17px;
  flex-shrink: 0;
}

.checkin-counter {
  display: inline-flex;
  align-items: baseline;
  gap: 7px;
  line-height: 1;
}

.checkin-counter.is-bump .checkin-count-num {
  animation: p3-count-bump .42s cubic-bezier(.16, 1.4, .3, 1);
}

.checkin-count-num {
  font-family: var(--font-display);
  font-size: 1.55rem;
  font-weight: 900;
  font-style: italic;
  letter-spacing: 0.04em;
  color: var(--p3-cyan);
  line-height: 1;
}

.checkin-count-label {
  font-size: 0.76rem;
  font-weight: 700;
  color: #b7dafc;
}

.checkin-toast {
  margin: 0;
  font-size: 0.72rem;
  font-weight: 700;
  color: #9bf2ff;
}

.checkin-error {
  margin: 0;
  font-size: 0.72rem;
  color: #ffaba3;
}

@keyframes p3-checkin-ripple {
  0% { opacity: 0.9; transform: scale(1); }
  100% { opacity: 0; transform: scale(1.18, 1.4); }
}

@keyframes p3-float-up {
  0% { opacity: 0; transform: translateY(8px) scale(0.8); }
  25% { opacity: 1; transform: translateY(-4px) scale(1.1); }
  100% { opacity: 0; transform: translateY(-24px) scale(1); }
}

@keyframes p3-count-bump {
  0% { transform: scale(1); }
  45% { transform: scale(1.26); color: #ffffff; }
  100% { transform: scale(1); }
}

/* =====================================================================
   100-CHAR COMPOSER
   ===================================================================== */
.board-composer-wrap {
  margin-bottom: 30px;
}

.board-composer {
  display: grid;
  grid-template-columns: auto minmax(0, 1fr);
  gap: 18px;
  padding: 20px 24px;
  background: var(--p3-paper);
  color: var(--p3-ink);
  border-top: 4px solid var(--p3-cyan);
  clip-path: polygon(0 0, calc(100% - 16px) 0, 100% 16px, 100% 100%, 0 100%);
  box-shadow: 0 14px 34px rgb(2 8 24 / 40%);
}

.composer-user {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 6px;
  min-width: 78px;
}

.composer-user-meta {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 3px;
  max-width: 96px;
  text-align: center;
}

.composer-user-meta strong {
  font-size: 0.78rem;
  font-weight: 800;
  color: #0b1b3a;
  max-width: 100%;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.composer-input-area textarea {
  display: block;
  width: 100%;
  padding: 10px 12px;
  border: 1px solid #c3d6ef;
  background: #f1f6fd;
  color: #0b1936;
  font-size: 0.94rem;
  line-height: 1.7;
  resize: none;
}

.composer-input-area textarea:focus {
  outline: 2px solid #134bc4;
  border-color: #134bc4;
  background: #ffffff;
}

.composer-bar {
  display: flex;
  justify-content: space-between;
  align-items: center;
  flex-wrap: wrap;
  gap: 10px;
  margin-top: 10px;
}

.composer-hint {
  font-size: 0.76rem;
  color: #4f6a8d;
}

.composer-right {
  display: inline-flex;
  align-items: center;
  gap: 12px;
  margin-left: auto;
}

.composer-counter {
  font-family: var(--font-display);
  font-size: 0.95rem;
  font-weight: 800;
  color: #2f5488;
}

.composer-counter.is-warn { color: #b56106; }
.composer-counter.is-over { color: var(--p3-vermilion); }

.composer-submit {
  padding: 9px 22px;
  border: 0;
  background: #0a2461;
  color: var(--p3-cyan);
  font-size: 0.84rem;
  font-weight: 800;
  clip-path: polygon(8px 0, 100% 0, calc(100% - 8px) 100%, 0 100%);
  cursor: pointer;
  transition: background-color .14s ease, color .14s ease;
}

.composer-submit:hover:not(:disabled) {
  background: #134bc4;
  color: #ffffff;
}

.composer-submit:disabled {
  opacity: 0.45;
  cursor: default;
}

.composer-error {
  margin: 8px 0 0;
  font-size: 0.8rem;
  font-weight: 600;
  color: #b42318;
}

.board-login-bar {
  display: flex;
  justify-content: space-between;
  align-items: center;
  flex-wrap: wrap;
  gap: 14px;
  padding: 18px 24px;
  background: rgb(6 18 48 / 86%);
  border: 1px solid rgb(92 201 255 / 28%);
  border-inline-start: 4px solid var(--p3-cyan);
  clip-path: polygon(0 0, calc(100% - 14px) 0, 100% 14px, 100% 100%, 0 100%);
}

.board-login-bar p {
  margin: 0;
  font-size: 0.88rem;
  color: #cfe6ff;
}

/* =====================================================================
   MESSAGES WALL
   ===================================================================== */
.board-wall-head {
  display: flex;
  align-items: center;
  gap: 12px;
  margin-bottom: 18px;
}

.board-wall-head h2 {
  margin: 0;
  font-size: 1.2rem;
  font-weight: 800;
  color: var(--p3-paper);
}

.board-wall-badge {
  padding: 2px 10px;
  background: rgb(15 44 108 / 86%);
  border: 1px solid rgb(61 229 255 / 38%);
  color: var(--p3-ice);
  font-size: 0.76rem;
  font-weight: 700;
  clip-path: polygon(5px 0, 100% 0, calc(100% - 5px) 100%, 0 100%);
}

.board-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 16px;
}

.board-card {
  display: flex;
  flex-direction: column;
  gap: 12px;
  padding: 18px 20px;
  background: linear-gradient(152deg, rgb(7 21 56 / 90%) 0%, rgb(5 14 38 / 92%) 100%);
  border: 1px solid rgb(92 201 255 / 24%);
  border-inline-start: 4px solid var(--p3-cyan);
  clip-path: polygon(0 0, calc(100% - 14px) 0, 100% 14px, 100% 100%, 0 100%);
  box-shadow: 0 12px 28px rgb(2 8 24 / 36%);
  transition: border-color .14s ease, transform .14s ease;
}

.board-card:hover {
  border-color: rgb(61 229 255 / 54%);
  transform: translateY(-2px);
}

.board-card-top {
  display: flex;
  align-items: center;
  gap: 12px;
}

.board-avatar {
  display: flex;
  align-items: center;
  justify-content: center;
  width: 42px;
  height: 42px;
  flex-shrink: 0;
  overflow: hidden;
  background:
    repeating-linear-gradient(-45deg, rgb(61 229 255 / 9%) 0 5px, transparent 5px 10px),
    linear-gradient(145deg, #123e9e 0%, #071946 100%);
  border: 1.5px solid var(--p3-cyan);
  color: var(--p3-paper);
  font-family: var(--font-display);
  font-size: 1.25rem;
  font-weight: 900;
  font-style: italic;
  clip-path: polygon(6px 0, 100% 0, calc(100% - 6px) 100%, 0 100%);
}

.board-avatar img {
  display: block;
  width: 100%;
  height: 100%;
  object-fit: cover;
}

.board-card-author {
  flex: 1;
  min-width: 0;
}

.board-card-name-row {
  display: flex;
  align-items: center;
  gap: 7px;
  flex-wrap: wrap;
}

.board-card-name-row strong {
  font-size: 0.94rem;
  font-weight: 800;
  color: var(--p3-paper);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.board-owner-tag {
  padding: 1px 7px;
  background: var(--p3-cyan);
  color: var(--p3-ink);
  font-family: var(--font-display);
  font-size: 0.7rem;
  font-weight: 900;
  font-style: italic;
  letter-spacing: 0.06em;
  transform: skewX(-10deg);
}

.board-card-date {
  display: block;
  margin-top: 2px;
  font-family: var(--font-display);
  font-size: 0.8rem;
  letter-spacing: 0.05em;
  color: #93bee6;
}

.board-card-right {
  display: flex;
  flex-direction: column;
  align-items: flex-end;
  gap: 4px;
  flex-shrink: 0;
}

.board-floor {
  font-family: var(--font-display);
  font-size: 0.84rem;
  font-weight: 900;
  font-style: italic;
  color: rgb(61 229 255 / 72%);
  letter-spacing: 0.06em;
}

.board-del-btn {
  padding: 2px 8px;
  border: 1px solid rgb(242 38 19 / 45%);
  background: transparent;
  color: #ffaba3;
  font-size: 0.7rem;
  font-weight: 700;
  cursor: pointer;
  transition: background-color .12s ease, color .12s ease;
}

.board-del-btn:hover {
  background: var(--p3-vermilion);
  border-color: var(--p3-vermilion);
  color: #ffffff;
}

.board-card-body {
  margin: 0;
  padding-top: 10px;
  border-top: 1px solid rgb(92 201 255 / 14%);
  font-size: 0.94rem;
  line-height: 1.75;
  color: #e8f3ff;
  white-space: pre-wrap;
  overflow-wrap: anywhere;
}

@media (max-width: 960px) {
  .board-header {
    flex-direction: column;
    align-items: flex-start;
  }
  .checkin-widget {
    width: 100%;
  }
  .board-grid {
    grid-template-columns: 1fr;
  }
}

@media (max-width: 640px) {
  .board-composer {
    grid-template-columns: 1fr;
    padding: 16px;
  }
  .composer-user {
    flex-direction: row;
    justify-content: flex-start;
  }
  .composer-user-meta {
    align-items: flex-start;
  }
}
</style>
