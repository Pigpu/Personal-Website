<script setup lang="ts">
import { computed, onMounted, onUnmounted, reactive, ref, watch } from 'vue'
import type { ComponentPublicInstance } from 'vue'
import { onBeforeRouteLeave, onBeforeRouteUpdate, useRoute, useRouter } from 'vue-router'
import { useI18n } from 'vue-i18n'
import axios from 'axios'
import FixedSiteBackground from '../components/FixedSiteBackground.vue'
import { projectUi } from '../locales/projects'
import { tryDirectCosUpload } from '../services/cosDirectUpload'
import { siteLanguage } from '../services/homepage'
import { emptyProject, projectCategories, projectChanged, projectDraft, projectPayload, uploadedMediaType } from '../utils/projects'
import type { Project, ProjectDraft, UploadRole } from '../utils/projects'
import '../styles/life.css'

const router = useRouter()
const route = useRoute()
const { locale, t } = useI18n()
const copy = computed(() => projectUi[siteLanguage(locale.value)])
const isAdmin = computed(() => localStorage.getItem('user_role') === 'ROLE_ADMIN')
const isEditMode = computed(() => route.query.id !== undefined)
const form = reactive<ProjectDraft>(emptyProject())
const baseline = ref<ProjectDraft>(emptyProject())
const isModified = computed(() => projectChanged(form, baseline.value))
const loading = ref(true)
const loadError = ref('')
const error = ref('')
const isSubmitting = ref(false)
const saveSucceeded = ref(false)
const busy = computed(() => isSubmitting.value || uploading.value !== null)
const uploading = ref<UploadRole | null>(null)
const progress = reactive<Record<UploadRole, number>>({ cover: 0, media: 0, attachment: 0 })
const uploadErrors = reactive<Record<UploadRole, string>>({ cover: '', media: '', attachment: '' })
const uploaded = reactive<Record<UploadRole, boolean>>({ cover: false, media: false, attachment: false })
const fileInputs: Partial<Record<UploadRole, HTMLInputElement>> = {}
const leaveDialog = ref<HTMLDialogElement | null>(null)
const successDialog = ref<HTMLDialogElement | null>(null)
let leaveResolver: ((value: boolean) => void) | null = null
let returnTimer: ReturnType<typeof setTimeout> | undefined
let loadRequest = 0
const categories = computed(() => [...new Set([...projectCategories, form.category])])
const panels = computed(() => [
  { role: 'cover' as const, field: 'coverUrl' as const, title: copy.value.cover, hint: copy.value.coverHint, accept: 'image/*' },
  { role: 'media' as const, field: 'mediaUrl' as const, title: copy.value.media, hint: copy.value.mediaHint, accept: 'video/*,audio/*' },
  { role: 'attachment' as const, field: 'attachmentUrl' as const, title: copy.value.attachment, hint: copy.value.attachmentHint, accept: '.zip,.rar,.pdf,.7z' },
])
function categoryLabel(value: string) {
  const labels: Record<string, string> = { '视频剪辑': copy.value.categoryVideo, '音乐相关': copy.value.categoryMusic, '技术开发': copy.value.categoryTech, '其他': copy.value.categoryOther }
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
function setFileInput(role: UploadRole, element: Element | ComponentPublicInstance | null) {
  if (element instanceof HTMLInputElement) fileInputs[role] = element
}
async function loadData() {
  if (!isAdmin.value) { loading.value = false; return }
  const request = ++loadRequest
  loading.value = true
  loadError.value = ''
  error.value = ''
  saveSucceeded.value = false
  Object.assign(form, emptyProject())
  baseline.value = emptyProject()
  for (const role of ['cover', 'media', 'attachment'] as const) { uploadErrors[role] = ''; progress[role] = 0; uploaded[role] = false }
  try {
    if (isEditMode.value) {
      const id = route.query.id
      if (typeof id !== 'string' || !/^[1-9]\d*$/.test(id)) throw new Error('Invalid project id')
      const response = await axios.get<Project>('/api/projects/' + id)
      if (request !== loadRequest) return
      const loaded = projectDraft(response.data)
      Object.assign(form, loaded)
      baseline.value = { ...loaded }
    }
  } catch (cause) { if (request === loadRequest) loadError.value = report(cause, copy.value.loadFailed) }
  finally { if (request === loadRequest) loading.value = false }
}
function keepEditing() {
  const resolve = leaveResolver
  leaveResolver = null
  leaveDialog.value?.close()
  resolve?.(false)
}
function confirmLeave() {
  const resolve = leaveResolver
  leaveResolver = null
  leaveDialog.value?.close()
  resolve?.(true)
}
function requestLeave(): boolean | Promise<boolean> {
  if (busy.value) { error.value = copy.value.wait; return false }
  if (saveSucceeded.value || !isModified.value) return true
  leaveResolver?.(false)
  return new Promise(resolve => { leaveResolver = resolve; if (!leaveDialog.value?.open) leaveDialog.value?.showModal() })
}
onBeforeRouteLeave(requestLeave)
onBeforeRouteUpdate(requestLeave)
watch(() => route.query.id, () => { void loadData() })
function beforeUnload(event: BeforeUnloadEvent) {
  if ((isModified.value && !saveSucceeded.value) || busy.value) { event.preventDefault(); event.returnValue = '' }
}
async function uploadFile(event: Event, role: UploadRole) {
  const input = event.target as HTMLInputElement
  const file = input.files?.[0]
  if (!file || !isAdmin.value || busy.value || loading.value || saveSucceeded.value) return
  uploading.value = role
  uploadErrors[role] = ''
  uploaded[role] = false
  progress[role] = 0
  error.value = ''
  const body = new FormData()
  body.append('file', file)
  body.append('type', role)
  try {
    const direct = await tryDirectCosUpload(role, file, pct => { progress[role] = pct })
    let url = direct?.url || ''
    if (!url) {
      const response = await axios.post<string>('/api/upload/project', body, {
        responseType: 'text',
        onUploadProgress: event => {
          progress[role] = event.total ? Math.min(99, Math.round(event.loaded * 100 / event.total)) : 0
        },
      })
      url = response.data.trim()
    }
    if (!/^https?:\/\//i.test(url) && !url.startsWith('/uploads/')) throw new Error('Invalid upload response')
    if (role === 'cover') form.coverUrl = url
    if (role === 'media') {
      form.mediaUrl = url
      form.mediaType = uploadedMediaType(file)
    }
    if (role === 'attachment') form.attachmentUrl = url
    progress[role] = 100
    uploaded[role] = true
  } catch (cause) { uploadErrors[role] = report(cause, copy.value.uploadFailed) }
  finally { uploading.value = null; input.value = '' }
}
async function submitProject() {
  if (!isAdmin.value || loading.value || loadError.value || busy.value || saveSucceeded.value) return
  const payload = projectPayload(form)
  if (!payload.title || !payload.coverUrl || !payload.mediaUrl) { error.value = copy.value.required; return }
  isSubmitting.value = true
  error.value = ''
  try {
    if (isEditMode.value) await axios.put('/api/projects/' + route.query.id, payload)
    else await axios.post('/api/projects/save', payload)
    baseline.value = { ...form }
    saveSucceeded.value = true
    successDialog.value?.showModal()
    returnTimer = setTimeout(() => { void router.push('/projects') }, 1200)
  } catch (cause) { error.value = report(cause, copy.value.saveFailed) }
  finally { isSubmitting.value = false }
}
onMounted(() => { void loadData(); window.addEventListener('beforeunload', beforeUnload) })
onUnmounted(() => {
  loadRequest++
  window.removeEventListener('beforeunload', beforeUnload)
  if (returnTimer) clearTimeout(returnTimer)
  leaveResolver?.(false)
})
</script>

<template>
  <div class="life-scene">
    <FixedSiteBackground watermark="UPLOAD" />
    <div class="life-page work-editor-page">
      <router-link to="/projects" class="work-back"><span aria-hidden="true">←</span><span>{{ t('project.backToList') }}</span></router-link>
      <header class="life-header work-editor-header"><div><p class="life-eyebrow">A LITTLE CREATION</p><h1 class="life-title">{{ isEditMode ? copy.editorEdit : copy.editorNew }}</h1><p class="life-subtitle">{{ copy.editorHint }}</p></div></header>
      <div v-if="!isAdmin" class="life-state"><p>{{ copy.adminOnly }}</p><router-link to="/login" class="life-action">{{ copy.login }}</router-link></div>
      <p v-else-if="loading" class="life-state" role="status">{{ copy.loading }}</p>
      <div v-else-if="loadError" class="life-state" role="alert"><p>{{ loadError }}</p><button type="button" class="life-action" @click="loadData">{{ copy.retry }}</button></div>
      <form v-else class="work-form" :aria-busy="busy" @submit.prevent="submitProject">
        <p v-if="error" class="work-form-error" role="alert">{{ error }}</p>
        <fieldset :disabled="busy || saveSucceeded">
          <div class="work-fields">
            <div><label for="work-title">{{ copy.titleLabel }}</label><input id="work-title" v-model="form.title" :placeholder="copy.titlePlaceholder" required /></div>
            <div><label for="work-category">{{ copy.category }}</label><select id="work-category" v-model="form.category"><option v-for="value in categories" :key="value" :value="value">{{ categoryLabel(value) }}</option></select></div>
          </div>
          <label for="work-description">{{ copy.description }}</label><textarea id="work-description" v-model="form.description" rows="5" :placeholder="copy.descriptionPlaceholder"></textarea>
          <p class="work-upload-note">{{ copy.uploadHint }}</p>
          <div class="work-upload-grid">
            <section v-for="panel in panels" :key="panel.role" class="work-upload-panel">
              <h2>{{ panel.title }}<span v-if="panel.role === 'attachment'">{{ copy.optional }}</span></h2>
              <label :for="'work-url-' + panel.role">{{ copy.url }}</label>
              <input :id="'work-url-' + panel.role" v-model="form[panel.field]" type="text" placeholder="https://… / /uploads/…" :required="panel.role !== 'attachment'" @input="uploaded[panel.role] = false" />
              <div v-if="panel.role === 'cover'" class="work-cover-preview"><img v-if="form.coverUrl" :src="form.coverUrl" :alt="copy.cover" /><svg v-else viewBox="0 0 48 48" aria-hidden="true"><path d="M9 9h30v30H9zM9 32l10-10 8 7 5-5 7 8" /><circle cx="31" cy="17" r="3" /></svg></div>
              <p class="work-upload-hint">{{ panel.hint }}</p>
              <button type="button" class="work-file-button" @click="fileInputs[panel.role]?.click()"><span aria-hidden="true">↑</span>{{ form[panel.field] ? copy.replace : copy.upload }}</button>
              <input :ref="el => setFileInput(panel.role, el)" type="file" hidden :accept="panel.accept" @change="uploadFile($event, panel.role)" />
              <div v-if="uploading === panel.role" class="work-upload-progress" role="status"><progress :value="progress[panel.role]" max="100"></progress><span>{{ copy.uploading }} {{ progress[panel.role] }}%</span></div>
              <p v-else-if="uploaded[panel.role]" class="work-upload-status" role="status">{{ copy.uploaded }}</p>
              <p v-if="uploadErrors[panel.role]" class="work-upload-error" role="alert">{{ uploadErrors[panel.role] }}</p>
              <div v-if="panel.role === 'media'" class="work-media-type" role="group" :aria-label="copy.mediaType"><label><input v-model="form.mediaType" type="radio" value="VIDEO" />{{ copy.video }}</label><label><input v-model="form.mediaType" type="radio" value="AUDIO" />{{ copy.audio }}</label></div>
            </section>
          </div>
        </fieldset>
        <footer class="work-form-actions"><router-link to="/projects" class="work-form-cancel" :aria-disabled="busy" @click="busy && $event.preventDefault()">{{ copy.cancel }}</router-link><button type="submit" :disabled="busy || saveSucceeded">{{ isSubmitting ? copy.saving : uploading ? copy.uploading : isEditMode ? copy.save : copy.publish }}</button></footer>
      </form>
    </div>
    <Teleport to="body">
      <dialog ref="leaveDialog" class="life-dialog" aria-labelledby="leave-work-title" @cancel.prevent="keepEditing" @click.self="keepEditing" @close="keepEditing">
        <div class="life-dialog-content"><header class="life-dialog-header"><h2 id="leave-work-title">{{ copy.leaveTitle }}</h2></header><p class="life-dialog-note">{{ copy.leaveHint }}</p><footer class="life-dialog-actions"><button type="button" @click="confirmLeave">{{ copy.leave }}</button><button type="button" class="life-dialog-primary" @click="keepEditing">{{ copy.keepEditing }}</button></footer></div>
      </dialog>
      <dialog ref="successDialog" class="life-dialog" aria-labelledby="saved-work-title">
        <div class="life-dialog-content"><header class="life-dialog-header"><h2 id="saved-work-title">{{ isEditMode ? copy.updated : copy.published }}</h2></header><p>{{ copy.successHint }}</p><footer class="life-dialog-actions"><router-link to="/projects" class="work-success-link">{{ t('project.backToList') }} →</router-link></footer></div>
      </dialog>
    </Teleport>
  </div>
</template>

<style scoped>
.work-editor-page { max-width: 1040px; }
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
.work-back:hover { background: var(--p3-cyan); color: var(--p3-ink); }
.work-editor-header { margin: 24px 0 30px; }
.work-form {
  --site-focus: #1548c5;
  color: var(--p3-ink);
  background: var(--p3-paper);
  border: 1px solid rgb(92 201 255 / 42%);
  border-top: 4px solid var(--p3-cyan);
  clip-path: polygon(0 0, calc(100% - 16px) 0, 100% 16px, 100% 100%, 0 100%);
  padding: 32px;
  box-shadow: 0 18px 44px rgb(2 8 24 / 45%);
}
.work-form fieldset { border: 0; min-width: 0; padding: 0; margin: 0; }
.work-form fieldset:disabled { opacity: .75; }
.work-form label { display: block; font-size: 12px; margin-bottom: 8px; font-weight: 600; color: #162e57; }
.work-form input:not([type="radio"]):not([type="file"]), .work-form select, .work-form textarea { width: 100%; min-width: 0; padding: 11px 12px; border: 1px solid #96b4d9; background: #ffffff; color: var(--p3-ink); font-size: 14px; line-height: 1.65; }
.work-form input::placeholder, .work-form textarea::placeholder { color: #5c7290; }
.work-form textarea { resize: vertical; min-height: 120px; }
.work-fields { display: grid; grid-template-columns: minmax(0, 1fr) 210px; gap: 22px; margin-bottom: 24px; }
.work-upload-note { color: #425a7a; font-size: 12px; line-height: 1.8; margin: 28px 0 14px; }
.work-upload-grid { display: grid; grid-template-columns: repeat(3, minmax(0, 1fr)); gap: 18px; align-items: start; }
.work-upload-panel { min-width: 0; padding: 18px; background: #eaf2fd; border: 1px solid #bfd4ee; border-top: 3px solid #1548c5; }
.work-upload-panel h2 { margin: 0 0 16px; font-size: 15px; font-weight: 700; color: #09183a; display: flex; flex-wrap: wrap; gap: 8px; align-items: center; }
.work-upload-panel h2 span { font-size: 10px; font-weight: 600; color: #425a7a; }
.work-upload-panel label { font-size: 11px; color: #365074; }
.work-upload-panel input:not([type="radio"]):not([type="file"]) { font-size: 12px; padding: 9px 10px; }
.work-cover-preview { display: flex; align-items: center; justify-content: center; aspect-ratio: 16 / 9; background: #d6e4f7; margin: 14px 0; border: 1px solid #b5cce9; overflow: hidden; }
.work-cover-preview img { width: 100%; height: 100%; object-fit: cover; }
.work-cover-preview svg { width: 34px; height: 34px; fill: none; stroke: #4e6c96; stroke-width: 1.25; }
.work-upload-hint { min-height: 38px; margin: 12px 0; font-size: 11px; line-height: 1.8; color: #425a7a; }
.work-file-button { display: inline-flex; gap: 8px; justify-content: center; align-items: center; width: 100%; padding: 9px 10px; border: 1px solid #1548c5; background: #ffffff; color: #0e2c72; font-size: 12px; font-weight: 700; clip-path: polygon(6px 0, 100% 0, calc(100% - 6px) 100%, 0 100%); }
.work-file-button:hover { background: #0e2c72; color: #ffffff; }
.work-upload-progress { margin-top: 14px; display: grid; gap: 7px; font-size: 11px; font-weight: 600; color: #0e2c72; }
.work-upload-progress progress { width: 100%; height: 5px; accent-color: #1548c5; }
.work-upload-status { color: #0e2c72; font-size: 11px; font-weight: 600; margin: 12px 0 0; }
.work-upload-error { color: #9b2626; font-size: 12px; line-height: 1.7; margin: 12px 0 0; }
.work-media-type { display: flex; flex-wrap: wrap; gap: 18px; margin-top: 16px; }
.work-media-type label { display: inline-flex; align-items: center; gap: 6px; margin: 0; font-size: 12px; color: #162e57; }
.work-media-type input { accent-color: #0e2c72; }
.work-form-actions { display: flex; flex-wrap: wrap; justify-content: flex-end; align-items: center; gap: 10px; border-top: 1px solid #c9daf0; padding-top: 22px; margin-top: 26px; }
.work-form-actions button { border: 0; background: #0e2c72; color: #ffffff; padding: 10px 24px; font-size: 13px; font-weight: 700; clip-path: polygon(7px 0, 100% 0, calc(100% - 7px) 100%, 0 100%); }
.work-form-actions button:hover { background: #1745ad; }
.work-form-actions button:disabled { opacity: .6; cursor: default; }
.work-form-cancel { color: #162c52; padding: 10px 18px; font-size: 13px; font-weight: 700; border: 1px solid #86a4c9; text-decoration: none; clip-path: polygon(7px 0, 100% 0, calc(100% - 7px) 100%, 0 100%); }
.work-form-cancel:hover { background: #e4f0ff; }
.work-form-error { color: #9b2626; background: #fff0ef; border-inline-start: 4px solid #c62828; padding: 11px 14px; font-size: 13px; line-height: 1.8; margin: 0 0 22px; }
.work-success-link { color: #0e2c72; font-size: 13px; font-weight: 700; text-decoration: none; }
.work-success-link:hover { text-decoration: underline; }
@media (max-width: 900px) { .work-form { padding: 24px; } .work-upload-grid { grid-template-columns: 1fr; } .work-cover-preview { max-width: 340px; } .work-upload-hint { min-height: auto; } }
@media (max-width: 640px) { .work-fields { grid-template-columns: 1fr; gap: 18px; } .work-form { padding: 22px 18px; } .work-editor-header { margin: 22px 0; } .work-upload-panel { padding: 16px; } .work-form-actions { gap: 10px; } }
</style>
