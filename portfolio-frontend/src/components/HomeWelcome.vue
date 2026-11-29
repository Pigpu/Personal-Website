<script lang="ts">
let hasPlayedInDocument = false
</script>

<script setup lang="ts">
import { onBeforeUnmount, onMounted, ref } from 'vue'

defineProps<{ greeting: string; subtitle?: string; skipLabel: string }>()

const dialog = ref<HTMLDialogElement | null>(null)
const isPlaying = ref(false)
const storageKey = 'kaede_home_welcome_seen'
let holdTimer: ReturnType<typeof setTimeout> | undefined
let fallback: ReturnType<typeof setTimeout> | undefined
let rafA = 0
let rafB = 0

function finish() {
  clearTimeout(holdTimer)
  clearTimeout(fallback)
  if (rafA) cancelAnimationFrame(rafA)
  if (rafB) cancelAnimationFrame(rafB)
  isPlaying.value = false
  if (dialog.value?.open) dialog.value.close()
}

onMounted(() => {
  const element = dialog.value
  if (!element || hasPlayedInDocument || window.matchMedia('(prefers-reduced-motion: reduce)').matches) return
  try { if (sessionStorage.getItem(storageKey)) return }
  catch { /* Use the current document when browser storage is unavailable. */ }

  element.showModal()
  hasPlayedInDocument = true
  try { sessionStorage.setItem(storageKey, '1') }
  catch { /* The document flag still suppresses repeat playback. */ }

  // Wait for two animation frames so the full-blue cover actually paints before starting the hold + drop.
  rafA = requestAnimationFrame(() => {
    rafB = requestAnimationFrame(() => {
      holdTimer = setTimeout(() => {
        isPlaying.value = true
      }, 210)
    })
  })
  fallback = setTimeout(finish, 3350)
})

onBeforeUnmount(finish)
</script>

<template>
  <Teleport to="body">
    <dialog
      ref="dialog"
      class="home-welcome"
      :class="{ 'is-playing': isPlaying }"
      aria-labelledby="home-welcome-title"
      @cancel.prevent="finish"
      @animationend.self="finish"
    >
      <!-- Centered crisp typography on pure white backdrop, revealed as water drops -->
      <div class="welcome-message">
        <p class="welcome-name">SHIMIZU KAEDE</p>
        <h2 id="home-welcome-title">{{ greeting }}</h2>
        <p v-if="subtitle" class="welcome-subtitle">{{ subtitle }}</p>
      </div>

      <!-- Multi-layer translucent sinusoidal blue water descending to reveal the text -->
      <div class="welcome-water" aria-hidden="true">
        <div class="welcome-wave welcome-wave--back">
          <svg viewBox="0 0 1440 200" preserveAspectRatio="none" focusable="false">
            <path d="M0,115 C180,55 360,175 540,115 C720,55 900,175 1080,115 C1260,55 1350,150 1440,115 L1440,200 L0,200 Z" />
          </svg>
          <div class="welcome-wave-body"></div>
        </div>

        <div class="welcome-wave welcome-wave--mid">
          <svg viewBox="0 0 1440 200" preserveAspectRatio="none" focusable="false">
            <path d="M0,100 C220,165 420,45 660,105 C900,165 1120,48 1440,100 L1440,200 L0,200 Z" />
          </svg>
          <div class="welcome-wave-body"></div>
        </div>

        <div class="welcome-wave welcome-wave--front">
          <svg viewBox="0 0 1440 200" preserveAspectRatio="none" focusable="false">
            <path d="M0,90 C240,30 480,155 720,90 C960,25 1200,150 1440,90 L1440,200 L0,200 Z" />
          </svg>
          <div class="welcome-wave-body"></div>
        </div>
      </div>

      <button type="button" class="welcome-skip" autofocus @click="finish">
        <span>{{ skipLabel }}</span><span aria-hidden="true">↗</span>
      </button>
    </dialog>
  </Teleport>
</template>

<style scoped>
.home-welcome {
  --site-focus: var(--menu-blue);
  position: fixed;
  inset: 0;
  width: 100%;
  height: 100%;
  max-width: none;
  max-height: none;
  margin: 0;
  padding: 0;
  border: 0;
  overflow: hidden;
  color: #0b162d;
  background: #ffffff;
}

.home-welcome[open] {
  display: grid;
  place-items: center;
}

.home-welcome[open].is-playing {
  animation: welcome-out 2.75s ease-out both;
}

.home-welcome::backdrop {
  background: transparent;
}

