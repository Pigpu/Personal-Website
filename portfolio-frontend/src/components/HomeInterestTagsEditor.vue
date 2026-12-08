<script setup lang="ts">
import { computed, onMounted, onUnmounted, ref } from 'vue'
import { onBeforeRouteLeave } from 'vue-router'
import { useI18n } from 'vue-i18n'
import axios from 'axios'
import { homeUi } from '../locales/homepage'
import {
  deleteInterestTag,
  getInterestTags,
  localizeInterestTag,
  reorderInterestTags,
  saveInterestTag,
  siteLanguage,
  siteLanguages,
} from '../services/homepage'
import type { InterestTag, InterestTagDraft, SiteLanguage } from '../services/homepage'

const MAX_TAGS = 20
const emit = defineEmits<{ updated: [] }>()
const { locale } = useI18n()
const currentSiteLang = computed(() => siteLanguage(locale.value))
const copy = computed(() => homeUi[currentSiteLang.value])

const dialog = ref<HTMLDialogElement | null>(null)
const opened = ref(false)
const language = ref<SiteLanguage>('zh')
const loading = ref(false)
const ready = ref(false)
const saving = ref(false)
const dirty = ref(false)
const error = ref('')
const success = ref('')
const confirmDeleteId = ref<number | null>(null)
const pendingAction = ref<(() => void) | null>(null)

const tags = ref<InterestTag[]>([])
const blankDraft = (): InterestTagDraft => ({
  labelZh: '',
  labelEn: '',
  labelJa: '',
  descriptionZh: '',
  descriptionEn: '',
  descriptionJa: '',
})
const draft = ref<InterestTagDraft>(blankDraft())

const labelKeyMap: Record<SiteLanguage, 'labelZh' | 'labelEn' | 'labelJa'> = {
  zh: 'labelZh',
  en: 'labelEn',
  ja: 'labelJa',
}
const descKeyMap: Record<SiteLanguage, 'descriptionZh' | 'descriptionEn' | 'descriptionJa'> = {
  zh: 'descriptionZh',
  en: 'descriptionEn',
  ja: 'descriptionJa',
}

const activeLabel = computed({
  get: () => draft.value[labelKeyMap[language.value]],
  set: (value: string) => {
    draft.value[labelKeyMap[language.value]] = value
    changed()
  },
})

const activeDescription = computed({
  get: () => draft.value[descKeyMap[language.value]],
  set: (value: string) => {
    draft.value[descKeyMap[language.value]] = value
    changed()
  },
})

const previewLabel = computed(() => {
  const localized = localizeInterestTag(draft.value, language.value)
  return localized.label || copy.value.interestLabel
})

const atLimitForNew = computed(() => draft.value.id === undefined && tags.value.length >= MAX_TAGS)

function hasLangContent(item: Pick<InterestTag, 'labelZh' | 'labelEn' | 'labelJa'>, lang: SiteLanguage): boolean {
  return Boolean(item[labelKeyMap[lang]]?.trim())
}

function changed() {
  dirty.value = true
  error.value = ''
  success.value = ''
  confirmDeleteId.value = null
}

function requestAction(action: () => void) {
  if (saving.value || loading.value) return
  if (dirty.value) pendingAction.value = action
  else action()
}

function discardChanges() {
  const action = pendingAction.value
  pendingAction.value = null
  dirty.value = false
  action?.()
}

function close() {
  dialog.value?.close()
}

function requestClose() {
  requestAction(close)
}

function report(cause: unknown) {
  if (axios.isAxiosError(cause)) {
    if ([401, 403].includes(cause.response?.status || 0)) {
      error.value = copy.value.forbidden
      return
    }
    const serverMessage = typeof cause.response?.data?.message === 'string' ? cause.response.data.message.trim() : ''
    if (serverMessage && [400, 404, 502, 503].includes(cause.response?.status || 0)) {
      error.value = serverMessage
      return
    }
  }
  error.value = copy.value.saveFailed
}

