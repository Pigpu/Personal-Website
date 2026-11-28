<script setup lang="ts">
import { computed, onBeforeUnmount, ref, watch } from 'vue'
import { useEditor, EditorContent, VueNodeViewRenderer } from '@tiptap/vue-3'
import StarterKit from '@tiptap/starter-kit'
import Image from '@tiptap/extension-image'
import Placeholder from '@tiptap/extension-placeholder'
import Highlight from '@tiptap/extension-highlight'
import TextAlign from '@tiptap/extension-text-align'
import { useI18n } from 'vue-i18n'
import P3ResizableImage from './P3ResizableImage.vue'
import { articleUi } from '../locales/articles'
import { siteLanguage } from '../services/homepage'
import { plainExcerpt } from '../utils/articles'
import { normalizeArticleHtml } from '../utils/articleContent'

const SAFE_WIDTH_RE = /^\d+(?:\.\d+)?(?:%|px)$/

const ResizableImage = Image.extend({
  addAttributes() {
    return {
      ...this.parent?.(),
      width: {
        default: null,
        parseHTML: element => {
          const styleWidth = element.style?.width?.trim()
          if (styleWidth && SAFE_WIDTH_RE.test(styleWidth)) return styleWidth
          const attrWidth = element.getAttribute('width')?.trim()
          if (attrWidth && /^\d+(?:\.\d+)?%?$/.test(attrWidth)) {
            return attrWidth.endsWith('%') ? attrWidth : `${attrWidth}px`
          }
          return null
        },
        renderHTML: attributes => {
          const width = typeof attributes.width === 'string' ? attributes.width.trim() : ''
          if (!width || !SAFE_WIDTH_RE.test(width)) return {}
          return { style: `width: ${width};` }
        },
      },
      align: {
        default: 'center',
        parseHTML: element => {
          const raw = element.getAttribute('data-align')
          return raw === 'left' || raw === 'right' || raw === 'center' ? raw : 'center'
        },
        renderHTML: attributes => {
          const align = attributes.align
          if (align === 'left' || align === 'right') return { 'data-align': align }
          return { 'data-align': 'center' }
        },
      },
    }
  },
  addNodeView() {
    return VueNodeViewRenderer(P3ResizableImage)
  },
})

const props = defineProps<{
  modelValue: string
  placeholder?: string
  disabled?: boolean
  uploading?: boolean
  onUploadImages: (files: File[]) => Promise<string[]>
}>()

const emit = defineEmits<{
  'update:modelValue': [value: string]
}>()

const { locale } = useI18n()
const copy = computed(() => articleUi[siteLanguage(locale.value)])
const fileInputRef = ref<HTMLInputElement | null>(null)
const canvasTheme = ref<'dark' | 'light'>('dark')
const linkBarOpen = ref(false)
const linkInputValue = ref('')
const dragOver = ref(false)
let suppressNextEmit = false

async function insertUploadedFiles(files: File[]) {
  const images = files.filter(f => f.type.startsWith('image/') || /\.(webp|jpe?g|png|gif|avif)$/i.test(f.name))
  if (!images.length || !editor.value || props.disabled) return
  const urls = await props.onUploadImages(images)
  for (const url of urls) {
    if (!url) continue
    editor.value.chain().focus().setImage({ src: url }).createParagraphNear().run()
  }
}

const editor = useEditor({
  content: normalizeArticleHtml(props.modelValue),
  editable: !props.disabled,
  extensions: [
    StarterKit.configure({
      heading: { levels: [1, 2, 3] },
      link: {
        openOnClick: false,
        autolink: true,
        HTMLAttributes: { rel: 'noopener noreferrer', target: '_blank' },
      },
    }),
    ResizableImage.configure({
      inline: false,
      allowBase64: false,
    }),
    Highlight,
    TextAlign.configure({
      types: ['heading', 'paragraph'],
    }),
    Placeholder.configure({
      placeholder: () => props.placeholder || copy.value.bodyPlaceholder,
    }),
  ],
  editorProps: {
    handlePaste(_view, event) {
      const items = event.clipboardData?.items
      if (!items) return false
      const files: File[] = []
      for (const item of Array.from(items)) {
        if (item.kind === 'file' && item.type.startsWith('image/')) {
          const f = item.getAsFile()
          if (f) files.push(f)
        }
      }
      if (!files.length) return false
      event.preventDefault()
      void insertUploadedFiles(files)
      return true
    },
    handleDrop(_view, event, _slice, moved) {
      dragOver.value = false
      if (moved || !event.dataTransfer?.files?.length) return false
      const files = Array.from(event.dataTransfer.files).filter(f => f.type.startsWith('image/'))
      if (!files.length) return false
      event.preventDefault()
      void insertUploadedFiles(files)
      return true
    },
  },
  onUpdate({ editor: ed }) {
    if (suppressNextEmit) return
    const html = ed.isEmpty ? '' : ed.getHTML()
    emit('update:modelValue', html)
  },
})

