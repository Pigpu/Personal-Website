<script setup lang="ts">
import { computed, nextTick, onMounted, onUnmounted, ref, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import { useRoute } from 'vue-router'
import axios from 'axios'
import FixedSiteBackground from '../components/FixedSiteBackground.vue'
import P3ScrollRail from '../components/P3ScrollRail.vue'
import { articleUi } from '../locales/articles'
import { siteLanguage } from '../services/homepage'
import { safeAvatarUrl } from '../services/userSession'
import { renderArticleForReader } from '../utils/articleContent'
import type { Article } from '../utils/articles'
import '../styles/life.css'

interface ArticleComment { id: number; username: string; role?: string; avatarUrl?: string | null; content: string; createdAt: string; parentId?: number | null }
interface CommentNode extends ArticleComment { children: CommentNode[] }
interface LikeRecord { id: number; username: string; createdAt: string }
type ReaderTheme = 'dark' | 'light'
type ReaderFontSize = 'sm' | 'md' | 'lg'

const THEME_STORAGE_KEY = 'kaede_reader_theme'
const SIZE_STORAGE_KEY = 'kaede_reader_size'
const FONT_SIZE_MAP: Record<ReaderFontSize, string> = { sm: '14.5px', md: '16px', lg: '18.5px' }

function loadStoredTheme(): ReaderTheme {
  try {
    return localStorage.getItem(THEME_STORAGE_KEY) === 'light' ? 'light' : 'dark'
  } catch {
    return 'dark'
  }
}
function loadStoredSize(): ReaderFontSize {
  try {
    const saved = localStorage.getItem(SIZE_STORAGE_KEY)
    return saved === 'sm' || saved === 'lg' ? saved : 'md'
  } catch {
    return 'md'
  }
}

const { t, locale } = useI18n()
const route = useRoute()
const copy = computed(() => articleUi[siteLanguage(locale.value)])
const readerTheme = ref<ReaderTheme>(loadStoredTheme())
const readerFontSize = ref<ReaderFontSize>(loadStoredSize())
const readerFontCss = computed(() => FONT_SIZE_MAP[readerFontSize.value])

function setReaderTheme(value: ReaderTheme) {
  readerTheme.value = value
  try { localStorage.setItem(THEME_STORAGE_KEY, value) } catch { /* Storage optional. */ }
}
function setReaderFontSize(value: ReaderFontSize) {
  readerFontSize.value = value
  try { localStorage.setItem(SIZE_STORAGE_KEY, value) } catch { /* Storage optional. */ }
}

const article = ref<Article | null>(null)
const isLoading = ref(true)
const loadError = ref('')
const comments = ref<ArticleComment[]>([])
const commentError = ref('')
const newComment = ref('')
const currentParentId = ref<number | null>(null)
const replyToUsername = ref('')
const isLoggedIn = computed(() => !!localStorage.getItem('token'))
const isAdmin = computed(() => localStorage.getItem('user_role') === 'ROLE_ADMIN')
const currentUsername = localStorage.getItem('username')
const hasLiked = ref(false)
const liking = ref(false)
const submittingComment = ref(false)
const deletingComment = ref(false)
const likesList = ref<LikeRecord[]>([])
const showLikesList = ref(false)
const likesError = ref('')
const deleteDialog = ref<HTMLDialogElement | null>(null)
const messageDialog = ref<HTMLDialogElement | null>(null)
const commentIdToDelete = ref<number | null>(null)
const deleteError = ref('')
const message = ref({ title: '', content: '' })
const proseRef = ref<HTMLElement | null>(null)
const activeHeadingId = ref('')
const lightboxImage = ref<{ src: string; alt: string } | null>(null)
const lightboxZoomed = ref(false)
let requestVersion = 0

const renderedArticle = computed(() => renderArticleForReader(article.value?.content))
const showToc = computed(() => renderedArticle.value.toc.length >= 2)

function enhanceCodeCopyButtons() {
  const root = proseRef.value
  if (!root) return
  root.querySelectorAll('pre').forEach(pre => {
    if (pre.querySelector('.prose-copy-btn')) return
    const btn = document.createElement('button')
    btn.type = 'button'
    btn.className = 'prose-copy-btn'
    btn.textContent = copy.value.copyCode
    btn.addEventListener('click', async () => {
      const code = pre.querySelector('code')?.textContent || pre.textContent || ''
      try {
        await navigator.clipboard.writeText(code)
        btn.textContent = copy.value.copiedCode
        setTimeout(() => { btn.textContent = copy.value.copyCode }, 1600)
      } catch { /* ignore clipboard failure */ }
    })
    pre.appendChild(btn)
  })
}

function handleProseClick(event: MouseEvent) {
  const target = event.target as HTMLElement | null
  if (target instanceof HTMLImageElement && target.src) {
    lightboxImage.value = { src: target.src, alt: target.alt || '' }
    lightboxZoomed.value = false
  }
}

function closeImageLightbox() {
  lightboxImage.value = null
  lightboxZoomed.value = false
}

function scrollToHeading(id: string) {
  const el = document.getElementById(id)
  if (!el) return
  el.scrollIntoView({ behavior: 'smooth', block: 'start' })
  activeHeadingId.value = id
}

function onScrollTrackToc() {
  const toc = renderedArticle.value.toc
  if (toc.length < 2) return
  let current = toc[0]?.id || ''
  for (const item of toc) {
    const el = document.getElementById(item.id)
    if (el && el.getBoundingClientRect().top <= 140) current = item.id
  }
  activeHeadingId.value = current
}

function onWindowKeydown(event: KeyboardEvent) {
  if (event.key === 'Escape' && lightboxImage.value) {
    event.preventDefault()
    closeImageLightbox()
  }
}

watch(renderedArticle, async () => {
  activeHeadingId.value = renderedArticle.value.toc[0]?.id || ''
  await nextTick()
  enhanceCodeCopyButtons()
}, { flush: 'post' })

const commentTree = computed(() => {
  const map = new Map<number, CommentNode>()
  const tree: CommentNode[] = []
  comments.value.forEach(comment => map.set(comment.id, { ...comment, children: [] }))
  for (const comment of comments.value) {
    const node = map.get(comment.id)!
    const parent = comment.parentId && map.get(comment.parentId)
    if (parent && parent.id !== node.id) parent.children.push(node)
    else tree.push(node)
  }
  return tree.sort((a, b) => new Date(b.createdAt).getTime() - new Date(a.createdAt).getTime())
})
function canDelete(comment: ArticleComment) { return isLoggedIn.value && (isAdmin.value || (!!currentUsername && comment.username === currentUsername)) }
function formatDateTime(value: string | null | undefined, short = false, full = false) {
  const date = value ? new Date(value) : null
  if (!date || !Number.isFinite(date.getTime())) return '—'
  return date.toLocaleString(locale.value === 'en' ? 'en-GB' : locale.value === 'ja' ? 'ja-JP' : 'zh-CN', full ? { year: 'numeric', month: '2-digit', day: '2-digit', hour: '2-digit', minute: '2-digit', second: '2-digit' } : short ? { month: '2-digit', day: '2-digit', hour: '2-digit', minute: '2-digit' } : { year: 'numeric', month: '2-digit', day: '2-digit' })
}
function showMessage(title: string, content: string) { message.value = { title, content }; if (!messageDialog.value?.open) messageDialog.value?.showModal() }
async function fetchComments() {
  const id = String(route.params.id)
  commentError.value = ''
  try {
    const response = await axios.get<ArticleComment[]>(`/api/comments/article/${id}`)
    if (String(route.params.id) === id) comments.value = response.data
  } catch { if (String(route.params.id) === id) commentError.value = copy.value.loadFailed }
}
async function fetchLikesList() {
  if (!isAdmin.value) return
  const id = String(route.params.id)
  likesError.value = ''
  try {
    const response = await axios.get<LikeRecord[]>(`/api/articles/${id}/likes-list`)
    if (String(route.params.id) === id) likesList.value = response.data
  } catch { if (String(route.params.id) === id) likesError.value = copy.value.loadFailed }
}
async function loadArticle() {
  const version = ++requestVersion
  const id = String(route.params.id)
  isLoading.value = true
  article.value = null
  loadError.value = ''
  comments.value = []
  likesList.value = []
  hasLiked.value = false
  showLikesList.value = false
  cancelReply()
  newComment.value = ''
  void fetchComments()
  try {
    const response = await axios.get<Article>(`/api/articles/${id}`)
    if (version !== requestVersion) return
    article.value = response.data
    if (isLoggedIn.value) {
      try {
        const status = await axios.get<boolean>(`/api/articles/${id}/like-status`)
        if (version === requestVersion) hasLiked.value = status.data
      } catch { /* The article remains readable if the personal like status is unavailable. */ }
    }
    if (isAdmin.value && version === requestVersion) void fetchLikesList()
  } catch { if (version === requestVersion) loadError.value = copy.value.loadFailed }
  finally { if (version === requestVersion) isLoading.value = false }
}
async function handleLike() {
  if (!isLoggedIn.value) { showMessage(t('article.msgNeedLoginTitle'), t('article.msgNeedLoginDesc')); return }
  if (!article.value || liking.value) return
  const id = article.value.id
  liking.value = true
  try {
    const response = await axios.post<{ likeCount: number; isLiked: boolean }>(`/api/articles/${id}/like`, {})
    if (article.value?.id !== id) return
    article.value.likeCount = response.data.likeCount
    hasLiked.value = response.data.isLiked
    if (isAdmin.value) void fetchLikesList()
  } catch { showMessage(t('article.msgOpFailTitle'), t('article.msgOpFailDesc')) }
  finally { liking.value = false }
}
async function setReply(comment: ArticleComment) {
  if (!isLoggedIn.value) { showMessage(t('article.msgNeedLoginTitle'), t('article.loginPrompt')); return }
  currentParentId.value = comment.id
  replyToUsername.value = comment.username
  await nextTick()
  const textarea = document.getElementById('comment-area')
  textarea?.scrollIntoView({ behavior: 'smooth', block: 'center' })
  textarea?.focus({ preventScroll: true })
}
function cancelReply() { currentParentId.value = null; replyToUsername.value = '' }
async function submitComment() {
  if (!newComment.value.trim() || submittingComment.value || !isLoggedIn.value) return
  const articleId = Number(route.params.id)
  submittingComment.value = true
  try {
    await axios.post('/api/comments/save', { content: newComment.value, articleId, parentId: currentParentId.value, userId: null })
    if (Number(route.params.id) !== articleId) return
    newComment.value = ''
    cancelReply()
    await fetchComments()
  } catch { showMessage(copy.value.notice, t('article.msgPublishFail')) }
  finally { submittingComment.value = false }
}
function openDeleteModal(comment: ArticleComment) {
  if (!canDelete(comment)) return
  commentIdToDelete.value = comment.id
  deleteError.value = ''
  deleteDialog.value?.showModal()
}
function closeDelete() { if (!deletingComment.value) deleteDialog.value?.close() }
async function confirmDelete() {
  if (commentIdToDelete.value === null || deletingComment.value) return
  deletingComment.value = true
  try {
    await axios.delete(`/api/comments/${commentIdToDelete.value}`)
    deleteDialog.value?.close()
    await fetchComments()
  } catch { deleteError.value = copy.value.deleteFailed }
  finally { deletingComment.value = false }
}
watch(() => route.params.id, () => { void loadArticle() }, { immediate: true })
onMounted(() => {
  window.addEventListener('scroll', onScrollTrackToc, { passive: true })
  window.addEventListener('keydown', onWindowKeydown)
})
onUnmounted(() => {
  requestVersion++
  window.removeEventListener('scroll', onScrollTrackToc)
  window.removeEventListener('keydown', onWindowKeydown)
})
</script>

<template>
  <div class="life-scene">
    <FixedSiteBackground watermark="JOURNAL" />
    <P3ScrollRail />
    <div class="life-page reading-page">
      <router-link to="/articles?tab=notes" class="reading-back">{{ t('article.backToList') }}</router-link>

      <p v-if="isLoading" class="life-state" role="status">{{ t('article.loading') }}</p>
      <div v-else-if="loadError" class="life-state" role="alert">
        <p>{{ loadError }}</p>
        <button type="button" class="life-action" @click="loadArticle">{{ copy.retry }}</button>
      </div>

      <template v-else-if="article">
        <header class="reading-header">
          <p class="life-eyebrow">{{ article.category }}</p>
          <h1>{{ article.title }}</h1>
          <div class="reading-meta-row">
            <div class="reading-meta">
              <time :datetime="article.createdAt || undefined">{{ formatDateTime(article.createdAt) }}</time>
              <span>{{ article.viewCount || 0 }} {{ t('article.views') }}</span>
              <button type="button" :disabled="liking" @click="handleLike">{{ article.likeCount || 0 }} {{ t('article.likes') }}</button>
              <router-link v-if="isAdmin" :to="`/editor?id=${article.id}`" class="reading-edit-link">{{ copy.edit }}</router-link>
            </div>

            <!-- Reader Preferences Bar: Dark/Light Background + S/M/L Font Size -->
            <div class="reader-controls" role="region" :aria-label="copy.readerSettings">
              <div class="reader-control-group" role="group" :aria-label="copy.readerSettings">
                <button
                  type="button"
                  :aria-pressed="readerTheme === 'dark'"
                  @click="setReaderTheme('dark')"
                >{{ copy.themeDark }}</button>
                <button
                  type="button"
                  :aria-pressed="readerTheme === 'light'"
                  @click="setReaderTheme('light')"
                >{{ copy.themeLight }}</button>
              </div>
              <span class="reader-divider" aria-hidden="true"></span>
              <div class="reader-control-group" role="group" :aria-label="copy.fontSize">
                <button
                  type="button"
                  :aria-pressed="readerFontSize === 'sm'"
                  @click="setReaderFontSize('sm')"
                >{{ copy.fontSmall }}</button>
                <button
                  type="button"
                  :aria-pressed="readerFontSize === 'md'"
                  @click="setReaderFontSize('md')"
                >{{ copy.fontMedium }}</button>
                <button
                  type="button"
                  :aria-pressed="readerFontSize === 'lg'"
                  @click="setReaderFontSize('lg')"
                >{{ copy.fontLarge }}</button>
              </div>
            </div>
          </div>
        </header>

        <div class="reading-body-grid" :class="{ 'reading-body-grid--with-toc': showToc }">
          <article
            class="reading-paper"
            :class="readerTheme === 'dark' ? 'reading-paper--dark' : 'reading-paper--light'"
            :style="{ '--reader-font-size': readerFontCss }"
          >
            <div
              ref="proseRef"
              class="reading-prose"
              v-html="renderedArticle.html"
              @click="handleProseClick"
            ></div>
          </article>

          <aside v-if="showToc" class="reading-toc" :aria-label="copy.tocTitle">
            <div class="reading-toc-card">
              <p class="reading-toc-head">
                <span class="reading-toc-code">CONTENTS</span>
                <span>{{ copy.tocTitle }}</span>
              </p>
              <nav class="reading-toc-list">
                <button
                  v-for="item in renderedArticle.toc"
                  :key="item.id"
                  type="button"
                  class="reading-toc-item"
                  :class="[`reading-toc-item--l${item.level}`, { 'is-active': activeHeadingId === item.id }]"
                  @click="scrollToHeading(item.id)"
                >
                  {{ item.text }}
                </button>
              </nav>
            </div>
          </aside>
        </div>

        <div class="reading-interactions">
          <button
            type="button"
            class="reading-like"
            :class="{ 'reading-like--active': hasLiked }"
            :aria-pressed="hasLiked"
            :disabled="liking"
            @click="handleLike"
          >
            <svg viewBox="0 0 24 24" aria-hidden="true">
              <path d="M20.8 4.6a5.5 5.5 0 0 0-7.8 0L12 5.7l-1.1-1.1a5.5 5.5 0 0 0-7.8 7.8L12 21l8.8-8.6a5.5 5.5 0 0 0 0-7.8Z" />
            </svg>
            <span>{{ article.likeCount || 0 }} · {{ hasLiked ? t('article.liked') : t('article.likes') }}</span>
          </button>
          <p>{{ hasLiked ? t('article.cancelLike') : t('article.promptLike') }}</p>
        </div>

        <section v-if="isAdmin" class="reading-likes">
          <button type="button" :aria-expanded="showLikesList" @click="showLikesList = !showLikesList">
            <span>{{ t('article.adminLikes') }} · {{ likesList.length }}</span>
            <span aria-hidden="true">{{ showLikesList ? '−' : '＋' }}</span>
          </button>
          <div v-if="showLikesList">
            <p v-if="likesError" role="alert">{{ likesError }}</p>
            <p v-else-if="!likesList.length">{{ t('article.noLikes') }}</p>
            <ul v-else>
              <li v-for="like in likesList" :key="like.id">
                <span>{{ like.username }}</span>
                <time>{{ formatDateTime(like.createdAt, false, true) }}</time>
              </li>
            </ul>
          </div>
        </section>

        <section class="reading-comments" aria-labelledby="reading-comments-title">
          <header class="reading-comments-header">
            <h2 id="reading-comments-title">{{ t('article.commentTitle') }}</h2>
            <span class="comment-count-badge">{{ comments.length }} {{ t('article.commentCount') }}</span>
          </header>

          <form v-if="isLoggedIn" class="comment-composer" @submit.prevent="submitComment">
            <div v-if="currentParentId" class="comment-reply-to">
              <span>{{ t('article.replyingTo') }} @{{ replyToUsername }}</span>
              <button type="button" @click="cancelReply">{{ t('article.cancel') }}</button>
            </div>
            <textarea
              id="comment-area"
              v-model="newComment"
              :aria-label="t('article.commentTitle')"
              :placeholder="currentParentId ? t('article.placeholderReply') : t('article.placeholderComment')"
              :disabled="submittingComment"
              rows="4"
              required
            />
            <div class="comment-composer-footer">
              <button type="submit" :disabled="submittingComment || !newComment.trim()">
                {{ submittingComment ? copy.saving : currentParentId ? t('article.submitReply') : t('article.submitComment') }}
              </button>
            </div>
          </form>

          <div v-else class="comment-login">
            <p>{{ t('article.loginPrompt') }}</p>
            <router-link to="/login" class="life-action">{{ t('article.loginNow') }}</router-link>
          </div>

          <div v-if="commentError" class="life-state" role="alert">
            <p>{{ commentError }}</p>
            <button type="button" class="life-action" @click="fetchComments">{{ copy.retry }}</button>
          </div>

          <div v-else class="comment-list">
            <article v-for="comment in commentTree" :key="comment.id" class="comment-thread">
              <div class="comment-author-row">
                <div class="comment-avatar" aria-hidden="true">
                  <img v-if="safeAvatarUrl(comment.avatarUrl)" :src="safeAvatarUrl(comment.avatarUrl)" alt="" />
                  <span v-else>{{ (comment.username || '?').charAt(0).toUpperCase() }}</span>
                </div>
                <div class="comment-author">
                  <strong>{{ comment.username || t('article.anonymous') }}</strong>
                  <span v-if="comment.role === 'ROLE_ADMIN'" class="comment-staff">{{ t('article.staff') }}</span>
                  <time>{{ formatDateTime(comment.createdAt, true) }}</time>
                </div>
                <div class="comment-actions">
                  <button v-if="canDelete(comment)" type="button" class="comment-btn-danger" @click="openDeleteModal(comment)">{{ t('article.deleteBtn') }}</button>
                  <button type="button" @click="setReply(comment)">{{ t('article.replyBtn') }}</button>
                </div>
              </div>
              <p class="comment-content">{{ comment.content }}</p>

              <div v-if="comment.children.length" class="comment-replies">
                <article v-for="child in comment.children" :key="child.id" class="comment-child">
                  <div class="comment-author-row">
                    <div class="comment-avatar comment-avatar--sm" aria-hidden="true">
                      <img v-if="safeAvatarUrl(child.avatarUrl)" :src="safeAvatarUrl(child.avatarUrl)" alt="" />
                      <span v-else>{{ (child.username || '?').charAt(0).toUpperCase() }}</span>
                    </div>
                    <div class="comment-author">
                      <strong>{{ child.username || t('article.anonymous') }}</strong>
                      <span v-if="child.role === 'ROLE_ADMIN'" class="comment-staff">{{ t('article.staff') }}</span>
                      <span class="comment-reply-target">{{ t('article.repliedTo') }} @{{ comment.username || t('article.anonymous') }}</span>
                    </div>
                    <div class="comment-actions">
                      <button v-if="canDelete(child)" type="button" class="comment-btn-danger" @click="openDeleteModal(child)">{{ t('article.deleteBtn') }}</button>
                      <button type="button" @click="setReply(child)">{{ t('article.replyBtn') }}</button>
                    </div>
                  </div>
                  <p class="comment-content">{{ child.content }}</p>
                </article>
              </div>
            </article>
            <p v-if="!comments.length" class="life-state">{{ t('article.noComments') }}</p>
          </div>
        </section>
      </template>
    </div>

    <Teleport to="body">
      <dialog ref="deleteDialog" class="life-dialog" aria-labelledby="comment-delete-title" @click.self="closeDelete" @cancel="deletingComment && $event.preventDefault()" @close="commentIdToDelete = null">
        <div class="life-dialog-content">
          <h2 id="comment-delete-title">{{ t('article.delConfirmTitle') }}</h2>
          <p class="life-dialog-note">{{ copy.deleteHint }}</p>
          <p v-if="deleteError" class="life-dialog-error" role="alert">{{ deleteError }}</p>
          <footer class="life-dialog-actions">
            <button type="button" :disabled="deletingComment" @click="closeDelete">{{ t('article.delCancelBtn') }}</button>
            <button type="button" class="life-dialog-danger" :disabled="deletingComment" @click="confirmDelete">{{ deletingComment ? copy.deleting : t('article.delConfirmBtn') }}</button>
          </footer>
        </div>
      </dialog>
      <dialog ref="messageDialog" class="life-dialog" aria-labelledby="article-message-title">
        <div class="life-dialog-content">
          <h2 id="article-message-title">{{ message.title }}</h2>
          <p class="life-dialog-note">{{ message.content }}</p>
          <footer class="life-dialog-actions">
            <button type="button" class="life-dialog-primary" @click="messageDialog?.close()">{{ copy.close }}</button>
          </footer>
        </div>
      </dialog>

      <!-- P3R Fullscreen Article Image Lightbox -->
      <div
        v-if="lightboxImage"
        class="reader-lightbox"
        role="dialog"
        aria-modal="true"
        @click.self="closeImageLightbox"
      >
        <div class="reader-lightbox-bar">
          <a :href="lightboxImage.src" target="_blank" rel="noopener noreferrer" class="reader-lightbox-btn">{{ copy.openOriginal }} ↗</a>
          <button type="button" class="reader-lightbox-close" :aria-label="copy.close" @click="closeImageLightbox">×</button>
        </div>
        <div class="reader-lightbox-stage" :class="{ 'is-zoomed': lightboxZoomed }" @click="lightboxZoomed = !lightboxZoomed">
          <img :src="lightboxImage.src" :alt="lightboxImage.alt" />
        </div>
      </div>
    </Teleport>
  </div>
</template>

<style scoped>
.reading-page {
  width: min(1320px, calc(100% - clamp(48px, 6.2vw, 112px)));
}

.reading-back {
  display: inline-flex;
  align-items: center;
  gap: 8px;
  padding: 6px 14px;
  margin-bottom: 28px;
  background: rgb(6 17 44 / 76%);
  border: 1px solid rgb(92 201 255 / 30%);
  color: var(--p3-ice);
  font-size: 0.78rem;
  font-weight: 600;
  text-decoration: none;
  clip-path: polygon(6px 0, 100% 0, calc(100% - 6px) 100%, 0 100%);
  transition: background-color .14s ease, color .14s ease;
}

.reading-back:hover {
  background: var(--p3-cyan);
  color: var(--p3-ink);
}

.reading-header {
  margin-bottom: 24px;
}

.reading-header .life-eyebrow {
  margin-bottom: 14px;
}

.reading-header h1 {
  margin: 0;
  color: var(--p3-paper);
  font-size: clamp(1.85rem, 3.4vw, 2.75rem);
  font-weight: 800;
  letter-spacing: -0.04em;
  line-height: 1.32;
  overflow-wrap: anywhere;
  text-shadow: 0 6px 24px rgb(4 12 34 / 52%);
}

.reading-meta-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  flex-wrap: wrap;
  gap: 14px 20px;
  margin-top: 20px;
  padding-top: 16px;
  border-top: 1px solid rgb(92 201 255 / 22%);
}

