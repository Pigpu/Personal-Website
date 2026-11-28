<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import axios from 'axios'
import { useI18n } from 'vue-i18n'
import FixedSiteBackground from '../components/FixedSiteBackground.vue'
import { careerUi } from '../locales/career'
import { siteLanguage } from '../services/homepage'
import { careerPayload, careerPeriod, careerTags, careerToForm, isCurrentCareer } from '../utils/career'
import type { Career, CareerForm } from '../utils/career'

const { t, locale } = useI18n()
const copy = computed(() => careerUi[siteLanguage(locale.value)])
const isAdmin = computed(() => localStorage.getItem('user_role') === 'ROLE_ADMIN')
const careerList = ref<Career[]>([])
const loading = ref(true)
const loadError = ref('')
const saveError = ref('')
const deleteError = ref('')
const isSaving = ref(false)
const isDeleting = ref(false)
const isEditing = ref(false)
const editDialog = ref<HTMLDialogElement | null>(null)
const deleteDialog = ref<HTMLDialogElement | null>(null)
const itemToDelete = ref<Career | null>(null)
const newTag = ref('')
const emptyForm = (): CareerForm => ({ id: undefined, startDate: '', endDate: '', isCurrent: false, company: '', position: '', description: '', tagsList: [] })
const form = reactive<CareerForm>(emptyForm())

function errorMessage(error: unknown, fallback: string) {
  return axios.isAxiosError(error) && [401, 403].includes(error.response?.status || 0) ? copy.value.authFailed : fallback
}
async function fetchCareers() {
  loading.value = true
  loadError.value = ''
  try { careerList.value = (await axios.get<Career[]>('/api/career/list')).data }
  catch (error) { loadError.value = errorMessage(error, copy.value.loadFailed) }
  finally { loading.value = false }
}
function resetForm() {
  Object.assign(form, emptyForm())
  newTag.value = ''
  isEditing.value = false
  saveError.value = ''
}
function openAddModal() {
  if (!isAdmin.value) return
  resetForm()
  editDialog.value?.showModal()
}
function editItem(item: Career) {
  if (!isAdmin.value || item.id === undefined) return
  resetForm()
  Object.assign(form, careerToForm(item))
  isEditing.value = true
  editDialog.value?.showModal()
}
function closeModal() { if (!isSaving.value) editDialog.value?.close() }
function addTag() {
  const tag = newTag.value.trim()
  if (tag && !form.tagsList.includes(tag)) form.tagsList.push(tag)
  newTag.value = ''
}
function removeTag(index: number) { form.tagsList.splice(index, 1) }
async function submitForm() {
  if (!isAdmin.value || isSaving.value) return
  if (newTag.value.trim()) addTag()
  isSaving.value = true
  saveError.value = ''
  try {
    await axios.post('/api/career/save', careerPayload(form))
    editDialog.value?.close()
    await fetchCareers()
  } catch (error) { saveError.value = errorMessage(error, copy.value.saveFailed) }
  finally { isSaving.value = false }
}
function openDeleteModal(item: Career) {
  if (!isAdmin.value || item.id === undefined) return
  itemToDelete.value = item
  deleteError.value = ''
  deleteDialog.value?.showModal()
}
function closeDeleteModal() { if (!isDeleting.value) deleteDialog.value?.close() }
async function confirmDelete() {
  if (!isAdmin.value || itemToDelete.value?.id === undefined || isDeleting.value) return
  isDeleting.value = true
  deleteError.value = ''
  try {
    await axios.delete(`/api/career/delete/${itemToDelete.value.id}`)
    deleteDialog.value?.close()
    await fetchCareers()
  } catch (error) { deleteError.value = errorMessage(error, copy.value.deleteFailed) }
  finally { isDeleting.value = false }
}
function entryNumber(index: number) {
  return String(index + 1).padStart(2, '0')
}
onMounted(fetchCareers)
</script>

