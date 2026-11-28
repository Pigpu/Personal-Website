<script setup lang="ts">
import { computed, onUnmounted, ref, watch } from 'vue'
import { useRoute } from 'vue-router'
import { useI18n } from 'vue-i18n'
import axios from 'axios'
import FixedSiteBackground from '../components/FixedSiteBackground.vue'
import { projectUi } from '../locales/projects'
import { siteLanguage } from '../services/homepage'
import { attachmentTarget } from '../utils/projects'
import type { Project } from '../utils/projects'
import '../styles/life.css'

interface ProjectLike { id: number; username: string; createdAt: string }
const route = useRoute()
const { t, locale } = useI18n()
const copy = computed(() => projectUi[siteLanguage(locale.value)])
const project = ref<Project | null>(null)
const loading = ref(true)
const error = ref('')
const hasLiked = ref(false)
const likeStatusLoading = ref(false)
const liking = ref(false)
const likesList = ref<ProjectLike[]>([])
const likesError = ref('')
const likesLoading = ref(false)
const showLikesList = ref(false)
const coverFailed = ref(false)
const audioPlaying = ref(false)
const isLoggedIn = computed(() => !!localStorage.getItem('token'))
const isAdmin = computed(() => localStorage.getItem('user_role') === 'ROLE_ADMIN')
const messageDialog = ref<HTMLDialogElement | null>(null)
const message = ref({ title: '', content: '' })
let requestNumber = 0
let likesRequest = 0
let activeRequest: AbortController | undefined

function showMessage(title: string, content: string) {
  message.value = { title, content }
  if (!messageDialog.value?.open) messageDialog.value?.showModal()
}
function formatDate(value: string | null | undefined, full = false) {
  const date = value ? new Date(value) : null
  if (!date || !Number.isFinite(date.getTime())) return '—'
  const language = locale.value === 'en' ? 'en-GB' : locale.value === 'ja' ? 'ja-JP' : 'zh-CN'
  return full ? date.toLocaleString(language) : date.toLocaleDateString(language)
}
async function fetchLikesList() {
  if (!isAdmin.value || !project.value) return
  const id = project.value.id
  const request = requestNumber
  const listRequest = ++likesRequest
  likesLoading.value = true
  likesError.value = ''
  try {
    const response = await axios.get<ProjectLike[]>('/api/projects/' + id + '/likes-list')
    if (request === requestNumber && listRequest === likesRequest) likesList.value = response.data
  } catch { if (request === requestNumber && listRequest === likesRequest) likesError.value = copy.value.likesLoadFailed }
  finally { if (request === requestNumber && listRequest === likesRequest) likesLoading.value = false }
}
async function fetchProjectDetail() {
  const request = ++requestNumber
  activeRequest?.abort()
  const controller = new AbortController()
  activeRequest = controller
  loading.value = true
  error.value = ''
  project.value = null
  hasLiked.value = false
  likeStatusLoading.value = false
  likesList.value = []
  likesError.value = ''
  likesLoading.value = false
  showLikesList.value = false
  coverFailed.value = false
  audioPlaying.value = false
  try {
    const id = route.params.id
    if (typeof id !== 'string' || !/^[1-9]\d*$/.test(id)) throw new Error('Invalid project id')
    const response = await axios.get<Project>('/api/projects/' + id, { signal: controller.signal })
    if (request !== requestNumber) return
    project.value = response.data
    if (isLoggedIn.value) {
      likeStatusLoading.value = true
      void axios.get<boolean>('/api/projects/' + id + '/like-status', { signal: controller.signal })
        .then(response => { if (request === requestNumber) hasLiked.value = response.data })
        .catch(() => { /* A later like action still reports authentication errors. */ })
        .finally(() => { if (request === requestNumber) likeStatusLoading.value = false })
    }
    if (isAdmin.value) void fetchLikesList()
  } catch (cause) {
    if (request === requestNumber && !axios.isCancel(cause)) error.value = copy.value.loadFailed
  } finally { if (request === requestNumber) loading.value = false }
}
async function handleLike() {
  if (!project.value || liking.value || likeStatusLoading.value) return
  if (!isLoggedIn.value) { showMessage(t('article.msgNeedLoginTitle'), t('article.msgNeedLoginDesc')); return }
  const request = requestNumber
  const id = project.value.id
  liking.value = true
  try {
    const response = await axios.post<{ likeCount: number; isLiked: boolean }>('/api/projects/' + id + '/like', {})
    if (request === requestNumber && project.value) {
      project.value.likeCount = response.data.likeCount
      hasLiked.value = response.data.isLiked
      if (isAdmin.value) void fetchLikesList()
    }
  } catch {
    if (request === requestNumber) showMessage(copy.value.notice, copy.value.likeFailed)
  } finally { liking.value = false }
}
function handleDownload() {
  if (!project.value?.attachmentUrl) return
  const target = attachmentTarget(project.value.attachmentUrl)
  if (target.external) window.open(target.url, '_blank', 'noopener,noreferrer')
  else window.location.href = target.url
}
function fileName(value: string) {
  const name = value.split('?')[0]?.split('/').pop() || copy.value.attachment
  try { return decodeURIComponent(name) } catch { return name }
}
watch(() => route.params.id, fetchProjectDetail, { immediate: true })
onUnmounted(() => { requestNumber++; activeRequest?.abort() })
</script>

