<script setup lang="ts">
import { computed, onMounted, onUnmounted, reactive, ref } from 'vue'
import { onBeforeRouteLeave } from 'vue-router'
import { useI18n } from 'vue-i18n'
import axios from 'axios'
import { homeUi } from '../locales/homepage'
import { getHomeContent, getListening, getQuotes, saveProfile, saveListening, saveQuote, siteLanguage, siteLanguages, uploadListeningAudio } from '../services/homepage'
import type { EditorSection, HomeTranslation, Listening, Quote, QuoteDraft, SiteLanguage } from '../services/homepage'

const emit = defineEmits<{ updated: [section: EditorSection] }>()
const { t, locale } = useI18n()
const copy = computed(() => homeUi[siteLanguage(locale.value)])
const dialog = ref<HTMLDialogElement | null>(null)
const audioFileInput = ref<HTMLInputElement | null>(null)
const opened = ref(false)
const section = ref<EditorSection>('profile')
const language = ref<SiteLanguage>('zh')
const loading = ref(false)
const ready = ref(false)
const saving = ref(false)
const uploadingAudio = ref(false)
const audioUploadPct = ref(0)
const audioUploaded = ref(false)
const dirty = ref(false)
const error = ref('')
const success = ref('')
const pendingAction = ref<(() => void) | null>(null)
const blankTranslation = (): HomeTranslation => ({
  greeting: '', intro: '', desc1: '', desc2: '', contactPublic: '', contactProf: '', welcomeTitle: '', welcomeSubtitle: '',
})
const translations = reactive<Record<SiteLanguage, HomeTranslation>>({ zh: blankTranslation(), en: blankTranslation(), ja: blankTranslation() })
const listening = reactive<Listening>({ artist: '', title: '', url: '', enabled: false })
const quotes = ref<Quote[]>([])
const blankQuote = (): QuoteDraft => ({ content: '', source: '', language: null, enabled: true })
const quote = ref<QuoteDraft>(blankQuote())
const fields = ['desc1', 'desc2', 'contactPublic', 'contactProf'] as const

function fallbackTranslation(lang: SiteLanguage): HomeTranslation {
  return {
    ...blankTranslation(),
    greeting: t('home.greeting', {}, { locale: lang }),
    intro: t('home.intro', {}, { locale: lang }),
    ...(Object.fromEntries(fields.map(field => [field, t(`home.${field}`, {}, { locale: lang })])) as unknown as HomeTranslation),
  }
}
function requestAction(action: () => void) {
  if (saving.value || loading.value || uploadingAudio.value) return
  if (dirty.value) pendingAction.value = action
  else action()
}
function discardChanges() {
  const action = pendingAction.value
  pendingAction.value = null
  dirty.value = false
  action?.()
}
function close() { dialog.value?.close() }
function requestClose() { requestAction(close) }
function setSection(value: EditorSection) {
  requestAction(() => {
    section.value = value
    // Reload before editing another section so discarded edits never leak into a later save.
    void load()
  })
}
function changed() { dirty.value = true; error.value = ''; success.value = '' }
function report(cause: unknown) {
  if (axios.isAxiosError(cause)) {
    if ([401, 403].includes(cause.response?.status || 0)) {
      error.value = copy.value.forbidden
      return
    }
    const serverMessage = typeof cause.response?.data?.message === 'string' ? cause.response.data.message.trim() : ''
    if (serverMessage && [400, 502, 503].includes(cause.response?.status || 0)) {
      error.value = serverMessage
      return
    }
  }
  error.value = copy.value.saveFailed
}

