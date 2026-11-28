<script setup lang="ts">
import { computed, onMounted, onUnmounted, ref, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import axios from 'axios'
import FixedSiteBackground from '../components/FixedSiteBackground.vue'
import { projectUi } from '../locales/projects'
import { siteLanguage } from '../services/homepage'
import { getPremiumAccess } from '../services/premium'
import { premiumUi } from '../locales/premium'
import { sortedProjects } from '../utils/projects'
import type { Project, ProjectSort } from '../utils/projects'
import '../styles/life.css'

type MediaFilter = 'ALL' | 'VIDEO' | 'AUDIO'

const { t, locale } = useI18n()
const copy = computed(() => projectUi[siteLanguage(locale.value)])
const isAdmin = computed(() => localStorage.getItem('user_role') === 'ROLE_ADMIN')
const audioCopy = computed(() => premiumUi[siteLanguage(locale.value)])
const audioAllowed = ref(false)
const projects = ref<Project[]>([])
const searchKeyword = ref('')
const currentSort = ref<ProjectSort>('latest')
const mediaFilter = ref<MediaFilter>('ALL')
const visible = computed(() => {
  const ordered = sortedProjects(projects.value, currentSort.value)
  if (mediaFilter.value === 'ALL') return ordered
  return ordered.filter(item =>
    mediaFilter.value === 'AUDIO' ? item.mediaType === 'AUDIO' : item.mediaType !== 'AUDIO'
  )
})
const loading = ref(true)
const error = ref('')
const failedCovers = ref(new Set<number>())
const deleteDialog = ref<HTMLDialogElement | null>(null)
const projectToDelete = ref<Project | null>(null)
const deleting = ref(false)
const deleteError = ref('')
let requestNumber = 0
let searchTimer: ReturnType<typeof setTimeout> | undefined
let activeRequest: AbortController | undefined
let disposed = false

async function fetchProjects() {
  const request = ++requestNumber
  activeRequest?.abort()
  const controller = new AbortController()
  activeRequest = controller
  loading.value = true
  error.value = ''
  const keyword = searchKeyword.value.trim()
  try {
    const response = await axios.get<Project[]>(keyword ? '/api/projects/search' : '/api/projects', {
      params: keyword ? { keyword } : { sort: currentSort.value }, signal: controller.signal,
    })
    if (request === requestNumber) projects.value = response.data
  } catch (cause) {
    if (request === requestNumber && !axios.isCancel(cause)) error.value = copy.value.loadFailed
  } finally { if (request === requestNumber) loading.value = false }
}
function searchNow() {
  if (searchTimer) clearTimeout(searchTimer)
  void fetchProjects()
}
watch(searchKeyword, () => {
  // Invalidate earlier responses immediately, including during the debounce interval.
  requestNumber++
  activeRequest?.abort()
  loading.value = true
  if (searchTimer) clearTimeout(searchTimer)
  searchTimer = setTimeout(searchNow, 220)
})
watch(currentSort, searchNow)
function askDelete(project: Project) {
  if (!isAdmin.value) return
  projectToDelete.value = project
  deleteError.value = ''
  deleteDialog.value?.showModal()
}
function closeDelete() { if (!deleting.value) deleteDialog.value?.close() }
async function deleteProject() {
  if (!isAdmin.value || !projectToDelete.value || deleting.value) return
  deleting.value = true
  deleteError.value = ''
  try {
    await axios.delete('/api/projects/' + projectToDelete.value.id)
    deleteDialog.value?.close()
    await fetchProjects()
  } catch (cause) {
    deleteError.value = axios.isAxiosError(cause) && [401, 403].includes(cause.response?.status || 0) ? copy.value.authFailed : copy.value.deleteFailed
  } finally { deleting.value = false }
}
onMounted(() => {
  void fetchProjects()
  void getPremiumAccess().then(access => { if (!disposed) audioAllowed.value = access.allowed }).catch(() => { audioAllowed.value = false })
})
onUnmounted(() => { disposed = true; requestNumber++; activeRequest?.abort(); if (searchTimer) clearTimeout(searchTimer) })
</script>

<template>
  <div class="life-scene">
    <FixedSiteBackground watermark="WORKS" />
    <div class="life-page works-page">
      <header class="life-header">
        <div>
          <p class="life-eyebrow">MADE WITH INTEREST</p>
          <h1 class="life-title">{{ t('art.title') }}</h1>
          <p class="life-subtitle">{{ t('art.subtitle') }}</p>
        </div>
        <div class="works-header-actions">
          <router-link v-if="audioAllowed" to="/premium-admin" class="life-action works-audio-entry">
            <span aria-hidden="true">♪</span><span>{{ audioCopy.entry }}</span>
          </router-link>
          <router-link v-if="isAdmin" to="/projects/upload" class="life-action">
            <span aria-hidden="true">＋</span><span>{{ t('art.new') }}</span>
          </router-link>
        </div>
      </header>

      <div class="works-toolbar">
        <form class="works-search" role="search" @submit.prevent="searchNow">
          <svg viewBox="0 0 24 24" aria-hidden="true"><circle cx="10.5" cy="10.5" r="6.5" /><path d="m16 16 4.5 4.5" /></svg>
          <input v-model="searchKeyword" type="search" :placeholder="t('art.search')" :aria-label="copy.search" />
          <button v-if="searchKeyword" type="button" :aria-label="copy.clear" @click="searchKeyword = ''">×</button>
        </form>

        <div class="works-controls">
          <div class="works-filter" role="group" :aria-label="copy.filter">
            <button type="button" :aria-pressed="mediaFilter === 'ALL'" @click="mediaFilter = 'ALL'">{{ copy.filterAll }}</button>
            <button type="button" :aria-pressed="mediaFilter === 'VIDEO'" @click="mediaFilter = 'VIDEO'">{{ copy.video }}</button>
            <button type="button" :aria-pressed="mediaFilter === 'AUDIO'" @click="mediaFilter = 'AUDIO'">{{ copy.audio }}</button>
          </div>
          <span class="works-toolbar-divider" aria-hidden="true"></span>
          <div class="works-sort" role="group" :aria-label="copy.sort">
            <button type="button" :aria-pressed="currentSort === 'latest'" @click="currentSort = 'latest'">{{ t('art.mostR') }}</button>
            <button type="button" :aria-pressed="currentSort === 'likes'" @click="currentSort = 'likes'">{{ t('art.mostS') }}</button>
          </div>
        </div>
      </div>

      <p v-if="loading" class="life-state" role="status">{{ copy.loading }}</p>
      <div v-else-if="error" class="life-state" role="alert">
        <p>{{ error }}</p>
        <button type="button" class="life-action" @click="searchNow">{{ copy.retry }}</button>
      </div>
      <p v-else-if="!visible.length" class="life-state">
        {{ searchKeyword.trim() || mediaFilter !== 'ALL' ? copy.noResults : copy.empty }}
      </p>

      <ul v-else class="works-grid">
        <li
          v-for="(project, index) in visible"
          :key="project.id"
          class="work-card"
          :style="{ '--stagger': `${Math.min(index, 8) * 35}ms` }"
        >
          <!-- Static Ink-Black Mechanical Under-Plate + Vivid Vermilion Corner Arrow -->
          <div class="work-card-ledge" aria-hidden="true">
            <span class="work-ledge-arrow">
              <svg viewBox="0 0 24 24" focusable="false">
                <path d="M7 17L17 7M9 7H17V15" />
              </svg>
            </span>
          </div>

          <!-- Top Clickable Card Surface: Lifts Up-Left on Hover, Left-Click Enters Directly -->
          <router-link :to="'/projects/' + project.id" class="work-card-surface">
            <div class="work-cover">
              <img
                v-if="project.coverUrl && !failedCovers.has(project.id)"
                :src="project.coverUrl"
                :alt="project.title"
                loading="lazy"
                @error="failedCovers.add(project.id)"
              />
              <div v-else class="work-cover-fallback">
                <svg viewBox="0 0 48 48" aria-hidden="true">
                  <path d="M9 9h30v30H9zM9 32l10-10 8 7 5-5 7 8" />
                  <circle cx="31" cy="17" r="3" />
                </svg>
                <span>{{ copy.noCover }}</span>
              </div>

              <span class="work-type">
                <svg v-if="project.mediaType === 'AUDIO'" viewBox="0 0 24 24" aria-hidden="true">
                  <path d="M9 17V5l11-2v12M9 9l11-2" />
                  <ellipse cx="5.5" cy="18" rx="3.5" ry="3" />
                  <ellipse cx="16.5" cy="16" rx="3.5" ry="3" />
                </svg>
                <svg v-else viewBox="0 0 24 24" aria-hidden="true">
                  <path d="m9 6 10 6-10 6Z" />
                </svg>
                <span>{{ project.mediaType === 'AUDIO' ? copy.audio : copy.video }}</span>
              </span>

              <!-- Option A: Compact Bilibili-Style Stats Scrim Overlaid at Bottom of Cover -->
              <div class="work-cover-scrim">
                <div class="work-stats">
                  <span :aria-label="copy.views + ': ' + (project.viewCount || 0)">
                    <svg viewBox="0 0 24 24" aria-hidden="true"><path d="M2 12s3.5-7 10-7 10 7 10 7-3.5 7-10 7S2 12 2 12Z" /><circle cx="12" cy="12" r="3" /></svg>
                    <span>{{ project.viewCount || 0 }}</span>
                  </span>
                  <span :aria-label="copy.likes + ': ' + (project.likeCount || 0)">
                    <svg viewBox="0 0 24 24" aria-hidden="true"><path d="M20 5a5.5 5.5 0 0 0-8 1 5.5 5.5 0 0 0-8 7l8 8 8-8a5.5 5.5 0 0 0 0-8Z" /></svg>
                    <span>{{ project.likeCount || 0 }}</span>
                  </span>
                </div>
                <span v-if="project.category" class="work-category-chip">{{ project.category }}</span>
              </div>
            </div>

            <div class="work-body">
              <h2>{{ project.title }}</h2>
            </div>
          </router-link>

          <!-- Floating Admin Actions (Top-Right of Cover, Never Bloats Card Height) -->
          <div v-if="isAdmin" class="work-admin">
            <router-link :to="'/projects/upload?id=' + project.id" class="work-admin-chip">{{ copy.edit }}</router-link>
            <button type="button" class="work-admin-chip work-admin-chip--danger" @click="askDelete(project)">{{ copy.remove }}</button>
          </div>
        </li>
      </ul>
    </div>

    <Teleport to="body">
      <dialog ref="deleteDialog" class="life-dialog" aria-labelledby="delete-work-title" @click.self="closeDelete" @cancel="deleting && $event.preventDefault()" @close="projectToDelete = null">
        <div class="life-dialog-content">
          <header class="life-dialog-header">
            <h2 id="delete-work-title">{{ copy.deleteTitle }}</h2>
            <button type="button" class="life-dialog-close" :aria-label="copy.close" :disabled="deleting" @click="closeDelete">×</button>
          </header>
          <p>{{ projectToDelete?.title }}</p>
          <p class="life-dialog-note">{{ copy.deleteHint }}</p>
          <p v-if="deleteError" class="life-dialog-error" role="alert">{{ deleteError }}</p>
          <footer class="life-dialog-actions">
            <button type="button" :disabled="deleting" @click="closeDelete">{{ copy.cancel }}</button>
            <button type="button" class="life-dialog-danger" :disabled="deleting" @click="deleteProject">{{ deleting ? copy.deleting : copy.confirmDelete }}</button>
          </footer>
        </div>
      </dialog>
    </Teleport>
  </div>
</template>

<style scoped>
.works-header-actions {
  display: flex;
  flex-wrap: wrap;
  justify-content: flex-end;
  gap: 10px;
}

.works-audio-entry {
  background: rgb(11 33 84 / 82%);
  color: var(--p3-ice);
  box-shadow: inset 0 0 0 1.5px rgb(61 229 255 / 55%);
}

.works-audio-entry:hover {
  background: var(--p3-cyan);
  color: var(--p3-ink);
  box-shadow: none;
}

/* =====================================================================
   P3R SEARCH + MEDIA-TYPE FILTER + SORT TOOLBAR
   ===================================================================== */
.works-toolbar {
  display: flex;
  justify-content: space-between;
  align-items: center;
  flex-wrap: wrap;
  gap: 12px 24px;
  margin: 30px 0 28px;
  padding: 9px 18px;
  background: rgb(6 17 44 / 84%);
  backdrop-filter: blur(10px);
  border: 1px solid rgb(92 201 255 / 22%);
  border-inline-start: 4px solid var(--p3-cyan);
  clip-path: polygon(0 0, 100% 0, calc(100% - 12px) 100%, 0 100%);
  box-shadow: 0 10px 26px rgb(2 8 24 / 32%);
}

.works-search {
  display: flex;
  align-items: center;
  gap: 10px;
  flex: 1 1 250px;
  max-width: 360px;
  min-width: 0;
}

.works-search > svg {
  width: 17px;
  height: 17px;
  flex-shrink: 0;
  fill: none;
  stroke: var(--p3-cyan);
  stroke-width: 1.7;
}

.works-search input {
  min-width: 0;
  width: 100%;
  padding: 8px 0;
  border: 0;
  background: transparent;
  color: #f4faff;
  font-size: 0.84rem;
}

.works-search input::placeholder {
  color: #9ec0e6;
}

.works-search input::-webkit-search-cancel-button {
  display: none;
}

.works-search button {
  border: 0;
  background: transparent;
  color: var(--p3-ice);
  padding: 2px 7px;
  font-size: 20px;
  line-height: 1;
}

.works-search button:hover {
  color: var(--p3-vermilion);
}

.works-controls {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 10px;
}

.works-filter,
.works-sort {
  display: flex;
  align-items: center;
  gap: 5px;
}

.works-filter button,
.works-sort button {
  border: 0;
  background: transparent;
  color: #bfd9f8;
  padding: 6px 13px;
  font-size: 0.8rem;
  font-weight: 600;
  clip-path: polygon(6px 0, 100% 0, calc(100% - 6px) 100%, 0 100%);
  transition: background-color .14s ease, color .14s ease;
}

.works-filter button:hover,
.works-sort button:hover {
  color: #ffffff;
  background: rgb(23 65 156 / 48%);
}

.works-filter button[aria-pressed="true"] {
  background: var(--p3-cyan);
  color: var(--p3-ink);
  font-weight: 700;
}

.works-sort button[aria-pressed="true"] {
  background: var(--p3-paper);
  color: var(--p3-ink);
  font-weight: 700;
}

.works-toolbar-divider {
  width: 1px;
  height: 18px;
  background: rgb(92 201 255 / 26%);
}

/* =====================================================================
   COMPACT BILIBILI-STYLE WORKS GRID + BLACK LEDGE / VERMILION ARROW LIFT
   ===================================================================== */
.works-grid {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  align-items: stretch;
  gap: 22px 20px;
  margin: 0;
  padding: 0;
  list-style: none;
}

@media (max-width: 1280px) {
  .works-grid {
    grid-template-columns: repeat(3, minmax(0, 1fr));
  }
}

.work-card {
  position: relative;
  min-width: 0;
  display: flex;
  flex-direction: column;
  animation: p3-work-in .35s cubic-bezier(.16, 1, .3, 1) var(--stagger, 0ms) both;
}

@keyframes p3-work-in {
  from { opacity: 0; transform: translateY(10px); }
  to { opacity: 1; transform: translateY(0); }
}

/* Ink-Black Mechanical Under-Plate Revealed on Hover */
.work-card-ledge {
  position: absolute;
  inset: 0;
  z-index: 0;
  background: #040814;
  border: 1px solid rgb(92 201 255 / 24%);
  pointer-events: none;
  transition: border-color .16s ease, box-shadow .18s ease;
}

.work-card:hover .work-card-ledge,
.work-card:focus-within .work-card-ledge {
  border-color: rgb(242 38 19 / 58%);
  box-shadow: 0 14px 28px rgb(2 6 18 / 65%);
}

.work-ledge-arrow {
  position: absolute;
  right: 5px;
  bottom: 4px;
  display: grid;
  place-items: center;
  width: 24px;
  height: 24px;
  color: var(--p3-vermilion);
  opacity: 0;
  transform: translate(-5px, -5px) scale(0.72);
  transition: opacity .15s ease, transform .18s cubic-bezier(.16, 1.32, .3, 1);
}

.work-ledge-arrow svg {
  width: 18px;
  height: 18px;
  fill: none;
  stroke: currentColor;
  stroke-width: 2.8;
  stroke-linecap: square;
  stroke-linejoin: miter;
}

.work-card:hover .work-ledge-arrow,
.work-card:focus-within .work-ledge-arrow {
  opacity: 1;
  transform: translate(0, 0) scale(1);
}

/* Clickable Top Surface: Chamfered Bottom-Right + Up-Left Lift on Hover */
.work-card-surface {
  position: relative;
  z-index: 1;
  display: flex;
  flex: 1;
  flex-direction: column;
  background: linear-gradient(158deg, #0b2050 0%, #071536 100%);
  border: 1px solid rgb(92 201 255 / 26%);
  border-top: 2px solid var(--p3-cyan);
  color: var(--p3-paper);
  text-decoration: none;
  clip-path: polygon(0 0, 100% 0, 100% calc(100% - 22px), calc(100% - 22px) 100%, 0 100%);
  transition: transform .18s cubic-bezier(.16, 1.28, .3, 1), border-color .16s ease, background-color .16s ease;
}

.work-card:hover .work-card-surface,
.work-card:focus-within .work-card-surface {
  transform: translate(-8px, -8px);
  border-color: rgb(61 229 255 / 62%);
}

.work-card-surface:focus-visible {
  outline: 2px solid var(--p3-cyan);
  outline-offset: -3px;
}

/* 16:9 Cover + Type Tag + Bilibili-Style Bottom Stats Scrim */
.work-cover {
  position: relative;
  aspect-ratio: 16 / 9;
  background: #061332;
  overflow: hidden;
}

.work-cover::after {
  content: '';
  position: absolute;
  inset: 0;
  z-index: 1;
  background: linear-gradient(115deg, transparent 36%, rgb(168 242 255 / 18%) 50%, transparent 64%);
  transform: translateX(-120%);
  transition: transform .42s cubic-bezier(.16, 1, .3, 1);
  pointer-events: none;
}

.work-card:hover .work-cover::after {
  transform: translateX(120%);
}

.work-cover > img {
  display: block;
  width: 100%;
  height: 100%;
  object-fit: cover;
  transition: transform .28s cubic-bezier(.16, 1, .3, 1);
}

.work-card:hover .work-cover > img {
  transform: scale(1.045);
}

.work-cover-fallback {
  display: flex;
  height: 100%;
  justify-content: center;
  align-items: center;
  flex-direction: column;
  gap: 8px;
  color: #8bc6f8;
  font-size: 0.74rem;
  font-weight: 600;
  letter-spacing: 0.08em;
}

.work-cover-fallback svg {
  width: 34px;
  height: 34px;
  stroke: var(--p3-cyan);
  stroke-width: 1.3;
  fill: none;
  opacity: .72;
}

.work-type {
  position: absolute;
  top: 10px;
  left: 0;
  z-index: 2;
  display: inline-flex;
  align-items: center;
  gap: 5px;
  padding: 3px 12px 3px 9px;
  background: rgb(5 13 34 / 88%);
  border-left: 3px solid var(--p3-cyan);
  color: var(--p3-ice);
  font-size: 0.7rem;
  font-weight: 700;
  letter-spacing: 0.06em;
  clip-path: polygon(0 0, 100% 0, calc(100% - 7px) 100%, 0 100%);
}

.work-type svg {
  width: 13px;
  height: 13px;
  stroke: var(--p3-cyan);
  stroke-width: 1.7;
  fill: none;
}

.work-cover-scrim {
  position: absolute;
  inset: auto 0 0 0;
  z-index: 2;
  display: flex;
  align-items: flex-end;
  justify-content: space-between;
  gap: 10px;
  padding: 26px 12px 9px;
  background: linear-gradient(to top, rgb(4 10 28 / 90%) 0%, rgb(4 10 28 / 46%) 58%, transparent 100%);
}

.work-stats {
  display: flex;
  align-items: center;
  gap: 13px;
  color: #f4faff;
  font-family: var(--font-display);
  font-size: 0.96rem;
  font-weight: 700;
  letter-spacing: 0.03em;
  font-variant-numeric: tabular-nums;
  text-shadow: 0 1px 4px rgb(2 8 24 / 85%);
}

.work-stats > span {
  display: inline-flex;
  align-items: center;
  gap: 5px;
}

.work-stats svg {
  width: 14px;
  height: 14px;
  fill: none;
  stroke: var(--p3-cyan);
  stroke-width: 1.7;
  stroke-linejoin: round;
}

.work-category-chip {
  padding: 1px 8px;
  background: rgb(8 23 58 / 82%);
  border: 1px solid rgb(92 201 255 / 38%);
  color: #d6eeff;
  font-size: 0.68rem;
  font-weight: 600;
  white-space: nowrap;
  clip-path: polygon(5px 0, 100% 0, calc(100% - 5px) 100%, 0 100%);
}

/* Compact Title-Only Body (Bilibili Density) */
.work-body {
  display: flex;
  flex: 1;
  align-items: flex-start;
  padding: 13px 22px 15px 15px;
  min-width: 0;
}

.work-body h2 {
  margin: 0;
  color: var(--p3-paper);
  font-size: 0.98rem;
  line-height: 1.48;
  font-weight: 700;
  letter-spacing: -0.015em;
  display: -webkit-box;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
  overflow: hidden;
  overflow-wrap: anywhere;
  transition: color .14s ease;
}

.work-card:hover .work-body h2 {
  color: var(--p3-ice);
}

/* Floating Admin Actions at Cover Top-Right (Follows Card Lift Smoothly) */
.work-admin {
  position: absolute;
  top: 9px;
  right: 9px;
  z-index: 3;
  display: flex;
  gap: 5px;
  transition: transform .18s cubic-bezier(.16, 1.28, .3, 1);
}

.work-card:hover .work-admin,
.work-card:focus-within .work-admin {
  transform: translate(-8px, -8px);
}

.work-admin-chip {
  border: 1px solid rgb(92 201 255 / 45%);
  background: rgb(5 13 34 / 86%);
  backdrop-filter: blur(6px);
  color: var(--p3-ice);
  padding: 3px 9px;
  font-size: 0.7rem;
  font-weight: 700;
  text-decoration: none;
  clip-path: polygon(4px 0, 100% 0, calc(100% - 4px) 100%, 0 100%);
  transition: background-color .12s ease, color .12s ease, border-color .12s ease;
}

.work-admin-chip:hover {
  background: var(--p3-cyan);
  border-color: var(--p3-cyan);
  color: var(--p3-ink);
}

.work-admin-chip--danger:hover {
  background: var(--p3-vermilion);
  border-color: var(--p3-vermilion);
  color: #ffffff;
}

@media (max-width: 1020px) {
  .works-grid {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }
}

@media (max-width: 640px) {
  .works-toolbar {
    margin: 22px 0 22px;
    padding: 8px 12px;
    gap: 10px;
  }
  .works-search {
    flex-basis: 100%;
    max-width: none;
  }
  .works-controls {
    width: 100%;
    justify-content: space-between;
    padding-top: 6px;
    border-top: 1px solid rgb(92 201 255 / 16%);
  }
  .works-toolbar-divider {
    display: none;
  }
  .works-filter button,
  .works-sort button {
    padding: 6px 10px;
    font-size: 0.74rem;
  }
  .works-grid {
    grid-template-columns: 1fr;
    gap: 18px;
  }
  .work-card:hover .work-card-surface,
  .work-card:hover .work-admin {
    transform: translate(-5px, -5px);
  }
}

@media (prefers-reduced-motion: reduce) {
  .work-card { animation: none; }
}
</style>
