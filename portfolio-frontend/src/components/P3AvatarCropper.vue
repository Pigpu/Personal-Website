<script setup lang="ts">
import { computed, onBeforeUnmount, ref, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import { profileUi } from '../locales/profile'
import { siteLanguage } from '../services/homepage'

const props = defineProps<{
  file: File | null
  busy?: boolean
}>()

const emit = defineEmits<{
  cancel: []
  confirm: [croppedFile: File]
}>()

const { locale } = useI18n()
const copy = computed(() => profileUi[siteLanguage(locale.value)])

const VIEWPORT = 280
const OUTPUT_SIZE = 512

const dialogRef = ref<HTMLDialogElement | null>(null)
const imgUrl = ref('')
const naturalWidth = ref(0)
const naturalHeight = ref(0)
const zoom = ref(1)
const offsetX = ref(0)
const offsetY = ref(0)
const dragging = ref(false)
let dragStartX = 0
let dragStartY = 0
let dragOriginX = 0
let dragOriginY = 0
let loadedImage: HTMLImageElement | null = null

const baseScale = computed(() => {
  if (!naturalWidth.value || !naturalHeight.value) return 1
  return Math.max(VIEWPORT / naturalWidth.value, VIEWPORT / naturalHeight.value)
})

const renderedWidth = computed(() => naturalWidth.value * baseScale.value * zoom.value)
const renderedHeight = computed(() => naturalHeight.value * baseScale.value * zoom.value)

function clampOffsets() {
  const maxX = Math.max(0, (renderedWidth.value - VIEWPORT) / 2)
  const maxY = Math.max(0, (renderedHeight.value - VIEWPORT) / 2)
  offsetX.value = Math.min(maxX, Math.max(-maxX, offsetX.value))
  offsetY.value = Math.min(maxY, Math.max(-maxY, offsetY.value))
}

watch(zoom, clampOffsets)

const imageStyle = computed(() => ({
  width: `${renderedWidth.value}px`,
  height: `${renderedHeight.value}px`,
  transform: `translate(-50%, -50%) translate(${offsetX.value}px, ${offsetY.value}px)`,
}))

function revokePreview() {
  if (imgUrl.value) {
    URL.revokeObjectURL(imgUrl.value)
    imgUrl.value = ''
  }
  loadedImage = null
  naturalWidth.value = 0
  naturalHeight.value = 0
}

watch(() => props.file, file => {
  revokePreview()
  if (!file) {
    if (dialogRef.value?.open) dialogRef.value.close()
    return
  }
  const url = URL.createObjectURL(file)
  imgUrl.value = url
  zoom.value = 1
  offsetX.value = 0
  offsetY.value = 0
  const img = new Image()
  img.onload = () => {
    loadedImage = img
    naturalWidth.value = img.naturalWidth || VIEWPORT
    naturalHeight.value = img.naturalHeight || VIEWPORT
    clampOffsets()
  }
  img.src = url
  if (!dialogRef.value?.open) dialogRef.value?.showModal()
})

function onPointerDown(event: PointerEvent) {
  if (props.busy) return
  dragging.value = true
  dragStartX = event.clientX
  dragStartY = event.clientY
  dragOriginX = offsetX.value
  dragOriginY = offsetY.value
  ;(event.currentTarget as HTMLElement)?.setPointerCapture?.(event.pointerId)
}

function onPointerMove(event: PointerEvent) {
  if (!dragging.value) return
  offsetX.value = dragOriginX + (event.clientX - dragStartX)
  offsetY.value = dragOriginY + (event.clientY - dragStartY)
  clampOffsets()
}

function onPointerUp(event: PointerEvent) {
  if (!dragging.value) return
  dragging.value = false
  ;(event.currentTarget as HTMLElement)?.releasePointerCapture?.(event.pointerId)
}

function onWheel(event: WheelEvent) {
  if (props.busy) return
  event.preventDefault()
  const delta = event.deltaY < 0 ? 0.12 : -0.12
  zoom.value = Math.min(3.2, Math.max(1, Number((zoom.value + delta).toFixed(2))))
}

function handleCancel() {
  if (props.busy) return
  emit('cancel')
}

async function handleConfirm() {
  if (props.busy || !loadedImage || !naturalWidth.value || !naturalHeight.value) return
  const canvas = document.createElement('canvas')
  canvas.width = OUTPUT_SIZE
  canvas.height = OUTPUT_SIZE
  const ctx = canvas.getContext('2d')
  if (!ctx) return

  const scale = baseScale.value * zoom.value
  const srcSize = VIEWPORT / scale
  const centerX = naturalWidth.value / 2 - offsetX.value / scale
  const centerY = naturalHeight.value / 2 - offsetY.value / scale
  const sx = Math.max(0, Math.min(naturalWidth.value - srcSize, centerX - srcSize / 2))
  const sy = Math.max(0, Math.min(naturalHeight.value - srcSize, centerY - srcSize / 2))

  ctx.imageSmoothingEnabled = true
  ctx.imageSmoothingQuality = 'high'
  ctx.drawImage(loadedImage, sx, sy, srcSize, srcSize, 0, 0, OUTPUT_SIZE, OUTPUT_SIZE)

  const blob = await new Promise<Blob | null>(resolve => {
    canvas.toBlob(b => {
      if (b) resolve(b)
      else canvas.toBlob(resolve, 'image/png')
    }, 'image/webp', 0.9)
  })
  if (!blob) return
  const ext = blob.type === 'image/webp' ? 'webp' : 'png'
  const out = new File([blob], `avatar.${ext}`, { type: blob.type || 'image/webp' })
  emit('confirm', out)
}

onBeforeUnmount(revokePreview)
</script>

<template>
  <Teleport to="body">
    <dialog
      ref="dialogRef"
      class="crop-dialog"
      aria-labelledby="crop-dialog-title"
      @cancel.prevent="handleCancel"
      @click.self="handleCancel"
    >
      <div class="crop-shell">
        <header class="crop-header">
          <div>
            <p class="crop-eyebrow">AVATAR // 1:1</p>
            <h2 id="crop-dialog-title">{{ copy.cropTitle }}</h2>
          </div>
          <button type="button" class="crop-close" :disabled="busy" aria-label="Close" @click="handleCancel">×</button>
        </header>

        <p class="crop-hint">{{ copy.cropHint }}</p>

        <div
          class="crop-stage"
          :class="{ 'is-dragging': dragging }"
          @pointerdown="onPointerDown"
          @pointermove="onPointerMove"
          @pointerup="onPointerUp"
          @pointercancel="onPointerUp"
          @wheel="onWheel"
        >
          <img v-if="imgUrl" :src="imgUrl" alt="" class="crop-image" :style="imageStyle" draggable="false" />
          <div class="crop-grid" aria-hidden="true">
            <span class="crop-corner crop-corner--tl"></span>
            <span class="crop-corner crop-corner--tr"></span>
            <span class="crop-corner crop-corner--bl"></span>
            <span class="crop-corner crop-corner--br"></span>
            <span class="crop-circle-guide"></span>
          </div>
        </div>

        <label class="crop-zoom-row">
          <span>{{ copy.cropZoom }}</span>
          <input
            v-model.number="zoom"
            type="range"
            min="1"
            max="3.2"
            step="0.02"
            :disabled="busy"
          />
          <strong>{{ Math.round(zoom * 100) }}%</strong>
        </label>

        <footer class="crop-actions">
          <button type="button" class="crop-btn-cancel" :disabled="busy" @click="handleCancel">{{ copy.cropCancel }}</button>
          <button type="button" class="crop-btn-confirm" :disabled="busy || !naturalWidth" @click="handleConfirm">
            {{ busy ? copy.uploading : copy.cropConfirm }}
          </button>
        </footer>
      </div>
    </dialog>
  </Teleport>
</template>

<style scoped>
.crop-dialog {
  width: min(440px, calc(100% - 28px));
  margin: auto;
  padding: 0;
  border: 1px solid rgb(61 229 255 / 45%);
  border-top: 4px solid var(--p3-cyan);
  background: linear-gradient(155deg, #081942 0%, #050f2b 100%);
  color: var(--p3-paper);
  box-shadow: 0 28px 70px rgb(2 8 24 / 78%);
  clip-path: polygon(0 0, calc(100% - 16px) 0, 100% 16px, 100% 100%, 0 100%);
}

.crop-dialog::backdrop {
  background: rgb(3 9 24 / 78%);
  backdrop-filter: blur(6px);
}

.crop-shell {
  padding: 22px 24px 24px;
}

.crop-header {
  display: flex;
  justify-content: space-between;
  align-items: flex-start;
  gap: 12px;
  margin-bottom: 10px;
}

.crop-eyebrow {
  margin: 0 0 4px;
  font-family: var(--font-display);
  font-size: 0.78rem;
  font-weight: 800;
  letter-spacing: 0.14em;
  color: var(--p3-cyan);
}

.crop-header h2 {
  margin: 0;
  font-size: 1.25rem;
  font-weight: 800;
  color: var(--p3-paper);
}

.crop-close {
  width: 32px;
  height: 32px;
  border: 1px solid rgb(92 201 255 / 35%);
  background: rgb(8 24 62 / 80%);
  color: var(--p3-ice);
  font-size: 1.25rem;
  line-height: 1;
  cursor: pointer;
}

.crop-close:hover:not(:disabled) {
  background: var(--p3-cyan);
  color: var(--p3-ink);
}

.crop-hint {
  margin: 0 0 16px;
  font-size: 0.8rem;
  line-height: 1.65;
  color: #a9d3f8;
}

.crop-stage {
  position: relative;
  width: 280px;
  height: 280px;
  margin: 0 auto 18px;
  overflow: hidden;
  background: #030a1e;
  border: 2px solid rgb(61 229 255 / 55%);
  cursor: grab;
  touch-action: none;
  user-select: none;
  box-shadow: inset 0 0 28px rgb(2 8 24 / 72%), 0 12px 30px rgb(2 8 24 / 50%);
}

.crop-stage.is-dragging {
  cursor: grabbing;
  border-color: #ffffff;
}

.crop-image {
  position: absolute;
  top: 50%;
  left: 50%;
  max-width: none;
  pointer-events: none;
  will-change: transform;
}

.crop-grid {
  position: absolute;
  inset: 0;
  pointer-events: none;
  background-image:
    linear-gradient(to right, rgb(61 229 255 / 18%) 1px, transparent 1px),
    linear-gradient(to bottom, rgb(61 229 255 / 18%) 1px, transparent 1px);
  background-size: 33.333% 33.333%;
}

.crop-corner {
  position: absolute;
  width: 16px;
  height: 16px;
  border-color: var(--p3-cyan);
  border-style: solid;
}

.crop-corner--tl { top: 6px; left: 6px; border-width: 2.5px 0 0 2.5px; }
.crop-corner--tr { top: 6px; right: 6px; border-width: 2.5px 2.5px 0 0; }
.crop-corner--bl { bottom: 6px; left: 6px; border-width: 0 0 2.5px 2.5px; }
.crop-corner--br { bottom: 6px; right: 6px; border-width: 0 2.5px 2.5px 0; }

.crop-circle-guide {
  position: absolute;
  inset: 10px;
  border: 1px dashed rgb(247 251 255 / 38%);
  border-radius: 50%;
}

.crop-zoom-row {
  display: grid;
  grid-template-columns: auto 1fr auto;
  align-items: center;
  gap: 12px;
  margin-bottom: 20px;
  font-size: 0.78rem;
  font-weight: 700;
  color: var(--p3-ice);
}

.crop-zoom-row input[type="range"] {
  width: 100%;
  accent-color: var(--p3-cyan);
}

.crop-zoom-row strong {
  font-family: var(--font-display);
  font-size: 0.92rem;
  color: var(--p3-cyan);
  min-width: 44px;
  text-align: right;
}

.crop-actions {
  display: flex;
  justify-content: flex-end;
  gap: 10px;
}

.crop-btn-cancel,
.crop-btn-confirm {
  padding: 9px 18px;
  font-size: 0.84rem;
  font-weight: 800;
  border: 1px solid rgb(92 201 255 / 42%);
  clip-path: polygon(7px 0, 100% 0, calc(100% - 7px) 100%, 0 100%);
  cursor: pointer;
  transition: background-color .14s ease, color .14s ease;
}

.crop-btn-cancel {
  background: rgb(9 26 68 / 80%);
  color: var(--p3-ice);
}

.crop-btn-cancel:hover:not(:disabled) {
  background: rgb(18 48 118 / 90%);
  color: #ffffff;
}

.crop-btn-confirm {
  background: var(--p3-cyan);
  border-color: var(--p3-cyan);
  color: var(--p3-ink);
}

.crop-btn-confirm:hover:not(:disabled) {
  background: var(--p3-paper);
  border-color: var(--p3-paper);
}

.crop-btn-cancel:disabled,
.crop-btn-confirm:disabled {
  opacity: 0.5;
  cursor: default;
}
</style>