:global(body:has(.home-welcome[open])) {
  overflow: hidden;
}

.welcome-message {
  position: relative;
  z-index: 1;
  max-width: 44rem;
  padding: 20px 28px 64px;
  text-align: center;
}

.welcome-name {
  margin: 0 0 12px;
  color: #1648b8;
  font-family: var(--font-display);
  font-size: 1.05rem;
  font-weight: 800;
  font-style: italic;
  letter-spacing: 0.22em;
}

.welcome-message h2 {
  margin: 0;
  color: #0b162d;
  font-size: clamp(2rem, 5vw, 4rem);
  font-weight: 800;
  letter-spacing: -0.045em;
  line-height: 1.22;
  text-wrap: balance;
  white-space: pre-wrap;
  overflow-wrap: anywhere;
}

.welcome-subtitle {
  margin: 16px auto 0;
  max-width: 34rem;
  color: #2f4364;
  font-size: clamp(0.95rem, 1.45vw, 1.18rem);
  font-weight: 500;
  line-height: 1.8;
  white-space: pre-wrap;
  overflow-wrap: anywhere;
}

/* Water container covers 100% of the viewport initially, then sinks smoothly from the top edge */
.welcome-water {
  position: absolute;
  inset: -24vh 0 0 0;
  z-index: 2;
  pointer-events: none;
  transform: translateY(0);
}

.home-welcome.is-playing .welcome-water {
  animation: welcome-drop 2.15s cubic-bezier(0.4, 0.02, 0.35, 1) both;
}

.welcome-wave {
  position: absolute;
  left: -18%;
  top: 0;
  width: 136%;
  height: 130vh;
  display: flex;
  flex-direction: column;
}

.welcome-wave svg {
  display: block;
  width: 100%;
  height: clamp(72px, 12vh, 130px);
  flex-shrink: 0;
}

.welcome-wave-body {
  flex: 1;
  margin-top: -1px;
}

/* Back translucent wave: gentle rightward sway, lets dark text softly show through */
.welcome-wave--back {
  top: 0;
  opacity: 0.44;
  animation: wave-sway-right 2.4s ease-in-out infinite alternate;
}

.welcome-wave--back svg path {
  fill: #72b4f2;
}

.welcome-wave--back .welcome-wave-body {
  background: linear-gradient(180deg, #72b4f2 0%, #3d85df 55%, #1c53b5 100%);
}

/* Middle translucent wave: gentle leftward sway */
.welcome-wave--mid {
  top: 16px;
  opacity: 0.62;
  animation: wave-sway-left 2.1s ease-in-out infinite alternate;
}

.welcome-wave--mid svg path {
  fill: #4f97e8;
}

.welcome-wave--mid .welcome-wave-body {
  background: linear-gradient(180deg, #4f97e8 0%, #246bd1 48%, #10378c 100%);
}

/* Front main water sheet: crisp P3R ocean blue gradient */
.welcome-wave--front {
  top: 32px;
  opacity: 0.96;
  animation: wave-sway-right 1.9s -0.45s ease-in-out infinite alternate;
}

.welcome-wave--front svg path {
  fill: #3e87e0;
}

.welcome-wave--front .welcome-wave-body {
  background: linear-gradient(180deg, #3e87e0 0%, #1d5bc4 42%, #0d2c78 82%, #07173d 100%);
}

.welcome-skip {
  position: absolute;
  z-index: 3;
  inset-inline-end: clamp(18px, 3vw, 42px);
  bottom: max(22px, env(safe-area-inset-bottom));
  display: inline-flex;
  align-items: center;
  gap: 10px;
  min-height: 42px;
  padding: 7px 16px;
  border: 1px solid rgb(168 232 255 / 60%);
  color: #f7fbff;
  background: #091d48;
  font-size: 0.84rem;
  font-weight: 600;
  clip-path: polygon(7px 0, 100% 0, calc(100% - 7px) 100%, 0 100%);
  transition: background-color 0.14s ease, color 0.14s ease;
}

.welcome-skip:hover {
  background: var(--p3-cyan);
  color: var(--p3-ink);
}

@keyframes welcome-drop {
  0% { transform: translateY(0); }
  100% { transform: translateY(130vh); }
}

@keyframes wave-sway-right {
  from { transform: translateX(-4%); }
  to { transform: translateX(4%); }
}

@keyframes wave-sway-left {
  from { transform: translateX(4%); }
  to { transform: translateX(-4%); }
}

@keyframes welcome-out {
  0%, 84% { opacity: 1; }
  100% { opacity: 0; }
}
</style>