<template>
  <div class="career-scene">
    <FixedSiteBackground watermark="CAREER" />
    <div class="career-page">
      <header class="career-header">
        <div class="career-header-copy">
          <p class="career-eyebrow">
            <span class="career-eyebrow-tag">EXPERIENCE</span>
            <span class="career-eyebrow-rule" aria-hidden="true"></span>
          </p>
          <h1>{{ t('car.title') }}</h1>
          <p class="career-subtitle">{{ t('car.subtitle') }}</p>
        </div>
        <button v-if="isAdmin" type="button" class="career-add" @click="openAddModal">
          <span aria-hidden="true">＋</span><span>{{ copy.add }}</span>
        </button>
      </header>

      <p v-if="loading" class="career-status" role="status">{{ copy.loading }}</p>
      <div v-else-if="loadError" class="career-status career-load-error" role="alert">
        <p>{{ loadError }}</p>
        <button type="button" @click="fetchCareers">{{ copy.retry }}</button>
      </div>
      <p v-else-if="!careerList.length" class="career-status">{{ copy.empty }}</p>

      <ol v-else class="career-timeline">
        <li
          v-for="(item, index) in careerList"
          :key="item.id ?? index"
          class="timeline-item"
          :class="{ 'timeline-item--latest': index === 0 || isCurrentCareer(item) }"
          :style="{ '--stagger': `${Math.min(index, 6) * 45}ms` }"
        >
          <span class="timeline-node" aria-hidden="true"></span>

          <article class="dossier-card" :aria-labelledby="`career-title-${index}`">
            <!-- Top meta strip: Slanted Date Plaque + Active badge + Log Index + Admin Actions -->
            <div class="dossier-meta">
              <div class="dossier-meta-left">
                <span class="dossier-index" aria-hidden="true">{{ entryNumber(index) }}</span>
                <p class="timeline-period">{{ careerPeriod(item, copy.present) }}</p>
                <span v-if="isCurrentCareer(item)" class="dossier-now-badge">ACTIVE</span>
              </div>
              <div v-if="isAdmin" class="timeline-actions">
                <button type="button" :disabled="item.id === undefined" @click="editItem(item)">{{ copy.edit }}</button>
                <button type="button" class="timeline-action--danger" :disabled="item.id === undefined" @click="openDeleteModal(item)">{{ copy.remove }}</button>
              </div>
            </div>

            <!-- Direction B: P3R High-Contrast White-Slash Organization Ribbon -->
            <div class="dossier-ribbon">
              <h2 :id="`career-title-${index}`" class="dossier-company">
                <svg class="timeline-icon timeline-company-icon" viewBox="0 0 24 24" aria-hidden="true" focusable="false">
                  <path d="M4 21V4h16v17M9 21v-5h6v5M8 8h1m6 0h1M8 12h1m6 0h1M2 21h20" />
                </svg>
                <span>{{ item.company }}</span>
              </h2>
            </div>

            <!-- Composed Deep-Blue Dossier Body: Role + Description + Slanted Tags -->
            <div class="dossier-body">
              <p v-if="item.position" class="timeline-position">
                <svg class="timeline-icon timeline-role-icon" viewBox="0 0 24 24" aria-hidden="true" focusable="false">
                  <rect x="3" y="5" width="18" height="15" rx="2" />
                  <path d="M9 3v4m6-4v4M14 11h4m-4 4h4M6 17c0-2 4-2 4 0" />
                  <circle cx="8" cy="11.5" r="1.5" />
                </svg>
                <span>{{ item.position }}</span>
              </p>

              <p v-if="item.description" class="timeline-description">{{ item.description }}</p>

              <ul v-if="careerTags(item.tags).length" class="timeline-tags">
                <li v-for="tag in careerTags(item.tags)" :key="tag">
                  <span class="tag-hash" aria-hidden="true">#</span><span>{{ tag }}</span>
                </li>
              </ul>
            </div>
          </article>
        </li>
      </ol>
    </div>

    <Teleport to="body">
      <dialog ref="editDialog" class="career-dialog" aria-labelledby="career-editor-title" @click.self="closeModal" @cancel="isSaving && $event.preventDefault()" @close="resetForm">
        <form class="career-dialog-content" @submit.prevent="submitForm">
          <header class="career-dialog-header">
            <h2 id="career-editor-title">{{ isEditing ? copy.editTitle : copy.addTitle }}</h2>
            <button type="button" :aria-label="copy.close" :disabled="isSaving" @click="closeModal">×</button>
          </header>
          <p v-if="saveError" class="career-dialog-error" role="alert">{{ saveError }}</p>
          <fieldset :disabled="isSaving">
            <div class="career-form-grid">
              <div class="career-field"><label for="career-start">{{ copy.start }}</label><input id="career-start" v-model="form.startDate" type="date" required /></div>
              <div class="career-field"><label for="career-end">{{ copy.end }}</label><input id="career-end" v-model="form.endDate" type="date" :min="form.startDate" :disabled="form.isCurrent" :required="!form.isCurrent" /></div>
            </div>
            <label class="career-checkbox"><input v-model="form.isCurrent" type="checkbox" />{{ copy.current }}</label>
            <div class="career-form-grid">
              <div class="career-field"><label for="career-company">{{ copy.company }}</label><input id="career-company" v-model="form.company" :placeholder="copy.companyPlaceholder" required /></div>
              <div class="career-field"><label for="career-position">{{ copy.position }}</label><input id="career-position" v-model="form.position" :placeholder="copy.positionPlaceholder" /></div>
            </div>
            <div class="career-field"><label for="career-description">{{ copy.description }}</label><textarea id="career-description" v-model="form.description" rows="5" :placeholder="copy.descriptionPlaceholder" /></div>
            <div class="career-field">
              <label for="career-tag">{{ copy.tags }}</label>
              <ul v-if="form.tagsList.length" class="career-edit-tags">
                <li v-for="(tag, index) in form.tagsList" :key="tag">{{ tag }}<button type="button" :aria-label="`${copy.removeTag}: ${tag}`" @click="removeTag(index)">×</button></li>
              </ul>
              <div class="career-tag-input">
                <input id="career-tag" v-model="newTag" :placeholder="copy.tagPlaceholder" @keydown.enter.prevent="addTag" />
                <button type="button" :aria-label="copy.addTag" @click="addTag">＋</button>
              </div>
            </div>
          </fieldset>
          <footer class="career-dialog-actions">
            <button type="button" class="career-secondary" :disabled="isSaving" @click="closeModal">{{ copy.cancel }}</button>
            <button type="submit" class="career-primary" :disabled="isSaving">{{ isSaving ? copy.saving : isEditing ? copy.save : copy.publish }}</button>
          </footer>
        </form>
      </dialog>

      <dialog ref="deleteDialog" class="career-dialog career-dialog--delete" aria-labelledby="career-delete-title" aria-describedby="career-delete-hint" @click.self="closeDeleteModal" @cancel="isDeleting && $event.preventDefault()" @close="itemToDelete = null">
        <div class="career-dialog-content">
          <header class="career-dialog-header">
            <h2 id="career-delete-title">{{ copy.deleteTitle }}</h2>
            <button type="button" :aria-label="copy.close" :disabled="isDeleting" @click="closeDeleteModal">×</button>
          </header>
          <p class="career-delete-company">{{ itemToDelete?.company }}</p>
          <p id="career-delete-hint" class="career-delete-hint">{{ copy.deleteHint }}</p>
          <p v-if="deleteError" class="career-dialog-error" role="alert">{{ deleteError }}</p>
          <footer class="career-dialog-actions">
            <button type="button" class="career-secondary" :disabled="isDeleting" @click="closeDeleteModal">{{ copy.cancel }}</button>
            <button type="button" class="career-danger" :disabled="isDeleting" @click="confirmDelete">{{ isDeleting ? copy.deleting : copy.confirmDelete }}</button>
          </footer>
        </div>
      </dialog>
    </Teleport>
  </div>