.reading-meta {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 10px 20px;
  color: #b7d8f8;
  font-size: 0.8rem;
}

.reading-meta time {
  font-family: var(--font-display);
  font-size: 1rem;
  font-weight: 700;
  letter-spacing: 0.04em;
  color: var(--p3-ice);
}

.reading-meta button,
.reading-meta a {
  border: 0;
  background: transparent;
  padding: 0;
  color: inherit;
  font-size: inherit;
  text-decoration: none;
}

.reading-meta button:hover,
.reading-meta a:hover {
  color: var(--p3-cyan);
  text-decoration: underline;
  text-underline-offset: 4px;
}

.reading-edit-link {
  color: var(--p3-cyan) !important;
  font-weight: 600;
}

/* =====================================================================
   READER PREFERENCES TOOLBAR (DARK/LIGHT + S/M/L FONT SIZE)
   ===================================================================== */
.reader-controls {
  display: inline-flex;
  align-items: center;
  gap: 8px;
  padding: 4px 8px;
  background: rgb(6 17 44 / 82%);
  border: 1px solid rgb(92 201 255 / 28%);
  clip-path: polygon(6px 0, 100% 0, calc(100% - 6px) 100%, 0 100%);
}

.reader-control-group {
  display: inline-flex;
  align-items: center;
  gap: 3px;
}

