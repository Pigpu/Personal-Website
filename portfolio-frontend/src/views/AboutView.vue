<script setup lang="ts">
import { computed, onMounted, onUnmounted, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import axios from 'axios'
import FixedSiteBackground from '../components/FixedSiteBackground.vue'
import AboutEditor from '../components/AboutEditor.vue'
import { aboutUi } from '../locales/about'
import { deleteFriendLink, getAboutContent } from '../services/about'
import type { AboutContent, FriendLink } from '../services/about'
import { siteLanguage } from '../services/homepage'
import { friendLinkHost, friendLinkUrl } from '../utils/about'
import '../styles/life.css'

const { t, locale } = useI18n()
const copy = computed(() => aboutUi[siteLanguage(locale.value)])
const isAdmin = computed(() => localStorage.getItem('user_role') === 'ROLE_ADMIN')
const content = ref<AboutContent>({ translations: {}, links: [] })
const translation = computed(() => content.value.translations[siteLanguage(locale.value)] ?? {
  title: t('about.title'), purpose1: t('about.purpose1'), purpose2: t('about.purpose2'),
})
const loading = ref(true)
const error = ref('')
const editor = ref<InstanceType<typeof AboutEditor> | null>(null)
const deleteDialog = ref<HTMLDialogElement | null>(null)
const linkToDelete = ref<FriendLink | null>(null)
const deleting = ref(false)
const deleteError = ref('')
let requestNumber = 0

const techStack = ['Vue 3', 'TypeScript', 'Spring Boot', 'PostgreSQL']
const socialLinks = [
  { name: 'X (Twitter)', code: 'X', url: 'https://x.com/Kaede__P', icon: 'x' },
  { name: 'YouTube', code: 'YT', url: 'https://youtube.com/@KaedeP0111', icon: 'youtube' },
  { name: 'Bilibili', code: 'BL', url: 'https://space.bilibili.com/26553865', icon: 'bilibili' },
]

function toRoman(num: number): string {
  const table: [number, string][] = [
    [100, 'C'], [90, 'XC'], [50, 'L'], [40, 'XL'],
    [10, 'X'], [9, 'IX'], [5, 'V'], [4, 'IV'], [1, 'I'],
  ]
  let n = Math.max(1, Math.floor(num))
  let out = ''
  for (const [val, sym] of table) {
    while (n >= val) { out += sym; n -= val }
  }
  return out
}

function displayFriendLink(value: string): string {
  const safe = friendLinkUrl(value)
  if (!safe) return friendLinkHost(value) || value
  try {
    const parsed = new URL(safe)
    const host = parsed.hostname.replace(/^www\./, '')
    const path = parsed.pathname.replace(/\/+$/, '')
    return path ? `${host}${path}` : host
  } catch {
    return friendLinkHost(value) || value
  }
}

async function load() {
  const request = ++requestNumber
  loading.value = true
  error.value = ''
  try {
    const result = await getAboutContent()
    if (request === requestNumber) content.value = result
  } catch { if (request === requestNumber) error.value = copy.value.loadFailed }
  finally { if (request === requestNumber) loading.value = false }
}
function profileSaved(value: AboutContent) {
  requestNumber++
  content.value = value
  loading.value = false
  error.value = ''
}
function linkSaved(value: FriendLink) {
  requestNumber++
  content.value.links = [...content.value.links.filter(link => link.id !== value.id), value].sort((a, b) => a.id - b.id)
  loading.value = false
  error.value = ''
}
function askDelete(value: FriendLink) {
  if (!isAdmin.value) return
  linkToDelete.value = value
  deleteError.value = ''
  deleteDialog.value?.showModal()
}
function closeDelete() { if (!deleting.value) deleteDialog.value?.close() }
async function removeLink() {
  if (!isAdmin.value || !linkToDelete.value || deleting.value) return
  const id = linkToDelete.value.id
  deleting.value = true
  deleteError.value = ''
  try {
    await deleteFriendLink(id)
    requestNumber++
    content.value.links = content.value.links.filter(link => link.id !== id)
    loading.value = false
    error.value = ''
    deleteDialog.value?.close()
  } catch (cause) {
    deleteError.value = axios.isAxiosError(cause) && [401, 403].includes(cause.response?.status || 0) ? copy.value.forbidden : copy.value.deleteFailed
  } finally { deleting.value = false }
}
onMounted(load)
onUnmounted(() => { requestNumber++ })
</script>

<template>
  <div class="life-scene">
    <FixedSiteBackground watermark="ABOUT" />
    <div class="life-page about-page">
      <header class="life-header">
        <div>
          <p class="life-eyebrow">STATUS // PROFILE</p>
          <h1 class="life-title">{{ translation.title }}</h1>
        </div>
        <button v-if="isAdmin" type="button" class="life-action" @click="editor?.open('profile')">{{ copy.editProfile }}</button>
      </header>

      <!-- Upper Zone: P3R Character-Style Profile Dossier (Left) + Network Command Deck (Right) -->
      <div class="about-top-grid">
        <section class="about-dossier-wrap" :aria-label="translation.title">
          <!-- Slanted Dark Midnight-Navy Backdrop Polygon (Image 2 silhouette) -->
          <div class="dossier-backplate" aria-hidden="true"></div>
          <div class="dossier-surface" aria-hidden="true"></div>
          <!-- Protruding Electric Royal-Blue Acute Triangle Blade Behind Header -->
          <svg class="dossier-blade" viewBox="0 0 360 116" preserveAspectRatio="none" aria-hidden="true">
            <polygon points="0,34 252,0 162,116" fill="url(#p3-dossier-blade-grad)" />
            <defs>
              <linearGradient id="p3-dossier-blade-grad" x1="0%" y1="0%" x2="100%" y2="100%">
                <stop offset="0%" stop-color="#1747ff" />
                <stop offset="55%" stop-color="#0b2be8" />
                <stop offset="100%" stop-color="#06199c" />
              </linearGradient>
            </defs>
          </svg>

          <div class="about-dossier">
            <div class="about-dossier-head">
              <span class="about-dossier-title">SITE PROFILE</span>
              <span class="about-dossier-sub">SHIMIZU KAEDE</span>
            </div>
            <div class="about-introduction">
              <p v-if="translation.purpose1">{{ translation.purpose1 }}</p>
              <p v-if="translation.purpose2">{{ translation.purpose2 }}</p>
            </div>
            <!-- Understated single-row Tech Stack Spec Bar -->
            <div class="about-specs" :aria-label="t('about.techStack')">
              <span class="about-specs-label">{{ t('about.techStack') }}</span>
              <ul class="about-specs-list">
                <li v-for="tech in techStack" :key="tech">{{ tech }}</li>
              </ul>
            </div>
          </div>
        </section>

        <aside class="about-network-wrap" :aria-label="t('about.contactTitle')">
          <div class="about-panel-shadow about-panel-shadow--tight" aria-hidden="true"></div>
          <div class="about-network">
            <section class="network-contact" aria-labelledby="about-contact-heading">
              <div class="network-head">
                <span class="network-code" aria-hidden="true">NETWORK</span>
                <h2 id="about-contact-heading">{{ t('about.contactTitle') }}</h2>
              </div>
              <p class="about-contact-description">{{ t('about.contactDesc') }}</p>
              <a href="mailto:kaedep0828@gmail.com" class="about-email">
                <span>kaedep0828@gmail.com</span>
                <span class="about-email-arrow" aria-hidden="true">↗</span>
              </a>
            </section>

            <section class="network-social" aria-labelledby="about-social-heading">
              <h2 id="about-social-heading" class="network-social-title">{{ t('about.other') }}</h2>
              <div class="about-social-links">
                <a
                  v-for="(social, idx) in socialLinks"
                  :key="social.name"
                  :href="social.url"
                  target="_blank"
                  rel="noopener noreferrer"
                  :title="copy.newWindow"
                  class="social-cmd"
                  :style="{ '--cmd-shift': `${idx * 6}px` }"
                >
                  <span class="social-cmd-icon" aria-hidden="true">
                    <svg viewBox="0 0 24 24">
                      <path v-if="social.icon === 'x'" d="m5 4 14 16M19 4 5 20" />
                      <template v-else-if="social.icon === 'youtube'">
                        <rect x="2.5" y="5" width="19" height="14" rx="4" />
                        <path d="m10 9 6 3-6 3Z" />
                      </template>
                      <template v-else>
                        <rect x="3" y="7" width="18" height="13" rx="3" />
                        <path d="m7 3 4 4m6-4-4 4M8 12v3m8-3v3" />
                      </template>
                    </svg>
                  </span>
                  <span class="social-cmd-name">{{ social.name }}</span>
                  <span class="social-cmd-arrow" aria-hidden="true">↗</span>
                </a>
              </div>
            </section>
          </div>
        </aside>
      </div>

      <!-- Lower Zone: Compact P3R SOCIAL LINK (Arcana Roman Numeral) Strips -->
      <section class="about-friends" aria-labelledby="friend-links-heading">
        <header class="about-section-header">
          <div class="friends-heading">
            <span class="friends-arcana-tag" aria-hidden="true">SOCIAL LINK</span>
            <h2 id="friend-links-heading">{{ copy.friends }}</h2>
            <span v-if="!loading && !error && content.links.length" class="friends-count" aria-hidden="true">
              {{ String(content.links.length).padStart(2, '0') }}
            </span>
          </div>
          <button v-if="isAdmin" type="button" class="life-action" @click="editor?.open('link')">
            <span aria-hidden="true">＋</span><span>{{ copy.addLink }}</span>
          </button>
        </header>

        <p v-if="loading" class="about-state" role="status">{{ copy.loading }}</p>
        <div v-else-if="error" class="about-state" role="alert">
          <p>{{ error }}</p>
          <button type="button" class="life-action" @click="load">{{ copy.retry }}</button>
        </div>
        <p v-else-if="!content.links.length" class="about-state">{{ copy.empty }}</p>

        <ul v-else class="friend-grid">
          <li
            v-for="(link, index) in content.links"
            :key="link.id"
            class="friend-card"
            :class="{ 'friend-card--admin': isAdmin }"
            :style="{ '--stagger': `${Math.min(index, 8) * 35}ms` }"
          >
            <!-- P3R Slanted Red/Dark Offset Rim Behind Card -->
            <div class="friend-card-rim" aria-hidden="true"></div>
            <a
              :href="friendLinkUrl(link.url) || undefined"
              :aria-disabled="!friendLinkUrl(link.url)"
              target="_blank"
              rel="noopener noreferrer"
              class="friend-link"
              :title="link.description ? `${link.name} — ${link.description}` : copy.newWindow"
            >
              <!-- Slanted Parallelogram Card Body -->
              <div class="friend-link-bg" aria-hidden="true"></div>

              <!-- Iconic P3R Tilted Notched Arcana Tarot Card Plaque -->
              <div class="friend-tarot" aria-hidden="true">
                <svg class="friend-tarot-svg" viewBox="0 0 44 56" fill="none">
                  <path
                    class="friend-tarot-path"
                    d="M 8 4 H 36 Q 40 4 40 8 V 48 Q 40 52 36 52 H 30 A 8 8 0 0 0 14 52 H 8 Q 4 52 4 48 V 8 Q 4 4 8 4 Z"
                  />
                </svg>
                <span class="friend-tarot-num">{{ toRoman(index + 1) }}</span>
              </div>

              <!-- Top Row: Friend Name (Arcana Slot) + Right Link Indicator -->
              <div class="friend-top-row">
                <h3 class="friend-name">{{ link.name }}</h3>
                <span class="friend-rank" aria-hidden="true">
                  <span class="friend-rank-label">LINK</span>
                  <span class="friend-rank-arrow">↗</span>
                </span>
              </div>

              <!-- Bottom Bar: Site URL (Social Link Relation Slot) -->
              <div class="friend-url-bar">
                <span class="friend-url-text">{{ displayFriendLink(link.url) }}</span>
              </div>
            </a>

            <div v-if="isAdmin" class="friend-admin">
              <button type="button" class="friend-admin-chip" @click="editor?.open('link', link.id)">{{ copy.edit }}</button>
              <button type="button" class="friend-admin-chip friend-admin-chip--danger" @click="askDelete(link)">{{ copy.remove }}</button>
            </div>
          </li>
        </ul>
      </section>
    </div>

    <AboutEditor v-if="isAdmin" ref="editor" @profile-saved="profileSaved" @link-saved="linkSaved" />

    <Teleport to="body">
      <dialog ref="deleteDialog" class="life-dialog" aria-labelledby="delete-friend-title" @click.self="closeDelete" @cancel="deleting && $event.preventDefault()" @close="linkToDelete = null">
        <div class="life-dialog-content">
          <header class="life-dialog-header">
            <h2 id="delete-friend-title">{{ copy.deleteTitle }}</h2>
            <button type="button" class="life-dialog-close" :aria-label="copy.close" :disabled="deleting" @click="closeDelete">×</button>
          </header>
          <p>{{ linkToDelete?.name }}</p>
          <p class="life-dialog-note">{{ copy.deleteHint }}</p>
          <p v-if="deleteError" class="life-dialog-error" role="alert">{{ deleteError }}</p>
          <footer class="life-dialog-actions">
            <button type="button" :disabled="deleting" @click="closeDelete">{{ copy.cancel }}</button>
            <button type="button" class="life-dialog-danger" :disabled="deleting" @click="removeLink">{{ deleting ? copy.deleting : copy.confirmDelete }}</button>
          </footer>
        </div>
      </dialog>
    </Teleport>
  </div>
</template>

<style scoped>
/* =====================================================================
   UPPER ZONE: P3R CHARACTER-STYLE SITE PROFILE + NETWORK COMMAND DECK
   ===================================================================== */
.about-top-grid {
  display: grid;
  grid-template-columns: minmax(0, 1.34fr) minmax(270px, 0.76fr);
  gap: 30px;
  align-items: stretch;
  margin-top: 26px;
}

.about-dossier-wrap,
.about-network-wrap {
  position: relative;
  min-width: 0;
  display: flex;
  overflow: visible;
  animation: p3-about-in .38s cubic-bezier(.16, 1, .3, 1) both;
}

.about-dossier-wrap {
  padding-top: 22px;
}

.about-network-wrap {
  margin-top: 22px;
  animation-delay: 60ms;
}

@keyframes p3-about-in {
  from { opacity: 0; transform: translateY(12px); }
  to { opacity: 1; transform: translateY(0); }
}

.about-panel-shadow {
  position: absolute;
  inset: 9px -9px -9px 9px;
  z-index: 0;
  background: #040814;
  border: 1px solid rgb(92 201 255 / 18%);
  pointer-events: none;
}

.about-panel-shadow--tight {
  inset: 8px -8px -8px 8px;
}

/* Left: Image-2 Inspired P3R Slanted Midnight Profile + Royal-Blue Blade */
.dossier-backplate {
  position: absolute;
  inset: 31px -9px -9px 9px;
  z-index: 0;
  background: #020616;
  clip-path: polygon(20px 0, 100% 0, calc(100% - 20px) 100%, 0 100%);
  pointer-events: none;
}

.dossier-surface {
  position: absolute;
  inset: 22px 0 0 0;
  z-index: 1;
  background:
    linear-gradient(156deg, rgb(4 12 52 / 96%) 0%, rgb(2 7 34 / 98%) 66%, rgb(4 11 44 / 96%) 100%);
  clip-path: polygon(20px 0, 100% 0, calc(100% - 20px) 100%, 0 100%);
  box-shadow: 0 22px 48px rgb(2 6 22 / 60%);
  pointer-events: none;
}

.dossier-surface::before {
  content: '';
  position: absolute;
  inset: 0;
  background:
    linear-gradient(180deg, rgb(61 229 255 / 22%) 0, rgb(61 229 255 / 0%) 3px),
    linear-gradient(112deg, rgb(22 76 255 / 18%) 0%, transparent 46%);
  pointer-events: none;
}

.dossier-blade {
  position: absolute;
  top: -4px;
  left: -14px;
  width: min(370px, 76%);
  height: 112px;
  z-index: 2;
  pointer-events: none;
  filter: drop-shadow(0 8px 20px rgb(8 32 190 / 48%));
}

.about-dossier {
  position: relative;
  z-index: 3;
  display: flex;
  flex-direction: column;
  width: 100%;
  padding: 0 clamp(28px, 3.6vw, 44px) 24px clamp(34px, 4.2vw, 48px);
}

.about-dossier-head {
  display: flex;
  align-items: baseline;
  flex-wrap: wrap;
  gap: 6px 14px;
  margin-top: -12px;
  margin-bottom: 20px;
}

.about-dossier-title {
  font-family: var(--font-display);
  font-size: clamp(1.95rem, 2.85vw, 2.6rem);
  font-weight: 900;
  font-style: italic;
  line-height: 0.94;
  letter-spacing: 0.04em;
  color: #36e8ff;
  text-shadow: 0 3px 0 rgb(2 9 36 / 90%), 0 10px 24px rgb(6 22 96 / 68%);
}

.about-dossier-sub {
  font-family: var(--font-display);
  font-size: clamp(0.95rem, 1.3vw, 1.16rem);
  font-weight: 800;
  font-style: italic;
  letter-spacing: 0.1em;
  color: #5ceeff;
  text-shadow: 0 2px 0 rgb(2 9 36 / 86%);
}

.about-introduction {
  flex: 1;
}

.about-introduction p {
  margin: 0 0 18px;
  font-size: 0.95rem;
  font-weight: 500;
  line-height: 2.02;
  color: #f4f9ff;
  white-space: pre-wrap;
  overflow-wrap: anywhere;
}

.about-introduction p:last-child {
  margin-bottom: 0;
}

/* Understated Tech Stack Bar */
.about-specs {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 8px 14px;
  margin-top: 24px;
  padding-top: 14px;
  border-top: 1px solid rgb(92 201 255 / 16%);
}

.about-specs-label {
  font-size: 0.72rem;
  font-weight: 600;
  letter-spacing: 0.08em;
  color: rgb(162 200 242 / 70%);
}

.about-specs-list {
  display: flex;
  flex-wrap: wrap;
  gap: 6px 12px;
  list-style: none;
  margin: 0;
  padding: 0;
}

.about-specs-list li {
  position: relative;
  font-family: var(--font-display);
  font-size: 0.88rem;
  font-weight: 700;
  letter-spacing: 0.05em;
  color: rgb(198 226 255 / 72%);
}

.about-specs-list li:not(:last-child)::after {
  content: '/';
  margin-left: 12px;
  color: rgb(61 229 255 / 34%);
}

/* Right: Network & Contact Command Deck */
.about-network {
  position: relative;
  z-index: 1;
  display: flex;
  flex-direction: column;
  justify-content: space-between;
  gap: 22px;
  width: 100%;
  padding: 24px 24px 24px;
  background: linear-gradient(155deg, rgb(8 24 62 / 90%) 0%, rgb(5 14 36 / 94%) 100%);
  backdrop-filter: blur(10px);
  border: 1px solid rgb(92 201 255 / 26%);
  border-inline-start: 4px solid var(--p3-cyan);
  clip-path: polygon(0 0, 100% 0, 100% calc(100% - 16px), calc(100% - 16px) 100%, 0 100%);
  box-shadow: 0 18px 44px rgb(2 8 24 / 46%);
}

.network-head {
  margin-bottom: 10px;
}

.network-code {
  display: block;
  margin-bottom: 3px;
  font-family: var(--font-display);
  font-size: 0.84rem;
  font-weight: 900;
  font-style: italic;
  letter-spacing: 0.16em;
  color: var(--p3-cyan);
}

.network-head h2 {
  margin: 0;
  color: var(--p3-paper);
  font-size: 1.18rem;
  font-weight: 800;
  line-height: 1.4;
}

.about-contact-description {
  margin: 0 0 14px;
  color: #bad7f7;
  font-size: 0.82rem;
  line-height: 1.82;
}

.about-email {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  padding: 9px 14px;
  background: rgb(4 11 29 / 84%);
  border: 1px solid rgb(92 201 255 / 38%);
  color: var(--p3-paper);
  font-size: 0.84rem;
  font-weight: 700;
  text-decoration: none;
  overflow-wrap: anywhere;
  clip-path: polygon(7px 0, 100% 0, calc(100% - 7px) 100%, 0 100%);
  transition: background-color .14s ease, color .14s ease, border-color .14s ease;
}

.about-email:hover {
  background: var(--p3-paper);
  border-color: var(--p3-paper);
  color: var(--p3-ink);
}

.about-email-arrow {
  font-weight: 900;
  color: var(--p3-cyan);
  transition: color .14s ease, transform .14s ease;
}

.about-email:hover .about-email-arrow {
  color: var(--p3-vermilion);
  transform: translate(2px, -2px);
}

.network-social {
  padding-top: 18px;
  border-top: 1px solid rgb(92 201 255 / 18%);
}

.network-social-title {
  margin: 0 0 12px;
  color: var(--p3-ice);
  font-size: 0.82rem;
  font-weight: 700;
  letter-spacing: 0.04em;
}

.about-social-links {
  display: grid;
  gap: 9px;
}

.social-cmd {
  display: grid;
  grid-template-columns: 22px minmax(0, 1fr) auto;
  align-items: center;
  gap: 11px;
  padding: 9px 15px 9px 14px;
  background: rgb(11 33 84 / 78%);
  border: 1px solid rgb(92 201 255 / 32%);
  border-inline-start: 3px solid var(--p3-cyan);
  color: var(--p3-paper);
  font-size: 0.84rem;
  font-weight: 700;
  text-decoration: none;
  clip-path: polygon(0 0, 100% 0, calc(100% - 10px) 100%, 0 100%);
  transform: translateX(var(--cmd-shift, 0px));
  transition: background-color .14s ease, color .14s ease, border-color .14s ease, transform .16s cubic-bezier(.16, 1.28, .3, 1);
}

.social-cmd:hover {
  background: var(--p3-paper);
  border-color: var(--p3-paper);
  border-inline-start-color: var(--p3-vermilion);
  color: var(--p3-ink);
  transform: translateX(calc(var(--cmd-shift, 0px) + 6px));
}

.social-cmd-icon {
  display: grid;
  place-items: center;
  color: var(--p3-cyan);
  transition: color .14s ease;
}

.social-cmd:hover .social-cmd-icon {
  color: #0e2c72;
}

.social-cmd-icon svg {
  width: 17px;
  height: 17px;
  fill: none;
  stroke: currentColor;
  stroke-width: 1.65;
  stroke-linecap: round;
  stroke-linejoin: round;
}

.social-cmd-name {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.social-cmd-arrow {
  font-weight: 900;
  color: var(--p3-cyan);
  transition: color .14s ease, transform .14s ease;
}

.social-cmd:hover .social-cmd-arrow {
  color: var(--p3-vermilion);
  transform: translate(2px, -2px);
}

/* =====================================================================
   LOWER ZONE: COMPACT P3R SOCIAL LINK (ARCANA ROMAN NUMERAL) STRIPS
   ===================================================================== */
.about-friends {
  margin-top: 46px;
}

.about-section-header {
  position: relative;
  display: flex;
  justify-content: space-between;
  align-items: flex-end;
  gap: 18px;
  margin-bottom: 22px;
  padding-bottom: 14px;
}

.about-section-header::after {
  content: '';
  position: absolute;
  left: 0;
  right: 0;
  bottom: 0;
  height: 2px;
  background: linear-gradient(90deg, var(--p3-cyan) 0%, rgb(61 229 255 / 35%) 42%, transparent 100%);
}

.friends-heading {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 10px 14px;
}

.friends-arcana-tag {
  display: inline-block;
  padding: 2px 11px 2px 9px;
  background: var(--p3-cyan);
  color: var(--p3-ink);
  font-family: var(--font-display);
  font-size: 0.92rem;
  font-weight: 900;
  font-style: italic;
  letter-spacing: 0.14em;
  clip-path: polygon(0 0, 100% 0, calc(100% - 7px) 100%, 0 100%);
}

.friends-heading h2 {
  margin: 0;
  color: var(--p3-paper);
  font-size: 1.35rem;
  font-weight: 800;
  line-height: 1.3;
}

.friends-count {
  font-family: var(--font-display);
  font-size: 1.25rem;
  font-weight: 900;
  font-style: italic;
  color: rgb(92 201 255 / 55%);
}

.about-state {
  font-size: 0.88rem;
  color: #c2dcf8;
  line-height: 1.9;
  margin: 20px 0 0;
}

.about-state p {
  margin: 0 0 14px;
}

/* Compact 3-Column P3R Social Link Card Grid (Image-1 Style) */
.friend-grid {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 18px 20px;
  padding: 6px 6px 4px;
  margin: 0;
  list-style: none;
}

.friend-card {
  position: relative;
  min-width: 0;
  overflow: visible;
  animation: p3-about-in .34s cubic-bezier(.16, 1, .3, 1) var(--stagger, 0ms) both;
}

/* Slanted Right/Top Offset Rim: Subtle Dark Unselected -> Vivid Red on Hover */
.friend-card-rim {
  position: absolute;
  inset: -2px -7px 2px 7px;
  z-index: 0;
  background: #030714;
  opacity: 0.72;
  clip-path: polygon(0 0, 95% 0, 100% 100%, 5% 100%);
  pointer-events: none;
  transition: background-color .14s ease, opacity .14s ease, transform .16s cubic-bezier(.16, 1.28, .3, 1);
}

.friend-card:hover .friend-card-rim,
.friend-card:focus-within .friend-card-rim {
  background: #f22613;
  opacity: 1;
  transform: translate(1px, -2px);
}

.friend-link {
  position: relative;
  z-index: 1;
  display: flex;
  flex-direction: column;
  justify-content: center;
  gap: 6px;
  min-height: 78px;
  padding: 10px 20px 11px 16px;
  color: var(--p3-paper);
  text-decoration: none;
  overflow: visible;
  transition: transform .16s cubic-bezier(.16, 1.28, .3, 1);
}

.friend-card:hover .friend-link,
.friend-card:focus-within .friend-link {
  transform: translate(-4px, -4px);
}

.friend-link:focus-visible {
  outline: 2px solid var(--p3-cyan);
  outline-offset: 2px;
}

/* Slanted Parallelogram Body (Unselected Deep Navy -> Hover Pure White) */
.friend-link-bg {
  position: absolute;
  inset: 0;
  z-index: 0;
  background: linear-gradient(110deg, rgb(8 23 62 / 95%) 0%, rgb(5 15 44 / 96%) 100%);
  clip-path: polygon(0 0, 95% 0, 100% 100%, 5% 100%);
  box-shadow: inset 0 0 0 1px rgb(92 201 255 / 26%);
  transition: background .14s ease, box-shadow .14s ease;
}

.friend-card:hover .friend-link-bg,
.friend-card:focus-within .friend-link-bg {
  background: #ffffff;
  box-shadow: 0 14px 28px rgb(3 8 24 / 48%);
}

/* Iconic P3R Tilted Notched Tarot Card Plaque */
.friend-tarot {
  position: absolute;
  left: 4px;
  top: -5px;
  width: 42px;
  height: 54px;
  z-index: 3;
  display: grid;
  place-items: center;
  transform: rotate(-14deg);
  pointer-events: none;
  filter: drop-shadow(0 4px 10px rgb(2 7 24 / 52%));
  transition: transform .16s cubic-bezier(.16, 1.32, .3, 1);
}

.friend-card:hover .friend-tarot,
.friend-card:focus-within .friend-tarot {
  transform: rotate(-11deg) scale(1.06);
}

.friend-tarot-svg {
  position: absolute;
  inset: 0;
  width: 100%;
  height: 100%;
  overflow: visible;
}

.friend-tarot-path {
  fill: #07143b;
  stroke: #5ce8ff;
  stroke-width: 2.6;
  paint-order: stroke fill;
  transition: fill .14s ease, stroke .14s ease, stroke-width .14s ease;
}

.friend-card:hover .friend-tarot-path,
.friend-card:focus-within .friend-tarot-path {
  fill: #090b10;
  stroke: #ffffff;
  stroke-width: 3.8;
}

.friend-tarot-num {
  position: relative;
  z-index: 1;
  margin-top: -5px;
  font-family: var(--font-display);
  font-size: 1.32rem;
  font-weight: 900;
  font-style: italic;
  line-height: 1;
  letter-spacing: 0.01em;
  color: #7ef2ff;
  transition: color .14s ease;
}

.friend-card:hover .friend-tarot-num,
.friend-card:focus-within .friend-tarot-num {
  color: #ffffff;
}

/* Top Row: Friend Name (Arcana Slot) + Right Link Indicator */
.friend-top-row {
  position: relative;
  z-index: 2;
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  gap: 10px;
  padding-left: 42px;
  padding-right: 4px;
  min-width: 0;
}

.friend-name {
  margin: 0;
  color: #9df4ff;
  font-size: 1.06rem;
  font-weight: 900;
  font-style: italic;
  letter-spacing: 0.02em;
  line-height: 1.24;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
  transition: color .14s ease;
}

.friend-card:hover .friend-name,
.friend-card:focus-within .friend-name {
  color: #090b10;
}

.friend-rank {
  display: inline-flex;
  align-items: baseline;
  gap: 3px;
  flex-shrink: 0;
  font-family: var(--font-display);
  font-style: italic;
}

.friend-rank-label {
  font-size: 0.68rem;
  font-weight: 800;
  letter-spacing: 0.08em;
  color: rgb(126 242 255 / 62%);
  transition: color .14s ease;
}

.friend-rank-arrow {
  font-size: 1.02rem;
  font-weight: 900;
  line-height: 1;
  color: var(--p3-cyan);
  transition: color .14s ease, transform .14s ease;
}

.friend-card:hover .friend-rank-label,
.friend-card:focus-within .friend-rank-label {
  color: #090b10;
}

.friend-card:hover .friend-rank-arrow,
.friend-card:focus-within .friend-rank-arrow {
  color: #f22613;
  transform: translate(2px, -2px);
}

/* Bottom Bar: Site URL (Social Link Relation Strip) */
.friend-url-bar {
  position: relative;
  z-index: 1;
  margin: 0 2px 0 8px;
  padding: 3px 12px 3px 40px;
  background: rgb(12 37 92 / 92%);
  border: 1px solid rgb(92 201 255 / 28%);
  text-align: center;
  transition: background-color .14s ease, border-color .14s ease;
}

.friend-card:hover .friend-url-bar,
.friend-card:focus-within .friend-url-bar {
  background: #090b10;
  border-color: #090b10;
}

.friend-url-text {
  display: block;
  font-family: var(--font-display);
  font-size: 0.84rem;
  font-weight: 700;
  letter-spacing: 0.03em;
  color: #9ceeff;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
  transition: color .14s ease;
}

.friend-card:hover .friend-url-text,
.friend-card:focus-within .friend-url-text {
  color: #ffffff;
}

/* Compact Floating Admin Chips (Never Bloats Card Height) */
.friend-card--admin .friend-link {
  padding-top: 14px;
}

.friend-admin {
  position: absolute;
  top: -10px;
  right: 10px;
  z-index: 5;
  display: flex;
  gap: 4px;
  transition: transform .16s cubic-bezier(.16, 1.28, .3, 1);
}

.friend-card:hover .friend-admin,
.friend-card:focus-within .friend-admin {
  transform: translate(-4px, -4px);
}

.friend-admin-chip {
  border: 1px solid rgb(92 201 255 / 45%);
  background: rgb(5 13 34 / 92%);
  color: var(--p3-ice);
  padding: 2px 7px;
  font-size: 0.66rem;
  font-weight: 700;
  clip-path: polygon(4px 0, 100% 0, calc(100% - 4px) 100%, 0 100%);
  transition: background-color .12s ease, color .12s ease, border-color .12s ease;
}

.friend-admin-chip:hover {
  background: var(--p3-cyan);
  border-color: var(--p3-cyan);
  color: var(--p3-ink);
}

.friend-admin-chip--danger:hover {
  background: var(--p3-vermilion);
  border-color: var(--p3-vermilion);
  color: #ffffff;
}

/* =====================================================================
   RESPONSIVE & REDUCED MOTION
   ===================================================================== */
@media (max-width: 1080px) {
  .friend-grid {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }
}

@media (max-width: 860px) {
  .about-top-grid {
    grid-template-columns: 1fr;
    gap: 24px;
  }
  .about-network-wrap {
    margin-top: 0;
  }
  .social-cmd {
    transform: none;
  }
  .social-cmd:hover {
    transform: translateX(4px);
  }
}

@media (max-width: 640px) {
  .about-panel-shadow {
    inset: 6px -6px -6px 6px;
  }
  .dossier-backplate,
  .dossier-surface {
    clip-path: polygon(12px 0, 100% 0, calc(100% - 12px) 100%, 0 100%);
  }
  .dossier-blade {
    left: -6px;
    width: 82%;
    height: 96px;
  }
  .about-dossier {
    padding: 0 20px 20px 24px;
  }
  .about-network {
    padding: 20px 18px;
  }
  .about-friends {
    margin-top: 36px;
  }
  .about-section-header {
    flex-wrap: wrap;
    align-items: flex-start;
    gap: 14px;
  }
  .friend-grid {
    grid-template-columns: 1fr;
    gap: 16px;
  }
  .friend-card:hover .friend-link,
  .friend-card:hover .friend-admin {
    transform: translate(-3px, -3px);
  }
}

@media (prefers-reduced-motion: reduce) {
  .about-dossier-wrap,
  .about-network-wrap,
  .friend-card {
    animation: none;
  }
}
</style>