</template>

<style scoped>
/* =====================================================================
   CAREER SCENE & P3R HEADER
   ===================================================================== */
.career-scene {
  position: relative;
  isolation: isolate;
  min-height: calc(100svh - var(--site-topbar-height));
  overflow: hidden;
}

.career-page {
  position: relative;
  width: min(1320px, calc(100% - clamp(48px, 6.2vw, 112px)));
  margin: 0 auto;
  padding: calc(68px + var(--site-hud-clearance)) 0 84px;
}

.career-header {
  position: relative;
  display: flex;
  align-items: flex-end;
  justify-content: space-between;
  gap: 24px;
  padding-bottom: 30px;
}

.career-header::after {
  content: '';
  position: absolute;
  left: 0;
  right: 0;
  bottom: 0;
  height: 3px;
  background: linear-gradient(90deg, var(--p3-cyan) 0%, rgb(61 229 255 / 45%) 38%, transparent 100%);
  clip-path: polygon(0 0, 100% 0, calc(100% - 16px) 100%, 0 100%);
}

.career-header-copy {
  min-width: 0;
}

.career-eyebrow {
  display: flex;
  align-items: center;
  gap: 12px;
  margin: 0 0 14px;
}

.career-eyebrow-tag {
  display: inline-block;
  padding: 3px 13px 3px 10px;
  background: var(--p3-cyan);
  color: var(--p3-ink);
  font-family: var(--font-display);
  font-size: 0.96rem;
  font-weight: 900;
  font-style: italic;
  letter-spacing: 0.14em;
  clip-path: polygon(0 0, 100% 0, calc(100% - 8px) 100%, 0 100%);
}