<template>
  <div class="life-scene">
    <FixedSiteBackground watermark="PLAYER" />
    <div class="life-page work-detail-page">
      <header class="work-detail-header">
        <router-link to="/projects" class="work-back"><span aria-hidden="true">←</span><span>{{ t('project.backToList') }}</span></router-link>
        <router-link v-if="isAdmin && project" :to="'/projects/upload?id=' + project.id" class="life-action">{{ copy.edit }}</router-link>
      </header>

      <p v-if="loading" class="life-state" role="status">{{ copy.loading }}</p>
      <div v-else-if="error" class="life-state" role="alert">
        <p>{{ error }}</p>
        <button type="button" class="life-action" @click="fetchProjectDetail">{{ copy.retry }}</button>
      </div>

      <template v-else-if="project">
        <div v-if="project.mediaType === 'VIDEO'" class="work-video">
          <video :src="project.mediaUrl || undefined" :poster="project.coverUrl || undefined" controls preload="metadata" :aria-label="project.title"></video>
        </div>

        <div v-else class="work-audio">
          <div class="work-audio-cover" :class="{ 'is-playing': audioPlaying }">
            <img v-if="project.coverUrl && !coverFailed" :src="project.coverUrl" :alt="project.title" @error="coverFailed = true" />
            <svg v-else viewBox="0 0 24 24" aria-hidden="true">
              <path d="M9 17V5l11-2v12M9 9l11-2" />
              <ellipse cx="5.5" cy="18" rx="3.5" ry="3" />
              <ellipse cx="16.5" cy="16" rx="3.5" ry="3" />
            </svg>
          </div>
          <div class="work-audio-controls">
            <div class="work-audio-badge">
              <span class="work-eq" :class="{ 'is-playing': audioPlaying }" aria-hidden="true"><i></i><i></i><i></i><i></i></span>
              <span>{{ copy.audio }}</span>
            </div>
            <h2>{{ project.title }}</h2>
            <audio
              :src="project.mediaUrl || undefined"
              controls
              preload="metadata"
              :aria-label="project.title"
              @playing="audioPlaying = true"
              @pause="audioPlaying = false"
              @ended="audioPlaying = false"
            ></audio>
          </div>
        </div>

        <div class="work-detail-grid">
          <article class="work-description-panel">
            <p v-if="project.category" class="life-eyebrow">{{ project.category }}</p>
            <h1>{{ project.title }}</h1>
            <div class="work-detail-meta">
              <time :datetime="project.createdAt || undefined">{{ t('project.publishedOn') }} {{ formatDate(project.createdAt) }}</time>
              <span>{{ project.viewCount || 0 }} {{ t('project.views') }}</span>
              <span>{{ project.likeCount || 0 }} {{ t('project.likes') }}</span>
            </div>
            <p v-if="project.description" class="work-full-description">{{ project.description }}</p>
          </article>

          <aside class="work-detail-aside">
            <div class="work-like-panel">
              <button
                type="button"
                class="work-like-button"
                :class="{ 'is-liked': hasLiked }"
                :aria-pressed="hasLiked"
                :aria-label="hasLiked ? t('project.cancelLike') : t('project.promptLike')"
                :disabled="liking || likeStatusLoading"
                @click="handleLike"
              >
                <svg viewBox="0 0 24 24" aria-hidden="true">
                  <path d="M20 5a5.5 5.5 0 0 0-8 1 5.5 5.5 0 0 0-8 7l8 8 8-8a5.5 5.5 0 0 0 0-8Z" />
                </svg>
                <span>{{ project.likeCount || 0 }}</span>
              </button>
              <p>{{ hasLiked ? t('project.cancelLike') : t('project.promptLike') }}</p>
            </div>

            <div v-if="project.attachmentUrl" class="work-attachment-panel">
              <h2>{{ t('project.attachment') }}</h2>
              <p>{{ fileName(project.attachmentUrl) }}</p>
              <button type="button" class="life-action" @click="handleDownload">
                <span>{{ t('project.download') }}</span><span aria-hidden="true">↓</span>
              </button>
            </div>

            <div v-if="isAdmin" class="work-likes-panel">
              <button type="button" class="work-likes-toggle" :aria-expanded="showLikesList" aria-controls="work-likes" @click="showLikesList = !showLikesList">
                <span>{{ t('project.likeDetails') }} · {{ likesList.length }}</span>
                <span aria-hidden="true">{{ showLikesList ? '−' : '＋' }}</span>
              </button>
              <div v-if="showLikesList" id="work-likes">
                <p v-if="likesLoading" role="status">{{ copy.loading }}</p>
                <div v-else-if="likesError">
                  <p role="alert">{{ likesError }}</p>
                  <button type="button" class="life-inline-button" @click="fetchLikesList">{{ copy.retry }}</button>
                </div>
                <p v-else-if="!likesList.length">{{ t('project.noLikes') }}</p>
                <ul v-else>
                  <li v-for="like in likesList" :key="like.id">
                    <span>{{ like.username }}</span>
                    <time :datetime="like.createdAt">{{ formatDate(like.createdAt, true) }}</time>
                  </li>
                </ul>
              </div>
            </div>
          </aside>
        </div>
      </template>
    </div>

    <Teleport to="body">
      <dialog ref="messageDialog" class="life-dialog" aria-labelledby="work-notice-title" @click.self="messageDialog?.close()">
        <div class="life-dialog-content">
          <header class="life-dialog-header">
            <h2 id="work-notice-title">{{ message.title }}</h2>
            <button type="button" class="life-dialog-close" :aria-label="copy.close" @click="messageDialog?.close()">×</button>
          </header>
          <p>{{ message.content }}</p>
          <footer class="life-dialog-actions">
            <button type="button" class="life-dialog-primary" @click="messageDialog?.close()">{{ copy.close }}</button>
          </footer>
        </div>
      </dialog>
    </Teleport>
  </div>
