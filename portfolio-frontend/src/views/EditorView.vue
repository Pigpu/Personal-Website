<script setup lang="ts">
import { computed, onMounted, onUnmounted, reactive, ref, watch } from 'vue'
import { onBeforeRouteLeave, onBeforeRouteUpdate, useRoute, useRouter } from 'vue-router'
import { useI18n } from 'vue-i18n'
import axios from 'axios'
import FixedSiteBackground from '../components/FixedSiteBackground.vue'
import P3RichEditor from '../components/P3RichEditor.vue'
import { articleUi } from '../locales/articles'
import { tryDirectCosUpload } from '../services/cosDirectUpload'
import { siteLanguage } from '../services/homepage'
import { preparePhotoForUpload } from '../services/lifePhotos'
import { articleChanged, articlePayload, DRAFT_KEY, emptyArticle, extractAllImageUrls, findOrphanUploadedUrls, isArticleBodyEmpty, parseArticleDraft } from '../utils/articles'
import { normalizeArticleHtml } from '../utils/articleContent'
import type { Article, ArticleDraft } from '../utils/articles'
import '../styles/life.css'

const router = useRouter()
const route = useRoute()
const { locale } = useI18n()
const copy = computed(() => articleUi[siteLanguage(locale.value)])
const isAdmin = computed(() => localStorage.getItem('user_role') === 'ROLE_ADMIN')
const isEditMode = computed(() => route.query.id !== undefined)
const form = reactive<ArticleDraft>(emptyArticle())
const baseline = ref<ArticleDraft>(emptyArticle())
const isModified = computed(() => articleChanged(form, baseline.value))
const loading = ref(true)
const loadError = ref('')
const error = ref('')
const notice = ref('')
const isSubmitting = ref(false)
const uploadedImages = ref(0)
const saveSucceeded = ref(false)
const draftReady = ref(false)
const draftUnavailable = ref(false)
const pendingDraft = ref<ArticleDraft | null>(null)
const draftDialog = ref<HTMLDialogElement | null>(null)
const leaveDialog = ref<HTMLDialogElement | null>(null)
const successDialog = ref<HTMLDialogElement | null>(null)
let leaveResolver: ((leave: boolean) => void) | null = null
let returnTimer: ReturnType<typeof setTimeout> | undefined
const sessionUploadedUrls = new Set<string>()
const categoryOptions = computed(() => [...new Set(['技术', '生活', '杂谈', '其他', form.category])])
const busy = computed(() => isSubmitting.value || uploadedImages.value > 0)
const draftStatus = computed(() => !isEditMode.value && draftReady.value && isModified.value ? draftUnavailable.value ? copy.value.draftUnavailable : copy.value.draftSaved : '')

async function requestCosImageCleanup(urls: string[], keepalive = false) {
  if (!isAdmin.value || !urls.length) return
  if (keepalive && typeof fetch === 'function') {
    const token = localStorage.getItem('token')
    const headers: Record<string, string> = { 'Content-Type': 'application/json' }
    if (token) headers.Authorization = `Bearer ${token}`
    try {
      void fetch('/api/articles/cleanup-images', {
        method: 'POST',
        headers,
        body: JSON.stringify({ urls }),
        keepalive: true,
      })
    } catch { /* Best-effort cleanup on unload. */ }
    return
  }
  try {
    await axios.post('/api/articles/cleanup-images', { urls })
  } catch { /* Non-fatal: backend safety checks prevent data loss. */ }
}

async function cleanupSessionOrphans(keptContent: string, keepalive = false) {
  if (!sessionUploadedUrls.size) return
  const orphans = findOrphanUploadedUrls(sessionUploadedUrls, keptContent)
  if (!orphans.length) return
  for (const url of orphans) sessionUploadedUrls.delete(url)
  await requestCosImageCleanup(orphans, keepalive)
}

function categoryLabel(value: string) {
  const labels: Record<string, string> = { '技术': copy.value.categoryTech, '生活': copy.value.categoryLife, '杂谈': copy.value.categoryThoughts, '其他': copy.value.categoryOther }
  return labels[value] || value
}
function report(cause: unknown, fallback: string) {
  if (axios.isAxiosError(cause)) {
    if ([401, 403].includes(cause.response?.status || 0)) return copy.value.authFailed
    const msg = typeof cause.response?.data?.message === 'string' ? cause.response.data.message.trim() : ''
    if (msg && [400, 502, 503].includes(cause.response?.status || 0)) return msg
  }
  return fallback
}
function persistDraft() {
  if (!isAdmin.value || isEditMode.value || loading.value || !draftReady.value || saveSucceeded.value) return
  try {
    if (isModified.value) localStorage.setItem(DRAFT_KEY, JSON.stringify({ ...form, time: Date.now() }))
    else localStorage.removeItem(DRAFT_KEY)
    draftUnavailable.value = false
  } catch { draftUnavailable.value = true }
}
watch(() => ({ ...form }), persistDraft)