.career-eyebrow-rule {
  width: 56px;
  height: 2px;
  background: linear-gradient(90deg, rgb(61 229 255 / 72%), transparent);
}

h1 {
  margin: 0;
  color: var(--p3-paper);
  font-size: clamp(2.15rem, 3.4vw, 3.1rem);
  font-weight: 800;
  letter-spacing: -0.045em;
  line-height: 1.18;
  text-shadow: 0 6px 24px rgb(4 12 34 / 52%);
}

.career-subtitle {
  margin: 12px 0 0;
  color: #bedaf8;
  font-size: 0.92rem;
  line-height: 1.85;
}

.career-add {
  display: inline-flex;
  align-items: center;
  gap: 9px;
  flex-shrink: 0;
  min-height: 42px;
  padding: 8px 20px;
  border: 0;
  background: var(--p3-paper);
  color: var(--p3-ink);
  font-size: 0.86rem;
  font-weight: 700;
  letter-spacing: 0.04em;
  clip-path: polygon(9px 0, 100% 0, calc(100% - 9px) 100%, 0 100%);
  transition: background-color .14s ease, transform .14s cubic-bezier(.16, 1.25, .3, 1);
}

.career-add:hover {
  background: var(--p3-cyan);
  transform: translateY(-2px);
}

.career-add > span:first-child {
  font-size: 1.05rem;
  line-height: 1;
}

/* =====================================================================
   TIMELINE RAIL & P3R DIAMOND NODES
   ===================================================================== */
.career-timeline {
  list-style: none;
  margin: 46px 0 0;
  padding: 0;
}

.timeline-item {
  position: relative;
  padding: 0 0 40px 44px;
  animation: p3-entry-in .38s cubic-bezier(.16, 1, .3, 1) var(--stagger, 0ms) both;
}

.timeline-item:last-child {
  padding-bottom: 0;
}

@keyframes p3-entry-in {
  from { opacity: 0; transform: translateX(-10px); }
  to { opacity: 1; transform: translateX(0); }
}

/* Vertical cyan-faded rail */
.timeline-item:not(:last-child)::after {
  content: '';
  position: absolute;
  left: 8px;
  top: 26px;
  bottom: -6px;
  width: 2px;
  background: linear-gradient(180deg, rgb(61 229 255 / 55%) 0%, rgb(92 201 255 / 22%) 100%);
}