.reader-control-group button {
  border: 0;
  background: transparent;
  color: #b6d6f6;
  padding: 4px 9px;
  font-size: 0.74rem;
  font-weight: 600;
  clip-path: polygon(4px 0, 100% 0, calc(100% - 4px) 100%, 0 100%);
  transition: background-color .14s ease, color .14s ease;
}

.reader-control-group button:hover {
  color: #ffffff;
  background: rgb(23 65 156 / 52%);
}

.reader-control-group button[aria-pressed="true"] {
  background: var(--p3-cyan);
  color: var(--p3-ink);
  font-weight: 700;
}

.reader-divider {
  width: 1px;
  height: 16px;
  background: rgb(92 201 255 / 26%);
}

/* =====================================================================
   MAGAZINE READING LAYOUT + OPTIONAL STICKY P3R TOC
   ===================================================================== */
.reading-body-grid {
  display: grid;
  grid-template-columns: minmax(0, 1fr);
  gap: 26px;
  align-items: start;
}

.reading-body-grid--with-toc {
  grid-template-columns: minmax(0, 1fr) 236px;
}

.reading-toc {
  position: sticky;
  top: calc(24px + var(--site-hud-clearance));
}

.reading-toc-card {
  padding: 16px 16px 14px;
  background: linear-gradient(155deg, rgb(7 20 52 / 90%) 0%, rgb(5 14 36 / 94%) 100%);
  border: 1px solid rgb(92 201 255 / 26%);
  border-inline-start: 3px solid var(--p3-cyan);
  clip-path: polygon(0 0, calc(100% - 12px) 0, 100% 12px, 100% 100%, 0 100%);
  box-shadow: 0 14px 32px rgb(2 8 24 / 42%);
}

