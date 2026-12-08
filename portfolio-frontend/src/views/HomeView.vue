<script setup lang="ts">
import { computed, onMounted, onUnmounted, ref, watch } from "vue";
import { useI18n } from "vue-i18n";
import HomeContentEditor from "../components/HomeContentEditor.vue";
import HomeInterestTagsEditor from "../components/HomeInterestTagsEditor.vue";
import HomeWelcome from "../components/HomeWelcome.vue";
import { homeUi } from "../locales/homepage";
import { profileUi } from "../locales/profile";
import { getHomeContent, getRandomQuote, localizeInterestTag, siteLanguage, songLink } from "../services/homepage";
import { refreshUserSession, userSession } from "../services/userSession";
import {
  listeningPlayerState,
  seekListening,
  setListeningVolume,
  syncListeningTrack,
  toggleListeningMute,
  toggleListeningPlay,
} from "../services/listeningPlayer";
import type { EditorSection, HomeContent, Quote } from "../services/homepage";

const { t, locale } = useI18n();
const currentLang = computed(() => siteLanguage(locale.value));
const copy = computed(() => homeUi[currentLang.value]);
const profileCopy = computed(() => profileUi[currentLang.value]);
const isAdmin = computed(() => userSession.role === "ROLE_ADMIN" || localStorage.getItem("user_role") === "ROLE_ADMIN");
const isSignedIn = computed(() => Boolean(localStorage.getItem("token") && userSession.username));
const playerInitial = computed(() => (userSession.username || "?").charAt(0).toUpperCase());
const editor = ref<InstanceType<typeof HomeContentEditor> | null>(null);
const interestEditor = ref<InstanceType<typeof HomeInterestTagsEditor> | null>(null);
const content = ref<HomeContent>({ translations: {}, listening: null, interestTags: [] });
const quote = ref<Quote | null>(null);
const loadFailed = ref(false);
const translated = computed(() => content.value.translations[currentLang.value] ?? {
  greeting: '', intro: '',
  desc1: t('home.desc1'), desc2: t('home.desc2'),
  contactPublic: t('home.contactPublic'), contactProf: t('home.contactProf'),
  welcomeTitle: '', welcomeSubtitle: '',
});
const heroGreeting = computed(() => translated.value.greeting?.trim() || t('home.greeting'));
const heroIntro = computed(() => translated.value.intro?.trim() || t('home.intro'));
const welcomeTitle = computed(() => translated.value.welcomeTitle?.trim() || heroGreeting.value);
const welcomeSubtitle = computed(() => translated.value.welcomeSubtitle?.trim() || '');
const listeningUrl = computed(() => songLink(content.value.listening?.url));
const localizedInterests = computed(() =>
  (content.value.interestTags ?? [])
    .map((tag, index) => ({
      id: tag.id,
      index: String(index + 1).padStart(2, '0'),
      ...localizeInterestTag(tag, currentLang.value),
    }))
    .filter(item => Boolean(item.label))
);
const activeInterestId = ref<number | null>(null);
const interestCardAlign = ref<'left' | 'right'>('left');
const interestsRegionRef = ref<HTMLElement | null>(null);
let interestCloseTimer: ReturnType<typeof setTimeout> | null = null;
let quoteRequest = 0;

function clearInterestCloseTimer() {
  if (interestCloseTimer !== null) {
    clearTimeout(interestCloseTimer);
    interestCloseTimer = null;
  }
}

function openInterest(id: number, anchorEl?: HTMLElement | null) {
  clearInterestCloseTimer();
  if (anchorEl && typeof window !== 'undefined') {
    const rect = anchorEl.getBoundingClientRect();
    interestCardAlign.value = rect.left + 356 > window.innerWidth - 20 ? 'right' : 'left';
  } else {
    interestCardAlign.value = 'left';
  }
  activeInterestId.value = id;
}

function handleInterestPointerEnter(id: number, event: PointerEvent) {
  if (event.pointerType === 'touch') return;
  openInterest(id, event.currentTarget as HTMLElement | null);
}

function handleInterestPointerLeave(id: number, event: PointerEvent) {
  if (event.pointerType === 'touch') return;
  clearInterestCloseTimer();
  interestCloseTimer = setTimeout(() => {
    if (activeInterestId.value === id) activeInterestId.value = null;
  }, 115);
}

function handleInterestClick(id: number, event: MouseEvent) {
  if (activeInterestId.value === id) {
    activeInterestId.value = null;
    return;
  }
  openInterest(id, event.currentTarget as HTMLElement | null);
}

function handleInterestFocus(id: number, event: FocusEvent) {
  openInterest(id, event.currentTarget as HTMLElement | null);
}

function handleInterestBlur(id: number, event: FocusEvent) {
  const nextTarget = event.relatedTarget as Node | null;
  if (nextTarget && interestsRegionRef.value?.contains(nextTarget)) return;
  if (activeInterestId.value === id) activeInterestId.value = null;
}

function handleDocumentPointerDown(event: PointerEvent) {
  if (activeInterestId.value === null) return;
  if (interestsRegionRef.value && !interestsRegionRef.value.contains(event.target as Node)) {
    activeInterestId.value = null;
  }
}

function handleDocumentKeyDown(event: KeyboardEvent) {
  if (event.key === 'Escape' && activeInterestId.value !== null) {
    activeInterestId.value = null;
  }
}

/* Global Inline COS Audio Player bindings */
const isPlaying = computed(() => listeningPlayerState.isPlaying);
const isBuffering = computed(() => listeningPlayerState.isBuffering);
const audioError = computed(() => listeningPlayerState.audioError);
const currentTime = computed(() => listeningPlayerState.currentTime);
const duration = computed(() => listeningPlayerState.duration);
const effectiveVolume = computed(() => (listeningPlayerState.muted ? 0 : listeningPlayerState.volume));
const progressPercent = computed(() => (
  duration.value > 0 ? Math.min(100, Math.max(0, (currentTime.value / duration.value) * 100)) : 0
));
const volumePercent = computed(() => Math.round(effectiveVolume.value * 100));

function formatClock(seconds: number): string {
  if (!Number.isFinite(seconds) || seconds < 0) return '0:00';
  const total = Math.floor(seconds);
  const mins = Math.floor(total / 60);
  const secs = total % 60;
  return `${mins}:${String(secs).padStart(2, '0')}`;
}

function togglePlay() {
  if (listeningUrl.value) syncListeningTrack(listeningUrl.value);
  void toggleListeningPlay();
}

function onSeekInput(event: Event) {
  seekListening(Number((event.target as HTMLInputElement).value));
}

function onVolumeInput(event: Event) {
  setListeningVolume(Number((event.target as HTMLInputElement).value));
}

function toggleMute() {
  toggleListeningMute();
}

async function loadContent() {
  try {
    content.value = await getHomeContent();
    loadFailed.value = false;
    syncListeningTrack(songLink(content.value.listening?.url));
  } catch {
    loadFailed.value = true;
  }
}

async function loadQuote() {
  const request = ++quoteRequest;
  quote.value = null;
  try {
    const selected = await getRandomQuote(siteLanguage(locale.value));
    if (request === quoteRequest) quote.value = selected;
  } catch { /* Optional content stays hidden when unavailable. */ }
}

function openEditor(section: EditorSection) { void editor.value?.open(section); }
function openInterestEditor() { void interestEditor.value?.open(); }