/* Rotated Diamond Node (Latest / Current highlighted with luminous cyan glow) */
.timeline-node {
  position: absolute;
  left: 2px;
  top: 12px;
  z-index: 2;
  width: 14px;
  height: 14px;
  background: #081739;
  border: 2px solid #76dcff;
  transform: rotate(45deg);
  transition: transform .16s cubic-bezier(.16, 1.25, .3, 1), background-color .16s ease, box-shadow .16s ease;
}

.timeline-item--latest .timeline-node {
  background: var(--p3-cyan);
  border-color: var(--p3-paper);
  box-shadow: 0 0 0 5px rgb(61 229 255 / 22%), 0 0 18px rgb(61 229 255 / 72%);
}

.timeline-item:hover .timeline-node {
  transform: rotate(45deg) scale(1.18);
  border-color: var(--p3-paper);
}

/* =====================================================================
   DIRECTION B: P3R WHITE-SLASH HEADER RIBBON + DEEP-BLUE DOSSIER BODY
   ===================================================================== */
.dossier-card {
  position: relative;
  transition: transform .18s cubic-bezier(.16, 1.22, .3, 1);
}

.dossier-card:hover {
  transform: translateX(5px);
}

/* Top Metadata Strip (Log Index + Slanted Date Plaque + Active Pill + Admin Buttons) */
.dossier-meta {
  display: flex;
  align-items: center;
  justify-content: space-between;
  flex-wrap: wrap;
  gap: 10px 16px;
  margin-bottom: 10px;
}

.dossier-meta-left {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 10px;
}

.dossier-index {
  font-family: var(--font-display);
  font-size: 1.45rem;
  font-weight: 900;
  font-style: italic;
  line-height: 1;
  letter-spacing: 0.02em;
  color: rgb(92 201 255 / 55%);
  user-select: none;
}

.timeline-item--latest .dossier-index {
  color: var(--p3-cyan);
}

.timeline-period {
  margin: 0;
  padding: 3px 13px 3px 11px;
  background: rgb(6 17 44 / 86%);
  border: 1px solid rgb(92 201 255 / 32%);
  border-inline-start: 3px solid var(--p3-cyan);
  color: var(--p3-ice);
  font-family: var(--font-display);
  font-size: 1rem;
  font-weight: 800;
  font-style: italic;
  font-variant-numeric: tabular-nums;
  letter-spacing: 0.06em;
  line-height: 1.25;
  clip-path: polygon(0 0, 100% 0, calc(100% - 8px) 100%, 0 100%);
}

.dossier-now-badge {
  display: inline-block;
  padding: 2px 9px;
  background: var(--p3-cyan);
  color: var(--p3-ink);
  font-family: var(--font-display);
  font-size: 0.8rem;
  font-weight: 900;
  font-style: italic;
  letter-spacing: 0.1em;
  line-height: 1.2;
  transform: skewX(-12deg);
}

.timeline-actions {
  display: flex;
  gap: 8px;
  flex-shrink: 0;
}

.timeline-actions button {
  border: 1px solid rgb(92 201 255 / 32%);
  background: rgb(6 18 46 / 72%);
  color: var(--p3-ice);
  padding: 5px 12px;
  font-size: 0.76rem;
  font-weight: 600;
  clip-path: polygon(5px 0, 100% 0, calc(100% - 5px) 100%, 0 100%);
  transition: background-color .14s ease, color .14s ease, border-color .14s ease;
}

.timeline-actions button:hover {
  background: var(--p3-cyan);
  border-color: var(--p3-cyan);
  color: var(--p3-ink);
}

.timeline-actions .timeline-action--danger:hover {
  background: var(--p3-vermilion);
  border-color: var(--p3-vermilion);
  color: #ffffff;
}

