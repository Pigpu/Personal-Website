<script setup lang="ts">
import { computed, onMounted, onUnmounted, ref } from 'vue'

const trackRef = ref<HTMLElement | null>(null)
const progress = ref(0) // 0..1
const visible = ref(false)
const dragging = ref(false)
const hovering = ref(false)

let resizeObserver: ResizeObserver | null = null
let rafId = 0

const percentLabel = computed(() => `${Math.round(progress.value * 100)}%`)

function getMaxScroll(): number {
  const doc = document.documentElement
  return Math.max(0, doc.scrollHeight - window.innerHeight)
}

function syncFromWindow() {
  const maxScroll = getMaxScroll()
  visible.value = maxScroll > 24
  if (maxScroll <= 0) {
    progress.value = 0
    return
  }
  const current = window.scrollY || document.documentElement.scrollTop || 0
  progress.value = Math.min(1, Math.max(0, current / maxScroll))
}

function scheduleSync() {
  if (rafId) return
  rafId = requestAnimationFrame(() => {
    rafId = 0
    syncFromWindow()
  })
}

function scrollToClientY(clientY: number, smooth = false) {
  const track = trackRef.value
  if (!track) return
  const rect = track.getBoundingClientRect()
  if (rect.height <= 0) return
  const ratio = Math.min(1, Math.max(0, (clientY - rect.top) / rect.height))
  progress.value = ratio
  const targetTop = ratio * getMaxScroll()
  window.scrollTo({ top: targetTop, behavior: smooth ? 'smooth' : 'auto' })
}

function onPointerDown(event: PointerEvent) {
  if (event.button !== 0) return
  event.preventDefault()
  dragging.value = true
  const target = event.currentTarget as HTMLElement | null
  target?.setPointerCapture?.(event.pointerId)
  scrollToClientY(event.clientY, false)
}

function onPointerMove(event: PointerEvent) {
  if (!dragging.value) return
  event.preventDefault()
  scrollToClientY(event.clientY, false)
}

function onPointerUp(event: PointerEvent) {
  if (!dragging.value) return
  dragging.value = false
  const target = event.currentTarget as HTMLElement | null
  target?.releasePointerCapture?.(event.pointerId)
}

function onKeydown(event: KeyboardEvent) {
  const step = 0.08
  if (event.key === 'ArrowDown' || event.key === 'PageDown') {
    event.preventDefault()
    const next = Math.min(1, progress.value + (event.key === 'PageDown' ? 0.2 : step))
    window.scrollTo({ top: next * getMaxScroll(), behavior: 'smooth' })
  } else if (event.key === 'ArrowUp' || event.key === 'PageUp') {
    event.preventDefault()
    const next = Math.max(0, progress.value - (event.key === 'PageUp' ? 0.2 : step))
    window.scrollTo({ top: next * getMaxScroll(), behavior: 'smooth' })
  } else if (event.key === 'Home') {
    event.preventDefault()
    window.scrollTo({ top: 0, behavior: 'smooth' })
  } else if (event.key === 'End') {
    event.preventDefault()
    window.scrollTo({ top: getMaxScroll(), behavior: 'smooth' })
  }
}

onMounted(() => {
  syncFromWindow()
  window.addEventListener('scroll', scheduleSync, { passive: true })
  window.addEventListener('resize', scheduleSync, { passive: true })
  if (typeof ResizeObserver !== 'undefined') {
    resizeObserver = new ResizeObserver(scheduleSync)
    resizeObserver.observe(document.documentElement)
    if (document.body) resizeObserver.observe(document.body)
  }
})

onUnmounted(() => {
  window.removeEventListener('scroll', scheduleSync)
  window.removeEventListener('resize', scheduleSync)
  resizeObserver?.disconnect()
  resizeObserver = null
  if (rafId) cancelAnimationFrame(rafId)
})
</script>

<template>
  <Teleport to="body">
    <div
      v-if="visible"
      class="p3-scroll-rail"
      :class="{ 'is-dragging': dragging, 'is-hovering': hovering }"
      role="slider"
      tabindex="0"
      aria-label="Scroll position"
      aria-orientation="vertical"
      :aria-valuemin="0"
      :aria-valuemax="100"
      :aria-valuenow="Math.round(progress * 100)"
      @pointerenter="hovering = true"
      @pointerleave="hovering = false"
      @pointerdown="onPointerDown"
      @pointermove="onPointerMove"
      @pointerup="onPointerUp"
      @pointercancel="onPointerUp"
      @keydown="onKeydown"
    >
      <div ref="trackRef" class="p3-rail-track">
        <span class="p3-rail-cap p3-rail-cap--top" aria-hidden="true"></span>
        <span class="p3-rail-line" aria-hidden="true"></span>
        <span
          class="p3-rail-fill"
          aria-hidden="true"
          :style="{ height: `${progress * 100}%` }"
        ></span>
        <span class="p3-rail-cap p3-rail-cap--bottom" aria-hidden="true"></span>

        <div
          class="p3-rail-thumb"
          :style="{ top: `${progress * 100}%` }"
        >
          <span class="p3-rail-pct" aria-hidden="true">{{ percentLabel }}</span>
          <svg class="p3-rail-diamond" viewBox="0 0 24 34" fill="none" aria-hidden="true" focusable="false">
            <defs>
              <linearGradient id="p3-diamond-fill" x1="12" y1="2" x2="12" y2="32" gradientUnits="userSpaceOnUse">
                <stop offset="0%" stop-color="#9cf6ff" />
                <stop offset="45%" stop-color="#35b8ff" />
                <stop offset="100%" stop-color="#1350c9" />
              </linearGradient>
            </defs>
            <!-- Outer faceted crystal diamond -->
            <polygon
              points="12,2 22,17 12,32 2,17"
              fill="url(#p3-diamond-fill)"
              stroke="#d9fbff"
              stroke-width="1.4"
              stroke-linejoin="miter"
            />
            <!-- Inner luminous core facet -->
            <polygon
              points="12,8 17,17 12,26 7,17"
              fill="#e6fcff"
              fill-opacity="0.48"
            />
          </svg>
        </div>
      </div>
    </div>
  </Teleport>
