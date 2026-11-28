<script setup lang="ts">
import { computed, ref } from 'vue'
import { NodeViewWrapper, nodeViewProps } from '@tiptap/vue-3'
import { useI18n } from 'vue-i18n'
import { articleUi } from '../locales/articles'
import { siteLanguage } from '../services/homepage'

const props = defineProps(nodeViewProps)
const { locale } = useI18n()
const copy = computed(() => articleUi[siteLanguage(locale.value)])

const frameRef = ref<HTMLElement | null>(null)
const isResizing = ref(false)
const liveWidthPct = ref<number | null>(null)
const liveWidthPx = ref<number | null>(null)

type ResizeHandle = 'e' | 'w' | 'ne' | 'nw' | 'se' | 'sw'
type ImageAlign = 'left' | 'center' | 'right'

const presets = ['25%', '50%', '75%', '100%'] as const

const currentAlign = computed<ImageAlign>(() => {
  const raw = props.node.attrs.align
  return raw === 'left' || raw === 'right' || raw === 'center' ? raw : 'center'
})

const displayWidth = computed(() => {
  if (liveWidthPct.value !== null) return `${liveWidthPct.value}%`
  const w = props.node.attrs.width
  return typeof w === 'string' && w.trim() ? w.trim() : null
})

const frameStyle = computed(() => {
  return displayWidth.value ? { width: displayWidth.value } : {}
})

const isEditable = computed(() => props.editor?.isEditable ?? false)
const showControls = computed(() => isEditable.value && (props.selected || isResizing.value))

function selectSelf() {
  if (!isEditable.value) return
  const pos = props.getPos()
  if (typeof pos === 'number') {
    props.editor.commands.setNodeSelection(pos)
  }
}

function setPreset(width: string) {
  props.updateAttributes({ width })
}

function setAlign(align: ImageAlign) {
  props.updateAttributes({ align })
}

function startResize(handle: ResizeHandle, event: PointerEvent) {
  if (!isEditable.value) return
  event.preventDefault()
  event.stopPropagation()

  const frame = frameRef.value
  const container = frame?.parentElement
  if (!frame || !container) return

  const containerWidth = Math.max(container.clientWidth, 240)
  const startWidth = frame.getBoundingClientRect().width
  const startX = event.clientX
  const isLeft = handle === 'w' || handle === 'nw' || handle === 'sw'
  // When centered, both left and right margins shrink/grow equally, so double delta tracks cursor 1:1.
  const multiplier = currentAlign.value === 'center' ? 2 : 1
  const minPx = Math.min(120, containerWidth * 0.25)

  isResizing.value = true
  const target = event.currentTarget as HTMLElement | null
  target?.setPointerCapture?.(event.pointerId)

  const computeNext = (clientX: number) => {
    const rawDelta = (clientX - startX) * (isLeft ? -1 : 1) * multiplier
    const clampedPx = Math.min(containerWidth, Math.max(minPx, startWidth + rawDelta))
    const pct = Math.min(100, Math.max(15, Math.round((clampedPx / containerWidth) * 100)))
    return { pct, px: Math.round(clampedPx) }
  }

  const initial = computeNext(startX)
  liveWidthPct.value = initial.pct
  liveWidthPx.value = initial.px

  const onMove = (moveEvent: PointerEvent) => {
    const next = computeNext(moveEvent.clientX)
    liveWidthPct.value = next.pct
    liveWidthPx.value = next.px
  }

  const onUp = (upEvent: PointerEvent) => {
    window.removeEventListener('pointermove', onMove)
    window.removeEventListener('pointerup', onUp)
    window.removeEventListener('pointercancel', onUp)
    target?.releasePointerCapture?.(upEvent.pointerId)
    const final = computeNext(upEvent.clientX)
    isResizing.value = false
    liveWidthPct.value = null
    liveWidthPx.value = null
    props.updateAttributes({ width: `${final.pct}%` })
  }

  window.addEventListener('pointermove', onMove)
  window.addEventListener('pointerup', onUp)
  window.addEventListener('pointercancel', onUp)
}
</script>