async function load() {
  loading.value = true
  ready.value = false
  error.value = ''
  success.value = ''
  confirmDeleteId.value = null
  try {
    tags.value = await getInterestTags()
    draft.value = blankDraft()
    dirty.value = false
    ready.value = true
  } catch (cause) {
    report(cause)
    if (error.value !== copy.value.forbidden) error.value = copy.value.loadFailed
  } finally {
    loading.value = false
  }
}

async function open() {
  language.value = currentSiteLang.value
  dirty.value = false
  pendingAction.value = null
  confirmDeleteId.value = null
  opened.value = true
  dialog.value?.showModal()
  await load()
}

defineExpose({ open })

function selectTag(tag?: InterestTag) {
  requestAction(() => {
    draft.value = tag
      ? {
          id: tag.id,
          labelZh: tag.labelZh,
          labelEn: tag.labelEn,
          labelJa: tag.labelJa,
          descriptionZh: tag.descriptionZh,
          descriptionEn: tag.descriptionEn,
          descriptionJa: tag.descriptionJa,
        }
      : blankDraft()
    dirty.value = false
    error.value = ''
    success.value = ''
    confirmDeleteId.value = null
    dialog.value?.querySelector<HTMLInputElement>('#interest-label-input')?.focus()
  })
}

async function submit() {
  if (!ready.value || saving.value) return
  if (atLimitForNew.value) {
    error.value = copy.value.interestMaxReached
    return
  }
  const hasAnyLabel =
    Boolean(draft.value.labelZh.trim()) ||
    Boolean(draft.value.labelEn.trim()) ||
    Boolean(draft.value.labelJa.trim())
  if (!hasAnyLabel) {
    error.value = copy.value.interestLabelRequired
    return
  }

  saving.value = true
  error.value = ''
  success.value = ''
  confirmDeleteId.value = null
  try {
    const saved = await saveInterestTag(draft.value)
    const exists = tags.value.some(item => item.id === saved.id)
    tags.value = exists
      ? tags.value.map(item => (item.id === saved.id ? saved : item))
      : [...tags.value, saved]
    draft.value = blankDraft()
    dirty.value = false
    success.value = copy.value.saved
    emit('updated')
  } catch (cause) {
    report(cause)
  } finally {
    saving.value = false
  }
}

function handleDeleteClick(tag: InterestTag) {
  if (saving.value) return
  if (confirmDeleteId.value !== tag.id) {
    confirmDeleteId.value = tag.id
    return
  }
  void (async () => {
    saving.value = true
    error.value = ''
    success.value = ''
    try {
      await deleteInterestTag(tag.id)
      tags.value = tags.value.filter(item => item.id !== tag.id)
      if (draft.value.id === tag.id) {
        draft.value = blankDraft()
        dirty.value = false
      }
      confirmDeleteId.value = null
      success.value = copy.value.saved
      emit('updated')
    } catch (cause) {
      report(cause)
    } finally {
      saving.value = false
    }
  })()
}

async function moveTag(index: number, delta: -1 | 1) {
  const target = index + delta
  if (saving.value || target < 0 || target >= tags.value.length) return
  const next = [...tags.value]
  const [moved] = next.splice(index, 1)
  if (!moved) return
  next.splice(target, 0, moved)

  saving.value = true
  error.value = ''
  success.value = ''
  confirmDeleteId.value = null
  try {
    tags.value = await reorderInterestTags(next.map(item => item.id))
    success.value = copy.value.saved
    emit('updated')
  } catch (cause) {
    report(cause)
  } finally {
    saving.value = false
  }
}

function beforeUnload(event: BeforeUnloadEvent) {
  if (opened.value && dirty.value) {
    event.preventDefault()
    event.returnValue = ''
  }
}

onBeforeRouteLeave(() => !opened.value || !dirty.value || window.confirm(copy.value.discard))
onMounted(() => window.addEventListener('beforeunload', beforeUnload))
onUnmounted(() => {
  window.removeEventListener('beforeunload', beforeUnload)
  close()
})
</script>