watch(() => props.modelValue, next => {
  const ed = editor.value
  if (!ed) return
  const current = ed.isEmpty ? '' : ed.getHTML()
  if (next === current) return
  const normalized = normalizeArticleHtml(next)
  if (normalized === current) return
  suppressNextEmit = true
  ed.commands.setContent(normalized || '', { emitUpdate: false })
  suppressNextEmit = false
})

watch(() => props.disabled, isDisabled => {
  editor.value?.setEditable(!isDisabled)
})

const charCount = computed(() => Array.from(plainExcerpt(props.modelValue, 100000)).length)

function openLinkBar() {
  if (!editor.value) return
  const prev = editor.value.getAttributes('link').href
  linkInputValue.value = typeof prev === 'string' ? prev : ''
  linkBarOpen.value = true
}

function applyLink() {
  if (!editor.value) return
  const raw = linkInputValue.value.trim()
  if (!raw) {
    editor.value.chain().focus().unsetLink().run()
  } else {
    const safe = /^(?:https?:|mailto:|\/)/i.test(raw) ? raw : `https://${raw}`
    editor.value.chain().focus().extendMarkRange('link').setLink({ href: safe }).run()
  }
  linkBarOpen.value = false
}

function removeLink() {
  editor.value?.chain().focus().unsetLink().run()
  linkBarOpen.value = false
}

function onFileChange(event: Event) {
  const input = event.target as HTMLInputElement
  if (input.files?.length) {
    void insertUploadedFiles(Array.from(input.files))
  }
  input.value = ''
}

onBeforeUnmount(() => {
  editor.value?.destroy()
})
</script>