</template>

<style scoped>
.work-detail-page {
  max-width: 1060px;
}

.work-detail-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 20px;
  margin-bottom: 28px;
}

.work-back {
  display: inline-flex;
  align-items: center;
  gap: 8px;
  padding: 6px 14px;
  background: rgb(6 17 44 / 76%);
  border: 1px solid rgb(92 201 255 / 30%);
  color: var(--p3-ice);
  font-size: 0.78rem;
  font-weight: 600;
  text-decoration: none;
  clip-path: polygon(6px 0, 100% 0, calc(100% - 6px) 100%, 0 100%);
  transition: background-color .14s ease, color .14s ease;
}

.work-back:hover {
  background: var(--p3-cyan);
  color: var(--p3-ink);
}

/* Video Theater Frame */
.work-video {
  width: 100%;
  aspect-ratio: 16 / 9;
  overflow: hidden;
  background: #040a1a;
  border: 1px solid rgb(92 201 255 / 28%);
  border-top: 4px solid var(--p3-cyan);
  margin-bottom: 34px;
  box-shadow: 0 20px 50px rgb(2 8 24 / 58%);
}

.work-video video {
  width: 100%;
  height: 100%;
  object-fit: contain;
}

/* Audio Console Deck */
.work-audio {
  display: flex;
  gap: 32px;
  align-items: center;
  padding: clamp(24px, 3.6vw, 40px);
  margin-bottom: 34px;
  background: linear-gradient(108deg, rgb(6 17 44 / 92%) 0%, rgb(13 35 88 / 82%) 100%);
  backdrop-filter: blur(10px);
  border: 1px solid rgb(92 201 255 / 28%);
  border-top: 4px solid var(--p3-cyan);
  clip-path: polygon(0 0, calc(100% - 18px) 0, 100% 18px, 100% 100%, 0 100%);
  box-shadow: 0 20px 48px rgb(2 8 24 / 50%);
}