async function loadData() {
  if (!isAdmin.value) { loading.value = false; return }
  loading.value = true
  draftReady.value = false
  saveSucceeded.value = false
  loadError.value = ''
  error.value = ''
  notice.value = ''
  Object.assign(form, emptyArticle())
  baseline.value = emptyArticle()
  try {
    if (isEditMode.value) {
      const id = route.query.id
      if (typeof id !== 'string' || !/^[1-9]\d*$/.test(id)) throw new Error('Invalid article id')
      const article = (await axios.get<Article>(`/api/articles/${id}`)).data
      const normalizedContent = normalizeArticleHtml(article.content || '')
      const loaded = { title: article.title, content: normalizedContent, category: article.category || '技术' }
      Object.assign(form, loaded)
      baseline.value = { ...loaded }
      draftReady.value = true
    } else {
      try { pendingDraft.value = parseArticleDraft(localStorage.getItem(DRAFT_KEY)) }
      catch { draftUnavailable.value = true }
      if (pendingDraft.value) draftDialog.value?.showModal()
      else draftReady.value = true
    }
  } catch (cause) { loadError.value = report(cause, copy.value.loadFailed) }
  finally { loading.value = false }
}
function restoreDraft() {
  if (pendingDraft.value) {
    Object.assign(form, {
      ...pendingDraft.value,
      content: normalizeArticleHtml(pendingDraft.value.content),
    })
  }
  pendingDraft.value = null
  draftReady.value = true
  draftDialog.value?.close()
  notice.value = copy.value.draftRestored
  persistDraft()
}
function startFresh() {
  const discardedUrls = pendingDraft.value ? Array.from(extractAllImageUrls(pendingDraft.value.content)) : []
  try { localStorage.removeItem(DRAFT_KEY) } catch { draftUnavailable.value = true }
  pendingDraft.value = null
  draftReady.value = true
  draftDialog.value?.close()
  if (discardedUrls.length) void requestCosImageCleanup(discardedUrls)
}
function cancelDraft() { draftDialog.value?.close(); void router.push('/articles?tab=notes') }
function keepEditing() {
  const resolve = leaveResolver
  leaveResolver = null
  leaveDialog.value?.close()
  resolve?.(false)
}
async function confirmLeave() {
  persistDraft()
  const kept = isEditMode.value ? '' : form.content
  await cleanupSessionOrphans(kept)
  const resolve = leaveResolver
  leaveResolver = null
  leaveDialog.value?.close()
  resolve?.(true)
}
async function requestLeave(): Promise<boolean> {
  if (busy.value) { error.value = copy.value.waitForSave; return false }
  if (saveSucceeded.value || !isModified.value) {
    if (!saveSucceeded.value) {
      await cleanupSessionOrphans(isEditMode.value ? '' : form.content)
    }
    return true
  }
  persistDraft()
  leaveResolver?.(false)
  return new Promise(resolve => {
    leaveResolver = resolve
    if (!leaveDialog.value?.open) leaveDialog.value?.showModal()
  })
}
onBeforeRouteLeave(requestLeave)
onBeforeRouteUpdate(requestLeave)
watch(() => route.query.id, () => { void loadData() })
function handleBeforeUnload(event: BeforeUnloadEvent) {
  persistDraft()
  if ((isModified.value && !saveSucceeded.value) || busy.value) { event.preventDefault(); event.returnValue = '' }
}
function handlePageHide() {
  if (saveSucceeded.value) return
  void cleanupSessionOrphans(isEditMode.value ? '' : form.content, true)
}