/* P3R Pure-White Slashed Organization Ribbon (Black Ink on Crisp White) */
.dossier-ribbon {
  position: relative;
  z-index: 2;
  display: inline-block;
  max-width: 100%;
  padding: 12px 34px 12px 20px;
  background: var(--p3-paper);
  color: var(--p3-ink);
  border-inline-start: 6px solid var(--p3-cyan);
  clip-path: polygon(0 0, calc(100% - 18px) 0, 100% 100%, 0 100%);
  box-shadow: 0 10px 26px rgb(2 8 26 / 45%);
  transition: border-color .14s ease, box-shadow .16s ease;
}

.dossier-card:hover .dossier-ribbon {
  border-inline-start-color: var(--p3-vermilion);
  box-shadow: 0 12px 30px rgb(2 8 26 / 58%);
}

.dossier-company {
  display: grid;
  grid-template-columns: 22px minmax(0, 1fr);
  gap: 11px;
  align-items: start;
  margin: 0;
  color: var(--p3-ink);
  font-size: clamp(1.16rem, 1.75vw, 1.42rem);
  font-weight: 800;
  line-height: 1.42;
  letter-spacing: -0.02em;
  overflow-wrap: anywhere;
}

.timeline-icon {
  flex-shrink: 0;
  fill: none;
  stroke: currentColor;
  stroke-width: 1.85;
  stroke-linecap: round;
  stroke-linejoin: round;
}

.timeline-company-icon {
  width: 22px;
  height: 22px;
  margin-top: 4px;
  color: #103b96;
  transition: color .14s ease;
}

.dossier-card:hover .timeline-company-icon {
  color: var(--p3-vermilion);
}

/* Composed Deep-Blue Chamfered Dossier Body tucked right beneath the white ribbon */
.dossier-body {
  position: relative;
  z-index: 1;
  margin-top: -6px;
  padding: 22px clamp(18px, 2.6vw, 30px) 22px;
  background: linear-gradient(108deg, rgb(6 17 44 / 88%) 0%, rgb(10 28 70 / 72%) 100%);
  backdrop-filter: blur(8px);
  border: 1px solid rgb(92 201 255 / 22%);
  border-inline-start: 3px solid rgb(61 229 255 / 55%);
  clip-path: polygon(0 0, 100% 0, 100% calc(100% - 14px), calc(100% - 14px) 100%, 0 100%);
  box-shadow: 0 14px 34px rgb(2 8 24 / 38%);
}

.timeline-item--latest .dossier-body {
  border-color: rgb(61 229 255 / 38%);
  border-inline-start-color: var(--p3-cyan);
}

.timeline-position {
  display: grid;
  grid-template-columns: 20px minmax(0, 1fr);
  gap: 10px;
  align-items: start;
  margin: 0;
  color: var(--p3-ice);
  font-size: 0.96rem;
  font-weight: 600;
  line-height: 1.7;
  overflow-wrap: anywhere;
}

.timeline-role-icon {
  width: 19px;
  height: 19px;
  margin-top: 4px;
  color: var(--p3-cyan);
}

.timeline-description {
  margin: 14px 0 0;
  max-width: 880px;
  color: #e4f0ff;
  font-size: 0.94rem;
  line-height: 1.95;
  white-space: pre-wrap;
  overflow-wrap: anywhere;
}

.timeline-position + .timeline-description {
  margin-top: 14px;
}

.dossier-body > .timeline-description:first-child {
  margin-top: 0;
}

.timeline-tags {
  display: flex;
  flex-wrap: wrap;
  list-style: none;
  padding: 0;
  margin: 18px 0 0;
  gap: 8px 10px;
}

.timeline-tags li {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  padding: 3px 12px 4px;
  background: rgb(15 41 100 / 72%);
  border: 1px solid rgb(92 201 255 / 30%);
  color: #dff4ff;
  font-size: 0.77rem;
  font-weight: 600;
  line-height: 1.5;
  overflow-wrap: anywhere;
  clip-path: polygon(6px 0, 100% 0, calc(100% - 6px) 100%, 0 100%);
  transition: background-color .12s ease, color .12s ease;
}