<template>
  <NodeViewWrapper
    class="p3-img-node"
    :class="[`p3-img-node--${currentAlign}`, { 'is-selected': showControls, 'is-resizing': isResizing }]"
    data-drag-handle
  >
    <div ref="frameRef" class="p3-img-frame" :style="frameStyle" @click="selectSelf">
      <!-- Floating P3R Quick Size & Alignment Bar -->
      <div v-if="showControls" class="p3-img-bar" contenteditable="false" @mousedown.prevent>
        <div class="p3-img-bar-group">
          <button
            v-for="preset in presets"
            :key="preset"
            type="button"
            class="p3-img-bar-btn"
            :class="{ 'is-active': displayWidth === preset || (!displayWidth && preset === '100%') }"
            @click.stop="setPreset(preset)"
          >{{ preset }}</button>
        </div>
        <span class="p3-img-bar-sep" aria-hidden="true"></span>
        <div class="p3-img-bar-group">
          <button type="button" class="p3-img-bar-btn" :class="{ 'is-active': currentAlign === 'left' }" :title="copy.tbAlignLeft" @click.stop="setAlign('left')">{{ copy.imgAlignLeft }}</button>
          <button type="button" class="p3-img-bar-btn" :class="{ 'is-active': currentAlign === 'center' }" :title="copy.tbAlignCenter" @click.stop="setAlign('center')">{{ copy.imgAlignCenter }}</button>
          <button type="button" class="p3-img-bar-btn" :class="{ 'is-active': currentAlign === 'right' }" :title="copy.tbAlignRight" @click.stop="setAlign('right')">{{ copy.imgAlignRight }}</button>
        </div>
        <span class="p3-img-bar-sep" aria-hidden="true"></span>
        <button type="button" class="p3-img-bar-btn p3-img-bar-btn--del" :title="copy.imgDelete" @click.stop="deleteNode()">×</button>
      </div>

      <img
        :src="node.attrs.src"
        :alt="node.attrs.alt || ''"
        :title="node.attrs.title || copy.imgResizeHint"
        draggable="false"
        class="p3-img-el"
      />

      <!-- Word-like Edge & Corner Resize Handles -->
      <template v-if="showControls">
        <span class="p3-resize-edge p3-resize-edge--w" @pointerdown="startResize('w', $event)" />
        <span class="p3-resize-edge p3-resize-edge--e" @pointerdown="startResize('e', $event)" />
        <span class="p3-resize-corner p3-resize-corner--nw" @pointerdown="startResize('nw', $event)" />
        <span class="p3-resize-corner p3-resize-corner--ne" @pointerdown="startResize('ne', $event)" />
        <span class="p3-resize-corner p3-resize-corner--sw" @pointerdown="startResize('sw', $event)" />
        <span class="p3-resize-corner p3-resize-corner--se" @pointerdown="startResize('se', $event)" />
      </template>

      <!-- Live Size HUD during Drag -->
      <span v-if="isResizing && liveWidthPct !== null" class="p3-img-hud" contenteditable="false">
        {{ liveWidthPct }}% · {{ liveWidthPx }}px
      </span>
    </div>
  </NodeViewWrapper>
</template>

<style scoped>
.p3-img-node {
  display: flex;
  width: 100%;
  margin: 1.35em 0;
  user-select: none;
}

.p3-img-node--left { justify-content: flex-start; }
.p3-img-node--center { justify-content: center; }
.p3-img-node--right { justify-content: flex-end; }

.p3-img-frame {
  position: relative;
  display: inline-block;
  max-width: 100%;
  line-height: 0;
  transition: box-shadow .14s ease;
}

.p3-img-node.is-selected .p3-img-frame {
  outline: 2px solid var(--p3-cyan);
  outline-offset: 2px;
  box-shadow: 0 0 0 4px rgb(61 229 255 / 16%), 0 14px 34px rgb(2 8 24 / 42%);
}

.p3-img-node.is-resizing .p3-img-frame {
  outline-color: #ffffff;
}

.p3-img-el {
  display: block;
  width: 100%;
  max-width: 100%;
  height: auto;
  margin: 0 !important;
  border: 1px solid rgb(92 201 255 / 28%);
  box-shadow: 0 12px 30px rgb(2 8 24 / 36%);
  cursor: pointer;
}

