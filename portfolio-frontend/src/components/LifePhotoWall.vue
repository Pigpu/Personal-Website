<script setup lang="ts">
import { computed, onMounted, onUnmounted, reactive, ref, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import axios from 'axios'
import P3ScrollRail from './P3ScrollRail.vue'
import { lifePhotoUi } from '../locales/lifePhotos'
import { siteLanguage } from '../services/homepage'
import {
  createLifePhotoFromLink,
  deleteLifePhoto,
  getLifePhotos,
  getPhotoStorageStatus,
  preparePhotoForUpload,
  updateLifePhoto,
  uploadLifePhoto,
} from '../services/lifePhotos'
import type { PhotoStorageStatus } from '../services/lifePhotos'
import {
  extractPhotoTags,
  filterPhotosByTag,
  formatPhotoCalendar,
  packPhotosIntoColumns,
  photoCollagePose,
  safePhotoUrl,
  todayIsoDate,
} from '../utils/lifePhotos'
import type { LifePhoto } from '../utils/lifePhotos'

interface UploadQueueItem {
  uid: string
  file: File
  previewUrl: string
  caption: string
  location: string
  tag: string
  takenDate: string
  pinned: boolean
}

const { locale } = useI18n()
const copy = computed(() => lifePhotoUi[siteLanguage(locale.value)])
const isAdmin = computed(() => localStorage.getItem('user_role') === 'ROLE_ADMIN')

const photos = ref<LifePhoto[]>([])
const loading = ref(true)
const error = ref('')
const activeTag = ref('')
const failedIds = ref(new Set<number>())

const tagStats = computed(() => extractPhotoTags(photos.value))
const visiblePhotos = computed(() => filterPhotosByTag(photos.value, activeTag.value))

/* Responsive shortest-column masonry (fills left-to-right across all columns) */
const viewportWidth = ref(typeof window !== 'undefined' ? window.innerWidth : 1440)
const columnCount = computed(() => {
  const w = viewportWidth.value
  if (w >= 1220) return 4
  if (w >= 860) return 3
  if (w >= 540) return 2
  return 1
})
const packedColumns = computed(() => packPhotosIntoColumns(visiblePhotos.value, columnCount.value))
const columnOffsets = ['0px', '22px', '8px', '30px']

function onWindowResize() {
  viewportWidth.value = window.innerWidth
}

/* Lightbox state */
const activePhotoId = ref<number | null>(null)
const zoomed = ref(false)
const activeIndex = computed(() => (
  activePhotoId.value === null ? -1 : visiblePhotos.value.findIndex(p => p.id === activePhotoId.value)
))
const activePhoto = computed(() => (
  activeIndex.value >= 0 ? visiblePhotos.value[activeIndex.value] ?? null : null
))

/* Upload modal state */
const uploadDialog = ref<HTMLDialogElement | null>(null)
const fileInputRef = ref<HTMLInputElement | null>(null)
const uploadOpen = ref(false)
const uploadMode = ref<'cos' | 'link'>('cos')
const dragOver = ref(false)
const storageStatus = ref<PhotoStorageStatus | null>(null)
const queue = ref<UploadQueueItem[]>([])
const uploading = ref(false)
const uploadProgressText = ref('')
const uploadError = ref('')
let queueSeed = 0

const linkForm = reactive({
  imageUrl: '',
  caption: '',
  location: '',
  tag: '',
  takenDate: todayIsoDate(),
  pinned: false,
})

/* Edit modal state */
const editDialog = ref<HTMLDialogElement | null>(null)
const editingPhoto = ref<LifePhoto | null>(null)
const editForm = reactive({
  caption: '',
  location: '',
  tag: '',
  takenDate: '',
  pinned: false,
})
const editSaving = ref(false)
const editError = ref('')

/* Delete modal state */
const deleteDialog = ref<HTMLDialogElement | null>(null)
const photoToDelete = ref<LifePhoto | null>(null)
const deleting = ref(false)
const deleteError = ref('')

function sortPhotos(list: LifePhoto[]): LifePhoto[] {
  return [...list].sort((a, b) => {
    if (a.pinned !== b.pinned) return a.pinned ? -1 : 1
    const dateA = a.takenDate || (a.createdAt ? a.createdAt.slice(0, 10) : '')
    const dateB = b.takenDate || (b.createdAt ? b.createdAt.slice(0, 10) : '')
    if (dateA !== dateB) return dateB.localeCompare(dateA)
    return b.id - a.id
  })
}

function errorMessage(cause: unknown, fallback: string): string {
  if (axios.isAxiosError(cause)) {
    if ([401, 403].includes(cause.response?.status || 0)) return copy.value.authFailed
    const msg = typeof cause.response?.data?.message === 'string' ? cause.response.data.message.trim() : ''
    if (msg) return msg
  }
  return fallback
}

async function fetchPhotos() {
  loading.value = true
  error.value = ''
  try {
    photos.value = sortPhotos(await getLifePhotos())
  } catch {
    error.value = copy.value.loadFailed
  } finally {
    loading.value = false
  }
}

async function loadStorageStatus() {
  if (!isAdmin.value) return
  try {
    storageStatus.value = await getPhotoStorageStatus()
  } catch {
    storageStatus.value = null
  }
}

/* Lightbox controls */
function openLightbox(photo: LifePhoto) {
  activePhotoId.value = photo.id
  zoomed.value = false
}

function closeLightbox() {
  activePhotoId.value = null
  zoomed.value = false
}

function stepLightbox(delta: number) {
  if (!visiblePhotos.value.length || activeIndex.value < 0) return
  const nextIdx = (activeIndex.value + delta + visiblePhotos.value.length) % visiblePhotos.value.length
  const next = visiblePhotos.value[nextIdx]
  if (next) {
    activePhotoId.value = next.id
    zoomed.value = false
  }
}

function onGlobalKeydown(event: KeyboardEvent) {
  if (activePhoto.value && !editDialog.value?.open && !deleteDialog.value?.open && !uploadDialog.value?.open) {
    if (event.key === 'Escape') { event.preventDefault(); closeLightbox() }
    else if (event.key === 'ArrowLeft') { event.preventDefault(); stepLightbox(-1) }
    else if (event.key === 'ArrowRight') { event.preventDefault(); stepLightbox(1) }
  }
}

/* Upload modal controls */
function clearQueue() {
  for (const item of queue.value) URL.revokeObjectURL(item.previewUrl)
  queue.value = []
}

function openUpload() {
  if (!isAdmin.value) return
  uploadError.value = ''
  uploadProgressText.value = ''
  linkForm.imageUrl = ''
  linkForm.caption = ''
  linkForm.location = ''
  linkForm.tag = activeTag.value
  linkForm.takenDate = todayIsoDate()
  linkForm.pinned = false
  uploadOpen.value = true
  uploadDialog.value?.showModal()
  void loadStorageStatus()
}

function closeUpload() {
  if (uploading.value) return
  uploadDialog.value?.close()
}

function onUploadDialogClose() {
  uploadOpen.value = false
  dragOver.value = false
  clearQueue()
}

function enqueueFiles(files: FileList | File[]) {
  uploadError.value = ''
  const arr = Array.from(files).filter(f => f.type.startsWith('image/') || /\.(webp|jpe?g|png|gif|avif)$/i.test(f.name))
  if (!arr.length) return
  uploadMode.value = 'cos'
  for (const file of arr) {
    const fileDate = Number.isFinite(file.lastModified) && file.lastModified > 0
      ? new Date(file.lastModified).toISOString().slice(0, 10)
      : todayIsoDate()
    queue.value.push({
      uid: `q-${++queueSeed}`,
      file,
      previewUrl: URL.createObjectURL(file),
      caption: '',
      location: '',
      tag: activeTag.value,
      takenDate: fileDate,
      pinned: false,
    })
  }
}

function onFileInputChange(event: Event) {
  const input = event.target as HTMLInputElement
  if (input.files?.length) enqueueFiles(input.files)
  input.value = ''
}

function onDropFiles(event: DragEvent) {
  dragOver.value = false
  if (event.dataTransfer?.files?.length) enqueueFiles(event.dataTransfer.files)
}

function onPasteInUpload(event: ClipboardEvent) {
  if (!uploadOpen.value || uploadMode.value !== 'cos') return
  const items = event.clipboardData?.items
  if (!items) return
  const pasted: File[] = []
  for (const item of Array.from(items)) {
    if (item.kind === 'file' && item.type.startsWith('image/')) {
      const f = item.getAsFile()
      if (f) pasted.push(f)
    }
  }
  if (pasted.length) {
    event.preventDefault()
    enqueueFiles(pasted)
  }
}

function removeQueueItem(uid: string) {
  const target = queue.value.find(i => i.uid === uid)
  if (target) URL.revokeObjectURL(target.previewUrl)
  queue.value = queue.value.filter(i => i.uid !== uid)
}

async function submitUploadQueue() {
  if (!isAdmin.value || uploading.value || !queue.value.length) return
  uploading.value = true
  uploadError.value = ''
  const total = queue.value.length
  const remaining: UploadQueueItem[] = []
  let completed = 0

  for (let i = 0; i < queue.value.length; i++) {
    const item = queue.value[i]!
    uploadProgressText.value = `${copy.value.uploadingProgress} ${i + 1} / ${total}…`
    try {
      const prepared = await preparePhotoForUpload(item.file)
      const saved = await uploadLifePhoto(prepared, {
        caption: item.caption,
        location: item.location,
        tag: item.tag,
        takenDate: item.takenDate,
        pinned: item.pinned,
      })
      photos.value = sortPhotos([saved, ...photos.value.filter(p => p.id !== saved.id)])
      URL.revokeObjectURL(item.previewUrl)
      completed++
    } catch (cause) {
      uploadError.value = errorMessage(cause, copy.value.actionFailed)
      remaining.push(item, ...queue.value.slice(i + 1))
      break
    }
  }

  queue.value = remaining
  uploading.value = false
  uploadProgressText.value = ''
  if (!remaining.length && completed > 0) {
    uploadDialog.value?.close()
  }
}

async function submitLinkPhoto() {
  if (!isAdmin.value || uploading.value) return
  const safe = safePhotoUrl(linkForm.imageUrl)
  if (!safe) {
    uploadError.value = copy.value.actionFailed
    return
  }
  uploading.value = true
  uploadError.value = ''
  try {
    const saved = await createLifePhotoFromLink({
      imageUrl: safe,
      caption: linkForm.caption,
      location: linkForm.location,
      tag: linkForm.tag,
      takenDate: linkForm.takenDate,
      pinned: linkForm.pinned,
    })
    photos.value = sortPhotos([saved, ...photos.value.filter(p => p.id !== saved.id)])
    uploadDialog.value?.close()
  } catch (cause) {
    uploadError.value = errorMessage(cause, copy.value.actionFailed)
  } finally {
    uploading.value = false
  }
}

/* Edit & Pin controls */
function openEdit(photo: LifePhoto) {
  if (!isAdmin.value) return
  editingPhoto.value = photo
  editForm.caption = photo.caption || ''
  editForm.location = photo.location || ''
  editForm.tag = photo.tag || ''
  editForm.takenDate = photo.takenDate || ''
  editForm.pinned = !!photo.pinned
  editError.value = ''
  editDialog.value?.showModal()
}

function closeEdit() {
  if (!editSaving.value) editDialog.value?.close()
}

async function submitEdit() {
  if (!isAdmin.value || !editingPhoto.value || editSaving.value) return
  editSaving.value = true
  editError.value = ''
  try {
    const saved = await updateLifePhoto(editingPhoto.value.id, {
      caption: editForm.caption,
      location: editForm.location,
      tag: editForm.tag,
      takenDate: editForm.takenDate,
      pinned: editForm.pinned,
    })
    photos.value = sortPhotos(photos.value.map(p => p.id === saved.id ? saved : p))
    editDialog.value?.close()
  } catch (cause) {
    editError.value = errorMessage(cause, copy.value.actionFailed)
  } finally {
    editSaving.value = false
  }
}

async function togglePin(photo: LifePhoto) {
  if (!isAdmin.value) return
  try {
    const saved = await updateLifePhoto(photo.id, {
      caption: photo.caption || '',
      location: photo.location || '',
      tag: photo.tag || '',
      takenDate: photo.takenDate || '',
      pinned: !photo.pinned,
    })
    photos.value = sortPhotos(photos.value.map(p => p.id === saved.id ? saved : p))
  } catch { /* ignore transient error; user can retry in edit modal */ }
}

/* Delete controls */
function askDelete(photo: LifePhoto) {
  if (!isAdmin.value) return
  photoToDelete.value = photo
  deleteError.value = ''
  deleteDialog.value?.showModal()
}

function closeDelete() {
  if (!deleting.value) deleteDialog.value?.close()
}

async function confirmDelete() {
  if (!isAdmin.value || !photoToDelete.value || deleting.value) return
  deleting.value = true
  deleteError.value = ''
  const id = photoToDelete.value.id
  try {
    await deleteLifePhoto(id)
    photos.value = photos.value.filter(p => p.id !== id)
    if (activePhotoId.value === id) closeLightbox()
    deleteDialog.value?.close()
  } catch (cause) {
    deleteError.value = errorMessage(cause, copy.value.actionFailed)
  } finally {
    deleting.value = false
  }
}

watch(tagStats, stats => {
  if (activeTag.value && !stats.some(s => s.tag === activeTag.value)) {
    activeTag.value = ''
  }
})

defineExpose({ openUpload })

onMounted(() => {
  void fetchPhotos()
  window.addEventListener('keydown', onGlobalKeydown)
  window.addEventListener('resize', onWindowResize, { passive: true })
})
onUnmounted(() => {
  window.removeEventListener('keydown', onGlobalKeydown)
  window.removeEventListener('resize', onWindowResize)
  clearQueue()
})
</script>

<template>
  <section class="photo-wall" :aria-label="copy.tabMemories">
    <P3ScrollRail />
    <!-- Filter & Count Toolbar -->
    <div v-if="!loading && !error" class="memory-toolbar">
      <div class="memory-tags" role="group" :aria-label="copy.tabMemories">
        <button
          type="button"
          class="memory-tag-btn"
          :aria-pressed="activeTag === ''"
          @click="activeTag = ''"
        >
          <span>{{ copy.allTags }}</span>
          <span class="memory-tag-num">{{ photos.length }}</span>
        </button>
        <button
          v-for="item in tagStats"
          :key="item.tag"
          type="button"
          class="memory-tag-btn"
          :aria-pressed="activeTag === item.tag"
          @click="activeTag = item.tag"
        >
          <span>{{ item.tag }}</span>
          <span class="memory-tag-num">{{ item.count }}</span>
        </button>
      </div>
      <span class="memory-total" aria-hidden="true">
        <strong>{{ String(visiblePhotos.length).padStart(2, '0') }}</strong> {{ copy.countSuffix }}
      </span>
    </div>

    <p v-if="loading" class="life-state" role="status">{{ copy.loading }}</p>
    <div v-else-if="error" class="life-state" role="alert">
      <p>{{ error }}</p>
      <button type="button" class="life-action" @click="fetchPhotos">{{ copy.retry }}</button>
    </div>
    <p v-else-if="!photos.length" class="life-state">{{ copy.empty }}</p>
    <p v-else-if="!visiblePhotos.length" class="life-state">{{ copy.emptyTag }}</p>

    <!-- P3R Scrapbook Staggered Collage Masonry (Shortest-Column Left-to-Right Fill) -->
    <div v-else class="memory-masonry" :style="{ '--cols': columnCount }">
      <div
        v-for="(col, colIndex) in packedColumns"
        :key="colIndex"
        class="memory-col"
        :style="{ '--col-offset': columnCount > 1 ? (columnOffsets[colIndex % columnOffsets.length] || '0px') : '0px' }"
      >
        <article
          v-for="{ photo, orderIndex } in col"
          :key="photo.id"
          class="memory-card"
          :class="{ 'memory-card--pinned': photo.pinned }"
          :style="{
            '--stagger': `${Math.min(orderIndex, 10) * 35}ms`,
            '--card-tilt': photoCollagePose(photo.id, orderIndex).tilt,
            '--card-shift': photoCollagePose(photo.id, orderIndex).shiftX,
            '--tape-tilt': photoCollagePose(photo.id, orderIndex).tapeTilt,
          }"
        >
          <!-- P3R Translucent Cyan Scrapbook Tape -->
          <span class="memory-tape" aria-hidden="true"></span>

          <div class="memory-ledge" aria-hidden="true">
            <span class="memory-ledge-arrow">↗</span>
          </div>

          <button
            type="button"
            class="memory-frame"
            :aria-label="photo.caption || formatPhotoCalendar(photo.takenDate, photo.createdAt).fullDate || copy.tabMemories"
            @click="openLightbox(photo)"
          >
            <!-- Optical Viewfinder Corners -->
            <span class="memory-corner memory-corner--tl" aria-hidden="true"></span>
            <span class="memory-corner memory-corner--br" aria-hidden="true"></span>

            <!-- Mini P3R Calendar Date Plaque -->
            <div class="memory-date-plaque" aria-hidden="true">
              <span class="memory-date-md">
                <small v-if="formatPhotoCalendar(photo.takenDate, photo.createdAt).year" class="memory-date-year">{{ formatPhotoCalendar(photo.takenDate, photo.createdAt).year }}</small>
                <span>{{ formatPhotoCalendar(photo.takenDate, photo.createdAt).monthDay }}</span>
              </span>
              <span v-if="photo.pinned" class="memory-pin-flag">{{ copy.pinned }}</span>
            </div>

            <div class="memory-image-box">
              <img
                v-if="!failedIds.has(photo.id)"
                :src="safePhotoUrl(photo.thumbUrl) || safePhotoUrl(photo.imageUrl) || undefined"
                :alt="photo.caption || copy.tabMemories"
                :width="photo.width || undefined"
                :height="photo.height || undefined"
                loading="lazy"
                decoding="async"
                @error="failedIds.add(photo.id)"
              />
              <div v-else class="memory-fallback">NO SIGNAL</div>
            </div>

            <div v-if="photo.caption || photo.location || photo.tag" class="memory-caption-bar">
              <p v-if="photo.caption" class="memory-caption">{{ photo.caption }}</p>
              <div v-if="photo.location || photo.tag" class="memory-meta-row">
                <span v-if="photo.tag" class="memory-chip memory-chip--tag">{{ photo.tag }}</span>
                <span v-if="photo.location" class="memory-chip memory-chip--loc">{{ photo.location }}</span>
              </div>
            </div>
          </button>

          <!-- Admin Hover Chips -->
          <div v-if="isAdmin" class="memory-admin-chips">
            <button type="button" class="memory-admin-btn" @click="togglePin(photo)">
              {{ photo.pinned ? copy.unpin : copy.pin }}
            </button>
            <button type="button" class="memory-admin-btn" @click="openEdit(photo)">{{ copy.edit }}</button>
            <button type="button" class="memory-admin-btn memory-admin-btn--danger" @click="askDelete(photo)">{{ copy.remove }}</button>
          </div>
        </article>
      </div>
    </div>

    <!-- P3R Fullscreen Split-Screen "MEMORY ARCHIVE" Lightbox -->
    <Teleport to="body">
      <div
        v-if="activePhoto"
        class="memory-lightbox"
        role="dialog"
        aria-modal="true"
        :aria-label="copy.memoryArchive"
        @click.self="closeLightbox"
      >
        <div class="lightbox-shell">
          <div class="lightbox-stage" :class="{ 'is-zoomed': zoomed }">
            <div class="lightbox-stage-top">
              <span class="lightbox-counter">
                {{ String(activeIndex + 1).padStart(2, '0') }} <em>/</em> {{ String(visiblePhotos.length).padStart(2, '0') }}
              </span>
              <div class="lightbox-stage-tools">
                <button type="button" class="lightbox-tool-btn" @click="zoomed = !zoomed">
                  {{ zoomed ? copy.zoomOut : copy.zoomIn }}
                </button>
                <a
                  v-if="safePhotoUrl(activePhoto.imageUrl)"
                  :href="safePhotoUrl(activePhoto.imageUrl)!"
                  target="_blank"
                  rel="noopener noreferrer"
                  class="lightbox-tool-btn"
                >
                  {{ copy.openOriginal }} ↗
                </a>
                <button type="button" class="lightbox-close-btn" :aria-label="copy.close" @click="closeLightbox">×</button>
              </div>
            </div>

            <div class="lightbox-img-wrap" @click="zoomed = !zoomed">
              <img
                :src="safePhotoUrl(activePhoto.imageUrl) || undefined"
                :alt="activePhoto.caption || copy.tabMemories"
                class="lightbox-img"
              />
            </div>

            <button
              v-if="visiblePhotos.length > 1"
              type="button"
              class="lightbox-nav lightbox-nav--prev"
              :aria-label="copy.prevPhoto"
              @click.stop="stepLightbox(-1)"
            >
              ‹
            </button>
            <button
              v-if="visiblePhotos.length > 1"
              type="button"
              class="lightbox-nav lightbox-nav--next"
              :aria-label="copy.nextPhoto"
              @click.stop="stepLightbox(1)"
            >
              ›
            </button>
          </div>

          <!-- Right P3R Dossier Panel -->
          <aside class="lightbox-dossier">
            <div class="lightbox-dossier-tag">{{ copy.memoryArchive }}</div>
            <div class="lightbox-date-hero">
              <span v-if="formatPhotoCalendar(activePhoto.takenDate, activePhoto.createdAt).year" class="lightbox-year">
                {{ formatPhotoCalendar(activePhoto.takenDate, activePhoto.createdAt).year }}
              </span>
              <strong class="lightbox-md">
                {{ formatPhotoCalendar(activePhoto.takenDate, activePhoto.createdAt).monthDay }}
              </strong>
              <span v-if="activePhoto.pinned" class="lightbox-pin-pill">{{ copy.pinned }}</span>
            </div>

            <div v-if="activePhoto.tag || activePhoto.location" class="lightbox-pills">
              <span v-if="activePhoto.tag" class="lightbox-pill lightbox-pill--tag">{{ activePhoto.tag }}</span>
              <span v-if="activePhoto.location" class="lightbox-pill lightbox-pill--loc">{{ activePhoto.location }}</span>
            </div>

            <p class="lightbox-caption" :class="{ 'lightbox-caption--empty': !activePhoto.caption }">
              {{ activePhoto.caption || copy.noCaption }}
            </p>

            <div class="lightbox-foot">
              <p v-if="activePhoto.width && activePhoto.height" class="lightbox-spec">
                <span>{{ copy.resolution }}</span>
                <strong>{{ activePhoto.width }} × {{ activePhoto.height }}</strong>
              </p>
              <div v-if="isAdmin" class="lightbox-admin">
                <button type="button" class="lightbox-admin-btn" @click="togglePin(activePhoto)">
                  {{ activePhoto.pinned ? copy.unpin : copy.pin }}
                </button>
                <button type="button" class="lightbox-admin-btn" @click="openEdit(activePhoto)">{{ copy.edit }}</button>
                <button type="button" class="lightbox-admin-btn lightbox-admin-btn--danger" @click="askDelete(activePhoto)">{{ copy.remove }}</button>
              </div>
            </div>
          </aside>
        </div>
      </div>
    </Teleport>

    <!-- Admin Batch Upload & Link Dialog -->
    <Teleport to="body">
      <dialog
        ref="uploadDialog"
        class="life-dialog photo-upload-dialog"
        aria-labelledby="photo-upload-title"
        @click.self="closeUpload"
        @cancel="uploading && $event.preventDefault()"
        @close="onUploadDialogClose"
        @paste="onPasteInUpload"
      >
        <div class="life-dialog-content">
          <header class="life-dialog-header">
            <h2 id="photo-upload-title">{{ copy.uploadTitle }}</h2>
            <button type="button" class="life-dialog-close" :aria-label="copy.close" :disabled="uploading" @click="closeUpload">×</button>
          </header>

          <div class="photo-mode-tabs">
            <button type="button" :aria-pressed="uploadMode === 'cos'" :disabled="uploading" @click="uploadMode = 'cos'; uploadError = ''">
              {{ copy.modeUpload }}
            </button>
            <button type="button" :aria-pressed="uploadMode === 'link'" :disabled="uploading" @click="uploadMode = 'link'; uploadError = ''">
              {{ copy.modeLink }}
            </button>
          </div>

          <p v-if="uploadMode === 'cos' && storageStatus" class="cos-status" :class="storageStatus.cosConfigured ? 'cos-status--ok' : 'cos-status--warn'">
            <template v-if="storageStatus.cosConfigured">
              {{ copy.cosReady }} · {{ storageStatus.bucket }} ({{ storageStatus.region }})
            </template>
            <template v-else>
              {{ copy.cosMissing }}
            </template>
          </p>

          <p v-if="uploadError" class="life-dialog-error" role="alert">{{ uploadError }}</p>
          <p v-if="uploadProgressText" class="photo-progress" role="status">{{ uploadProgressText }}</p>

          <!-- Mode 1: Drag / Multi-Select / Paste Upload to COS -->
          <template v-if="uploadMode === 'cos'">
            <div
              class="photo-dropzone"
              :class="{ 'is-dragover': dragOver }"
              @dragover.prevent="dragOver = true"
              @dragleave.prevent="dragOver = false"
              @drop.prevent="onDropFiles"
              @click="fileInputRef?.click()"
            >
              <input
                ref="fileInputRef"
                type="file"
                accept="image/*"
                multiple
                hidden
                @change="onFileInputChange"
              />
              <p class="photo-dropzone-title">{{ copy.dropHint }}</p>
              <p class="photo-dropzone-sub">{{ copy.dropSub }}</p>
              <span class="photo-dropzone-btn">{{ copy.chooseFiles }}</span>
            </div>

            <div v-if="queue.length" class="photo-queue">
              <div v-for="item in queue" :key="item.uid" class="queue-item">
                <img :src="item.previewUrl" alt="" class="queue-thumb" />
                <div class="queue-fields">
                  <div class="queue-row">
                    <input v-model="item.caption" type="text" maxlength="500" :placeholder="copy.captionPlaceholder" :disabled="uploading" />
                    <button type="button" class="queue-remove" :disabled="uploading" @click="removeQueueItem(item.uid)">{{ copy.removeFromQueue }}</button>
                  </div>
                  <div class="queue-row queue-row--meta">
                    <input v-model="item.takenDate" type="date" :aria-label="copy.takenDate" :disabled="uploading" />
                    <input v-model="item.location" type="text" maxlength="120" :placeholder="copy.locationPlaceholder" :disabled="uploading" />
                    <input v-model="item.tag" type="text" maxlength="60" :placeholder="copy.tagPlaceholder" :disabled="uploading" />
                  </div>
                  <div v-if="tagStats.length" class="quick-tags">
                    <span>{{ copy.quickTags }}</span>
                    <button
                      v-for="tItem in tagStats.slice(0, 8)"
                      :key="tItem.tag"
                      type="button"
                      class="quick-tag-chip"
                      :disabled="uploading"
                      @click="item.tag = tItem.tag"
                    >
                      {{ tItem.tag }}
                    </button>
                  </div>
                  <label class="queue-pin">
                    <input v-model="item.pinned" type="checkbox" :disabled="uploading" />
                    <span>{{ copy.pinLabel }}</span>
                  </label>
                </div>
              </div>
            </div>

            <footer class="life-dialog-actions">
              <button type="button" :disabled="uploading" @click="closeUpload">{{ copy.cancel }}</button>
              <button
                type="button"
                class="photo-submit-btn"
                :disabled="uploading || !queue.length"
                @click="submitUploadQueue"
              >
                {{ uploading ? copy.saving : `${copy.startUpload} (${queue.length})` }}
              </button>
            </footer>
          </template>

          <!-- Mode 2: Direct External COS HTTPS Link -->
          <form v-else class="photo-link-form" @submit.prevent="submitLinkPhoto">
            <label class="photo-field">
              <span>{{ copy.imageUrl }}</span>
              <input v-model="linkForm.imageUrl" type="url" required maxlength="2000" :placeholder="copy.imageUrlPlaceholder" :disabled="uploading" />
            </label>
            <label class="photo-field">
              <span>{{ copy.caption }}</span>
              <textarea v-model="linkForm.caption" rows="2" maxlength="500" :placeholder="copy.captionPlaceholder" :disabled="uploading"></textarea>
            </label>
            <div class="photo-field-grid">
              <label class="photo-field">
                <span>{{ copy.takenDate }}</span>
                <input v-model="linkForm.takenDate" type="date" :disabled="uploading" />
              </label>
              <label class="photo-field">
                <span>{{ copy.location }}</span>
                <input v-model="linkForm.location" type="text" maxlength="120" :placeholder="copy.locationPlaceholder" :disabled="uploading" />
              </label>
              <label class="photo-field">
                <span>{{ copy.tag }}</span>
                <input v-model="linkForm.tag" type="text" maxlength="60" :placeholder="copy.tagPlaceholder" :disabled="uploading" />
              </label>
            </div>
            <label class="queue-pin">
              <input v-model="linkForm.pinned" type="checkbox" :disabled="uploading" />
              <span>{{ copy.pinLabel }}</span>
            </label>
            <footer class="life-dialog-actions">
              <button type="button" :disabled="uploading" @click="closeUpload">{{ copy.cancel }}</button>
              <button type="submit" class="photo-submit-btn" :disabled="uploading">{{ uploading ? copy.saving : copy.addLinkSubmit }}</button>
            </footer>
          </form>
        </div>
      </dialog>
    </Teleport>

    <!-- Admin Edit Metadata Dialog -->
    <Teleport to="body">
      <dialog
        ref="editDialog"
        class="life-dialog photo-edit-dialog"
        aria-labelledby="photo-edit-title"
        @click.self="closeEdit"
        @cancel="editSaving && $event.preventDefault()"
        @close="editingPhoto = null"
      >
        <div class="life-dialog-content">
          <header class="life-dialog-header">
            <h2 id="photo-edit-title">{{ copy.editTitle }}</h2>
            <button type="button" class="life-dialog-close" :aria-label="copy.close" :disabled="editSaving" @click="closeEdit">×</button>
          </header>
          <p v-if="editError" class="life-dialog-error" role="alert">{{ editError }}</p>
          <form class="photo-link-form" @submit.prevent="submitEdit">
            <label class="photo-field">
              <span>{{ copy.caption }}</span>
              <textarea v-model="editForm.caption" rows="3" maxlength="500" :placeholder="copy.captionPlaceholder" :disabled="editSaving"></textarea>
            </label>
            <div class="photo-field-grid">
              <label class="photo-field">
                <span>{{ copy.takenDate }}</span>
                <input v-model="editForm.takenDate" type="date" :disabled="editSaving" />
              </label>
              <label class="photo-field">
                <span>{{ copy.location }}</span>
                <input v-model="editForm.location" type="text" maxlength="120" :placeholder="copy.locationPlaceholder" :disabled="editSaving" />
              </label>
              <label class="photo-field">
                <span>{{ copy.tag }}</span>
                <input v-model="editForm.tag" type="text" maxlength="60" :placeholder="copy.tagPlaceholder" :disabled="editSaving" />
              </label>
            </div>
            <label class="queue-pin">
              <input v-model="editForm.pinned" type="checkbox" :disabled="editSaving" />
              <span>{{ copy.pinLabel }}</span>
            </label>
            <footer class="life-dialog-actions">
              <button type="button" :disabled="editSaving" @click="closeEdit">{{ copy.cancel }}</button>
              <button type="submit" class="photo-submit-btn" :disabled="editSaving">{{ editSaving ? copy.saving : copy.save }}</button>
            </footer>
          </form>
        </div>
      </dialog>
    </Teleport>

    <!-- Admin Delete Confirm Dialog -->
    <Teleport to="body">
      <dialog
        ref="deleteDialog"
        class="life-dialog"
        aria-labelledby="delete-photo-title"
        @click.self="closeDelete"
        @cancel="deleting && $event.preventDefault()"
        @close="photoToDelete = null"
      >
        <div class="life-dialog-content">
          <header class="life-dialog-header">
            <h2 id="delete-photo-title">{{ copy.deleteTitle }}</h2>
            <button type="button" class="life-dialog-close" :aria-label="copy.close" :disabled="deleting" @click="closeDelete">×</button>
          </header>
          <p v-if="photoToDelete?.caption">{{ photoToDelete.caption }}</p>
          <p class="life-dialog-note">{{ copy.deleteHint }}</p>
          <p v-if="deleteError" class="life-dialog-error" role="alert">{{ deleteError }}</p>
          <footer class="life-dialog-actions">
            <button type="button" :disabled="deleting" @click="closeDelete">{{ copy.cancel }}</button>
            <button type="button" class="life-dialog-danger" :disabled="deleting" @click="confirmDelete">
              {{ deleting ? copy.deleting : copy.confirmDelete }}
            </button>
          </footer>
        </div>
      </dialog>
    </Teleport>
  </section>