<template>
  <Teleport to="body">
    <dialog
      ref="dialog"
      class="interest-editor"
      aria-labelledby="interest-editor-title"
      @cancel.prevent="requestClose"
      @click.self="requestClose"
      @close="opened = false; pendingAction = null; confirmDeleteId = null"
    >
      <div class="ie-shell">
        <header class="ie-header">
          <div class="ie-title-group">
            <span class="ie-kicker" aria-hidden="true">INTERESTS // MANAGER</span>
            <h2 id="interest-editor-title">
              {{ copy.interestsEditorTitle }}
              <span class="ie-count">{{ tags.length }} / {{ MAX_TAGS }} {{ copy.interestCountSuffix }}</span>
            </h2>
          </div>
          <button type="button" class="ie-close" :aria-label="copy.close" :disabled="loading || saving" @click="requestClose">×</button>
        </header>

        <p class="ie-hint">{{ copy.interestsHint }}</p>

        <p v-if="loading" class="ie-status" role="status">{{ copy.loading }}</p>
        <p v-if="error" class="ie-error" role="alert">{{ error }}</p>
        <p v-if="success" class="ie-status ie-status--ok" role="status">{{ success }}</p>

        <div v-if="pendingAction" class="ie-discard" role="alert">
          <p>{{ copy.discard }}</p>
          <div class="ie-discard-actions">
            <button type="button" @click="pendingAction = null">{{ copy.keepEditing }}</button>
            <button type="button" class="ie-discard-confirm" @click="discardChanges">{{ copy.discardChanges }}</button>
          </div>
        </div>

        <template v-if="ready">
          <!-- Existing Tags List with Order & Actions -->
          <section class="ie-list-section" :aria-label="copy.interestsRegion">
            <p v-if="!tags.length" class="ie-empty">{{ copy.noInterests }}</p>
            <ul v-else class="ie-list">
              <li
                v-for="(item, index) in tags"
                :key="item.id"
                class="ie-item"
                :class="{ 'is-editing': draft.id === item.id }"
              >
                <span class="ie-item-index">{{ String(index + 1).padStart(2, '0') }}</span>
                <div class="ie-item-body">
                  <div class="ie-item-top">
                    <strong class="ie-item-label">{{ localizeInterestTag(item, currentSiteLang).label }}</strong>
                    <span class="ie-lang-dots" aria-hidden="true">
                      <i :class="{ 'is-filled': hasLangContent(item, 'zh') }">中</i>
                      <i :class="{ 'is-filled': hasLangContent(item, 'en') }">EN</i>
                      <i :class="{ 'is-filled': hasLangContent(item, 'ja') }">日</i>
                    </span>
                  </div>
                  <p class="ie-item-desc">{{ localizeInterestTag(item, currentSiteLang).description || copy.interestNoDesc }}</p>
                </div>
                <div class="ie-item-actions">
                  <button
                    type="button"
                    class="ie-icon-btn"
                    :title="copy.moveUp"
                    :aria-label="copy.moveUp"
                    :disabled="saving || index === 0"
                    @click="moveTag(index, -1)"
                  >↑</button>
                  <button
                    type="button"
                    class="ie-icon-btn"
                    :title="copy.moveDown"
                    :aria-label="copy.moveDown"
                    :disabled="saving || index === tags.length - 1"
                    @click="moveTag(index, 1)"
                  >↓</button>
                  <button
                    type="button"
                    class="ie-action-btn"
                    :disabled="saving"
                    @click="selectTag(item)"
                  >{{ copy.editInterest }}</button>
                  <button
                    type="button"
                    class="ie-action-btn ie-action-btn--danger"
                    :class="{ 'is-confirming': confirmDeleteId === item.id }"
                    :disabled="saving"
                    @click="handleDeleteClick(item)"
                  >{{ confirmDeleteId === item.id ? copy.confirmDeleteTag : copy.deleteTag }}</button>
                </div>
              </li>
            </ul>
          </section>

          <!-- Create / Edit Form -->
          <form class="ie-form" @submit.prevent="submit">
            <div class="ie-form-heading">
              <h3>{{ draft.id !== undefined ? copy.editInterest : copy.newInterest }}</h3>
              <button
                v-if="draft.id !== undefined"
                type="button"
                class="ie-new-btn"
                :disabled="saving"
                @click="selectTag()"
              >+ {{ copy.newInterest }}</button>
            </div>

            <!-- Live P3R Visual Preview Bar -->
            <div class="ie-preview-bar" aria-hidden="true">
              <span class="ie-preview-title">{{ copy.interestPreview }}</span>
              <div class="ie-preview-pills">
                <span class="ie-preview-slot">
                  <em>{{ copy.interestPreviewDefault }}</em>
                  <span class="ie-preview-pill">{{ previewLabel }}</span>
                </span>
                <span class="ie-preview-slot">
                  <em>{{ copy.interestPreviewHover }}</em>
                  <span class="ie-preview-pill ie-preview-pill--hover">{{ previewLabel }}</span>
                </span>
              </div>
            </div>

            <fieldset :disabled="saving || atLimitForNew">
              <div class="ie-languages">
                <button
                  v-for="lang in siteLanguages"
                  :key="lang.value"
                  type="button"
                  :aria-pressed="language === lang.value"
                  @click="language = lang.value"
                >
                  <span>{{ lang.label }}</span>
                  <span v-if="hasLangContent(draft, lang.value)" class="ie-lang-dot" aria-hidden="true"></span>
                </button>
              </div>

              <div class="ie-field">
                <div class="ie-field-head">
                  <label for="interest-label-input">{{ copy.interestLabel }}</label>
                  <span class="ie-char-count">{{ activeLabel.length }} / 60</span>
                </div>
                <input
                  id="interest-label-input"
                  v-model="activeLabel"
                  :lang="language"
                  maxlength="60"
                  :placeholder="copy.interestLabelPlaceholder"
                />
              </div>

              <div class="ie-field">
                <div class="ie-field-head">
                  <label for="interest-desc-input">{{ copy.interestDescription }}</label>
                  <span class="ie-char-count">{{ activeDescription.length }} / 2000</span>
                </div>
                <textarea
                  id="interest-desc-input"
                  v-model="activeDescription"
                  :lang="language"
                  rows="4"
                  maxlength="2000"
                  :placeholder="copy.interestDescriptionPlaceholder"
                />
              </div>
            </fieldset>

            <footer class="ie-footer">
              <button type="button" :disabled="saving" @click="requestClose">{{ copy.close }}</button>
              <button
                type="submit"
                class="ie-save"
                :disabled="saving || atLimitForNew || !dirty"
              >{{ saving ? copy.saving : copy.save }}</button>
            </footer>
          </form>
        </template>
      </div>
    </dialog>
  </Teleport>