.timeline-tags li:hover {
  background: var(--p3-paper);
  color: var(--p3-ink);
}

.tag-hash {
  color: var(--p3-cyan);
  font-family: var(--font-display);
  font-size: 0.92rem;
  font-weight: 900;
  font-style: italic;
}

.timeline-tags li:hover .tag-hash {
  color: var(--p3-vermilion);
}

/* Status & Error states */
.career-status {
  margin: 48px 0;
  font-size: 0.92rem;
  line-height: 1.9;
  color: #c5defa;
}

.career-load-error p {
  margin: 0 0 12px;
}

.career-load-error button {
  padding: 7px 16px;
  border: 1px solid rgb(92 201 255 / 45%);
  background: rgb(6 18 46 / 80%);
  color: var(--p3-ice);
  font-size: 0.82rem;
  font-weight: 600;
  clip-path: polygon(6px 0, 100% 0, calc(100% - 6px) 100%, 0 100%);
}

.career-load-error button:hover {
  background: var(--p3-cyan);
  color: var(--p3-ink);
}

/* =====================================================================
   P3R ADMIN DIALOGS (EDIT & DELETE)
   ===================================================================== */
.career-dialog {
  --site-focus: var(--p3-cyan);
  width: min(640px, calc(100% - 32px));
  max-height: 90svh;
  padding: 0;
  margin: auto;
  border: 1px solid rgb(92 201 255 / 42%);
  border-block-start: 4px solid var(--p3-cyan);
  background: var(--p3-paper);
  color: var(--p3-ink);
  font-family: var(--font-sans);
  box-shadow: 0 24px 60px rgb(2 8 24 / 64%);
}

.career-dialog::backdrop {
  background: rgb(4 11 29 / 72%);
  backdrop-filter: blur(4px);
}

.career-dialog-content {
  padding: 28px 32px;
}

.career-dialog-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
  margin-bottom: 22px;
}

.career-dialog-header h2 {
  font-size: 21px;
  font-weight: 700;
  margin: 0;
  color: #09183a;
}

.career-dialog-header > button {
  padding: 4px 10px;
  line-height: 1;
  font-size: 26px;
  border: 0;
  background: transparent;
  color: #214070;
}

.career-dialog-header > button:hover {
  background: #e1efff;
}

.career-dialog button:disabled {
  opacity: .5;
  cursor: default;
}

.career-dialog fieldset {
  border: 0;
  padding: 0;
  margin: 0;
  min-width: 0;
}

.career-form-grid {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 18px;
}

.career-field {
  margin-bottom: 18px;
  min-width: 0;
}

.career-field > label {
  display: block;
  margin-bottom: 7px;
  font-size: 12px;
  font-weight: 600;
  color: #1c355c;
}

.career-field input,
.career-field textarea {
  display: block;
  min-width: 0;
  width: 100%;
  border: 1px solid #96b4d9;
  background: #ffffff;
  color: var(--p3-ink);
  padding: 10px 12px;
  font-size: 14px;
  line-height: 1.7;
}

.career-field input:disabled {
  opacity: .5;
  background: #eef3fa;
}

.career-field textarea {
  resize: vertical;
  min-height: 100px;
}

.career-checkbox {
  display: flex;
  align-items: center;
  gap: 9px;
  margin: 0 0 22px;
  font-size: 13px;
  font-weight: 600;
  color: #162e57;
  line-height: 1.7;
}

.career-checkbox input {
  accent-color: #0e2c72;
}

.career-edit-tags {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  list-style: none;
  margin: 0 0 12px;
  padding: 0;
}

.career-edit-tags li {
  display: inline-flex;
  align-items: center;
  gap: 8px;
  padding: 4px 8px 4px 12px;
  background: #e4f0ff;
  color: #0d2658;
  font-size: 12px;
  font-weight: 600;
  clip-path: polygon(5px 0, 100% 0, calc(100% - 5px) 100%, 0 100%);
}