</template>

<style scoped>
/* =====================================================================
   TOOLBAR & TAG FILTERS
   ===================================================================== */
.memory-toolbar {
  display: flex;
  justify-content: space-between;
  align-items: center;
  flex-wrap: wrap;
  gap: 12px 18px;
  margin-top: 22px;
}

.memory-tags {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
}

.memory-tag-btn {
  display: inline-flex;
  align-items: center;
  gap: 7px;
  min-height: 34px;
  padding: 5px 14px;
  border: 1px solid rgb(92 201 255 / 32%);
  background: rgb(7 20 52 / 78%);
  color: #cfe6ff;
  font-size: 0.8rem;
  font-weight: 700;
  clip-path: polygon(7px 0, 100% 0, calc(100% - 7px) 100%, 0 100%);
  transition: background-color .14s ease, color .14s ease, border-color .14s ease, transform .14s ease;
}

.memory-tag-btn:hover {
  border-color: var(--p3-cyan);
  color: #ffffff;
  transform: translateY(-1px);
}

.memory-tag-btn[aria-pressed="true"] {
  background: var(--p3-paper);
  border-color: var(--p3-paper);
  color: var(--p3-ink);
}

.memory-tag-num {
  font-family: var(--font-display);
  font-size: 0.86rem;
  font-weight: 900;
  font-style: italic;
  color: var(--p3-cyan);
}