<template>
  <div
    class="p3-rich-editor"
    :class="[`p3-rich-editor--${canvasTheme}`, { 'is-dragover': dragOver, 'is-disabled': disabled }]"
    @dragover.prevent="dragOver = true"
    @dragleave="dragOver = false"
  >
    <!-- Sticky P3R Command Toolbar -->
    <div v-if="editor" class="p3-toolbar" role="toolbar">
      <div class="p3-tb-group">
        <button type="button" class="p3-tb-btn" :class="{ 'is-active': editor.isActive('paragraph') }" :title="copy.tbParagraph" @click="editor.chain().focus().setParagraph().run()">P</button>
        <button type="button" class="p3-tb-btn" :class="{ 'is-active': editor.isActive('heading', { level: 1 }) }" title="H1" @click="editor.chain().focus().toggleHeading({ level: 1 }).run()">H1</button>
        <button type="button" class="p3-tb-btn" :class="{ 'is-active': editor.isActive('heading', { level: 2 }) }" title="H2" @click="editor.chain().focus().toggleHeading({ level: 2 }).run()">H2</button>
        <button type="button" class="p3-tb-btn" :class="{ 'is-active': editor.isActive('heading', { level: 3 }) }" title="H3" @click="editor.chain().focus().toggleHeading({ level: 3 }).run()">H3</button>
      </div>

      <span class="p3-tb-sep" aria-hidden="true"></span>

      <div class="p3-tb-group">
        <button type="button" class="p3-tb-btn" :class="{ 'is-active': editor.isActive('bold') }" :title="copy.tbBold" @click="editor.chain().focus().toggleBold().run()"><strong>B</strong></button>
        <button type="button" class="p3-tb-btn" :class="{ 'is-active': editor.isActive('italic') }" :title="copy.tbItalic" @click="editor.chain().focus().toggleItalic().run()"><em>I</em></button>
        <button type="button" class="p3-tb-btn" :class="{ 'is-active': editor.isActive('underline') }" :title="copy.tbUnderline" @click="editor.chain().focus().toggleUnderline().run()"><u>U</u></button>
        <button type="button" class="p3-tb-btn" :class="{ 'is-active': editor.isActive('strike') }" :title="copy.tbStrike" @click="editor.chain().focus().toggleStrike().run()"><s>S</s></button>
        <button type="button" class="p3-tb-btn" :class="{ 'is-active': editor.isActive('highlight') }" :title="copy.tbHighlight" @click="editor.chain().focus().toggleHighlight().run()">HL</button>
      </div>

      <span class="p3-tb-sep" aria-hidden="true"></span>

      <div class="p3-tb-group">
        <button type="button" class="p3-tb-btn" :class="{ 'is-active': editor.isActive({ textAlign: 'left' }) }" :title="copy.tbAlignLeft" @click="editor.chain().focus().setTextAlign('left').run()">≡</button>
        <button type="button" class="p3-tb-btn" :class="{ 'is-active': editor.isActive({ textAlign: 'center' }) }" :title="copy.tbAlignCenter" @click="editor.chain().focus().setTextAlign('center').run()">≣</button>
        <button type="button" class="p3-tb-btn" :class="{ 'is-active': editor.isActive({ textAlign: 'right' }) }" :title="copy.tbAlignRight" @click="editor.chain().focus().setTextAlign('right').run()">⫸</button>
      </div>

      <span class="p3-tb-sep" aria-hidden="true"></span>

      <div class="p3-tb-group">
        <button type="button" class="p3-tb-btn" :class="{ 'is-active': editor.isActive('bulletList') }" :title="copy.tbBullet" @click="editor.chain().focus().toggleBulletList().run()">•</button>
        <button type="button" class="p3-tb-btn" :class="{ 'is-active': editor.isActive('orderedList') }" :title="copy.tbOrdered" @click="editor.chain().focus().toggleOrderedList().run()">1.</button>
        <button type="button" class="p3-tb-btn" :class="{ 'is-active': editor.isActive('blockquote') }" :title="copy.tbQuote" @click="editor.chain().focus().toggleBlockquote().run()">“”</button>
        <button type="button" class="p3-tb-btn" :class="{ 'is-active': editor.isActive('codeBlock') }" :title="copy.tbCode" @click="editor.chain().focus().toggleCodeBlock().run()">&lt;/&gt;</button>
        <button type="button" class="p3-tb-btn" :title="copy.tbRule" @click="editor.chain().focus().setHorizontalRule().run()">—</button>
      </div>

      <span class="p3-tb-sep" aria-hidden="true"></span>

      <div class="p3-tb-group">
        <button type="button" class="p3-tb-btn" :class="{ 'is-active': editor.isActive('link') }" :title="copy.tbLink" @click="openLinkBar">↗</button>
        <button type="button" class="p3-tb-btn p3-tb-btn--cos" :disabled="uploading || disabled" :title="copy.tbImage" @click="fileInputRef?.click()">
          <span>↑ {{ copy.tbImage }}</span>
        </button>
        <input ref="fileInputRef" type="file" accept="image/*" multiple hidden @change="onFileChange" />
      </div>

      <div class="p3-tb-right">
        <button type="button" class="p3-tb-btn" :disabled="!editor.can().undo()" :title="copy.tbUndo" @click="editor.chain().focus().undo().run()">↶</button>
        <button type="button" class="p3-tb-btn" :disabled="!editor.can().redo()" :title="copy.tbRedo" @click="editor.chain().focus().redo().run()">↷</button>
        <button
          type="button"
          class="p3-tb-btn p3-tb-btn--theme"
          @click="canvasTheme = canvasTheme === 'dark' ? 'light' : 'dark'"
        >
          {{ canvasTheme === 'dark' ? copy.themeLight : copy.themeDark }}
        </button>
        <span class="p3-tb-count">{{ charCount }} {{ copy.wordCount }}</span>
      </div>
    </div>

    <!-- Inline Link Popbar -->
    <div v-if="linkBarOpen" class="p3-link-bar">
      <input
        v-model="linkInputValue"
        type="url"
        :placeholder="copy.linkPlaceholder"
        @keydown.enter.prevent="applyLink"
        @keydown.escape.prevent="linkBarOpen = false"
      />
      <button type="button" class="p3-link-apply" @click="applyLink">{{ copy.linkApply }}</button>
      <button type="button" @click="removeLink">{{ copy.linkRemove }}</button>
      <button type="button" @click="linkBarOpen = false">×</button>
    </div>

    <p v-if="uploading" class="p3-upload-banner" role="status">{{ copy.uploading }}</p>

    <div class="p3-editor-canvas">
      <EditorContent :editor="editor" />
    </div>
  </div>