async function handleListeningFileChange(event: Event) {
  const input = event.target as HTMLInputElement
  const file = input.files?.[0]
  if (!file || uploadingAudio.value || saving.value) return
  uploadingAudio.value = true
  audioUploadPct.value = 0
  audioUploaded.value = false
  error.value = ''
  success.value = ''
  try {
    const result = await uploadListeningAudio(file, pct => { audioUploadPct.value = pct })
    listening.url = result.url
    if (!listening.title.trim()) {
      listening.title = file.name.replace(/\.[^.]+$/, '')
    }
    listening.enabled = true
    audioUploadPct.value = 100
    audioUploaded.value = true
    dirty.value = true
  } catch (cause) {
    report(cause)
  } finally {
    uploadingAudio.value = false
    input.value = ''
  }
}
async function load() {
  loading.value = true
  ready.value = false
  error.value = ''
  success.value = ''
  try {
    const [home, song, list] = await Promise.all([getHomeContent(), getListening(), getQuotes()])
    for (const lang of siteLanguages) {
      const fallback = fallbackTranslation(lang.value)
      const saved = home.translations[lang.value]
      Object.assign(translations[lang.value], blankTranslation(), saved ?? fallback)
      if (!translations[lang.value].greeting?.trim()) translations[lang.value].greeting = fallback.greeting
      if (!translations[lang.value].intro?.trim()) translations[lang.value].intro = fallback.intro
    }
    Object.assign(listening, song)
    audioUploaded.value = false
    audioUploadPct.value = 0
    quotes.value = list
    quote.value = blankQuote()
    dirty.value = false
    ready.value = true
  } catch (cause) {
    report(cause)
    if (error.value !== copy.value.forbidden) error.value = copy.value.loadFailed
  } finally { loading.value = false }
}
async function open(value: EditorSection = 'profile') {
  section.value = value
  language.value = siteLanguage(locale.value)
  dirty.value = false
  pendingAction.value = null
  opened.value = true
  dialog.value?.showModal()
  await load()
}
defineExpose({ open })

async function submit() {
  if (!ready.value || saving.value) return
  saving.value = true
  error.value = ''
  success.value = ''
  try {
    if (section.value === 'profile') await saveProfile(translations)
    else if (section.value === 'listening') await saveListening({ ...listening })
    else {
      const saved = await saveQuote(quote.value)
      quotes.value = [saved, ...quotes.value.filter(item => item.id !== saved.id)].sort((a, b) => b.id - a.id)
      quote.value = blankQuote()
    }
    dirty.value = false
    success.value = copy.value.saved
    emit('updated', section.value)
    if (section.value !== 'quotes') close()
  } catch (cause) { report(cause) }
  finally { saving.value = false }
}
function editQuote(value?: Quote) {
  requestAction(() => {
    quote.value = value ? { ...value } : blankQuote()
    error.value = ''
    success.value = ''
    dialog.value?.querySelector<HTMLTextAreaElement>('#quote-content')?.focus()
  })
}
function toggleQuote(value: Quote) {
  requestAction(() => { void (async () => {
    saving.value = true
    error.value = ''
    try {
      const saved = await saveQuote({ ...value, enabled: !value.enabled })
      quotes.value = quotes.value.map(item => item.id === saved.id ? saved : item)
      quote.value = blankQuote()
      success.value = copy.value.saved
      emit('updated', 'quotes')
    } catch (cause) { report(cause) }
    finally { saving.value = false }
  })() })
}
function beforeUnload(event: BeforeUnloadEvent) {
  if (opened.value && dirty.value) { event.preventDefault(); event.returnValue = '' }
}
onBeforeRouteLeave(() => !opened.value || !dirty.value || window.confirm(copy.value.discard))
onMounted(() => window.addEventListener('beforeunload', beforeUnload))
onUnmounted(() => { window.removeEventListener('beforeunload', beforeUnload); close() })
</script>