.work-audio-cover {
  display: flex;
  justify-content: center;
  align-items: center;
  width: 176px;
  aspect-ratio: 1;
  flex-shrink: 0;
  background: #071638;
  border: 2px solid rgb(61 229 255 / 45%);
  overflow: hidden;
  box-shadow: 0 10px 26px rgb(2 8 24 / 55%);
  transition: box-shadow .24s ease, border-color .24s ease;
}

.work-audio-cover.is-playing {
  border-color: var(--p3-cyan);
  box-shadow: 0 0 26px rgb(61 229 255 / 32%), 0 12px 28px rgb(2 8 24 / 62%);
}

.work-audio-cover img {
  width: 100%;
  height: 100%;
  object-fit: cover;
}

.work-audio-cover svg {
  width: 52px;
  height: 52px;
  fill: none;
  stroke: var(--p3-cyan);
  stroke-width: 1.3;
}

.work-audio-controls {
  flex: 1;
  min-width: 0;
}

.work-audio-badge {
  display: inline-flex;
  align-items: center;
  gap: 8px;
  margin-bottom: 12px;
  padding: 2px 11px 2px 9px;
  background: var(--p3-cyan);
  color: var(--p3-ink);
  font-size: 0.74rem;
  font-weight: 800;
  letter-spacing: 0.08em;
  clip-path: polygon(0 0, 100% 0, calc(100% - 6px) 100%, 0 100%);
}

.work-eq {
  display: inline-flex;
  align-items: flex-end;
  gap: 2px;
  height: 11px;
}

.work-eq i {
  display: block;
  width: 2.5px;
  background: var(--p3-ink);
  height: 4px;
}

.work-eq.is-playing i {
  animation: p3-work-eq .9s ease-in-out infinite alternate;
}

.work-eq.is-playing i:nth-child(1) { height: 6px; animation-delay: 0s; }
.work-eq.is-playing i:nth-child(2) { height: 11px; animation-delay: -.25s; }
.work-eq.is-playing i:nth-child(3) { height: 8px; animation-delay: -.5s; }
.work-eq.is-playing i:nth-child(4) { height: 10px; animation-delay: -.75s; }

@keyframes p3-work-eq {
  from { transform: scaleY(0.3); transform-origin: bottom; }
  to { transform: scaleY(1); transform-origin: bottom; }
}

.work-audio-controls h2 {
  color: var(--p3-paper);
  font-size: clamp(1.3rem, 2.2vw, 1.65rem);
  font-weight: 800;
  margin: 0 0 20px;
  overflow-wrap: anywhere;
}

.work-audio-controls audio {
  width: 100%;
}

/* Detail Content + Aside Panels */
.work-detail-grid {
  display: grid;
  grid-template-columns: minmax(0, 1fr) 280px;
  gap: 40px;
  align-items: start;
}

.work-description-panel {
  min-width: 0;
  padding: 26px 28px;
  background: rgb(6 17 44 / 82%);
  backdrop-filter: blur(8px);
  border: 1px solid rgb(92 201 255 / 22%);
  border-inline-start: 4px solid var(--p3-cyan);
  clip-path: polygon(0 0, 100% 0, 100% calc(100% - 14px), calc(100% - 14px) 100%, 0 100%);
}

.work-description-panel h1 {
  margin: 0;
  color: var(--p3-paper);
  font-size: clamp(1.65rem, 2.8vw, 2.25rem);
  font-weight: 800;
  letter-spacing: -0.03em;
  line-height: 1.38;
  overflow-wrap: anywhere;
}

.work-detail-meta {
  display: flex;
  flex-wrap: wrap;
  gap: 10px 20px;
  color: #a9cdf2;
  font-size: 0.78rem;
  line-height: 1.8;
  margin-top: 14px;
  padding-bottom: 16px;
  border-bottom: 1px solid rgb(92 201 255 / 18%);
}

.work-full-description {
  white-space: pre-wrap;
  overflow-wrap: anywhere;
  font-size: 0.94rem;
  line-height: 2;
  margin: 22px 0 0;
  color: #e4f0ff;
}