</template>

<style scoped>
.interest-editor {
  --site-focus: var(--p3-cyan);
  width: min(780px, calc(100% - 32px));
  max-height: 90svh;
  margin: auto;
  padding: 0;
  border: 1px solid rgb(92 201 255 / 44%);
  border-block-start: 4px solid var(--p3-cyan);
  background: var(--p3-paper);
  color: var(--p3-ink);
  font-family: var(--font-sans);
  box-shadow: 0 24px 60px rgb(2 8 24 / 66%);
}

.interest-editor::backdrop {
  background: rgb(4 11 29 / 74%);
  backdrop-filter: blur(4px);
}

.ie-shell {
  padding: 26px 30px;
}

.ie-header {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 12px;
}

.ie-kicker {
  display: block;
  margin-bottom: 3px;
  font-family: var(--font-display);
  font-size: 0.78rem;
  font-weight: 800;
  font-style: italic;
  letter-spacing: 0.14em;
  color: #1248b8;
}

.ie-header h2 {
  display: flex;
  align-items: baseline;
  flex-wrap: wrap;
  gap: 10px;
  margin: 0;
  font-size: 22px;
  font-weight: 700;
  color: #08183b;
}

.ie-count {
  font-size: 12px;
  font-weight: 600;
  color: #4a6382;
}

.ie-close {
  border: 0;
  background: transparent;
  color: inherit;
  font-size: 28px;
  line-height: 1;
  padding: 4px 10px;
  border-radius: 4px;
}

.ie-close:hover {
  background: #edf3fc;
}

.ie-hint {
  margin: 12px 0 18px;
  font-size: 12.5px;
  line-height: 1.8;
  color: #4a6382;
}