<template>
  <Teleport to="body">
    <dialog ref="dialog" class="home-editor" aria-labelledby="home-editor-title" @cancel.prevent="requestClose" @click.self="requestClose" @close="opened = false; pendingAction = null">
      <div class="editor-shell">
        <header class="editor-header">
          <h2 id="home-editor-title">{{ copy.editorTitle }}</h2>
          <button type="button" class="editor-close" :aria-label="copy.close" :disabled="loading || saving" @click="requestClose">×</button>
        </header>
        <nav class="editor-sections" :aria-label="copy.editorTitle">
          <button v-for="value in (['profile', 'quotes', 'listening'] as const)" :key="value" type="button" :aria-pressed="section === value" :disabled="loading || saving" @click="setSection(value)">{{ copy[value] }}</button>
        </nav>
        <p v-if="loading" class="editor-status" role="status">{{ copy.loading }}</p>
        <p v-if="error" class="editor-error" role="alert">{{ error }}</p>
        <p v-if="success" class="editor-status" role="status">{{ success }}</p>
        <div v-if="pendingAction" class="editor-discard" role="alert">
          <p>{{ copy.discard }}</p>
          <button type="button" @click="pendingAction = null">{{ copy.keepEditing }}</button>
          <button type="button" @click="discardChanges">{{ copy.discardChanges }}</button>
        </div>
        <form v-if="ready" class="editor-form" @submit.prevent="submit" @input="changed" @change="changed">
          <fieldset :disabled="saving">
            <template v-if="section === 'profile'">
              <p class="editor-hint">{{ copy.profileHint }}</p>
              <div class="editor-languages">
                <button v-for="lang in siteLanguages" :key="lang.value" type="button" :aria-pressed="language === lang.value" @click="language = lang.value">{{ lang.label }}</button>
              </div>
              <div class="editor-field">
                <label for="home-greeting">{{ copy.greeting }}</label>
                <textarea id="home-greeting" v-model="translations[language].greeting" :lang="language" rows="2" maxlength="200" :placeholder="copy.greetingPlaceholder" />
              </div>
              <div class="editor-field">
                <label for="home-intro">{{ copy.intro }}</label>
                <textarea id="home-intro" v-model="translations[language].intro" :lang="language" rows="2" maxlength="500" :placeholder="copy.introPlaceholder" />
              </div>
              <div v-for="field in fields" :key="field" class="editor-field">
                <label :for="`home-${field}`">{{ copy[field] }}</label>
                <textarea :id="`home-${field}`" v-model="translations[language][field]" :lang="language" :rows="field.startsWith('contact') ? 2 : 3" maxlength="5000" />
              </div>
              <div class="editor-divider" aria-hidden="true"></div>
              <div class="editor-field">
                <label for="home-welcomeTitle">{{ copy.welcomeTitle }}</label>
                <input id="home-welcomeTitle" v-model="translations[language].welcomeTitle" :lang="language" maxlength="200" :placeholder="copy.welcomeTitlePlaceholder" />
              </div>
              <div class="editor-field">
                <label for="home-welcomeSubtitle">{{ copy.welcomeSubtitle }}</label>
                <textarea id="home-welcomeSubtitle" v-model="translations[language].welcomeSubtitle" :lang="language" rows="2" maxlength="500" :placeholder="copy.welcomeSubtitlePlaceholder" />
              </div>
            </template>
            <template v-else-if="section === 'quotes'">
              <p class="editor-hint">{{ copy.quoteHint }}</p>
              <div class="quote-editor-heading"><h3>{{ quote.id ? copy.editQuote : copy.newQuote }}</h3><button v-if="quote.id" type="button" class="editor-text-button" @click="editQuote()">{{ copy.newQuote }}</button></div>
              <div class="editor-field"><label for="quote-content">{{ copy.quoteContent }}</label><textarea id="quote-content" v-model="quote.content" rows="3" maxlength="500" required /></div>
              <div class="editor-grid">
                <div class="editor-field"><label for="quote-source">{{ copy.source }}</label><input id="quote-source" v-model="quote.source" maxlength="120" /></div>
                <div class="editor-field"><label for="quote-language">{{ copy.language }}</label><select id="quote-language" v-model="quote.language"><option :value="null">{{ copy.allLanguages }}</option><option v-for="lang in siteLanguages" :key="lang.value" :value="lang.value">{{ lang.label }}</option></select></div>
              </div>
              <label class="editor-checkbox"><input v-model="quote.enabled" type="checkbox" />{{ copy.enabled }}</label>
              <div class="quote-list">
                <p v-if="!quotes.length" class="editor-hint">{{ copy.noQuotes }}</p>
                <article v-for="item in quotes" :key="item.id" class="quote-list-item" :class="{ 'quote-list-item--disabled': !item.enabled }">
                  <p>{{ item.content }}</p><small>{{ item.source }}{{ item.source ? ' · ' : '' }}{{ siteLanguages.find(lang => lang.value === item.language)?.label || copy.allLanguages }} · {{ item.enabled ? copy.enabled : copy.disabled }}</small>
                  <div><button type="button" class="editor-text-button" @click="editQuote(item)">{{ copy.editQuote }}</button><button type="button" class="editor-text-button" @click="toggleQuote(item)">{{ item.enabled ? copy.disable : copy.enable }}</button></div>
                </article>
              </div>
            </template>
            <template v-else>
              <p class="editor-hint">{{ copy.listeningHint }}</p>
              <label class="editor-checkbox"><input v-model="listening.enabled" type="checkbox" />{{ copy.showListening }}</label>
              <div class="editor-field"><label for="listening-artist">{{ copy.artist }}</label><input id="listening-artist" v-model="listening.artist" maxlength="120" :required="listening.enabled" /></div>
              <div class="editor-field"><label for="listening-title">{{ copy.songTitle }}</label><input id="listening-title" v-model="listening.title" maxlength="200" :required="listening.enabled" /></div>
              <div class="editor-field">
                <label for="listening-url">{{ copy.songUrl }}</label>
                <input id="listening-url" v-model="listening.url" type="text" inputmode="url" maxlength="2000" :placeholder="copy.songUrlPlaceholder" :required="listening.enabled" @input="audioUploaded = false" />
                <div class="listening-upload-row">
                  <button type="button" class="listening-upload-btn" :disabled="uploadingAudio || saving" @click="audioFileInput?.click()">
                    <span aria-hidden="true">↑</span>
                    <span>{{ uploadingAudio ? `${copy.uploadingAudio} ${audioUploadPct}%` : copy.uploadAudio }}</span>
                  </button>
                  <input ref="audioFileInput" type="file" accept="audio/*,.mp3,.flac,.m4a,.wav,.ogg,.aac" hidden @change="handleListeningFileChange" />
                  <progress v-if="uploadingAudio" :value="audioUploadPct" max="100" class="listening-upload-progress"></progress>
                </div>
                <p v-if="audioUploaded" class="listening-upload-ok" role="status">{{ copy.audioUploaded }}</p>
              </div>
            </template>
          </fieldset>
          <footer class="editor-footer"><button type="button" :disabled="saving || uploadingAudio" @click="requestClose">{{ copy.cancel }}</button><button type="submit" class="editor-save" :disabled="saving || uploadingAudio || !dirty">{{ saving ? copy.saving : uploadingAudio ? copy.uploadingAudio : copy.save }}</button></footer>
        </form>
      </div>
    </dialog>
  </Teleport>