async function onContentUpdated(section: EditorSection) {
  if (section === 'quotes') await loadQuote();
  else await loadContent();
}

watch(locale, () => { void loadQuote(); }, { immediate: true });
onMounted(() => {
  void loadContent();
  void refreshUserSession();
  document.addEventListener('pointerdown', handleDocumentPointerDown);
  document.addEventListener('keydown', handleDocumentKeyDown);
});
onUnmounted(() => {
  clearInterestCloseTimer();
  document.removeEventListener('pointerdown', handleDocumentPointerDown);
  document.removeEventListener('keydown', handleDocumentKeyDown);
});
</script>

<template>
  <div class="home-scene">
    <HomeWelcome :greeting="welcomeTitle" :subtitle="welcomeSubtitle" :skip-label="copy.skipIntro" />

    <!-- Composed Deep-Blue P3R Underwater Atmosphere & Graphic Depth -->
    <div class="home-backdrop" aria-hidden="true">
      <div class="home-sunbeams">
        <span class="home-beam home-beam--a"></span>
        <span class="home-beam home-beam--b"></span>
        <span class="home-beam home-beam--c"></span>
      </div>
      <div class="home-shards">
        <span class="home-shard home-shard--1"></span>
        <span class="home-shard home-shard--2"></span>
        <span class="home-shard home-shard--3"></span>
        <span class="home-shard home-shard--4"></span>
        <span class="home-shard home-shard--5"></span>
        <span class="home-shard home-shard--6"></span>
      </div>
      <div class="home-diagonal-plane"></div>
      <div class="home-watermark">SHIMIZU KAEDE</div>
    </div>

    <!-- Top HUD Band: Left Player HUD + Center Interest Tags Strip (safely clear of Top-Right Calendar HUD) -->
    <div class="home-top-hud-row">
      <router-link
        :to="isSignedIn ? '/profile' : '/login'"
        class="home-player-hud"
        :class="{ 'is-guest': !isSignedIn, 'is-admin': isSignedIn && isAdmin }"
        :aria-label="isSignedIn ? `${userSession.username} · ${profileCopy.title}` : profileCopy.hudLogin"
      >
        <span class="player-hud-avatar" aria-hidden="true">
          <img v-if="isSignedIn && userSession.avatarUrl" :src="userSession.avatarUrl" alt="" />
          <span v-else-if="isSignedIn" class="player-hud-initial">{{ playerInitial }}</span>
          <svg v-else viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round">
            <circle cx="12" cy="8.5" r="3.6" />
            <path d="M5.5 20v-1.2a6.5 6.5 0 0 1 13 0V20" />
          </svg>
        </span>
        <span class="player-hud-plate">
          <span class="player-hud-meta">
            <span class="player-hud-dot" aria-hidden="true"></span>
            <span>{{ isSignedIn ? (isAdmin ? `${profileCopy.hudAdmin} // ONLINE` : `${profileCopy.hudMember} // ONLINE`) : `${profileCopy.hudGuest} // ACCESS` }}</span>
          </span>
          <span class="player-hud-main">
            <strong class="player-hud-name">{{ isSignedIn ? userSession.username : profileCopy.hudLogin }}</strong>
            <span class="player-hud-cue" aria-hidden="true">{{ isSignedIn ? `${profileCopy.hudStatus} ›` : '↗' }}</span>
          </span>
        </span>
      </router-link>

      <div
        v-if="localizedInterests.length"
        ref="interestsRegionRef"
        class="home-interests"
        role="region"
        :aria-label="copy.interestsRegion"
      >
        <div
          v-for="item in localizedInterests"
          :key="item.id"
          class="interest-tag-item"
          @pointerenter="handleInterestPointerEnter(item.id, $event)"
          @pointerleave="handleInterestPointerLeave(item.id, $event)"
        >
          <button
            type="button"
            class="interest-tag-pill"
            :class="{ 'is-active': activeInterestId === item.id }"
            :aria-expanded="activeInterestId === item.id"
            :aria-controls="`interest-card-${item.id}`"
            @click="handleInterestClick(item.id, $event)"
            @focus="handleInterestFocus(item.id, $event)"
            @blur="handleInterestBlur(item.id, $event)"
          >
            <span>{{ item.label }}</span>
          </button>

          <Transition name="p3-interest-pop">
            <div
              v-if="activeInterestId === item.id"
              :id="`interest-card-${item.id}`"
              class="interest-detail-card"
              :class="{ 'interest-detail-card--right': interestCardAlign === 'right' }"
              role="region"
              :aria-label="item.label"
              @pointerenter="clearInterestCloseTimer"
            >
              <div class="interest-detail-head">
                <span class="interest-detail-code">INTEREST // {{ item.index }}</span>
                <strong class="interest-detail-title">{{ item.label }}</strong>
              </div>
              <div class="interest-detail-rule" aria-hidden="true"></div>
              <p class="interest-detail-copy" :class="{ 'is-empty': !item.description }">
                {{ item.description || copy.interestNoDesc }}
              </p>
            </div>
          </Transition>
        </div>
      </div>
    </div>

    <div class="home-page">
      <section class="home-hero" aria-labelledby="home-title">
        <div class="home-introduction">
          <p class="home-eyebrow">
            <span class="home-eyebrow-tag">SHIMIZU KAEDE</span>
            <span class="home-eyebrow-rule" aria-hidden="true"></span>
          </p>
          <h1 id="home-title">{{ heroGreeting }}</h1>
          <p class="home-intro">{{ heroIntro }}</p>

          <div class="home-description">
            <p v-if="translated.desc1">{{ translated.desc1 }}</p>
            <p v-if="translated.desc2">{{ translated.desc2 }}</p>
          </div>
        </div>

        <figure class="home-identity">
          <div class="home-logo-stage">
            <span class="logo-bracket logo-bracket--tl" aria-hidden="true"></span>
            <span class="logo-bracket logo-bracket--br" aria-hidden="true"></span>
            <span class="logo-axis" aria-hidden="true"></span>
            <img
              src="/logo.png"
              alt="Kaede"
              class="home-logo"
              width="2048"
              height="1205"
              fetchpriority="high"
            />
            <figcaption>{{ t('home.logoCredit') }}</figcaption>
          </div>
        </figure>

        <div class="home-discovery" :class="{ 'home-discovery--with-quote': quote }">
          <blockquote v-if="quote" class="home-quote">
            <span class="home-quote-mark" aria-hidden="true">“</span>
            <p>{{ quote.content }}</p>
            <cite v-if="quote.source">{{ copy.quoteAttribution }} · {{ quote.source }}</cite>
          </blockquote>

          <div class="home-links">
            <router-link to="/career" class="home-cta home-cta--outline">
              <span>{{ t('nav.career') }}</span><span class="home-cta-arrow" aria-hidden="true">↗</span>
            </router-link>
            <router-link to="/articles" class="home-cta home-cta--outline">
              <span>{{ t('nav.articles') }}</span><span class="home-cta-arrow" aria-hidden="true">↗</span>
            </router-link>
            <router-link to="/projects" class="home-cta home-cta--outline">
              <span>{{ t('nav.projects') }}</span><span class="home-cta-arrow" aria-hidden="true">↗</span>
            </router-link>
            <router-link to="/guestbook" class="home-cta home-cta--outline">
              <span>{{ t('nav.guestbook') }}</span><span class="home-cta-arrow" aria-hidden="true">↗</span>
            </router-link>
          </div>
        </div>

        <section v-if="(content.listening && listeningUrl) || isAdmin" class="home-listening" aria-labelledby="listening-heading">
            <div class="home-listening-heading">
              <div class="home-listening-badge">
                <span class="home-eq" :class="{ 'is-playing': isPlaying }" aria-hidden="true"><i></i><i></i><i></i></span>
                <h2 id="listening-heading">{{ copy.listening }}</h2>
              </div>
              <button v-if="isAdmin" type="button" @click="openEditor('listening')">{{ copy.update }}</button>
            </div>

            <div v-if="content.listening && listeningUrl" class="home-player">
              <div class="home-player-top">
                <svg class="home-song-icon" viewBox="0 0 24 24" fill="currentColor" aria-hidden="true" focusable="false">
                  <path d="M12 3v10.55A3.97 3.97 0 0 0 10 13a4 4 0 1 0 4 4V7h4V3h-6Z" />
                </svg>
                <div class="home-song-copy">
                  <strong>{{ content.listening.title }}</strong>
                  <span class="home-song-artist">{{ content.listening.artist }}</span>
                </div>
                <div class="home-player-actions">
                  <div class="home-player-volume" :title="`${copy.volumeLabel} ${volumePercent}%`">
                    <button
                      type="button"
                      class="home-mute-btn"
                      :aria-label="effectiveVolume === 0 ? copy.unmuteSong : copy.muteSong"
                      :title="effectiveVolume === 0 ? copy.unmuteSong : copy.muteSong"
                      @click="toggleMute"
                    >
                      <svg v-if="effectiveVolume === 0" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.9" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">
                        <path d="M11 5 6 9H3v6h3l5 4V5Z" />
                        <path d="m22 9-6 6m0-6 6 6" />
                      </svg>
                      <svg v-else-if="effectiveVolume < 0.5" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.9" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">
                        <path d="M11 5 6 9H3v6h3l5 4V5Z" />
                        <path d="M15.5 8.8a4.8 4.8 0 0 1 0 6.4" />
                      </svg>
                      <svg v-else viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.9" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">
                        <path d="M11 5 6 9H3v6h3l5 4V5Z" />
                        <path d="M15.5 8.8a4.8 4.8 0 0 1 0 6.4" />
                        <path d="M18.6 6a8.6 8.6 0 0 1 0 12" />
                      </svg>
                    </button>
                    <input
                      type="range"
                      class="home-range home-range--volume"
                      min="0"
                      max="1"
                      step="0.01"
                      :value="effectiveVolume"
                      :aria-label="copy.volumeLabel"
                      :style="{ '--pct': `${volumePercent}%` }"
                      @input="onVolumeInput"
                    />
                  </div>
                  <button
                    type="button"
                    class="home-play-btn"
                    :class="{ 'is-playing': isPlaying, 'is-buffering': isBuffering }"
                    :aria-label="isPlaying ? copy.pauseSong : copy.playSong"
                    :title="isPlaying ? copy.pauseSong : copy.playSong"
                    @click="togglePlay"
                  >
                    <svg v-if="isPlaying" viewBox="0 0 24 24" fill="currentColor" aria-hidden="true">
                      <rect x="6" y="4.5" width="4.2" height="15" rx="0.8" />
                      <rect x="13.8" y="4.5" width="4.2" height="15" rx="0.8" />
                    </svg>
                    <svg v-else viewBox="0 0 24 24" fill="currentColor" aria-hidden="true">
                      <path d="M7.5 4.8 19.5 12 7.5 19.2Z" />
                    </svg>
                  </button>
                </div>
              </div>

              <div class="home-player-seek">
                <span class="home-player-time">{{ formatClock(currentTime) }}</span>
                <input
                  type="range"
                  class="home-range home-range--seek"
                  min="0"
                  :max="duration > 0 ? duration : 100"
                  step="0.1"
                  :value="currentTime"
                  :disabled="duration <= 0"
                  :aria-label="copy.seekSong"
                  :style="{ '--pct': `${progressPercent}%` }"
                  @input="onSeekInput"
                />
                <span class="home-player-time">{{ duration > 0 ? formatClock(duration) : '--:--' }}</span>
              </div>

              <p v-if="audioError" class="home-audio-error" role="alert">{{ copy.audioError }}</p>
            </div>
            <p v-else class="home-listening-empty">{{ copy.noListening }}</p>
        </section>
      </section>

      <section class="home-contact" aria-labelledby="contact-title">
        <div class="home-contact-heading">
          <span class="home-contact-tag" aria-hidden="true">CONTACT</span>
          <h2 id="contact-title">{{ t('about.contactTitle') }}<span aria-hidden="true">↗</span></h2>
        </div>
        <div class="home-contact-copy">
          <p v-if="translated.contactPublic">{{ translated.contactPublic }}</p>
          <p v-if="translated.contactProf" class="home-contact-note">{{ translated.contactProf }}</p>
        </div>
      </section>
    </div>

    <div v-if="isAdmin" class="home-admin-fab">
      <p v-if="loadFailed" class="home-admin-error" role="status">{{ copy.loadFailed }}</p>
      <button
        type="button"
        class="home-admin-circle"
        :aria-label="copy.edit"
        :title="copy.edit"
        :data-tip="copy.edit"
        @click="openEditor('profile')"
      >
        <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.9" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">
          <path d="M12 20h9" />
          <path d="M16.5 3.5a2.12 2.12 0 1 1 3 3L7 19l-4 1 1-4Z" />
        </svg>
      </button>
      <button
        type="button"
        class="home-admin-circle"
        :aria-label="copy.manageInterests"
        :title="copy.manageInterests"
        :data-tip="copy.manageInterests"
        @click="openInterestEditor"
      >
        <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.9" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">
          <path d="M20.59 13.41 13.42 20.58a2 2 0 0 1-2.83 0L2 12V2h10l8.59 8.59a2 2 0 0 1 0 2.82Z" />
          <circle cx="7.5" cy="7.5" r="1.2" fill="currentColor" stroke="none" />
        </svg>
      </button>
      <button
        type="button"
        class="home-admin-circle"
        :aria-label="copy.manageQuotes"
        :title="copy.manageQuotes"
        :data-tip="copy.manageQuotes"
        @click="openEditor('quotes')"
      >
        <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.9" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">
          <path d="M10 11H6a1 1 0 0 1-1-1V7a1 1 0 0 1 1-1h3a1 1 0 0 1 1 1v6c0 2.5-1.4 4.2-4 5" />
          <path d="M19 11h-4a1 1 0 0 1-1-1V7a1 1 0 0 1 1-1h3a1 1 0 0 1 1 1v6c0 2.5-1.4 4.2-4 5" />
        </svg>
      </button>
    </div>

    <HomeContentEditor v-if="isAdmin" ref="editor" @updated="onContentUpdated" />
    <HomeInterestTagsEditor v-if="isAdmin" ref="interestEditor" @updated="loadContent" />
  </div>
