import { reactive } from 'vue'

const VOLUME_STORAGE_KEY = 'home_player_volume'

function readSavedVolume(): number {
  if (typeof localStorage === 'undefined') return 0.7
  try {
    const raw = Number(localStorage.getItem(VOLUME_STORAGE_KEY))
    if (Number.isFinite(raw) && raw >= 0 && raw <= 1) return raw
  } catch { /* ignore storage restrictions */ }
  return 0.7
}

export interface ListeningPlayerState {
  url: string | null
  isPlaying: boolean
  isBuffering: boolean
  audioError: boolean
  currentTime: number
  duration: number
  volume: number
  muted: boolean
}

export const listeningPlayerState = reactive<ListeningPlayerState>({
  url: null,
  isPlaying: false,
  isBuffering: false,
  audioError: false,
  currentTime: 0,
  duration: 0,
  volume: readSavedVolume(),
  muted: false,
})

let audioEl: HTMLAudioElement | null = null
let externalListenerBound = false

function syncAudioVolume(el: HTMLAudioElement) {
  el.volume = listeningPlayerState.volume
  el.muted = listeningPlayerState.muted
}

function bindExternalMediaGuard() {
  if (externalListenerBound || typeof document === 'undefined') return
  externalListenerBound = true
  // Capture-phase listener catches play events from any <audio> or <video> on any route
  // (e.g. Works video/audio detail player, Exclusive Audio player) and pauses homepage BGM
  // at its current timestamp without auto-resuming.
  document.addEventListener('play', (event: Event) => {
    const target = event.target
    if (!target || target === audioEl) return
    if (typeof HTMLMediaElement !== 'undefined' && target instanceof HTMLMediaElement) {
      pauseListening()
    }
  }, true)
}

function ensureAudio(): HTMLAudioElement | null {
  if (typeof Audio === 'undefined') return null
  if (audioEl) return audioEl

  const el = new Audio()
  el.preload = 'metadata'
  syncAudioVolume(el)

  el.addEventListener('loadedmetadata', () => {
    syncAudioVolume(el)
    listeningPlayerState.duration = Number.isFinite(el.duration) ? el.duration : 0
    listeningPlayerState.audioError = false
  })
  el.addEventListener('timeupdate', () => {
    listeningPlayerState.currentTime = el.currentTime
    if (!listeningPlayerState.duration && Number.isFinite(el.duration)) {
      listeningPlayerState.duration = el.duration
    }
  })
  el.addEventListener('play', () => {
    listeningPlayerState.isPlaying = true
    listeningPlayerState.audioError = false
  })
  el.addEventListener('pause', () => {
    listeningPlayerState.isPlaying = false
    listeningPlayerState.isBuffering = false
  })
  el.addEventListener('waiting', () => {
    listeningPlayerState.isBuffering = true
  })
  el.addEventListener('canplay', () => {
    listeningPlayerState.isBuffering = false
  })
  el.addEventListener('ended', () => {
    listeningPlayerState.isPlaying = false
    listeningPlayerState.isBuffering = false
    listeningPlayerState.currentTime = 0
  })
  el.addEventListener('error', () => {
    if (!listeningPlayerState.url) return
    listeningPlayerState.isPlaying = false
    listeningPlayerState.isBuffering = false
    listeningPlayerState.audioError = true
  })

  audioEl = el
  bindExternalMediaGuard()
  return el
}

export function syncListeningTrack(nextUrl: string | null) {
  if (nextUrl === listeningPlayerState.url) return

  listeningPlayerState.url = nextUrl
  listeningPlayerState.isPlaying = false
  listeningPlayerState.isBuffering = false
  listeningPlayerState.audioError = false
  listeningPlayerState.currentTime = 0
  listeningPlayerState.duration = 0

  const el = nextUrl ? ensureAudio() : audioEl
  if (!el) return

  el.pause()
  el.currentTime = 0
  if (nextUrl) {
    el.src = nextUrl
    el.load()
  } else {
    el.removeAttribute('src')
    el.load()
  }
}

export function pauseListening() {
  const el = audioEl
  if (el && !el.paused) {
    el.pause()
  }
  listeningPlayerState.isPlaying = false
  listeningPlayerState.isBuffering = false
}

export async function toggleListeningPlay() {
  if (!listeningPlayerState.url) return
  const el = ensureAudio()
  if (!el) return

  if (el.src !== listeningPlayerState.url && !el.getAttribute('src')) {
    el.src = listeningPlayerState.url
  }

  if (listeningPlayerState.isPlaying) {
    el.pause()
    return
  }

  listeningPlayerState.audioError = false
  syncAudioVolume(el)
  try {
    await el.play()
  } catch (err) {
    if (!(typeof DOMException !== 'undefined' && err instanceof DOMException && err.name === 'AbortError')) {
      listeningPlayerState.audioError = true
      listeningPlayerState.isPlaying = false
      listeningPlayerState.isBuffering = false
    }
  }
}

export function seekListening(seconds: number) {
  const el = audioEl
  if (!el || listeningPlayerState.duration <= 0 || !Number.isFinite(seconds)) return
  const clamped = Math.min(listeningPlayerState.duration, Math.max(0, seconds))
  el.currentTime = clamped
  listeningPlayerState.currentTime = clamped
}

export function setListeningVolume(value: number) {
  if (!Number.isFinite(value)) return
  listeningPlayerState.volume = Math.min(1, Math.max(0, value))
  listeningPlayerState.muted = listeningPlayerState.volume === 0
  if (audioEl) syncAudioVolume(audioEl)
  if (typeof localStorage !== 'undefined') {
    try { localStorage.setItem(VOLUME_STORAGE_KEY, String(listeningPlayerState.volume)) } catch { /* ignore */ }
  }
}

export function toggleListeningMute() {
  if (listeningPlayerState.muted || listeningPlayerState.volume === 0) {
    if (listeningPlayerState.volume === 0) listeningPlayerState.volume = 0.6
    listeningPlayerState.muted = false
  } else {
    listeningPlayerState.muted = true
  }
  if (audioEl) syncAudioVolume(audioEl)
}

/* Test helper: reset singleton audio element & state in unit tests */
export function _resetListeningPlayerForTest() {
  if (audioEl) {
    audioEl.pause()
  }
  audioEl = null
  externalListenerBound = false
  listeningPlayerState.url = null
  listeningPlayerState.isPlaying = false
  listeningPlayerState.isBuffering = false
  listeningPlayerState.audioError = false
  listeningPlayerState.currentTime = 0
  listeningPlayerState.duration = 0
  listeningPlayerState.volume = 0.7
  listeningPlayerState.muted = false
}