</template>

<style scoped>
.p3-scroll-rail {
  position: fixed;
  top: 126px;
  bottom: 28px;
  right: clamp(8px, 1.1vw, 18px);
  z-index: 55;
  width: 30px;
  display: flex;
  justify-content: center;
  padding: 12px 0;
  cursor: pointer;
  user-select: none;
  touch-action: none;
}

.p3-scroll-rail:focus-visible {
  outline: 2px solid var(--p3-cyan);
  outline-offset: 2px;
}

.p3-rail-track {
  position: relative;
  width: 100%;
  height: 100%;
}

/* Razor-thin vertical luminous guide line */
.p3-rail-line {
  position: absolute;
  top: 0;
  bottom: 0;
  left: 50%;
  width: 1.5px;
  transform: translateX(-50%);
  background: linear-gradient(
    180deg,
    rgb(200 242 255 / 26%) 0%,
    rgb(228 249 255 / 62%) 50%,
    rgb(200 242 255 / 26%) 100%
  );
  box-shadow: 0 0 6px rgb(61 229 255 / 24%);
}

/* Active cyan progress beam from top to diamond */
.p3-rail-fill {
  position: absolute;
  top: 0;
  left: 50%;
  width: 2px;
  transform: translateX(-50%);
  background: linear-gradient(180deg, rgb(61 229 255 / 30%) 0%, var(--p3-cyan) 100%);
  box-shadow: 0 0 8px rgb(61 229 255 / 55%);
  pointer-events: none;
}

/* Subtle top/bottom anchor pins */
.p3-rail-cap {
  position: absolute;
  left: 50%;
  width: 5px;
  height: 5px;
  background: rgb(210 246 255 / 68%);
  transform: translateX(-50%) rotate(45deg);
  pointer-events: none;
}

.p3-rail-cap--top { top: -3px; }
.p3-rail-cap--bottom { bottom: -3px; }

/* Glowing blue diamond control point */
.p3-rail-thumb {
  position: absolute;
  left: 50%;
  transform: translate(-50%, -50%);
  display: flex;
  align-items: center;
  justify-content: center;
  width: 24px;
  height: 34px;
  cursor: grab;
  will-change: top;
}

.p3-scroll-rail.is-dragging .p3-rail-thumb {
  cursor: grabbing;
}

.p3-rail-diamond {
  width: 18px;
  height: 26px;
  filter:
    drop-shadow(0 0 6px rgb(61 229 255 / 85%))
    drop-shadow(0 0 15px rgb(35 130 255 / 62%));
  animation: p3-diamond-glow 3s ease-in-out infinite;
  transition: transform .16s cubic-bezier(.16, 1.32, .3, 1), filter .16s ease;
}

.p3-scroll-rail.is-hovering .p3-rail-diamond,
.p3-scroll-rail.is-dragging .p3-rail-diamond {
  transform: scale(1.22);
  filter:
    drop-shadow(0 0 10px rgb(125 245 255 / 98%))
    drop-shadow(0 0 22px rgb(42 150 255 / 85%));
}

@keyframes p3-diamond-glow {
  0%, 100% {
    filter:
      drop-shadow(0 0 6px rgb(61 229 255 / 80%))
      drop-shadow(0 0 14px rgb(35 130 255 / 55%));
  }
  50% {
    filter:
      drop-shadow(0 0 10px rgb(105 240 255 / 95%))
      drop-shadow(0 0 22px rgb(45 155 255 / 78%));
  }
}

/* Floating P3R percentage readout shown on hover/drag */
.p3-rail-pct {
  position: absolute;
  right: 28px;
  top: 50%;
  transform: translateY(-50%) translateX(4px);
  padding: 2px 8px;
  background: rgb(5 15 40 / 92%);
  border: 1px solid rgb(61 229 255 / 55%);
  color: var(--p3-cyan);
  font-family: var(--font-display);
  font-size: 0.78rem;
  font-weight: 800;
  font-style: italic;
  letter-spacing: 0.06em;
  white-space: nowrap;
  pointer-events: none;
  opacity: 0;
  clip-path: polygon(5px 0, 100% 0, calc(100% - 5px) 100%, 0 100%);
  transition: opacity .14s ease, transform .14s ease;
}

.p3-scroll-rail.is-hovering .p3-rail-pct,
.p3-scroll-rail.is-dragging .p3-rail-pct {
  opacity: 1;
  transform: translateY(-50%) translateX(0);
}

@media (max-width: 768px) {
  .p3-scroll-rail {
    display: none;
  }
}

@media (prefers-reduced-motion: reduce) {
  .p3-rail-diamond {
    animation: none;
  }
}
</style>