async function handleUploadImages(files: File[]): Promise<string[]> {
  if (!isAdmin.value || !files.length) return []
  uploadedImages.value += files.length
  error.value = ''
  try {
    const urls: string[] = []
    for (const file of files) {
      const prepared = await preparePhotoForUpload(file)
      const direct = await tryDirectCosUpload('article', prepared.fullFile)
      let url = direct?.url || ''
      if (!url) {
        const body = new FormData()
        body.append('image', prepared.fullFile)
        const result = await axios.post<string>('/api/upload', body, { responseType: 'text' })
        url = result.data.trim()
      }
      if (!/^https?:\/\//i.test(url) && !url.startsWith('/uploads/')) throw new Error('Invalid upload response')
      sessionUploadedUrls.add(url)
      urls.push(url)
    }
    return urls
  } catch (cause) {
    error.value = report(cause, copy.value.uploadFailed)
    return []
  } finally {
    uploadedImages.value = Math.max(0, uploadedImages.value - files.length)
  }
}

async function saveArticle() {
  if (!isAdmin.value || loading.value || loadError.value || busy.value || saveSucceeded.value) return
  if (!form.title.trim() || isArticleBodyEmpty(form.content)) { error.value = copy.value.required; return }
  isSubmitting.value = true
  error.value = ''
  const saved = { ...form }
  try {
    const payload = articlePayload(saved)
    if (isEditMode.value) await axios.put(`/api/articles/${route.query.id}`, payload)
    else await axios.post('/api/articles', payload)
    await cleanupSessionOrphans(saved.content)
    sessionUploadedUrls.clear()
    baseline.value = saved
    saveSucceeded.value = true
    if (!isEditMode.value) { try { localStorage.removeItem(DRAFT_KEY) } catch { /* Optional cleanup. */ } }
    successDialog.value?.showModal()
    returnTimer = setTimeout(() => { void router.push('/articles?tab=notes') }, 1200)
  } catch (cause) { error.value = report(cause, copy.value.saveFailed) }
  finally { isSubmitting.value = false }
}

onMounted(() => {
  void loadData()
  window.addEventListener('beforeunload', handleBeforeUnload)
  window.addEventListener('pagehide', handlePageHide)
})
onUnmounted(() => {
  window.removeEventListener('beforeunload', handleBeforeUnload)
  window.removeEventListener('pagehide', handlePageHide)
  if (!saveSucceeded.value) void cleanupSessionOrphans(isEditMode.value ? '' : form.content, true)
  if (returnTimer) clearTimeout(returnTimer)
  leaveResolver?.(false)
})
</script>

<template>
  <div class="life-scene">
    <FixedSiteBackground watermark="STUDIO" />
    <div class="life-page editor-page">
      <div class="editor-top">
        <router-link to="/articles?tab=notes" class="editor-back"><span aria-hidden="true">←</span><span>{{ copy.back }}</span></router-link>
        <p v-if="draftStatus" class="editor-draft-status" role="status">{{ draftStatus }}</p>
      </div>
      <header class="life-header editor-header">
        <div>
          <p class="life-eyebrow">LIFE // STUDIO</p>
          <h1 class="life-title">{{ isEditMode ? copy.editorEdit : copy.editorNew }}</h1>
        </div>
        <button v-if="isAdmin && !loading && !loadError" type="button" class="life-action" :disabled="busy || saveSucceeded" @click="saveArticle">
          {{ isSubmitting ? copy.saving : uploadedImages ? copy.uploading : isEditMode ? copy.save : copy.publish }}
        </button>
      </header>

      <div v-if="!isAdmin" class="life-state">
        <p>{{ copy.adminOnly }}</p>
        <router-link to="/login" class="life-action">{{ copy.login }}</router-link>
      </div>
      <p v-else-if="loading" class="life-state" role="status">{{ copy.loading }}</p>
      <div v-else-if="loadError" class="life-state" role="alert">
        <p>{{ loadError }}</p>
        <button type="button" class="life-action" @click="loadData">{{ copy.retry }}</button>
      </div>

      <form v-else class="editor-form" :aria-busy="busy" @submit.prevent="saveArticle">
        <p v-if="notice" class="editor-notice" role="status">{{ notice }}</p>
        <p v-if="error" class="editor-error" role="alert">{{ error }}</p>

        <div class="editor-meta">
          <div class="editor-title-field">
            <label for="article-title">{{ copy.titleLabel }}</label>
            <input id="article-title" v-model="form.title" :placeholder="copy.titlePlaceholder" :disabled="busy || saveSucceeded" required />
          </div>
          <div class="editor-category-field">
            <label for="article-category">{{ copy.category }}</label>
            <select id="article-category" v-model="form.category" :disabled="busy || saveSucceeded">
              <option v-for="option in categoryOptions" :key="option" :value="option">{{ categoryLabel(option) }}</option>
            </select>
          </div>
        </div>

        <P3RichEditor
          v-model="form.content"
          :placeholder="copy.bodyPlaceholder"
          :disabled="busy || saveSucceeded"
          :uploading="uploadedImages > 0"
          :on-upload-images="handleUploadImages"
        />
      </form>
    </div>

    <Teleport to="body">
      <dialog ref="draftDialog" class="life-dialog" aria-labelledby="draft-title" @cancel.prevent="cancelDraft">
        <div class="life-dialog-content">
          <header class="life-dialog-header"><h2 id="draft-title">{{ copy.draftTitle }}</h2></header>
          <p class="life-dialog-note">{{ copy.draftHint }}</p>
          <footer class="life-dialog-actions">
            <button type="button" @click="startFresh">{{ copy.startFresh }}</button>
            <button type="button" class="life-dialog-primary" @click="restoreDraft">{{ copy.restore }}</button>
          </footer>
        </div>
      </dialog>
      <dialog ref="leaveDialog" class="life-dialog" aria-labelledby="leave-title" @cancel.prevent="keepEditing" @click.self="keepEditing" @close="keepEditing">
        <div class="life-dialog-content">
          <header class="life-dialog-header"><h2 id="leave-title">{{ copy.leaveTitle }}</h2></header>
          <p class="life-dialog-note">{{ isEditMode ? copy.leaveEditHint : copy.leaveNewHint }}</p>
          <footer class="life-dialog-actions">
            <button type="button" @click="confirmLeave">{{ copy.leave }}</button>
            <button type="button" class="life-dialog-primary" @click="keepEditing">{{ copy.keepEditing }}</button>
          </footer>
        </div>
      </dialog>
      <dialog ref="successDialog" class="life-dialog" aria-labelledby="saved-title">
        <div class="life-dialog-content">
          <header class="life-dialog-header"><h2 id="saved-title">{{ isEditMode ? copy.updated : copy.published }}</h2></header>
          <p>{{ copy.returning }}</p>
          <footer class="life-dialog-actions"><router-link to="/articles?tab=notes" class="editor-success-link">{{ copy.back }} →</router-link></footer>
        </div>
      </dialog>
    </Teleport>
  </div>
</template>

<style scoped>
.editor-page {
  width: min(1320px, calc(100% - clamp(48px, 6.2vw, 112px)));
}
.editor-top {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 16px;
  margin-bottom: 22px;
}
.editor-back {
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
.editor-back:hover { background: var(--p3-cyan); color: var(--p3-ink); }
.editor-draft-status { margin: 0; font-size: 0.78rem; color: #a7d4ff; }
.editor-header { margin-bottom: 26px; }
.editor-notice, .editor-error {
  margin: 0 0 18px;
  padding: 11px 16px;
  font-size: 0.84rem;
  line-height: 1.7;
  border-inline-start: 4px solid var(--p3-cyan);
  background: rgb(7 20 52 / 86%);
  color: #e4f2ff;
}
.editor-error { border-inline-start-color: var(--p3-vermilion); color: #ffd4d0; }
.editor-meta {
  display: grid;
  grid-template-columns: minmax(0, 1fr) 220px;
  gap: 18px;
  margin-bottom: 20px;
  padding: 18px 22px;
  background: linear-gradient(148deg, rgb(7 20 52 / 90%) 0%, rgb(5 14 36 / 92%) 100%);
  border: 1px solid rgb(92 201 255 / 26%);
  border-inline-start: 4px solid var(--p3-cyan);
  clip-path: polygon(0 0, calc(100% - 14px) 0, 100% 14px, 100% 100%, 0 100%);
}
.editor-meta label {
  display: block;
  margin-bottom: 7px;
  font-size: 0.76rem;
  font-weight: 700;
  letter-spacing: 0.06em;
  color: var(--p3-ice);
}
.editor-meta input,
.editor-meta select {
  width: 100%;
  padding: 10px 13px;
  border: 1px solid rgb(92 201 255 / 36%);
  background: rgb(4 11 29 / 86%);
  color: var(--p3-paper);
  font-size: 0.96rem;
  font-weight: 600;
}
.editor-meta input::placeholder { color: rgb(164 204 244 / 52%); }
.editor-meta select option { background: #071538; color: var(--p3-paper); }
.editor-success-link {
  display: inline-flex;
  align-items: center;
  padding: 8px 16px;
  background: #08183b;
  color: var(--p3-cyan);
  font-size: 0.82rem;
  font-weight: 700;
  text-decoration: none;
  clip-path: polygon(6px 0, 100% 0, calc(100% - 6px) 100%, 0 100%);
}
@media (max-width: 720px) {
  .editor-meta { grid-template-columns: 1fr; padding: 16px; }
}
</style>