</template>

<style scoped>
.p3-rich-editor {
  position: relative;
  border: 1px solid rgb(92 201 255 / 36%);
  border-top: 4px solid var(--p3-cyan);
  background: #061334;
  clip-path: polygon(0 0, calc(100% - 16px) 0, 100% 16px, 100% 100%, 0 100%);
  box-shadow: 0 18px 46px rgb(2 8 24 / 48%);
  transition: border-color .16s ease;
}

.p3-rich-editor.is-dragover {
  border-color: var(--p3-cyan);
  box-shadow: 0 0 0 2px rgb(61 229 255 / 45%), 0 18px 46px rgb(2 8 24 / 52%);
}

.p3-rich-editor--light {
  background: var(--p3-paper);
}

/* Sticky P3R Toolbar */
.p3-toolbar {
  position: sticky;
  top: 0;
  z-index: 10;
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 6px 8px;
  padding: 10px 16px;
  background: linear-gradient(125deg, #07173f 0%, #05102d 100%);
  border-bottom: 1px solid rgb(92 201 255 / 26%);
}

.p3-tb-group {
  display: inline-flex;
  align-items: center;
  gap: 4px;
}

.p3-tb-sep {
  width: 1px;
  height: 18px;
  background: rgb(92 201 255 / 24%);
}

.p3-tb-btn {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  min-width: 30px;
  height: 30px;
  padding: 0 8px;
  border: 1px solid transparent;
  background: rgb(11 32 82 / 65%);
  color: #cfe6ff;
  font-size: 0.78rem;
  font-weight: 700;
  clip-path: polygon(4px 0, 100% 0, calc(100% - 4px) 100%, 0 100%);
  transition: background-color .12s ease, color .12s ease, border-color .12s ease;
}

.p3-tb-btn:hover:not(:disabled) {
  background: rgb(22 62 152 / 90%);
  color: #ffffff;
}

.p3-tb-btn.is-active {
  background: var(--p3-paper);
  color: var(--p3-ink);
  box-shadow: inset 0 -2px 0 var(--p3-vermilion);
}

.p3-tb-btn:disabled {
  opacity: 0.36;
  cursor: default;
}

.p3-tb-btn--cos {
  padding: 0 12px;
  background: var(--p3-cyan);
  color: var(--p3-ink);
  font-weight: 800;
}

.p3-tb-btn--cos:hover:not(:disabled) {
  background: var(--p3-paper);
  color: var(--p3-ink);
}

.p3-tb-btn--theme {
  padding: 0 10px;
  border-color: rgb(92 201 255 / 34%);
  color: var(--p3-cyan);
}

.p3-tb-right {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  margin-left: auto;
}

.p3-tb-count {
  font-family: var(--font-display);
  font-size: 0.86rem;
  font-weight: 800;
  letter-spacing: 0.04em;
  color: #8cc2f2;
  padding-left: 4px;
}

/* Inline Link Bar */
.p3-link-bar {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 8px 16px;
  background: #091d4d;
  border-bottom: 1px solid rgb(92 201 255 / 26%);
}

.p3-link-bar input {
  flex: 1;
  min-width: 0;
  padding: 6px 10px;
  border: 1px solid rgb(92 201 255 / 42%);
  background: #040d26;
  color: #ffffff;
  font-size: 0.82rem;
}

.p3-link-bar button {
  padding: 6px 12px;
  border: 1px solid rgb(92 201 255 / 38%);
  background: rgb(10 30 78 / 85%);
  color: var(--p3-ice);
  font-size: 0.76rem;
  font-weight: 700;
}

.p3-link-bar .p3-link-apply {
  background: var(--p3-cyan);
  border-color: var(--p3-cyan);
  color: var(--p3-ink);
}

.p3-upload-banner {
  margin: 0;
  padding: 8px 18px;
  background: rgb(16 74 176 / 92%);
  color: #ffffff;
  font-size: 0.8rem;
  font-weight: 700;
  letter-spacing: 0.03em;
}

/* Canvas & Magazine Prose Inside Editor */
.p3-editor-canvas {
  min-height: 520px;
  padding: 28px clamp(20px, 3.6vw, 48px) 44px;
}

.p3-editor-canvas :deep(.tiptap) {
  min-height: 460px;
  outline: none;
  font-size: 1rem;
  line-height: 1.96;
  color: #edf5ff;
  word-break: break-word;
}

.p3-rich-editor--light .p3-editor-canvas :deep(.tiptap) {
  color: #10203a;
}

.p3-editor-canvas :deep(.tiptap p.is-editor-empty:first-child::before) {
  content: attr(data-placeholder);
  float: left;
  height: 0;
  pointer-events: none;
  color: rgb(156 196 238 / 50%);
}

.p3-rich-editor--light .p3-editor-canvas :deep(.tiptap p.is-editor-empty:first-child::before) {
  color: #6b819e;
}

.p3-editor-canvas :deep(h1),
.p3-editor-canvas :deep(h2),
.p3-editor-canvas :deep(h3) {
  margin: 1.45em 0 0.65em;
  font-weight: 800;
  line-height: 1.34;
  color: var(--p3-paper);
}

.p3-rich-editor--light .p3-editor-canvas :deep(h1),
.p3-rich-editor--light .p3-editor-canvas :deep(h2),
.p3-rich-editor--light .p3-editor-canvas :deep(h3) {
  color: #071636;
}

.p3-editor-canvas :deep(h1) { font-size: 1.75em; padding-bottom: 0.28em; border-bottom: 2px solid rgb(61 229 255 / 35%); }
.p3-editor-canvas :deep(h2) { font-size: 1.42em; padding-inline-start: 12px; border-inline-start: 4px solid var(--p3-cyan); }
.p3-editor-canvas :deep(h3) { font-size: 1.18em; color: var(--p3-ice); }
.p3-rich-editor--light .p3-editor-canvas :deep(h3) { color: #124096; }

.p3-editor-canvas :deep(p) { margin: 0 0 1.08em; }
.p3-editor-canvas :deep(ul),
.p3-editor-canvas :deep(ol) { padding-left: 1.5em; margin: 0.8em 0 1.1em; }
.p3-editor-canvas :deep(li) { margin: 0.32em 0; }

.p3-editor-canvas :deep(blockquote) {
  margin: 1.25em 0;
  padding: 12px 18px;
  background: rgb(11 32 82 / 58%);
  border-inline-start: 4px solid var(--p3-cyan);
  color: #d6ebff;
}

.p3-rich-editor--light .p3-editor-canvas :deep(blockquote) {
  background: #edf5ff;
  border-inline-start-color: #134bc4;
  color: #1b365d;
}

.p3-editor-canvas :deep(mark) {
  padding: 1px 4px;
  background: rgb(61 229 255 / 28%);
  color: inherit;
}

.p3-rich-editor--light .p3-editor-canvas :deep(mark) {
  background: #fff0a8;
  color: #0b1830;
}

.p3-editor-canvas :deep(code) {
  padding: 2px 6px;
  background: rgb(61 229 255 / 14%);
  color: #8cf2ff;
  font-family: ui-monospace, SFMono-Regular, Consolas, monospace;
  font-size: 0.88em;
}

.p3-rich-editor--light .p3-editor-canvas :deep(code) {
  background: #e6f0fb;
  color: #10398a;
}

.p3-editor-canvas :deep(pre) {
  margin: 1.2em 0;
  padding: 16px 18px;
  background: #040b20;
  border: 1px solid rgb(92 201 255 / 26%);
  overflow-x: auto;
}

.p3-editor-canvas :deep(pre code) {
  padding: 0;
  background: transparent;
  color: #d8ecff;
  font-size: 0.86em;
  line-height: 1.65;
}

.p3-editor-canvas :deep(a) {
  color: var(--p3-cyan);
  text-decoration: underline;
  text-underline-offset: 3px;
}

.p3-rich-editor--light .p3-editor-canvas :deep(a) {
  color: #124bc2;
}

.p3-editor-canvas :deep(hr) {
  border: 0;
  height: 1px;
  margin: 1.8em 0;
  background: linear-gradient(90deg, var(--p3-cyan), rgb(92 201 255 / 25%), transparent);
}

.p3-editor-canvas :deep(img) {
  display: block;
  max-width: 100%;
  height: auto;
  margin: 1.3em auto;
  border: 1px solid rgb(92 201 255 / 28%);
  box-shadow: 0 12px 30px rgb(2 8 24 / 36%);
}

.p3-editor-canvas :deep(img.ProseMirror-selectednode) {
  outline: 3px solid var(--p3-cyan);
  outline-offset: 2px;
}
</style>