.ie-status,
.ie-error {
  margin: 0 0 14px;
  padding: 9px 12px;
  border-radius: 4px;
  font-size: 13px;
  line-height: 1.65;
}

.ie-status {
  background: #edf3fc;
  color: #163a78;
}

.ie-status--ok {
  background: #e8f8f0;
  color: #0e5a36;
}

.ie-error {
  background: #fff0ef;
  color: #9b332e;
}

.ie-discard {
  padding: 12px;
  margin-bottom: 16px;
  background: #fff6df;
  color: #735514;
  font-size: 13px;
}

.ie-discard p {
  margin: 0 0 8px;
}

.ie-discard-actions {
  display: flex;
  gap: 8px;
}

.ie-discard-actions button {
  padding: 6px 12px;
  border: 1px solid #d5b462;
  background: #fff;
  color: #5c430d;
  border-radius: 4px;
  font-size: 12px;
}

.ie-discard-actions .ie-discard-confirm {
  background: #735514;
  border-color: #735514;
  color: #fff;
}

.ie-list-section {
  margin-bottom: 20px;
  padding-bottom: 16px;
  border-bottom: 1px solid #dce5f1;
}

.ie-empty {
  margin: 0;
  padding: 14px 16px;
  background: #f3f7fd;
  border: 1px dashed #bfd2ea;
  font-size: 13px;
  color: #4a6382;
}