.memory-tag-btn[aria-pressed="true"] .memory-tag-num {
  color: var(--p3-vermilion);
}

.memory-total {
  font-size: 0.78rem;
  color: #9ec8f2;
  letter-spacing: 0.04em;
}

.memory-total strong {
  font-family: var(--font-display);
  font-size: 1.15rem;
  font-weight: 900;
  font-style: italic;
  color: var(--p3-cyan);
  margin-right: 4px;
}

/* =====================================================================
   P3R SCRAPBOOK COLLAGE MASONRY (ORGANIC STAGGER + MICRO-TILT)
   ===================================================================== */
.memory-masonry {
  display: grid;
  grid-template-columns: repeat(var(--cols, 4), minmax(0, 1fr));
  align-items: start;
  gap: 24px;
  margin-top: 26px;
  padding: 6px 4px 28px;
}

.memory-col {
  display: flex;
  flex-direction: column;
  gap: 28px;
  padding-top: var(--col-offset, 0px);
  min-width: 0;
}

.memory-card {
  position: relative;
  width: 100%;
  margin: 0;
  z-index: 1;
  transform: translateX(var(--card-shift, 0px)) rotate(var(--card-tilt, 0deg));
  transition: transform .24s cubic-bezier(.16, 1.32, .3, 1), z-index 0s linear;
  animation: p3-memory-in .4s cubic-bezier(.16, 1, .3, 1) var(--stagger, 0ms) both;
}