.work-detail-aside {
  display: grid;
  align-content: start;
  gap: 16px;
}

.work-like-panel,
.work-attachment-panel,
.work-likes-panel {
  padding: 20px;
  background: rgb(6 17 44 / 86%);
  backdrop-filter: blur(8px);
  border: 1px solid rgb(92 201 255 / 24%);
  border-inline-start: 3px solid var(--p3-cyan);
  clip-path: polygon(0 0, 100% 0, 100% calc(100% - 12px), calc(100% - 12px) 100%, 0 100%);
}

.work-like-button {
  display: flex;
  justify-content: center;
  align-items: center;
  gap: 12px;
  padding: 11px 20px;
  width: 100%;
  border: 1px solid rgb(92 201 255 / 55%);
  background: rgb(11 33 84 / 75%);
  color: var(--p3-paper);
  font-family: var(--font-display);
  font-size: 1.45rem;
  font-weight: 900;
  font-style: italic;
  clip-path: polygon(8px 0, 100% 0, calc(100% - 8px) 100%, 0 100%);
  transition: background-color .14s ease, border-color .14s ease, color .14s ease, transform .14s ease;
}

.work-like-button:hover:not(:disabled) {
  background: var(--p3-cyan);
  border-color: var(--p3-cyan);
  color: var(--p3-ink);
  transform: translateY(-2px);
}

.work-like-button svg {
  width: 22px;
  height: 22px;
  stroke: currentColor;
  fill: none;
  stroke-width: 1.8;
}

.work-like-button.is-liked {
  background: var(--p3-vermilion);
  border-color: var(--p3-vermilion);
  color: #ffffff;
}

.work-like-button.is-liked svg {
  fill: currentColor;
}

.work-like-button:disabled {
  opacity: .6;
}

.work-like-panel p {
  margin: 12px 0 0;
  text-align: center;
  color: #a9cdf2;
  font-size: 0.75rem;
  line-height: 1.7;
}

.work-attachment-panel h2 {
  margin: 0;
  color: var(--p3-ice);
  font-size: 0.88rem;
  font-weight: 700;
}

.work-attachment-panel p {
  margin: 10px 0 16px;
  color: #c5dff9;
  font-size: 0.78rem;
  line-height: 1.75;
  overflow-wrap: anywhere;
}

.work-attachment-panel .life-action {
  width: 100%;
}

.work-likes-toggle {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 12px;
  width: 100%;
  background: transparent;
  border: 0;
  padding: 0;
  color: var(--p3-ice);
  font-size: 0.8rem;
  font-weight: 600;
  text-align: left;
}

#work-likes {
  margin-top: 16px;
  border-top: 1px solid rgb(92 201 255 / 20%);
  padding-top: 10px;
  max-height: 280px;
  overflow-y: auto;
}

#work-likes p {
  font-size: 0.78rem;
  color: #b7d7f8;
  line-height: 1.8;
}

#work-likes ul {
  list-style: none;
  padding: 0;
  margin: 0;
}

#work-likes li {
  display: flex;
  flex-direction: column;
  gap: 4px;
  padding: 10px 0;
  border-bottom: 1px solid rgb(92 201 255 / 14%);
  font-size: 0.78rem;
  overflow-wrap: anywhere;
}

#work-likes li:last-child {
  border: 0;
}

#work-likes time {
  color: #9dc2ea;
  font-size: 0.7rem;
}

@media (max-width: 900px) {
  .work-detail-grid {
    grid-template-columns: minmax(0, 1fr) 240px;
    gap: 26px;
  }
  .work-audio {
    padding: 26px;
    gap: 24px;
  }
  .work-audio-cover {
    width: 140px;
  }
}

@media (max-width: 640px) {
  .work-detail-header {
    margin-bottom: 22px;
  }
  .work-detail-grid {
    grid-template-columns: 1fr;
    gap: 24px;
  }
  .work-description-panel {
    padding: 20px 18px;
  }
  .work-audio {
    flex-direction: column;
    padding: 24px 18px;
    gap: 20px;
  }
  .work-audio-cover {
    width: 150px;
  }
  .work-audio-controls {
    width: 100%;
  }
}

@media (prefers-reduced-motion: reduce) {
  .work-eq.is-playing i { animation: none; }
}
</style>