.reading-toc-head {
  display: flex;
  align-items: baseline;
  gap: 8px;
  margin: 0 0 12px;
  padding-bottom: 9px;
  border-bottom: 1px solid rgb(92 201 255 / 18%);
  font-size: 0.78rem;
  font-weight: 700;
  color: var(--p3-paper);
}

.reading-toc-code {
  font-family: var(--font-display);
  font-size: 0.86rem;
  font-weight: 900;
  font-style: italic;
  letter-spacing: 0.12em;
  color: var(--p3-cyan);
}

.reading-toc-list {
  display: grid;
  gap: 4px;
  max-height: 60svh;
  overflow-y: auto;
}

.reading-toc-item {
  display: block;
  width: 100%;
  text-align: left;
  padding: 5px 8px;
  border: 0;
  border-inline-start: 2px solid transparent;
  background: transparent;
  color: #b4d4f5;
  font-size: 0.78rem;
  line-height: 1.45;
  transition: color .14s ease, border-color .14s ease, background-color .14s ease;
}

.reading-toc-item--l2 { padding-inline-start: 14px; }
.reading-toc-item--l3 { padding-inline-start: 24px; font-size: 0.74rem; color: #8cb7e6; }

.reading-toc-item:hover {
  color: #ffffff;
  background: rgb(61 229 255 / 10%);
}

.reading-toc-item.is-active {
  color: var(--p3-cyan);
  font-weight: 700;
  border-inline-start-color: var(--p3-vermilion);
  background: rgb(61 229 255 / 12%);
}

/* =====================================================================
   READING PAPER: DEFAULT COMPOSED DEEP-BLUE DARK MODE + OPTIONAL LIGHT MODE
   ===================================================================== */
.reading-paper {
  position: relative;
  min-width: 0;
  padding: clamp(28px, 3.6vw, 48px) clamp(22px, 4.2vw, 56px);
  border-top: 4px solid var(--p3-cyan);
  clip-path: polygon(0 0, calc(100% - 18px) 0, 100% 18px, 100% 100%, 0 100%);
  overflow-wrap: anywhere;
  transition: background-color .22s ease, color .22s ease, border-color .22s ease;
}

.reading-paper--dark {
  --site-focus: var(--p3-cyan);
  background: rgb(6 17 44 / 92%);
  color: #eaf3ff;
  border: 1px solid rgb(92 201 255 / 24%);
  border-top: 4px solid var(--p3-cyan);
  box-shadow: 0 18px 44px rgb(2 8 24 / 46%);
}

.reading-paper--light {
  --site-focus: #1548c5;
  background: #f8fbff;
  color: #14233d;
  border: 1px solid #c5daf2;
  border-top: 4px solid var(--p3-cyan);
  box-shadow: 0 18px 44px rgb(2 8 24 / 40%);
}

/* Magazine Prose Typography */
.reading-prose {
  font-size: var(--reader-font-size, 16px);
  line-height: 1.98;
  letter-spacing: 0.012em;
}

.reading-prose :deep(p) {
  margin: 0 0 1.15em;
}

.reading-prose :deep(p:last-child) {
  margin-bottom: 0;
}

.reading-prose :deep(h1),
.reading-prose :deep(h2),
.reading-prose :deep(h3),
.reading-prose :deep(h4) {
  scroll-margin-top: 96px;
  margin: 1.6em 0 0.72em;
  font-weight: 800;
  line-height: 1.35;
}

.reading-prose :deep(h1:first-child),
.reading-prose :deep(h2:first-child),
.reading-prose :deep(h3:first-child) {
  margin-top: 0;
}

.reading-prose :deep(h1) {
  font-size: calc(var(--reader-font-size, 16px) * 1.65);
  padding-bottom: 0.3em;
  border-bottom: 2px solid rgb(61 229 255 / 32%);
}

.reading-prose :deep(h2) {
  font-size: calc(var(--reader-font-size, 16px) * 1.36);
  padding-inline-start: 13px;
  border-inline-start: 4px solid var(--p3-cyan);
}

.reading-prose :deep(h3) {
  font-size: calc(var(--reader-font-size, 16px) * 1.16);
}

.reading-paper--dark .reading-prose :deep(h1),
.reading-paper--dark .reading-prose :deep(h2),
.reading-paper--dark .reading-prose :deep(h3) {
  color: #f7fbff;
}

.reading-paper--light .reading-prose :deep(h1),
.reading-paper--light .reading-prose :deep(h2),
.reading-paper--light .reading-prose :deep(h3) {
  color: #071636;
}

.reading-prose :deep(ul),
.reading-prose :deep(ol) {
  margin: 0.85em 0 1.2em;
  padding-left: 1.6em;
}

.reading-prose :deep(li) {
  margin: 0.36em 0;
}

.reading-prose :deep(blockquote) {
  margin: 1.35em 0;
  padding: 14px 20px;
  border-inline-start: 4px solid var(--p3-cyan);
  clip-path: polygon(0 0, 100% 0, calc(100% - 10px) 100%, 0 100%);
}

.reading-paper--dark .reading-prose :deep(blockquote) {
  background: rgb(11 31 78 / 64%);
  color: #d0e7ff;
}

.reading-paper--light .reading-prose :deep(blockquote) {
  background: #ebf3fe;
  border-inline-start-color: #1248bc;
  color: #1d3861;
}

.reading-prose :deep(mark) {
  padding: 1px 5px;
  background: rgb(61 229 255 / 26%);
  color: inherit;
}

.reading-paper--light .reading-prose :deep(mark) {
  background: #fff0a8;
  color: #0b1830;
}

.reading-prose :deep(a) {
  color: var(--p3-cyan);
  text-decoration: underline;
  text-underline-offset: 3px;
}

.reading-paper--light .reading-prose :deep(a) {
  color: #124bc2;
}

.reading-prose :deep(code:not(pre code)) {
  padding: 2px 6px;
  font-family: ui-monospace, SFMono-Regular, Consolas, monospace;
  font-size: 0.87em;
}

.reading-paper--dark .reading-prose :deep(code:not(pre code)) {
  background: rgb(18 52 126 / 68%);
  color: #9ef0ff;
}

.reading-paper--light .reading-prose :deep(code:not(pre code)) {
  background: #e4effb;
  color: #10398a;
}

.reading-prose :deep(pre) {
  position: relative;
  margin: 1.3em 0;
  padding: 18px 20px;
  background: #040b20;
  border: 1px solid rgb(92 201 255 / 26%);
  overflow-x: auto;
}

.reading-prose :deep(pre code) {
  font-family: ui-monospace, SFMono-Regular, Consolas, monospace;
  font-size: 0.86em;
  line-height: 1.68;
  color: #dceeff;
}

.reading-prose :deep(.prose-copy-btn) {
  position: absolute;
  top: 8px;
  right: 10px;
  padding: 3px 9px;
  border: 1px solid rgb(92 201 255 / 40%);
  background: rgb(8 24 62 / 90%);
  color: var(--p3-cyan);
  font-size: 0.7rem;
  font-weight: 700;
  clip-path: polygon(4px 0, 100% 0, calc(100% - 4px) 100%, 0 100%);
  transition: background-color .14s ease, color .14s ease;
}

.reading-prose :deep(.prose-copy-btn:hover) {
  background: var(--p3-cyan);
  color: var(--p3-ink);
}

.reading-prose :deep(hr) {
  border: 0;
  height: 1px;
  margin: 2em 0;
  background: linear-gradient(90deg, var(--p3-cyan), rgb(92 201 255 / 24%), transparent);
}

.reading-prose :deep(table) {
  width: 100%;
  border-collapse: collapse;
  margin: 1.3em 0;
  font-size: 0.92em;
}

.reading-prose :deep(th),
.reading-prose :deep(td) {
  padding: 9px 12px;
  border: 1px solid rgb(92 201 255 / 24%);
}

.reading-prose :deep(img) {
  display: block;
  max-width: 100%;
  height: auto;
  margin: 1.45em auto;
  border: 1px solid rgb(92 201 255 / 26%);
  box-shadow: 0 12px 30px rgb(2 8 24 / 36%);
  cursor: zoom-in;
  transition: transform .18s ease, border-color .16s ease;
}

.reading-prose :deep(img:hover) {
  border-color: var(--p3-cyan);
}

.reading-prose :deep(img[data-align="left"]) {
  margin-left: 0;
  margin-right: auto;
}

.reading-prose :deep(img[data-align="center"]) {
  margin-left: auto;
  margin-right: auto;
}

.reading-prose :deep(img[data-align="right"]) {
  margin-left: auto;
  margin-right: 0;
}

/* Fullscreen Article Image Lightbox */
.reader-lightbox {
  position: fixed;
  inset: 0;
  z-index: 1000;
  display: flex;
  flex-direction: column;
  padding: 18px 24px 24px;
  background: rgb(3 9 26 / 90%);
  backdrop-filter: blur(10px);
}

.reader-lightbox-bar {
  display: flex;
  justify-content: flex-end;
  align-items: center;
  gap: 10px;
  margin-bottom: 12px;
}

.reader-lightbox-btn {
  padding: 5px 12px;
  border: 1px solid rgb(92 201 255 / 40%);
  background: rgb(7 20 52 / 86%);
  color: var(--p3-ice);
  font-size: 0.78rem;
  font-weight: 700;
  text-decoration: none;
  clip-path: polygon(5px 0, 100% 0, calc(100% - 5px) 100%, 0 100%);
}

.reader-lightbox-btn:hover {
  background: var(--p3-cyan);
  color: var(--p3-ink);
}

.reader-lightbox-close {
  width: 34px;
  height: 32px;
  border: 1px solid rgb(92 201 255 / 44%);
  background: #08183b;
  color: var(--p3-paper);
  font-size: 1.25rem;
  line-height: 1;
}

.reader-lightbox-close:hover {
  background: var(--p3-vermilion);
  border-color: var(--p3-vermilion);
  color: #ffffff;
}

.reader-lightbox-stage {
  flex: 1;
  min-height: 0;
  display: grid;
  place-items: center;
  overflow: auto;
  cursor: zoom-in;
}

.reader-lightbox-stage.is-zoomed {
  cursor: zoom-out;
  place-items: start center;
}

.reader-lightbox-stage img {
  max-width: 100%;
  max-height: 100%;
  object-fit: contain;
  box-shadow: 0 20px 56px rgb(1 5 18 / 72%);
}

.reader-lightbox-stage.is-zoomed img {
  max-width: none;
  max-height: none;
}

@media (max-width: 1080px) {
  .reading-body-grid--with-toc {
    grid-template-columns: minmax(0, 1fr);
  }
  .reading-toc {
    position: static;
    order: -1;
  }
}

/* =====================================================================
   INTERACTIONS (LIKE BUTTON + ADMIN LIKE LIST)
   ===================================================================== */
.reading-interactions {
  margin: 34px 0;
  text-align: center;
}

.reading-like {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  gap: 10px;
  min-height: 46px;
  padding: 10px 26px;
  border: 1px solid rgb(92 201 255 / 55%);
  background: rgb(8 24 62 / 80%);
  color: var(--p3-paper);
  font-size: 0.88rem;
  font-weight: 700;
  letter-spacing: 0.04em;
  clip-path: polygon(10px 0, 100% 0, calc(100% - 10px) 100%, 0 100%);
  transition: background-color .14s ease, color .14s ease, border-color .14s ease, transform .14s ease;
}

.reading-like:hover:not(:disabled) {
  background: var(--p3-cyan);
  border-color: var(--p3-cyan);
  color: var(--p3-ink);
  transform: translateY(-2px);
}

.reading-like svg {
  width: 17px;
  height: 17px;
  fill: none;
  stroke: currentColor;
  stroke-width: 1.7;
}

.reading-like--active {
  background: var(--p3-vermilion);
  border-color: var(--p3-vermilion);
  color: #ffffff;
}

.reading-like--active svg {
  fill: currentColor;
}

.reading-like:disabled {
  opacity: .6;
  cursor: default;
}

.reading-interactions p {
  margin: 10px 0 0;
  font-size: 0.76rem;
  color: #a9cdf2;
}

.reading-likes {
  max-width: 520px;
  margin: 28px auto 0;
  padding: 0 16px 8px;
  background: rgb(6 17 44 / 72%);
  border: 1px solid rgb(92 201 255 / 22%);
  border-inline-start: 3px solid var(--p3-cyan);
}

.reading-likes > button {
  display: flex;
  justify-content: space-between;
  width: 100%;
  padding: 12px 0;
  border: 0;
  color: var(--p3-ice);
  background: transparent;
  font-size: 0.82rem;
  font-weight: 600;
}

.reading-likes p {
  font-size: 0.78rem;
  color: #a9cdf2;
}

.reading-likes ul {
  max-height: 220px;
  overflow-y: auto;
  list-style: none;
  margin: 0;
  padding: 0;
}

.reading-likes li {
  display: flex;
  flex-wrap: wrap;
  justify-content: space-between;
  gap: 8px;
  border-top: 1px solid rgb(92 201 255 / 16%);
  padding: 10px 0;
  font-size: 0.78rem;
}

.reading-likes time {
  color: #9dc2ea;
}

/* =====================================================================
   P3R COMMUNICATION-LOG COMMENTS
   ===================================================================== */
.reading-comments {
  margin-top: 52px;
}

.reading-comments-header {
  display: flex;
  gap: 14px;
  flex-wrap: wrap;
  align-items: center;
  margin-bottom: 22px;
}

.reading-comments-header h2 {
  margin: 0;
  font-size: 1.45rem;
  font-weight: 700;
  color: var(--p3-paper);
}

.comment-count-badge {
  display: inline-block;
  padding: 2px 10px;
  background: rgb(15 44 108 / 86%);
  border: 1px solid rgb(61 229 255 / 38%);
  color: var(--p3-ice);
  font-size: 0.76rem;
  font-weight: 700;
  clip-path: polygon(5px 0, 100% 0, calc(100% - 5px) 100%, 0 100%);
}

.comment-composer {
  --site-focus: #1548c5;
  padding: 20px;
  background: var(--p3-paper);
  color: var(--p3-ink);
  border-top: 3px solid var(--p3-cyan);
  clip-path: polygon(0 0, calc(100% - 14px) 0, 100% 14px, 100% 100%, 0 100%);
  margin-bottom: 28px;
  box-shadow: 0 12px 28px rgb(2 8 24 / 36%);
}

.comment-composer textarea {
  display: block;
  width: 100%;
  border: 0;
  background: transparent;
  color: #0d1b36;
  resize: vertical;
  font-size: 0.9rem;
  line-height: 1.85;
  padding: 6px;
}

.comment-composer textarea::placeholder {
  color: #5c7290;
}

.comment-composer-footer {
  display: flex;
  justify-content: flex-end;
  margin-top: 12px;
}

.comment-composer-footer button {
  border: 0;
  background: #0e2c72;
  color: #ffffff;
  padding: 9px 20px;
  font-size: 0.82rem;
  font-weight: 700;
  clip-path: polygon(7px 0, 100% 0, calc(100% - 7px) 100%, 0 100%);
  transition: background-color .14s ease;
}

.comment-composer-footer button:hover:not(:disabled) {
  background: #1745ad;
}

.comment-composer button:disabled {
  opacity: .55;
  cursor: default;
}

.comment-reply-to {
  display: flex;
  gap: 12px;
  justify-content: space-between;
  align-items: center;
  font-size: 0.78rem;
  font-weight: 600;
  margin-bottom: 10px;
  padding: 6px 10px;
  background: #e4f0ff;
  color: #0d2a68;
  border-inline-start: 3px solid #1548c5;
}

.comment-reply-to button {
  border: 0;
  background: transparent;
  color: #1548c5;
  font-weight: 700;
}

.comment-login {
  display: flex;
  align-items: center;
  justify-content: space-between;
  flex-wrap: wrap;
  gap: 14px;
  padding: 20px 24px;
  background: rgb(6 17 44 / 82%);
  border: 1px solid rgb(92 201 255 / 26%);
  border-inline-start: 4px solid var(--p3-cyan);
  margin-bottom: 28px;
  font-size: 0.86rem;
}

.comment-login p {
  margin: 0;
  color: #c5dff9;
}

.comment-list {
  display: grid;
  gap: 16px;
}

.comment-thread {
  padding: 20px 22px;
  background: rgb(6 17 44 / 80%);
  border: 1px solid rgb(92 201 255 / 20%);
  border-inline-start: 3px solid rgb(61 229 255 / 60%);
  clip-path: polygon(0 0, 100% 0, 100% calc(100% - 12px), calc(100% - 12px) 100%, 0 100%);
}

.comment-author-row {
  display: flex;
  align-items: center;
  gap: 12px;
}

.comment-avatar {
  display: flex;
  flex: 0 0 34px;
  width: 34px;
  height: 34px;
  align-items: center;
  justify-content: center;
  background: #0e2863;
  border: 1px solid var(--p3-cyan);
  color: var(--p3-ice);
  font-family: var(--font-display);
  font-size: 1rem;
  font-weight: 900;
  font-style: italic;
  overflow: hidden;
  flex-shrink: 0;
  clip-path: polygon(5px 0, 100% 0, calc(100% - 5px) 100%, 0 100%);
}

.comment-avatar img {
  display: block;
  width: 100%;
  height: 100%;
  object-fit: cover;
}

.comment-avatar--sm {
  width: 28px;
  height: 28px;
  font-size: 0.85rem;
}

.comment-author {
  display: flex;
  flex: 1;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
  min-width: 0;
  font-size: 0.86rem;
}

.comment-author strong {
  color: var(--p3-paper);
  font-weight: 700;
}

.comment-author time,
.comment-reply-target {
  color: #9bc3ea;
  font-size: 0.74rem;
}

.comment-author time {
  flex-basis: 100%;
}

.comment-staff {
  padding: 1px 7px;
  background: var(--p3-cyan);
  color: var(--p3-ink);
  font-family: var(--font-display);
  font-size: 0.72rem;
  font-weight: 900;
  font-style: italic;
  letter-spacing: 0.08em;
  transform: skewX(-10deg);
}

.comment-actions {
  display: flex;
  gap: 6px;
  flex-shrink: 0;
}

.comment-actions button {
  padding: 4px 10px;
  border: 1px solid rgb(92 201 255 / 26%);
  color: var(--p3-ice);
  background: rgb(11 31 78 / 65%);
  font-size: 0.72rem;
  font-weight: 600;
  clip-path: polygon(4px 0, 100% 0, calc(100% - 4px) 100%, 0 100%);
  transition: background-color .14s ease, color .14s ease;
}

.comment-actions button:hover {
  background: var(--p3-cyan);
  color: var(--p3-ink);
}

.comment-actions .comment-btn-danger:hover {
  background: var(--p3-vermilion);
  border-color: var(--p3-vermilion);
  color: #ffffff;
}

.comment-content {
  margin: 14px 0 0 46px;
  color: #e4f0ff;
  font-size: 0.9rem;
  line-height: 1.88;
  white-space: pre-wrap;
  overflow-wrap: anywhere;
}

.comment-replies {
  margin: 18px 0 0 46px;
  padding-left: 18px;
  border-left: 2px solid rgb(61 229 255 / 42%);
}

.comment-child + .comment-child {
  margin-top: 18px;
  padding-top: 16px;
  border-top: 1px solid rgb(92 201 255 / 14%);
}

.comment-child .comment-content {
  margin-left: 0;
  margin-top: 10px;
  font-size: 0.86rem;
}

@media (max-width: 640px) {
  .reading-paper {
    padding: 22px 16px;
  }
  .reading-meta-row {
    align-items: flex-start;
  }
  .reading-comments {
    margin-top: 38px;
  }
  .comment-composer {
    padding: 14px;
  }
  .comment-thread {
    padding: 16px;
  }
  .comment-author-row {
    flex-wrap: wrap;
    gap: 8px;
  }
  .comment-actions {
    margin-left: auto;
  }
  .comment-content {
    margin-left: 0;
  }
  .comment-replies {
    margin-left: 10px;
    padding-left: 14px;
  }
}
</style>