.ie-list {
  list-style: none;
  margin: 0;
  padding: 0;
  max-height: 230px;
  overflow-y: auto;
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.ie-item {
  display: grid;
  grid-template-columns: 30px minmax(0, 1fr) auto;
  align-items: center;
  gap: 10px;
  padding: 10px 12px;
  background: #f6f9fe;
  border: 1px solid #d7e3f3;
  transition: border-color .14s ease, background-color .14s ease;
}

.ie-item.is-editing {
  background: #e9f3ff;
  border-color: #2166dc;
}

.ie-item-index {
  font-family: var(--font-display);
  font-size: 1rem;
  font-weight: 800;
  font-style: italic;
  color: #1649b2;
}

.ie-item-body {
  min-width: 0;
}

.ie-item-top {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
}

.ie-item-label {
  font-size: 14px;
  font-weight: 700;
  color: #0b2256;
  overflow-wrap: anywhere;
}

.ie-lang-dots {
  display: inline-flex;
  gap: 4px;
}

.ie-lang-dots i {
  font-style: normal;
  font-size: 10px;
  font-weight: 700;
  padding: 1px 5px;
  background: #e2eaf6;
  color: #879ab4;
}

.ie-lang-dots i.is-filled {
  background: #0d2f7a;
  color: #f7fbff;
}

.ie-item-desc {
  margin: 3px 0 0;
  font-size: 12px;
  color: #4e6685;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.ie-item-actions {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  flex-shrink: 0;
}

.ie-icon-btn,
.ie-action-btn {
  border: 1px solid #c6d6ea;
  background: #ffffff;
  color: #1a3b73;
  font-size: 12px;
  font-weight: 600;
  padding: 4px 8px;
  border-radius: 3px;
  transition: background-color .12s ease, border-color .12s ease, color .12s ease;
}

.ie-icon-btn {
  width: 26px;
  padding: 4px 0;
  text-align: center;
}

.ie-icon-btn:hover:not(:disabled),
.ie-action-btn:hover:not(:disabled) {
  background: #e8f1fd;
  border-color: #2857a5;
}

.ie-action-btn--danger {
  color: #a62b26;
  border-color: #e9c5c3;
}

.ie-action-btn--danger:hover:not(:disabled) {
  background: #fff0ef;
  border-color: #c9372c;
}

.ie-action-btn--danger.is-confirming {
  background: #c9372c;
  border-color: #c9372c;
  color: #ffffff;
}

.ie-form-heading {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  margin-bottom: 12px;
}

.ie-form-heading h3 {
  margin: 0;
  font-size: 15px;
  font-weight: 700;
  color: #0b2256;
}

.ie-new-btn {
  border: 1px solid #2857a5;
  background: transparent;
  color: #2857a5;
  padding: 5px 11px;
  font-size: 12px;
  font-weight: 600;
  border-radius: 4px;
}

.ie-new-btn:hover:not(:disabled) {
  background: #e8f0fc;
}

.ie-preview-bar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  flex-wrap: wrap;
  gap: 10px 18px;
  margin-bottom: 16px;
  padding: 12px 16px;
  background: linear-gradient(125deg, #071436 0%, #0d255e 100%);
  border: 1px solid rgb(92 201 255 / 35%);
  border-inline-start: 4px solid var(--p3-cyan);
}

.ie-preview-title {
  font-size: 11.5px;
  font-weight: 700;
  letter-spacing: 0.06em;
  color: #9edbff;
}

.ie-preview-pills {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 14px;
}

.ie-preview-slot {
  display: inline-flex;
  align-items: center;
  gap: 8px;
}

.ie-preview-slot em {
  font-style: normal;
  font-size: 11px;
  color: #9ec0e8;
}

.ie-preview-pill {
  display: inline-flex;
  align-items: center;
  padding: 5px 14px;
  background: var(--p3-paper);
  color: #0b2c78;
  font-size: 12.5px;
  font-weight: 800;
  clip-path: polygon(5px 0, 100% 0, calc(100% - 5px) 100%, 0 100%);
  box-shadow: inset 0 -3px 0 var(--p3-cyan);
}

.ie-preview-pill--hover {
  background: linear-gradient(135deg, #10388e 0%, #081e54 100%);
  color: var(--p3-paper);
  box-shadow: inset 0 0 0 1.5px var(--p3-cyan);
}

fieldset {
  border: 0;
  padding: 0;
  margin: 0;
  min-width: 0;
}

.ie-languages {
  display: flex;
  gap: 8px;
  margin-bottom: 16px;
}

.ie-languages button {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  border: 0;
  background: transparent;
  color: inherit;
  border-radius: 4px;
  padding: 7px 12px;
  font-size: 13px;
}

.ie-languages button:hover {
  background: #edf3fc;
}

.ie-languages button[aria-pressed='true'] {
  background: #e8f0fc;
  color: #2857a5;
  font-weight: 700;
}

.ie-lang-dot {
  width: 6px;
  height: 6px;
  border-radius: 50%;
  background: #1b8a5a;
}

.ie-field {
  margin-bottom: 16px;
}

.ie-field-head {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  gap: 8px;
  margin-bottom: 7px;
}

.ie-field label {
  font-size: 13px;
  font-weight: 600;
  color: #163466;
}

.ie-char-count {
  font-size: 11px;
  color: #6b809d;
  font-variant-numeric: tabular-nums;
}

.ie-field input,
.ie-field textarea {
  width: 100%;
  padding: 10px 12px;
  background: #f6f8fc;
  border: 1px solid #c6d4e8;
  border-radius: 4px;
  color: #214777;
  font-size: 14px;
  line-height: 1.7;
}

.ie-field textarea {
  resize: vertical;
  min-height: 92px;
}

.ie-footer {
  display: flex;
  justify-content: flex-end;
  gap: 10px;
  padding-top: 18px;
  margin-top: 6px;
  border-top: 1px solid #dce5f1;
}

.ie-footer button {
  border: 0;
  background: transparent;
  color: inherit;
  border-radius: 4px;
  padding: 9px 16px;
  font-size: 13px;
  font-weight: 600;
}

.ie-footer button:hover:not(:disabled) {
  background: #edf3fc;
}

.ie-footer .ie-save {
  background: #2857a5;
  color: #ffffff;
  padding: 9px 22px;
}

.ie-footer .ie-save:hover:not(:disabled) {
  background: #1d4487;
}

button:disabled {
  opacity: 0.48;
  cursor: default;
}

@media (max-width: 640px) {
  .ie-shell {
    padding: 20px 16px;
  }
  .ie-item {
    grid-template-columns: 24px minmax(0, 1fr);
  }
  .ie-item-actions {
    grid-column: 1 / -1;
    justify-content: flex-end;
  }
}
</style>