</template>

<style scoped>
/* =====================================================================
   COMPOSED DEEP-BLUE P3R ATMOSPHERE
   ===================================================================== */
.home-scene {
  position: relative;
  isolation: isolate;
  min-height: calc(100svh - var(--site-topbar-height));
  overflow: hidden;
  background:
    radial-gradient(ellipse 72% 58% at 88% 8%, rgb(31 102 224 / 40%) 0%, rgb(15 47 118 / 22%) 38%, transparent 72%),
    radial-gradient(ellipse 52% 48% at 14% 92%, rgb(18 68 168 / 26%) 0%, transparent 66%),
    linear-gradient(142deg, #061028 0%, #0a1d4b 48%, #071538 100%);
}

.home-backdrop {
  position: absolute;
  inset: 0;
  z-index: -1;
  pointer-events: none;
  overflow: hidden;
}

/* Sunlit underwater diagonal light shafts */
.home-sunbeams {
  position: absolute;
  inset: -12% -8% auto 28%;
  height: 74svh;
  mask-image: linear-gradient(170deg, #000 18%, rgb(0 0 0 / 55%) 55%, transparent 92%);
}

.home-beam {
  position: absolute;
  top: -10%;
  height: 120%;
  transform-origin: top center;
  background: linear-gradient(180deg, rgb(125 236 255 / 22%) 0%, rgb(61 178 255 / 9%) 45%, transparent 100%);
  filter: blur(2px);
}

.home-beam--a {
  right: 14%;
  width: 22%;
  transform: rotate(22deg);
  clip-path: polygon(18% 0, 82% 0, 100% 100%, 0 100%);
}

.home-beam--b {
  right: 34%;
  width: 14%;
  transform: rotate(25deg);
  opacity: 0.72;
  clip-path: polygon(24% 0, 76% 0, 100% 100%, 0 100%);
}

.home-beam--c {
  right: 2%;
  width: 12%;
  transform: rotate(19deg);
  opacity: 0.58;
  clip-path: polygon(20% 0, 88% 0, 100% 100%, 0 100%);
}

/* Multi-scale crisp geometric water refraction shards */
.home-shards {
  position: absolute;
  inset: 0;
}

.home-shard {
  position: absolute;
  animation: p3-shard-drift var(--dur) var(--delay) ease-in-out infinite alternate;
}

.home-shard--1 {
  --dx: 12px; --dy: 16px; --rot: -3deg; --dur: 7.5s; --delay: -2s; --lo: .34; --hi: .62;
  top: 4%; right: 6%; width: 28vw; height: 14vh;
  background: linear-gradient(148deg, rgb(176 247 255 / 72%) 0%, rgb(61 205 255 / 32%) 42%, transparent 86%);
  clip-path: polygon(0 82%, 78% 0, 100% 24%);
}

.home-shard--2 {
  --dx: -14px; --dy: 18px; --rot: 4deg; --dur: 9.2s; --delay: -5s; --lo: .24; --hi: .48;
  top: 17%; right: 16%; width: 22vw; height: 11vh;
  background: linear-gradient(155deg, rgb(142 239 255 / 55%) 10%, rgb(43 136 245 / 26%) 55%, transparent 92%);
  clip-path: polygon(8% 36%, 100% 0, 74% 95%);
}

.home-shard--3 {
  --dx: 10px; --dy: -10px; --rot: -4deg; --dur: 8.4s; --delay: -3.5s; --lo: .28; --hi: .54;
  top: 11%; right: 34%; width: 11vw; height: 7vh;
  background: linear-gradient(140deg, rgb(210 250 255 / 66%) 0%, rgb(75 215 255 / 18%) 75%);
  clip-path: polygon(0 65%, 100% 0, 84% 100%);
}

.home-shard--4 {
  --dx: -10px; --dy: 14px; --rot: 3deg; --dur: 10.6s; --delay: -7s; --lo: .18; --hi: .38;
  top: 34%; right: 2%; width: 20vw; height: 13vh;
  background: linear-gradient(135deg, rgb(92 214 255 / 42%) 5%, rgb(30 98 220 / 26%) 52%, transparent 90%);
  clip-path: polygon(0 100%, 84% 0, 100% 22%);
}

.home-shard--5 {
  --dx: 8px; --dy: 10px; --rot: -5deg; --dur: 6.8s; --delay: -1.5s; --lo: .22; --hi: .48;
  top: 26%; right: 27%; width: 6.5vw; height: 4.5vh;
  background: linear-gradient(145deg, rgb(181 244 255 / 70%) 0%, transparent 90%);
  clip-path: polygon(0 50%, 100% 0, 72% 100%);
}

.home-shard--6 {
  --dx: -8px; --dy: -12px; --rot: 4deg; --dur: 9.8s; --delay: -4.2s; --lo: .14; --hi: .3;
  bottom: 14%; left: 3%; width: 14vw; height: 9vh;
  background: linear-gradient(145deg, rgb(61 229 255 / 32%) 0%, transparent 88%);
  clip-path: polygon(0 100%, 72% 0, 100% 42%);
}

@keyframes p3-shard-drift {
  from { opacity: var(--lo); transform: translate(0, 0) rotate(0deg); }
  to { opacity: var(--hi); transform: translate(var(--dx), var(--dy)) rotate(var(--rot)); }
}

/* Sweeping diagonal cobalt geometric cut along lower right */
.home-diagonal-plane {
  position: absolute;
  right: -6%;
  bottom: -14%;
  width: 68%;
  height: 52%;
  background: linear-gradient(155deg, rgb(14 42 108 / 48%) 0%, rgb(6 17 44 / 72%) 100%);
  clip-path: polygon(22% 0, 100% 18%, 100% 100%, 0 100%);
  border-top: 1px solid rgb(61 229 255 / 18%);
}

/* Giant low-opacity P3R display watermark */
.home-watermark {
  position: absolute;
  right: -2%;
  bottom: 4%;
  font-family: var(--font-display);
  font-size: clamp(6.5rem, 15vw, 14rem);
  font-weight: 900;
  font-style: italic;
  line-height: 0.85;
  letter-spacing: -0.02em;
  color: rgb(168 242 255 / 3.4%);
  transform: rotate(-5.5deg);
  white-space: nowrap;
  user-select: none;
}

/* =====================================================================
   FLOATING TOP HUD BAND: PLAYER HUD (LEFT) + INTEREST TAGS (CENTER)
   ===================================================================== */
.home-top-hud-row {
  position: absolute;
  top: 28px;
  left: clamp(18px, 2.2vw, 34px);
  right: calc(432px + clamp(16px, 2.4vw, 36px));
  z-index: 45;
  display: flex;
  align-items: center;
  gap: clamp(16px, 2.2vw, 32px);
  pointer-events: none;
}

.home-player-hud {
  position: relative;
  z-index: 30;
  display: inline-flex;
  align-items: center;
  flex-shrink: 0;
  pointer-events: auto;
  text-decoration: none;
  color: var(--p3-paper);
  filter: drop-shadow(0 12px 28px rgb(2 8 24 / 56%));
  transition: transform .18s cubic-bezier(.16, 1.25, .3, 1);
}

.home-player-hud:hover {
  transform: translateX(5px);
}

.player-hud-avatar {
  position: relative;
  z-index: 2;
  display: grid;
  place-items: center;
  width: 64px;
  height: 64px;
  flex-shrink: 0;
  overflow: hidden;
  background:
    repeating-linear-gradient(-45deg, rgb(61 229 255 / 11%) 0 6px, transparent 6px 13px),
    linear-gradient(145deg, #1242ad 0%, #071946 100%);
  border: 2.5px solid var(--p3-cyan);
  clip-path: polygon(10px 0, 100% 0, calc(100% - 10px) 100%, 0 100%);
  box-shadow: 0 0 18px rgb(61 229 255 / 34%);
}

.home-player-hud.is-admin .player-hud-avatar {
  border-color: #7bf0ff;
}

.player-hud-avatar img {
  display: block;
  width: 100%;
  height: 100%;
  object-fit: cover;
}

.player-hud-initial {
  font-family: var(--font-display);
  font-size: 2.05rem;
  font-weight: 900;
  font-style: italic;
  color: var(--p3-paper);
  line-height: 1;
}

.player-hud-avatar svg {
  width: 28px;
  height: 28px;
  color: var(--p3-cyan);
}

.player-hud-plate {
  display: flex;
  flex-direction: column;
  justify-content: center;
  gap: 5px;
  min-width: 242px;
  max-width: 318px;
  min-height: 60px;
  margin-left: -12px;
  padding: 9px 22px 9px 26px;
  background: linear-gradient(108deg, rgb(6 19 52 / 92%) 0%, rgb(10 30 78 / 86%) 100%);
  border: 1px solid rgb(92 201 255 / 42%);
  border-left: 0;
  clip-path: polygon(10px 0, 100% 0, calc(100% - 12px) 100%, 0 100%);
  transition: background .16s ease, border-color .16s ease;
}

.home-player-hud:hover .player-hud-plate {
  background: linear-gradient(108deg, #f7fbff 0%, #dff4ff 100%);
  border-color: var(--p3-cyan);
}

.player-hud-meta {
  display: inline-flex;
  align-items: center;
  gap: 7px;
  font-family: var(--font-display);
  font-size: 0.78rem;
  font-weight: 800;
  letter-spacing: 0.14em;
  color: var(--p3-cyan);
  line-height: 1;
}

.home-player-hud:hover .player-hud-meta {
  color: #1045b5;
}

.player-hud-dot {
  width: 7px;
  height: 7px;
  border-radius: 50%;
  background: var(--p3-cyan);
  box-shadow: 0 0 8px var(--p3-cyan);
  animation: p3-hud-pulse 2.4s ease-in-out infinite;
}

.home-player-hud.is-guest .player-hud-dot {
  background: #8cc2f2;
  box-shadow: none;
  animation: none;
}

.home-player-hud.is-admin .player-hud-dot {
  background: var(--p3-vermilion);
  box-shadow: 0 0 8px rgb(242 38 19 / 85%);
}

.player-hud-main {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  gap: 14px;
  min-width: 0;
}

.player-hud-name {
  font-size: 1.16rem;
  font-weight: 800;
  color: var(--p3-paper);
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
  line-height: 1.22;
}

.home-player-hud:hover .player-hud-name {
  color: var(--p3-ink);
}

.player-hud-cue {
  flex-shrink: 0;
  font-family: var(--font-display);
  font-size: 0.86rem;
  font-weight: 900;
  letter-spacing: 0.1em;
  color: #9beeff;
}

.home-player-hud:hover .player-hud-cue {
  color: var(--p3-vermilion);
}

@keyframes p3-hud-pulse {
  0%, 100% { opacity: 1; transform: scale(1); }
  50% { opacity: 0.45; transform: scale(0.84); }
}

/* =====================================================================
   TOP-CENTER P3R INTEREST TAGS + HOVER INVERSION + DROPDOWN DETAIL CARD
   ===================================================================== */
.home-interests {
  flex: 1 1 auto;
  min-width: 0;
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 10px 12px;
  pointer-events: auto;
}

.interest-tag-item {
  position: relative;
  display: inline-flex;
}

.interest-tag-pill {
  position: relative;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  min-height: 36px;
  padding: 6px 18px;
  border: 0;
  background: var(--p3-paper);
  color: #0b2c78;
  font-size: 0.85rem;
  font-weight: 800;
  letter-spacing: 0.04em;
  line-height: 1.2;
  white-space: nowrap;
  clip-path: polygon(6px 0, 100% 0, calc(100% - 6px) 100%, 0 100%);
  box-shadow: inset 0 -3px 0 var(--p3-cyan);
  filter: drop-shadow(0 6px 16px rgb(2 8 24 / 44%));
  transition:
    background-color .16s ease,
    color .16s ease,
    box-shadow .16s ease,
    filter .16s ease,
    transform .16s cubic-bezier(.16, 1.25, .3, 1);
}

.interest-tag-pill:hover,
.interest-tag-pill.is-active {
  background: linear-gradient(135deg, #103a96 0%, #071c4f 100%);
  color: var(--p3-paper);
  box-shadow:
    inset 0 0 0 1.5px var(--p3-cyan),
    inset 0 -3px 0 var(--p3-cyan);
  filter: drop-shadow(0 8px 22px rgb(61 229 255 / 26%));
  transform: translateY(-2px);
}

.interest-detail-card {
  position: absolute;
  top: calc(100% + 10px);
  left: 0;
  z-index: 60;
  width: min(340px, calc(100vw - 40px));
  padding: 15px 19px 17px;
  background: linear-gradient(158deg, rgb(6 18 46 / 95%) 0%, rgb(5 15 38 / 92%) 100%);
  backdrop-filter: blur(12px);
  border: 1px solid rgb(92 201 255 / 34%);
  border-inline-start: 4px solid var(--p3-cyan);
  border-bottom: 3px solid var(--p3-cyan);
  color: #eef6ff;
  clip-path: polygon(0 0, calc(100% - 14px) 0, 100% 14px, 100% 100%, 0 100%);
  box-shadow:
    0 20px 44px rgb(2 8 24 / 72%),
    0 0 22px rgb(61 229 255 / 14%);
  transform-origin: top left;
}

.interest-detail-card--right {
  left: auto;
  right: 0;
  transform-origin: top right;
}

/* Invisible hover bridge between tag pill and expanded detail card */
.interest-detail-card::before {
  content: "";
  position: absolute;
  top: -14px;
  left: -4px;
  right: 0;
  height: 14px;
}

.interest-detail-head {
  display: flex;
  flex-direction: column;
  gap: 2px;
}

.interest-detail-code {
  font-family: var(--font-display);
  font-size: 0.74rem;
  font-weight: 800;
  font-style: italic;
  letter-spacing: 0.16em;
  color: var(--p3-cyan);
  line-height: 1.1;
}

.interest-detail-title {
  font-size: 0.98rem;
  font-weight: 800;
  color: var(--p3-paper);
  line-height: 1.35;
  overflow-wrap: anywhere;
}

.interest-detail-rule {
  height: 1px;
  margin: 10px 0 11px;
  background: linear-gradient(90deg, var(--p3-cyan), rgb(92 201 255 / 14%));
}

.interest-detail-copy {
  margin: 0;
  font-size: 0.87rem;
  line-height: 1.82;
  color: #e6f3ff;
  white-space: pre-wrap;
  overflow-wrap: anywhere;
}

.interest-detail-copy.is-empty {
  color: #9ec0e8;
  font-style: italic;
}

.p3-interest-pop-enter-active,
.p3-interest-pop-leave-active {
  transition: opacity .16s ease, transform .18s cubic-bezier(.16, 1.2, .3, 1);
}

.p3-interest-pop-enter-from,
.p3-interest-pop-leave-to {
  opacity: 0;
  transform: translateY(-6px) scaleY(0.96);
}

@media (max-width: 1240px) {
  .home-top-hud-row {
    position: static;
    width: min(1340px, calc(100% - clamp(40px, 5.2vw, 92px)));
    margin: 0 auto;
    padding-top: 108px;
    display: block;
    pointer-events: auto;
  }
  .home-player-hud {
    position: absolute;
    top: 24px;
    left: clamp(18px, 2.2vw, 34px);
  }
}

@media (max-width: 980px) {
  .home-player-hud {
    top: 12px;
    left: 16px;
  }
  .player-hud-avatar {
    width: 46px;
    height: 46px;
  }
  .player-hud-initial {
    font-size: 1.5rem;
  }
  .player-hud-plate {
    min-width: 164px;
    min-height: 44px;
    padding: 6px 14px 6px 18px;
  }
  .player-hud-name {
    font-size: 0.96rem;
  }
}

/* =====================================================================
   HERO LAYOUT & TYPOGRAPHY
   ===================================================================== */
.home-page {
  position: relative;
  display: flex;
  flex-direction: column;
  justify-content: center;
  min-height: calc(100svh - var(--site-topbar-height));
  width: min(1340px, calc(100% - clamp(40px, 5.2vw, 92px)));
  margin: 0 auto;
  padding: calc(96px + clamp(8px, 1.4svh, 20px)) 0 clamp(14px, 2.2svh, 28px);
}

/* Bottom-right compact circular admin quick-actions */
.home-admin-fab {
  position: fixed;
  right: 22px;
  bottom: 22px;
  z-index: 40;
  display: flex;
  flex-direction: column;
  align-items: flex-end;
  gap: 10px;
}

.home-admin-circle {
  position: relative;
  display: grid;
  place-items: center;
  width: 38px;
  height: 38px;
  padding: 0;
  border-radius: 50%;
  border: 1px solid rgb(92 201 255 / 44%);
  background: rgb(7 20 52 / 86%);
  backdrop-filter: blur(8px);
  color: var(--p3-cyan);
  box-shadow: 0 8px 22px rgb(2 8 24 / 52%);
  transition: background-color .14s ease, color .14s ease, border-color .14s ease, transform .14s cubic-bezier(.16, 1.25, .3, 1);
}

.home-admin-circle svg {
  width: 17px;
  height: 17px;
}

.home-admin-circle:hover {
  background: var(--p3-cyan);
  border-color: var(--p3-cyan);
  color: var(--p3-ink);
  transform: translateY(-2px);
}

.home-admin-circle::before {
  content: attr(data-tip);
  position: absolute;
  right: calc(100% + 10px);
  top: 50%;
  transform: translateY(-50%) translateX(4px);
  padding: 4px 10px;
  background: #071538;
  border: 1px solid rgb(92 201 255 / 45%);
  color: var(--p3-paper);
  font-size: 0.72rem;
  font-weight: 600;
  white-space: nowrap;
  pointer-events: none;
  opacity: 0;
  clip-path: polygon(5px 0, 100% 0, calc(100% - 5px) 100%, 0 100%);
  transition: opacity .14s ease, transform .14s ease;
}

.home-admin-circle:hover::before,
.home-admin-circle:focus-visible::before {
  opacity: 1;
  transform: translateY(-50%) translateX(0);
}

.home-admin-error {
  margin: 0;
  padding: 4px 10px;
  background: rgb(42 10 20 / 88%);
  border: 1px solid rgb(255 120 140 / 45%);
  font-size: .74rem;
  color: #ffd1d9;
}

.home-hero {
  display: grid;
  grid-template-columns: minmax(0, 1.06fr) minmax(0, 1.04fr);
  grid-template-areas:
    "intro identity"
    "discovery listening";
  row-gap: clamp(24px, 4.8svh, 52px);
  column-gap: clamp(28px, 4vw, 68px);
  align-items: center;
  padding: 0 0 clamp(24px, 4.8svh, 52px);
  animation: p3-hero-in .42s cubic-bezier(.16, 1, .3, 1) both;
}

@keyframes p3-hero-in {
  from { opacity: 0; transform: translateY(14px); }
  to { opacity: 1; transform: translateY(0); }
}

.home-introduction {
  grid-area: intro;
  min-width: 0;
}

.home-eyebrow {
  display: flex;
  align-items: center;
  gap: 12px;
  margin: 0 0 16px;
}

.home-eyebrow-tag {
  display: inline-block;
  padding: 3px 12px 3px 10px;
  background: var(--p3-cyan);
  color: var(--p3-ink);
  font-family: var(--font-display);
  font-size: 0.96rem;
  font-weight: 900;
  font-style: italic;
  letter-spacing: 0.14em;
  clip-path: polygon(0 0, 100% 0, calc(100% - 8px) 100%, 0 100%);
}

.home-eyebrow-rule {
  width: 54px;
  height: 2px;
  background: linear-gradient(90deg, rgb(61 229 255 / 75%), transparent);
}

h1 {
  margin: 0;
  color: var(--p3-paper);
  font-size: clamp(2.35rem, 4.15vw, 4.65rem);
  font-weight: 800;
  letter-spacing: -0.055em;
  line-height: 1.16;
  white-space: pre-line;
  overflow-wrap: anywhere;
  text-shadow: 0 6px 26px rgb(4 12 34 / 55%);
}

.home-intro {
  margin: 16px 0 24px;
  color: var(--p3-ice);
  font-size: clamp(.96rem, 1.18vw, 1.18rem);
  font-weight: 500;
  line-height: 1.75;
}

.home-description {
  max-width: 34rem;
  font-size: .95rem;
  line-height: 2;
  color: #e2efff;
}

.home-description p {
  margin: 0 0 8px;
  white-space: pre-wrap;
  overflow-wrap: anywhere;
}

.home-description p:last-child {
  margin-bottom: 0;
}

.home-discovery {
  grid-area: discovery;
  min-width: 0;
  align-self: center;
}

.home-discovery--with-quote {
  align-self: stretch;
  display: flex;
  flex-direction: column;
  justify-content: space-between;
}

/* P3R Dialogue-Inspired Quote Panel */
.home-quote {
  position: relative;
  margin: 0 0 18px;
  padding: 14px 20px 14px 36px;
  max-width: 34rem;
  background: linear-gradient(95deg, rgb(7 22 58 / 82%) 0%, rgb(10 31 78 / 45%) 100%);
  border: 1px solid rgb(92 201 255 / 20%);
  border-inline-start: 4px solid var(--p3-cyan);
  clip-path: polygon(0 0, 100% 0, calc(100% - 12px) 100%, 0 100%);
}

.home-quote-mark {
  position: absolute;
  left: 11px;
  top: 5px;
  color: var(--p3-cyan);
  font: 900 italic 2.1rem/1 var(--font-display);
}

.home-quote p {
  margin: 0;
  color: #f2f8ff;
  font-size: .91rem;
  line-height: 1.85;
  white-space: pre-wrap;
  overflow-wrap: anywhere;
}

.home-quote cite {
  display: block;
  margin-top: 8px;
  font-size: .76rem;
  font-style: normal;
  letter-spacing: 0.04em;
  color: #9ed2ff;
}

/* P3R Slanted Parallelogram Action Buttons */
.home-links {
  display: flex;
  flex-wrap: wrap;
  gap: 10px 12px;
}

.home-cta {
  position: relative;
  display: inline-flex;
  align-items: center;
  gap: 12px;
  min-height: 44px;
  padding: 8px 18px;
  font-size: .9rem;
  font-weight: 700;
  letter-spacing: 0.04em;
  text-decoration: none;
  clip-path: polygon(10px 0, 100% 0, calc(100% - 10px) 100%, 0 100%);
  transition: background-color .14s ease, color .14s ease, transform .14s cubic-bezier(.16, 1.25, .3, 1);
}

.home-cta--outline {
  color: #f4faff;
  background: rgb(11 33 84 / 72%);
  box-shadow: inset 0 0 0 1.5px rgb(92 201 255 / 62%);
}

.home-cta--solid {
  color: var(--p3-ink);
  background: var(--p3-paper);
}

.home-cta:hover {
  background: var(--p3-cyan);
  color: var(--p3-ink);
  box-shadow: none;
  transform: translateY(-2px);
}

.home-cta-arrow {
  font-weight: 800;
  transition: transform .14s ease;
}

.home-cta:hover .home-cta-arrow {
  transform: translate(3px, -2px);
}

/* =====================================================================
   HERO RIGHT COLUMN: HAND-DRAWN LOGO STAGE + P3R AUDIO TRACK HUD
   ===================================================================== */
.home-identity {
  grid-area: identity;
  min-width: 0;
  margin: 0;
  align-self: center;
}

.home-logo-stage {
  position: relative;
  display: grid;
  place-items: center;
  min-height: clamp(185px, 21vw, 315px);
  padding: 14px 6% 36px;
  background: radial-gradient(ellipse 68% 62% at 50% 50%, rgb(46 150 255 / 16%) 0%, transparent 72%);
}

/* Subtle P3R optical viewfinder framing behind the untouched hand-drawn logo */
.logo-bracket {
  position: absolute;
  width: 24px;
  height: 24px;
  pointer-events: none;
  opacity: 0.52;
}

.logo-bracket--tl {
  top: 8px;
  left: 6px;
  border-top: 2px solid var(--p3-cyan);
  border-left: 2px solid var(--p3-cyan);
}

.logo-bracket--br {
  right: 6px;
  bottom: 8px;
  border-right: 2px solid var(--p3-cyan);
  border-bottom: 2px solid var(--p3-cyan);
}

.logo-axis {
  position: absolute;
  inset: auto 10% 22% 10%;
  height: 1px;
  background: linear-gradient(90deg, transparent, rgb(92 201 255 / 26%), transparent);
  transform: rotate(-8deg);
  pointer-events: none;
}

.home-logo {
  position: relative;
  z-index: 1;
  display: block;
  width: min(100%, 480px);
  height: auto;
  object-fit: contain;
  filter: drop-shadow(0 8px 26px rgb(4 15 44 / 52%));
}

.home-identity figcaption {
  position: absolute;
  right: 18px;
  bottom: 14px;
  z-index: 2;
  margin: 0;
  color: #c2defa;
  font-size: .77rem;
  line-height: 1.8;
  text-align: right;
  overflow-wrap: anywhere;
}

/* P3R Now Playing / Inline COS Audio Player Card */
.home-listening {
  --site-focus: var(--p3-royal);
  grid-area: listening;
  align-self: center;
  position: relative;
  width: 100%;
  max-width: 540px;
  margin: 0 0 0 auto;
  padding: 18px 22px 20px;
  color: var(--p3-ink);
  background: var(--p3-paper);
  border-inline-start: 4px solid var(--p3-cyan);
  clip-path: polygon(0 0, calc(100% - 16px) 0, 100% 16px, 100% 100%, 0 100%);
  box-shadow: 0 16px 36px rgb(2 8 26 / 44%);
}

.home-listening-heading {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
}

.home-listening-badge {
  display: inline-flex;
  align-items: center;
  gap: 8px;
  padding: 3px 11px 3px 9px;
  background: #08183b;
  color: var(--p3-ice);
  clip-path: polygon(0 0, 100% 0, calc(100% - 6px) 100%, 0 100%);
}

.home-eq {
  display: inline-flex;
  align-items: flex-end;
  gap: 2px;
  height: 11px;
}

.home-eq i {
  display: block;
  width: 2.5px;
  background: var(--p3-cyan);
  transform-origin: bottom;
  animation-name: p3-eq-idle;
  animation-duration: 1.55s;
  animation-timing-function: ease-in-out;
  animation-iteration-count: infinite;
  animation-direction: alternate;
}

.home-eq.is-playing i {
  animation-name: p3-eq-play;
  animation-duration: 0.56s;
}

.home-eq i:nth-child(1) { height: 7px; animation-delay: 0s; }
.home-eq i:nth-child(2) { height: 11px; animation-delay: -0.32s; }
.home-eq i:nth-child(3) { height: 9px; animation-delay: -0.64s; }

@keyframes p3-eq-idle {
  from { transform: scaleY(0.38); }
  to { transform: scaleY(0.76); }
}

@keyframes p3-eq-play {
  from { transform: scaleY(0.24); }
  to { transform: scaleY(1); }
}

.home-listening h2 {
  margin: 0;
  color: var(--p3-ice);
  font-size: .74rem;
  font-weight: 700;
  letter-spacing: 0.08em;
}

.home-listening-heading button {
  background: transparent;
  color: #133b85;
  border: 0;
  border-bottom: 1px solid #8fb1dc;
  padding: 3px 0;
  font-size: .76rem;
  font-weight: 600;
}

.home-listening-heading button:hover {
  color: var(--p3-vermilion);
  border-bottom-color: currentColor;
}

.home-player {
  margin-top: 14px;
}

.home-player-top {
  display: grid;
  grid-template-columns: 22px minmax(0, 1fr) auto;
  align-items: center;
  gap: 12px;
}

.home-player-actions {
  display: inline-flex;
  align-items: center;
  gap: 12px;
  flex-shrink: 0;
}

.home-song-icon {
  width: 20px;
  height: 20px;
  color: #123c8a;
  align-self: start;
  margin-top: 3px;
}

.home-song-copy {
  min-width: 0;
}

.home-song-copy strong {
  display: block;
  color: var(--p3-ink);
  font-size: 1.02rem;
  font-weight: 800;
  line-height: 1.45;
  overflow-wrap: anywhere;
}

.home-song-artist {
  display: block;
  margin-top: 2px;
  color: #415875;
  line-height: 1.5;
  font-size: .8rem;
  overflow-wrap: anywhere;
}

.home-play-btn {
  display: inline-grid;
  place-items: center;
  width: 46px;
  height: 38px;
  padding: 0;
  border: 0;
  background: #08183b;
  color: var(--p3-cyan);
  clip-path: polygon(7px 0, 100% 0, calc(100% - 7px) 100%, 0 100%);
  transition: background-color .14s ease, color .14s ease, transform .14s cubic-bezier(.16, 1.25, .3, 1);
}

.home-play-btn svg {
  width: 18px;
  height: 18px;
}

.home-play-btn:hover {
  background: var(--p3-cyan);
  color: var(--p3-ink);
  transform: translateY(-1px);
}

.home-play-btn.is-playing {
  background: var(--p3-vermilion);
  color: #ffffff;
}

.home-play-btn.is-playing:hover {
  background: #08183b;
  color: var(--p3-cyan);
}

.home-play-btn.is-buffering {
  opacity: 0.72;
}

/* Progress Seek Row */
.home-player-seek {
  display: grid;
  grid-template-columns: auto minmax(0, 1fr) auto;
  align-items: center;
  gap: 10px;
  margin-top: 15px;
  padding-top: 13px;
  border-top: 1px solid #d7e6f8;
}

.home-player-time {
  font-family: var(--font-display);
  font-size: 0.86rem;
  font-weight: 800;
  font-variant-numeric: tabular-nums;
  letter-spacing: 0.04em;
  color: #163a78;
  min-width: 34px;
}

.home-player-time:last-child {
  text-align: right;
  color: #546f91;
}

/* Compact Inline Volume Control (beside Play/Pause) */
.home-player-volume {
  display: inline-flex;
  align-items: center;
  gap: 6px;
}

.home-mute-btn {
  display: inline-grid;
  place-items: center;
  width: 24px;
  height: 24px;
  padding: 0;
  border: 0;
  background: transparent;
  color: #163a78;
  transition: color .14s ease;
}

.home-mute-btn:hover {
  color: var(--p3-vermilion);
}

.home-mute-btn svg {
  width: 18px;
  height: 18px;
}

/* Custom P3R Sliders */
.home-range {
  -webkit-appearance: none;
  appearance: none;
  width: 100%;
  height: 6px;
  margin: 0;
  border-radius: 0;
  cursor: pointer;
  background: linear-gradient(
    90deg,
    #1144b5 0%,
    var(--p3-cyan) var(--pct, 0%),
    #d2e3f6 var(--pct, 0%),
    #d2e3f6 100%
  );
}

.home-range--volume {
  width: 78px;
  height: 5px;
}

.home-range:disabled {
  cursor: default;
  opacity: 0.55;
}

.home-range::-webkit-slider-thumb {
  -webkit-appearance: none;
  appearance: none;
  width: 12px;
  height: 14px;
  background: #08183b;
  border: 2px solid var(--p3-cyan);
  cursor: pointer;
  transition: transform .12s ease, background-color .12s ease, border-color .12s ease;
}

.home-range:hover::-webkit-slider-thumb {
  background: var(--p3-vermilion);
  border-color: var(--p3-vermilion);
  transform: scale(1.12);
}

.home-range::-moz-range-thumb {
  width: 12px;
  height: 14px;
  border-radius: 0;
  background: #08183b;
  border: 2px solid var(--p3-cyan);
  cursor: pointer;
}

.home-audio-error {
  margin: 10px 0 0;
  font-size: .76rem;
  font-weight: 600;
  color: #c7281e;
  line-height: 1.5;
}

.home-listening-empty {
  margin: 11px 0 0;
  font-size: .79rem;
  color: #425976;
}

/* =====================================================================
   CONTACT STRIP (CHAMFERED ABYSS SURFACE)
   ===================================================================== */
.home-contact {
  display: grid;
  grid-template-columns: minmax(130px, .28fr) minmax(0, 1fr);
  gap: 14px 32px;
  align-items: start;
  padding: 22px clamp(18px, 3vw, 38px);
  border: 1px solid rgb(92 201 255 / 22%);
  border-inline-start: 5px solid var(--p3-cyan);
  color: #eef6ff;
  background: rgb(5 15 38 / 84%);
  backdrop-filter: blur(8px);
  clip-path: polygon(0 0, calc(100% - 16px) 0, 100% 16px, 100% 100%, 0 100%);
  box-shadow: 0 12px 30px rgb(2 8 24 / 36%);
}

.home-contact-tag {
  display: block;
  margin-bottom: 3px;
  font-family: var(--font-display);
  font-size: 0.78rem;
  font-weight: 800;
  font-style: italic;
  letter-spacing: 0.16em;
  color: var(--p3-cyan);
}

.home-contact h2 {
  display: flex;
  justify-content: space-between;
  align-items: baseline;
  gap: 10px;
  margin: 0;
  max-width: 155px;
  color: var(--p3-paper);
  font-size: .98rem;
  font-weight: 700;
  line-height: 1.6;
}

.home-contact-copy p {
  margin: 0;
  font-size: .89rem;
  line-height: 1.85;
  overflow-wrap: anywhere;
  white-space: pre-wrap;
}

.home-contact-copy .home-contact-note {
  margin-top: 6px;
  color: #bad7f8;
  font-size: .78rem;
}

/* =====================================================================
   RESPONSIVE & REDUCED MOTION
   ===================================================================== */
@media (max-width: 1240px) {
  .home-page {
    min-height: calc(100svh - var(--site-topbar-height) - 148px);
    padding-top: 22px;
  }
}

@media (max-width: 900px) {
  .home-top-hud-row {
    width: calc(100% - 48px);
    padding-top: 16px;
    display: flex;
    flex-direction: column;
    align-items: flex-start;
    gap: 12px;
  }
  .home-player-hud {
    position: relative;
    top: auto;
    left: auto;
  }
  .home-page {
    width: calc(100% - 48px);
    min-height: auto;
    padding-top: 20px;
  }
  .home-hero {
    gap: 34px;
  }
}

@media (max-width: 640px) {
  .home-top-hud-row {
    width: calc(100% - 32px);
    padding-top: 14px;
  }
  .interest-tag-pill {
    min-height: 32px;
    padding: 5px 14px;
    font-size: 0.8rem;
  }
  .home-page {
    justify-content: flex-start;
    min-height: auto;
    width: calc(100% - 32px);
    padding: 18px 0 36px;
  }
  .home-hero {
    grid-template-columns: minmax(0, 1fr);
    grid-template-areas:
      "intro"
      "discovery"
      "identity"
      "listening";
    gap: 24px;
    padding-bottom: 28px;
  }
  .home-eyebrow {
    margin-bottom: 12px;
  }
  h1 {
    font-size: clamp(2.1rem, 8.4vw, 2.9rem);
  }
  .home-intro {
    margin: 12px 0 18px;
  }
  .home-discovery--with-quote {
    align-self: auto;
  }
  .home-quote {
    margin-bottom: 18px;
    padding: 12px 16px 12px 30px;
  }
  .home-logo-stage {
    min-height: 0;
    padding: 14px 12% 16px;
  }
  .home-logo {
    width: min(100%, 270px);
  }
  .home-identity figcaption {
    position: static;
    margin-top: 10px;
    text-align: center;
  }
  .home-admin-fab {
    right: 14px;
    bottom: 14px;
  }
  .home-listening {
    max-width: none;
    margin: 0;
  }
  .home-player-actions {
    gap: 8px;
  }
  .home-range--volume {
    width: 56px;
  }
  .home-contact {
    grid-template-columns: 1fr;
    gap: 10px;
    padding-block: 18px;
  }
  .home-watermark {
    font-size: 4.8rem;
  }
}

@media (prefers-reduced-motion: reduce) {
  .home-shard {
    animation: none;
    opacity: var(--hi);
  }
  .home-eq i {
    animation: none;
  }
  .home-hero {
    animation: none;
  }
}
</style>