.career-edit-tags button {
  border: 0;
  background: transparent;
  color: inherit;
  padding: 2px 5px;
  font-size: 16px;
  line-height: 1;
}

.career-tag-input {
  position: relative;
}

.career-tag-input input {
  padding-right: 48px;
}

.career-tag-input > button {
  position: absolute;
  right: 5px;
  top: 5px;
  bottom: 5px;
  width: 36px;
  border: 0;
  background: #0e2c72;
  color: #ffffff;
  font-size: 20px;
}

.career-tag-input > button:hover {
  background: #1745ad;
}

.career-dialog-actions {
  display: flex;
  justify-content: flex-end;
  gap: 10px;
  margin-top: 24px;
  padding-top: 20px;
  border-top: 1px solid #d2e1f4;
}

.career-dialog-actions button {
  padding: 9px 18px;
  font-size: 13px;
  font-weight: 700;
  clip-path: polygon(6px 0, 100% 0, calc(100% - 6px) 100%, 0 100%);
}

.career-dialog-actions .career-secondary {
  background: transparent;
  color: #162c52;
  border: 1px solid #86a4c9;
}

.career-dialog-actions .career-primary {
  background: #0e2c72;
  color: #ffffff;
  border: 0;
}

.career-dialog-actions .career-primary:hover {
  background: #1745ad;
}

.career-dialog-actions .career-danger {
  background: #c62828;
  color: #ffffff;
  border: 0;
}

.career-dialog-actions .career-danger:hover {
  background: #a41d1d;
}

.career-dialog-error {
  padding: 11px 13px;
  margin: 0 0 18px;
  background: #fff0ef;
  border-inline-start: 3px solid #c62828;
  color: #9b2626;
  font-size: 13px;
  line-height: 1.8;
}

.career-dialog--delete {
  width: min(440px, calc(100% - 32px));
}

.career-delete-company {
  font-size: 15px;
  font-weight: 700;
  color: #09183a;
  line-height: 1.8;
  overflow-wrap: anywhere;
}

.career-delete-hint {
  color: #425a7a;
  font-size: 13px;
  line-height: 1.9;
}

/* =====================================================================
   RESPONSIVE & REDUCED MOTION
   ===================================================================== */
@media (max-width: 900px) {
  .career-page {
    width: calc(100% - 48px);
    padding-top: 38px;
  }
}

@media (max-width: 640px) {
  .career-page {
    width: calc(100% - 32px);
    padding: 30px 0 56px;
  }
  .career-header {
    align-items: flex-start;
    flex-wrap: wrap;
    gap: 16px;
    padding-bottom: 22px;
  }
  h1 {
    font-size: 2rem;
  }
  .career-subtitle {
    font-size: 0.85rem;
  }
  .career-add {
    padding: 7px 14px;
    font-size: 0.8rem;
  }
  .career-timeline {
    margin-top: 32px;
  }
  .timeline-item {
    padding-left: 28px;
    padding-bottom: 30px;
  }
  .timeline-item:not(:last-child)::after {
    left: 6px;
  }
  .timeline-node {
    left: 1px;
    width: 12px;
    height: 12px;
  }
  .dossier-card:hover {
    transform: none;
  }
  .dossier-ribbon {
    display: block;
    padding: 10px 22px 10px 14px;
    clip-path: polygon(0 0, calc(100% - 12px) 0, 100% 100%, 0 100%);
  }
  .dossier-company {
    font-size: 1.1rem;
  }
  .dossier-body {
    padding: 18px 15px 18px;
  }
  .timeline-position,
  .timeline-description {
    font-size: 0.89rem;
  }
  .career-dialog-content {
    padding: 22px 18px;
  }
  .career-form-grid {
    grid-template-columns: 1fr;
    gap: 0;
  }
  .career-dialog-header h2 {
    font-size: 19px;
  }
}

@media (prefers-reduced-motion: reduce) {
  .timeline-item {
    animation: none;
  }
}
</style>