.memory-card:hover,
.memory-card:focus-within {
  z-index: 12;
  transform: translateX(0) rotate(0deg) scale(1.03) translateY(-4px);
}

@keyframes p3-memory-in {
  from {
    opacity: 0;
    transform: translateY(18px) rotate(var(--card-tilt, 0deg));
  }
  to {
    opacity: 1;
    transform: translateX(var(--card-shift, 0px)) rotate(var(--card-tilt, 0deg));
  }
}

/* Flat P3R solid graphic tab */
.memory-tape {
  position: absolute;
  top: -7px;
  left: 50%;
  z-index: 6;
  width: 52px;
  height: 11px;
  transform: translateX(-50%) rotate(var(--tape-tilt, -4deg));
  background: var(--p3-cyan);
  pointer-events: none;
  clip-path: polygon(5px 0, 100% 0, calc(100% - 5px) 100%, 0 100%);
  transition: background-color .16s ease, transform .2s ease;
}

.memory-card--pinned .memory-tape {
  background: var(--p3-vermilion);
}

.memory-card:hover .memory-tape,
.memory-card:focus-within .memory-tape {
  background: var(--p3-paper);
  transform: translateX(-50%) rotate(0deg) translateY(-2px);
}

.memory-card--pinned:hover .memory-tape,
.memory-card--pinned:focus-within .memory-tape {
  background: var(--p3-vermilion);
}