</template>

<style scoped>
.home-editor { --site-focus: var(--p3-cyan); width: min(760px, calc(100% - 32px)); max-height: 90svh; margin: auto; padding: 0; border: 1px solid rgb(92 201 255 / 42%); border-block-start: 4px solid var(--p3-cyan); background: var(--p3-paper); color: var(--p3-ink); font-family: var(--font-sans); box-shadow: 0 24px 60px rgb(2 8 24 / 64%); }
.home-editor::backdrop { background: rgb(4 11 29 / 72%); backdrop-filter: blur(4px); }
.editor-shell { padding: 28px 32px; }
.editor-header, .quote-editor-heading { display: flex; align-items: center; justify-content: space-between; gap: 12px; }
.editor-header h2 { margin: 0; font-size: 22px; font-weight: 600; }
.editor-close { font-size: 28px; line-height: 1; padding: 6px 10px; }
button { border: 0; background: transparent; color: inherit; border-radius: 4px; padding: 8px 12px; font-size: 13px; }
button:hover { background: #edf3fc; }
button:disabled { opacity: .5; cursor: default; }
.editor-sections { display: flex; gap: 10px; border-bottom: 1px solid #dce5f1; margin: 18px 0; padding-bottom: 10px; flex-wrap: wrap; }
.editor-sections button[aria-pressed="true"], .editor-languages button[aria-pressed="true"] { background: #e8f0fc; color: #2857a5; font-weight: 600; }
.editor-hint { color: #4a6382; font-size: 12px; line-height: 1.9; margin: 0 0 20px; }
.editor-languages { display: flex; gap: 8px; margin-bottom: 20px; }
fieldset { border: 0; padding: 0; margin: 0; min-width: 0; }
.editor-field { margin-bottom: 18px; }
.editor-field label { display: block; font-size: 13px; margin-bottom: 8px; }
.editor-field input, .editor-field textarea, .editor-field select { width: 100%; padding: 10px 12px; background: #f6f8fc; border: 1px solid #c6d4e8; border-radius: 4px; color: #214777; font-size: 14px; line-height: 1.7; }
.editor-field textarea { resize: vertical; min-height: 68px; }
.editor-divider { height: 1px; background: #dce5f1; margin: 22px 0 20px; }
.editor-checkbox { display: flex; align-items: center; gap: 9px; font-size: 13px; margin: 0 0 22px; }
.editor-checkbox input { accent-color: #2857a5; }
.editor-grid { display: grid; grid-template-columns: 1fr 1fr; gap: 18px; }
.editor-footer { display: flex; justify-content: flex-end; gap: 12px; padding-top: 22px; margin-top: 10px; border-top: 1px solid #dce5f1; }
.listening-upload-row { display: flex; align-items: center; gap: 12px; flex-wrap: wrap; margin-top: 10px; }
.listening-upload-btn { display: inline-flex; align-items: center; gap: 6px; padding: 7px 14px; border: 1px solid #08183b; background: #08183b; color: var(--p3-cyan); font-size: 12px; font-weight: 700; border-radius: 0; clip-path: polygon(6px 0, 100% 0, calc(100% - 6px) 100%, 0 100%); }
.listening-upload-btn:hover:not(:disabled) { background: #1245b0; border-color: #1245b0; color: #ffffff; }
.listening-upload-progress { width: 150px; height: 8px; accent-color: #1245b0; }
.listening-upload-ok { margin: 8px 0 0; font-size: 12px; font-weight: 600; color: #0e5a36; }
.editor-footer .editor-save { background: #2857a5; color: #fff; padding: 10px 22px; }
.editor-status, .editor-error { padding: 10px 12px; border-radius: 4px; font-size: 13px; line-height: 1.7; }
.editor-status { background: #edf3fc; }
.editor-error { background: #fff0ef; color: #9b332e; }
.editor-discard { padding: 12px; background: #fff6df; color: #735514; font-size: 13px; margin-bottom: 16px; }
.editor-discard p { margin: 0 0 8px; }
.quote-editor-heading { margin-bottom: 14px; }
.quote-editor-heading h3 { font-size: 15px; font-weight: 500; }
.quote-list { max-height: 260px; overflow-y: auto; border-top: 1px solid #dce5f1; }
.quote-list-item { padding: 16px 0; border-bottom: 1px solid #e6edf6; }
.quote-list-item p { white-space: pre-wrap; overflow-wrap: anywhere; margin: 0 0 6px; font-size: 14px; line-height: 1.8; }
.quote-list-item small { font-size: 11px; color: #4a6382; }
.quote-list-item--disabled p { color: #607089; }
.editor-text-button { padding: 5px 8px; margin: 6px 6px 0 -8px; font-size: 12px; text-decoration: underline; text-underline-offset: 3px; }
@media (max-width: 640px) { .editor-shell { padding: 22px 18px; } .editor-grid { grid-template-columns: 1fr; gap: 0; } .editor-sections { gap: 2px; } .editor-sections button { padding: 8px; font-size: 12px; } }
</style>