/* Floating Quick Controls Bar */
.p3-img-bar {
  position: absolute;
  left: 50%;
  top: 10px;
  transform: translateX(-50%);
  z-index: 20;
  display: inline-flex;
  align-items: center;
  gap: 5px;
  padding: 4px 8px;
  background: rgb(4 13 38 / 92%);
  backdrop-filter: blur(8px);
  border: 1px solid rgb(61 229 255 / 58%);
  box-shadow: 0 10px 26px rgb(2 8 24 / 68%);
  white-space: nowrap;
  clip-path: polygon(6px 0, 100% 0, calc(100% - 6px) 100%, 0 100%);
}

.p3-img-bar-group {
  display: inline-flex;
  align-items: center;
  gap: 3px;
}

.p3-img-bar-sep {
  width: 1px;
  height: 14px;
  background: rgb(92 201 255 / 28%);
}

.p3-img-bar-btn {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  min-width: 26px;
  height: 24px;
  padding: 0 6px;
  border: 0;
  background: rgb(12 36 90 / 70%);
  color: #d6ebff;
  font-size: 0.72rem;
  font-weight: 700;
  cursor: pointer;
  clip-path: polygon(3px 0, 100% 0, calc(100% - 3px) 100%, 0 100%);
  transition: background-color .12s ease, color .12s ease;
}

.p3-img-bar-btn:hover {
  background: rgb(26 76 184 / 92%);
  color: #ffffff;
}

.p3-img-bar-btn.is-active {
  background: var(--p3-paper);
  color: var(--p3-ink);
  box-shadow: inset 0 -2px 0 var(--p3-vermilion);
}

.p3-img-bar-btn--del {
  background: rgb(118 22 26 / 82%);
  color: #ffd8d4;
  font-size: 0.92rem;
}

.p3-img-bar-btn--del:hover {
  background: var(--p3-vermilion);
  color: #ffffff;
}

/* Word-like Left/Right Edge Grips */
.p3-resize-edge {
  position: absolute;
  top: 50%;
  transform: translateY(-50%);
  width: 8px;
  height: clamp(28px, 34%, 64px);
  background: var(--p3-cyan);
  border: 1.5px solid #040d26;
  border-radius: 999px;
  cursor: ew-resize;
  z-index: 15;
  touch-action: none;
  box-shadow: 0 0 10px rgb(61 229 255 / 60%);
  transition: transform .12s ease, background-color .12s ease;
}

.p3-resize-edge:hover {
  background: #ffffff;
  transform: translateY(-50%) scaleY(1.12);
}

.p3-resize-edge--w { left: -5px; }
.p3-resize-edge--e { right: -5px; }

/* Word-like 4 Corner Square Handles */
.p3-resize-corner {
  position: absolute;
  width: 11px;
  height: 11px;
  background: #ffffff;
  border: 2px solid var(--p3-cyan);
  z-index: 16;
  touch-action: none;
  box-shadow: 0 0 8px rgb(2 8 24 / 60%);
  transition: background-color .12s ease, transform .12s ease;
}

.p3-resize-corner:hover {
  background: var(--p3-cyan);
  transform: scale(1.18);
}

.p3-resize-corner--nw { top: -6px; left: -6px; cursor: nwse-resize; }
.p3-resize-corner--ne { top: -6px; right: -6px; cursor: nesw-resize; }
.p3-resize-corner--sw { bottom: -6px; left: -6px; cursor: nesw-resize; }
.p3-resize-corner--se { bottom: -6px; right: -6px; cursor: nwse-resize; }

/* Live Resize Dimension HUD */
.p3-img-hud {
  position: absolute;
  right: 10px;
  bottom: 10px;
  z-index: 18;
  padding: 4px 10px;
  background: rgb(4 13 38 / 90%);
  border: 1px solid var(--p3-cyan);
  color: var(--p3-cyan);
  font-family: var(--font-display);
  font-size: 0.82rem;
  font-weight: 800;
  letter-spacing: 0.05em;
  line-height: 1.2;
  pointer-events: none;
  clip-path: polygon(5px 0, 100% 0, calc(100% - 5px) 100%, 0 100%);
}
</style>