/* Under-plate ledge revealed on hover (black + vermilion arrow, matching Works) */
.memory-ledge {
  position: absolute;
  inset: 0;
  z-index: 0;
  display: flex;
  align-items: flex-end;
  justify-content: flex-end;
  padding: 6px 10px;
  background: #040814;
  border: 1px solid rgb(92 201 255 / 26%);
  pointer-events: none;
  transition: border-color .16s ease;
}

.memory-ledge-arrow {
  font-size: 0.9rem;
  font-weight: 900;
  color: var(--p3-vermilion);
  opacity: 0;
  transform: translate(-3px, 3px);
  transition: opacity .16s ease, transform .16s ease;
}

.memory-card:hover .memory-ledge,
.memory-card:focus-within .memory-ledge {
  border-color: rgb(242 38 19 / 68%);
}

.memory-card:hover .memory-ledge-arrow,
.memory-card:focus-within .memory-ledge-arrow {
  opacity: 1;
  transform: translate(0, 0);
}

.memory-frame {
  position: relative;
  z-index: 1;
  display: block;
  width: 100%;
  padding: 7px 7px 0;
  border: 1px solid rgb(92 201 255 / 34%);
  background: linear-gradient(160deg, #0a1d4a 0%, #05102b 100%);
  color: var(--p3-paper);
  text-align: left;
  cursor: pointer;
  overflow: hidden;
  clip-path: polygon(0 0, calc(100% - 14px) 0, 100% 14px, 100% 100%, 0 100%);
  box-shadow: 0 16px 36px rgb(2 8 24 / 52%);
  transition: transform .18s cubic-bezier(.16, 1.28, .3, 1), border-color .16s ease, box-shadow .18s ease;
}

.memory-card--pinned .memory-frame {
  border-color: rgb(61 229 255 / 62%);
}

.memory-card:hover .memory-frame,
.memory-card:focus-within .memory-frame {
  transform: translate(-5px, -5px);
  border-color: var(--p3-cyan);
  box-shadow: 0 22px 46px rgb(2 8 24 / 66%);
}

/* Optical viewfinder corner brackets */
.memory-corner {
  position: absolute;
  width: 14px;
  height: 14px;
  z-index: 3;
  pointer-events: none;
  opacity: 0;
  transition: opacity .16s ease, transform .16s ease;
}

.memory-corner--tl {
  top: 8px;
  left: 8px;
  border-top: 2px solid var(--p3-cyan);
  border-left: 2px solid var(--p3-cyan);
  transform: translate(3px, 3px);
}

.memory-corner--br {
  right: 8px;
  bottom: 8px;
  border-right: 2px solid var(--p3-cyan);
  border-bottom: 2px solid var(--p3-cyan);
  transform: translate(-3px, -3px);
}

.memory-card:hover .memory-corner,
.memory-card:focus-within .memory-corner {
  opacity: 0.95;
  transform: translate(0, 0);
}

/* Mini P3R Calendar Date Plaque */
.memory-date-plaque {
  position: absolute;
  top: 10px;
  left: 0;
  z-index: 3;
  display: inline-flex;
  align-items: center;
  gap: 0;
  pointer-events: none;
  filter: drop-shadow(0 4px 10px rgb(2 7 22 / 60%));
}

.memory-date-md {
  display: inline-flex;
  align-items: baseline;
  gap: 5px;
  padding: 2px 12px 2px 9px;
  background: rgb(5 14 38 / 92%);
  border-left: 3px solid var(--p3-cyan);
  color: var(--p3-paper);
  font-family: var(--font-display);
  font-size: 0.96rem;
  font-weight: 900;
  font-style: italic;
  letter-spacing: 0.04em;
  clip-path: polygon(0 0, 100% 0, calc(100% - 7px) 100%, 0 100%);
  transition: background-color .15s ease, color .15s ease, border-color .15s ease;
}

.memory-date-year {
  font-size: 0.74rem;
  font-weight: 800;
  letter-spacing: 0.05em;
  color: var(--p3-cyan);
  transition: color .15s ease;
}

.memory-card:hover .memory-date-md {
  background: var(--p3-paper);
  border-left-color: var(--p3-vermilion);
  color: var(--p3-ink);
}

.memory-card:hover .memory-date-year {
  color: #1248bc;
}

.memory-pin-flag {
  display: inline-block;
  margin-left: -4px;
  padding: 2px 9px 2px 8px;
  background: var(--p3-cyan);
  color: var(--p3-ink);
  font-family: var(--font-display);
  font-size: 0.72rem;
  font-weight: 900;
  font-style: italic;
  letter-spacing: 0.08em;
  clip-path: polygon(6px 0, 100% 0, calc(100% - 6px) 100%, 0 100%);
}

.memory-image-box {
  position: relative;
  overflow: hidden;
  background: #040c22;
}

.memory-image-box img {
  display: block;
  width: 100%;
  height: auto;
  max-height: 420px;
  object-fit: cover;
  object-position: center top;
  filter: saturate(0.95) brightness(0.96);
  transition: transform .35s cubic-bezier(.16, 1, .3, 1), filter .22s ease;
}

.memory-card:hover .memory-image-box img {
  transform: scale(1.035);
  filter: saturate(1.04) brightness(1.02);
}

.memory-fallback {
  display: grid;
  place-items: center;
  min-height: 180px;
  font-family: var(--font-display);
  font-size: 1.05rem;
  font-weight: 900;
  font-style: italic;
  letter-spacing: 0.14em;
  color: rgb(92 201 255 / 48%);
}

.memory-caption-bar {
  padding: 11px 14px 12px;
  background: linear-gradient(150deg, rgb(7 20 52 / 96%) 0%, rgb(4 12 34 / 98%) 100%);
  border-top: 1px solid rgb(92 201 255 / 20%);
}

.memory-caption {
  margin: 0;
  font-size: 0.84rem;
  font-weight: 600;
  line-height: 1.62;
  color: #eef6ff;
  display: -webkit-box;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
  overflow: hidden;
  overflow-wrap: anywhere;
}

.memory-meta-row {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 6px;
  margin-top: 7px;
}

.memory-caption-bar .memory-meta-row:first-child {
  margin-top: 0;
}

.memory-chip {
  display: inline-block;
  padding: 1px 8px;
  font-size: 0.7rem;
  font-weight: 700;
  clip-path: polygon(4px 0, 100% 0, calc(100% - 4px) 100%, 0 100%);
}

.memory-chip--tag {
  background: rgb(61 229 255 / 16%);
  color: var(--p3-cyan);
  border: 1px solid rgb(61 229 255 / 32%);
}

.memory-chip--loc {
  background: rgb(255 255 255 / 7%);
  color: #c2dcf8;
}

/* Admin floating chips */
.memory-admin-chips {
  position: absolute;
  top: 8px;
  right: 16px;
  z-index: 4;
  display: flex;
  gap: 4px;
  opacity: 0;
  transition: opacity .14s ease, transform .18s cubic-bezier(.16, 1.28, .3, 1);
}

.memory-card:hover .memory-admin-chips,
.memory-card:focus-within .memory-admin-chips {
  opacity: 1;
  transform: translate(-6px, -6px);
}

.memory-admin-btn {
  border: 1px solid rgb(92 201 255 / 48%);
  background: rgb(5 13 34 / 92%);
  color: var(--p3-ice);
  padding: 2px 7px;
  font-size: 0.68rem;
  font-weight: 700;
  clip-path: polygon(4px 0, 100% 0, calc(100% - 4px) 100%, 0 100%);
  transition: background-color .12s ease, color .12s ease, border-color .12s ease;
}

.memory-admin-btn:hover {
  background: var(--p3-cyan);
  border-color: var(--p3-cyan);
  color: var(--p3-ink);
}

.memory-admin-btn--danger:hover {
  background: var(--p3-vermilion);
  border-color: var(--p3-vermilion);
  color: #ffffff;
}

/* =====================================================================
   P3R FULLSCREEN SPLIT-SCREEN "MEMORY ARCHIVE" LIGHTBOX
   ===================================================================== */
.memory-lightbox {
  position: fixed;
  inset: 0;
  z-index: 1000;
  display: grid;
  place-items: center;
  padding: clamp(14px, 3vw, 34px);
  background: rgb(3 9 26 / 88%);
  backdrop-filter: blur(10px);
  animation: p3-lb-in .18s ease-out both;
}

@keyframes p3-lb-in {
  from { opacity: 0; }
  to { opacity: 1; }
}

.lightbox-shell {
  display: grid;
  grid-template-columns: minmax(0, 1fr) minmax(270px, 340px);
  width: min(1240px, 100%);
  height: min(86svh, 780px);
  background: #050f2b;
  border: 1px solid rgb(92 201 255 / 38%);
  border-top: 4px solid var(--p3-cyan);
  clip-path: polygon(0 0, calc(100% - 20px) 0, 100% 20px, 100% 100%, 0 100%);
  box-shadow: 0 28px 72px rgb(1 5 18 / 76%);
  overflow: hidden;
}

.lightbox-stage {
  position: relative;
  display: flex;
  flex-direction: column;
  min-width: 0;
  min-height: 0;
  background: radial-gradient(circle at 50% 50%, rgb(14 40 96 / 44%), #03091a 82%);
}

.lightbox-stage-top {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 12px;
  padding: 12px 16px;
  background: rgb(4 12 34 / 78%);
  border-bottom: 1px solid rgb(92 201 255 / 18%);
}

.lightbox-counter {
  font-family: var(--font-display);
  font-size: 1.12rem;
  font-weight: 900;
  font-style: italic;
  letter-spacing: 0.06em;
  color: var(--p3-cyan);
}

.lightbox-counter em {
  font-style: normal;
  color: rgb(156 204 248 / 45%);
  margin: 0 3px;
}

.lightbox-stage-tools {
  display: flex;
  align-items: center;
  gap: 8px;
}

.lightbox-tool-btn {
  display: inline-flex;
  align-items: center;
  padding: 4px 11px;
  border: 1px solid rgb(92 201 255 / 34%);
  background: rgb(8 24 62 / 80%);
  color: var(--p3-ice);
  font-size: 0.74rem;
  font-weight: 700;
  text-decoration: none;
  clip-path: polygon(5px 0, 100% 0, calc(100% - 5px) 100%, 0 100%);
  transition: background-color .14s ease, color .14s ease;
}

.lightbox-tool-btn:hover {
  background: var(--p3-cyan);
  color: var(--p3-ink);
}

.lightbox-close-btn {
  width: 32px;
  height: 30px;
  border: 1px solid rgb(92 201 255 / 42%);
  background: #08183b;
  color: var(--p3-paper);
  font-size: 1.2rem;
  line-height: 1;
  transition: background-color .14s ease, color .14s ease;
}

.lightbox-close-btn:hover {
  background: var(--p3-vermilion);
  border-color: var(--p3-vermilion);
  color: #ffffff;
}

.lightbox-img-wrap {
  flex: 1;
  min-height: 0;
  display: grid;
  place-items: center;
  padding: 18px 54px;
  overflow: auto;
  cursor: zoom-in;
}

.lightbox-stage.is-zoomed .lightbox-img-wrap {
  cursor: zoom-out;
  place-items: start center;
}

.lightbox-img {
  max-width: 100%;
  max-height: 100%;
  object-fit: contain;
  box-shadow: 0 16px 46px rgb(1 5 18 / 65%);
  transition: transform .22s ease;
}

.lightbox-stage.is-zoomed .lightbox-img {
  max-width: none;
  max-height: none;
  width: auto;
  height: auto;
}

.lightbox-nav {
  position: absolute;
  top: 52%;
  transform: translateY(-50%);
  width: 40px;
  height: 54px;
  border: 1px solid rgb(92 201 255 / 40%);
  background: rgb(6 17 46 / 84%);
  color: var(--p3-cyan);
  font-size: 1.7rem;
  line-height: 1;
  clip-path: polygon(6px 0, 100% 0, calc(100% - 6px) 100%, 0 100%);
  transition: background-color .14s ease, color .14s ease;
}

.lightbox-nav--prev { left: 10px; }
.lightbox-nav--next { right: 10px; }

.lightbox-nav:hover {
  background: var(--p3-paper);
  border-color: var(--p3-paper);
  color: var(--p3-ink);
}

/* Right Dossier Panel */
.lightbox-dossier {
  display: flex;
  flex-direction: column;
  padding: 24px 24px 22px;
  background: linear-gradient(160deg, rgb(9 27 70 / 96%) 0%, rgb(5 14 38 / 98%) 100%);
  border-left: 1px solid rgb(92 201 255 / 26%);
  overflow-y: auto;
}

.lightbox-dossier-tag {
  align-self: flex-start;
  padding: 2px 10px 2px 8px;
  background: var(--p3-cyan);
  color: var(--p3-ink);
  font-family: var(--font-display);
  font-size: 0.84rem;
  font-weight: 900;
  font-style: italic;
  letter-spacing: 0.14em;
  clip-path: polygon(0 0, 100% 0, calc(100% - 6px) 100%, 0 100%);
}

.lightbox-date-hero {
  display: flex;
  align-items: baseline;
  flex-wrap: wrap;
  gap: 8px 12px;
  margin-top: 16px;
  padding-bottom: 14px;
  border-bottom: 1px solid rgb(92 201 255 / 20%);
}

.lightbox-year {
  font-family: var(--font-display);
  font-size: 1.1rem;
  font-weight: 800;
  font-style: italic;
  color: #8cc4f6;
}

.lightbox-md {
  font-family: var(--font-display);
  font-size: 2.35rem;
  font-weight: 900;
  font-style: italic;
  line-height: 0.9;
  color: var(--p3-paper);
}

.lightbox-pin-pill {
  padding: 2px 8px;
  background: var(--p3-vermilion);
  color: #ffffff;
  font-family: var(--font-display);
  font-size: 0.74rem;
  font-weight: 900;
  font-style: italic;
  letter-spacing: 0.08em;
  clip-path: polygon(4px 0, 100% 0, calc(100% - 4px) 100%, 0 100%);
}

.lightbox-pills {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  margin-top: 16px;
}

.lightbox-pill {
  padding: 3px 10px;
  font-size: 0.76rem;
  font-weight: 700;
  clip-path: polygon(5px 0, 100% 0, calc(100% - 5px) 100%, 0 100%);
}

.lightbox-pill--tag {
  background: rgb(61 229 255 / 18%);
  border: 1px solid rgb(61 229 255 / 38%);
  color: var(--p3-cyan);
}

.lightbox-pill--loc {
  background: rgb(255 255 255 / 8%);
  color: #d8ebff;
}

.lightbox-caption {
  flex: 1;
  margin: 18px 0;
  font-size: 0.94rem;
  line-height: 1.92;
  color: #f3f9ff;
  white-space: pre-wrap;
  overflow-wrap: anywhere;
}

.lightbox-caption--empty {
  color: rgb(164 202 242 / 58%);
  font-style: italic;
}

.lightbox-foot {
  margin-top: auto;
  padding-top: 14px;
  border-top: 1px solid rgb(92 201 255 / 18%);
}

.lightbox-spec {
  display: flex;
  justify-content: space-between;
  align-items: baseline;
  margin: 0 0 12px;
  font-size: 0.76rem;
  color: #96c2ed;
}

.lightbox-spec strong {
  font-family: var(--font-display);
  font-size: 0.92rem;
  color: var(--p3-paper);
}

.lightbox-admin {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
}

.lightbox-admin-btn {
  padding: 5px 12px;
  border: 1px solid rgb(92 201 255 / 40%);
  background: rgb(6 18 46 / 84%);
  color: var(--p3-ice);
  font-size: 0.76rem;
  font-weight: 700;
  clip-path: polygon(5px 0, 100% 0, calc(100% - 5px) 100%, 0 100%);
  transition: background-color .14s ease, color .14s ease;
}

.lightbox-admin-btn:hover {
  background: var(--p3-cyan);
  color: var(--p3-ink);
}

.lightbox-admin-btn--danger:hover {
  background: var(--p3-vermilion);
  border-color: var(--p3-vermilion);
  color: #ffffff;
}

/* =====================================================================
   UPLOAD & EDIT MODALS
   ===================================================================== */
.photo-upload-dialog {
  width: min(740px, calc(100% - 32px));
}

.photo-edit-dialog {
  width: min(560px, calc(100% - 32px));
}

.photo-mode-tabs {
  display: flex;
  gap: 8px;
  margin-top: 14px;
}

.photo-mode-tabs button {
  padding: 6px 14px;
  border: 1px solid #b5cce6;
  background: #edf4fc;
  color: #163668;
  font-size: 0.8rem;
  font-weight: 700;
  clip-path: polygon(6px 0, 100% 0, calc(100% - 6px) 100%, 0 100%);
}

.photo-mode-tabs button[aria-pressed="true"] {
  background: #08183b;
  border-color: #08183b;
  color: var(--p3-cyan);
}

.cos-status {
  margin: 12px 0 0;
  padding: 8px 12px;
  font-size: 0.78rem;
  line-height: 1.6;
  border-left: 3px solid;
}

.cos-status--ok {
  background: #eaf7ff;
  border-left-color: #1474c9;
  color: #0d3a68;
}

.cos-status--warn {
  background: #fff5e6;
  border-left-color: #d97706;
  color: #7c3f05;
}

.photo-progress {
  margin: 10px 0 0;
  font-size: 0.82rem;
  font-weight: 700;
  color: #1248a0;
}

.photo-dropzone {
  margin-top: 14px;
  padding: 24px 18px;
  border: 2px dashed #8bb3df;
  background: #f1f7ff;
  text-align: center;
  cursor: pointer;
  transition: border-color .14s ease, background-color .14s ease;
}

.photo-dropzone.is-dragover,
.photo-dropzone:hover {
  border-color: #0e4fd0;
  background: #e3f1ff;
}

.photo-dropzone-title {
  margin: 0;
  font-size: 0.88rem;
  font-weight: 700;
  color: #091d46;
}

.photo-dropzone-sub {
  margin: 6px 0 12px;
  font-size: 0.76rem;
  color: #4a668a;
}

.photo-dropzone-btn {
  display: inline-block;
  padding: 5px 16px;
  background: #08183b;
  color: var(--p3-cyan);
  font-size: 0.78rem;
  font-weight: 700;
  clip-path: polygon(6px 0, 100% 0, calc(100% - 6px) 100%, 0 100%);
}

.photo-queue {
  display: grid;
  gap: 12px;
  max-height: 44svh;
  overflow-y: auto;
  margin-top: 14px;
  padding-right: 4px;
}

.queue-item {
  display: grid;
  grid-template-columns: 84px minmax(0, 1fr);
  gap: 12px;
  padding: 10px;
  background: #f5f9ff;
  border: 1px solid #c9dcf2;
}

.queue-thumb {
  width: 84px;
  height: 84px;
  object-fit: cover;
  background: #081739;
}

.queue-fields {
  display: grid;
  gap: 8px;
  min-width: 0;
}

.queue-row {
  display: flex;
  gap: 8px;
  align-items: center;
}

.queue-row input {
  flex: 1;
  min-width: 0;
  padding: 6px 9px;
  border: 1px solid #bdd2ea;
  background: #ffffff;
  color: #081739;
  font-size: 0.82rem;
}

.queue-row--meta {
  display: grid;
  grid-template-columns: 132px minmax(0, 1fr) minmax(0, 1fr);
}

.queue-remove {
  flex-shrink: 0;
  padding: 5px 10px;
  border: 1px solid #e6b8b8;
  background: #fff5f5;
  color: #b42318;
  font-size: 0.74rem;
  font-weight: 700;
}

.quick-tags {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 6px;
  font-size: 0.74rem;
  color: #4f6a8c;
}

.quick-tag-chip {
  padding: 2px 8px;
  border: 1px solid #b5cde8;
  background: #ffffff;
  color: #123c84;
  font-size: 0.72rem;
  font-weight: 600;
}

.quick-tag-chip:hover {
  background: #08183b;
  color: var(--p3-cyan);
}

.queue-pin {
  display: inline-flex;
  align-items: center;
  gap: 7px;
  font-size: 0.8rem;
  font-weight: 600;
  color: #163668;
}

.photo-link-form {
  display: grid;
  gap: 12px;
  margin-top: 14px;
}

.photo-field {
  display: grid;
  gap: 5px;
  font-size: 0.8rem;
  font-weight: 700;
  color: #163668;
}

.photo-field input,
.photo-field textarea {
  width: 100%;
  padding: 8px 10px;
  border: 1px solid #bdd2ea;
  background: #ffffff;
  color: #081739;
  font-size: 0.84rem;
  font-family: inherit;
}

.photo-field-grid {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 10px;
}

.photo-submit-btn {
  background: #08183b !important;
  border-color: #08183b !important;
  color: var(--p3-cyan) !important;
  font-weight: 700;
}

.photo-submit-btn:hover:not(:disabled) {
  background: #1245b0 !important;
  color: #ffffff !important;
}

/* =====================================================================
   RESPONSIVE
   ===================================================================== */
@media (max-width: 1020px) {
  .lightbox-shell {
    grid-template-columns: 1fr;
    grid-template-rows: minmax(0, 1fr) auto;
    height: 92svh;
  }
  .lightbox-dossier {
    max-height: 36svh;
    border-left: 0;
    border-top: 1px solid rgb(92 201 255 / 26%);
    padding: 16px 18px;
  }
  .lightbox-img-wrap {
    padding: 12px 44px;
  }
}

@media (max-width: 640px) {
  .memory-col {
    padding-top: 0;
  }
  .memory-card {
    transform: none;
  }
  .queue-item {
    grid-template-columns: 1fr;
  }
  .queue-thumb {
    width: 100%;
    height: 150px;
  }
  .queue-row--meta,
  .photo-field-grid {
    grid-template-columns: 1fr;
  }
  .memory-admin-chips {
    opacity: 1;
  }
}

@media (prefers-reduced-motion: reduce) {
  .memory-card,
  .memory-lightbox {
    animation: none;
  }
}
</style>
