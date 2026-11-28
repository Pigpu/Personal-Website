<script setup lang="ts">
import { computed, onMounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { useI18n } from 'vue-i18n'
import axios from 'axios'
import FixedSiteBackground from '../components/FixedSiteBackground.vue'
import LifePhotoWall from '../components/LifePhotoWall.vue'
import { articleUi } from '../locales/articles'
import { lifePhotoUi } from '../locales/lifePhotos'
import { siteLanguage } from '../services/homepage'
import { plainExcerpt, sortedArticles } from '../utils/articles'
import type { Article, ArticleSort, SortDirection } from '../utils/articles'
import '../styles/life.css'

type LifeTab = 'notes' | 'photos'

const route = useRoute()
const router = useRouter()
const { t, locale } = useI18n()
const copy = computed(() => articleUi[siteLanguage(locale.value)])
const photoCopy = computed(() => lifePhotoUi[siteLanguage(locale.value)])
const isAdmin = computed(() => localStorage.getItem('user_role') === 'ROLE_ADMIN')
const activeTab = ref<LifeTab>(route.query.tab === 'notes' ? 'notes' : 'photos')
const photoWallRef = ref<InstanceType<typeof LifePhotoWall> | null>(null)
const articles = ref<Article[]>([])
const loading = ref(true)
const error = ref('')
const sortKey = ref<ArticleSort>('time')
const direction = ref<SortDirection>('desc')
const sorted = computed(() => sortedArticles(articles.value, sortKey.value, direction.value))
const failedCovers = ref(new Set<number>())
const deleteDialog = ref<HTMLDialogElement | null>(null)
const articleToDelete = ref<Article | null>(null)
const deleting = ref(false)
const deleteError = ref('')

function setTab(next: LifeTab) {
  if (activeTab.value === next) return
  activeTab.value = next
  const query = { ...route.query }
  if (next === 'notes') query.tab = 'notes'
  else delete query.tab
  void router.replace({ query })
}

watch(() => route.query.tab, value => {
  activeTab.value = value === 'notes' ? 'notes' : 'photos'
})

function formatDate(value: string | null | undefined) {
  const date = value ? new Date(value) : null
  return date && Number.isFinite(date.getTime()) ? date.toLocaleDateString(locale.value === 'en' ? 'en-GB' : locale.value === 'ja' ? 'ja-JP' : 'zh-CN') : '—'
}
async function fetchArticles() {
  loading.value = true
  error.value = ''
  try { articles.value = (await axios.get<Article[]>('/api/articles')).data }
  catch { error.value = copy.value.loadFailed }
  finally { loading.value = false }
}
function askDelete(article: Article) {
  if (!isAdmin.value) return
  articleToDelete.value = article
  deleteError.value = ''
  deleteDialog.value?.showModal()
}
function closeDelete() { if (!deleting.value) deleteDialog.value?.close() }
async function deleteArticle() {
  if (!isAdmin.value || !articleToDelete.value || deleting.value) return
  deleting.value = true
  deleteError.value = ''
  const id = articleToDelete.value.id
  try {
    await axios.delete(`/api/articles/${id}`)
    articles.value = articles.value.filter(article => article.id !== id)
    deleteDialog.value?.close()
  } catch (cause) {
    deleteError.value = axios.isAxiosError(cause) && [401, 403].includes(cause.response?.status || 0) ? copy.value.authFailed : copy.value.deleteFailed
  } finally { deleting.value = false }
}
onMounted(fetchArticles)
</script>

<template>
  <div class="life-scene">
    <FixedSiteBackground :watermark="activeTab === 'photos' ? 'MEMORIES' : 'LIFE'" />
    <div class="life-page">
      <header class="life-header">
        <div>
          <p class="life-eyebrow">{{ activeTab === 'photos' ? 'LIFE // MEMORIES' : 'LIFE & NOTES' }}</p>
          <h1 class="life-title">{{ t('life.title') }}</h1>
          <p class="life-subtitle">{{ t('life.subtitle') }}</p>
        </div>
        <router-link v-if="isAdmin && activeTab === 'notes'" to="/editor" class="life-action">
          <span aria-hidden="true">＋</span><span>{{ copy.create }}</span>
        </router-link>
        <button v-else-if="isAdmin && activeTab === 'photos'" type="button" class="life-action" @click="photoWallRef?.openUpload()">
          <span aria-hidden="true">＋</span><span>{{ photoCopy.uploadPhoto }}</span>
        </button>
      </header>

      <!-- P3R Slanted Dual-Tab Switcher (MEMORIES / NOTES) -->
      <nav class="life-tabs" role="tablist" :aria-label="t('life.title')">
        <button
          type="button"
          role="tab"
          class="life-tab"
          :aria-selected="activeTab === 'photos'"
          @click="setTab('photos')"
        >
          <span class="life-tab-code">{{ photoCopy.tabMemoriesCode }}</span>
          <span class="life-tab-label">{{ photoCopy.tabMemories }}</span>
        </button>
        <button
          type="button"
          role="tab"
          class="life-tab"
          :aria-selected="activeTab === 'notes'"
          @click="setTab('notes')"
        >
          <span class="life-tab-code">{{ photoCopy.tabNotesCode }}</span>
          <span class="life-tab-label">{{ photoCopy.tabNotes }}</span>
        </button>
      </nav>

      <template v-if="activeTab === 'notes'">
        <div class="article-toolbar">
          <div class="article-sort" role="group" :aria-label="copy.sort">
            <button type="button" :aria-pressed="sortKey === 'time'" @click="sortKey = 'time'">{{ copy.time }}</button>
            <button type="button" :aria-pressed="sortKey === 'likes'" @click="sortKey = 'likes'">{{ copy.likes }}</button>
          </div>
          <select v-model="direction" class="article-direction" :aria-label="copy.sort">
            <option value="desc">{{ copy.descending }} · {{ sortKey === 'time' ? copy.newest : copy.mostLiked }}</option>
            <option value="asc">{{ copy.ascending }} · {{ sortKey === 'time' ? copy.oldest : copy.leastLiked }}</option>
          </select>
        </div>

        <p v-if="loading" class="life-state" role="status">{{ copy.loading }}</p>
        <div v-else-if="error" class="life-state" role="alert">
          <p>{{ error }}</p>
          <button type="button" class="life-action" @click="fetchArticles">{{ copy.retry }}</button>
        </div>
        <p v-else-if="!sorted.length" class="life-state">{{ copy.empty }}</p>

        <ol v-else class="article-list">
          <li
            v-for="(article, index) in sorted"
            :key="article.id"
            class="article-row"
            :class="{ 'article-row--admin': isAdmin }"
            :style="{ '--stagger': `${Math.min(index, 6) * 40}ms` }"
          >
            <router-link :to="`/article/${article.id}`" class="article-row-link">
              <div class="article-cover">
                <img
                  v-if="article.coverUrl && !failedCovers.has(article.id)"
                  :src="article.coverUrl"
                  :alt="article.title"
                  loading="lazy"
                  @error="failedCovers.add(article.id)"
                />
                <div v-else class="article-cover-fallback">
                  <svg viewBox="0 0 48 48" fill="none" aria-hidden="true">
                    <path d="M11 7h26v34H11zM17 16h14M17 23h14M17 30h8" />
                  </svg>
                  <span>{{ copy.noCover }}</span>
                </div>
              </div>

              <div class="article-body">
                <div class="article-top-meta">
                  <p class="article-category">{{ article.category }}</p>
                  <span class="article-num" aria-hidden="true">{{ String(index + 1).padStart(2, '0') }}</span>
                </div>
                <h2>{{ article.title }}</h2>
                <p class="article-excerpt">{{ plainExcerpt(article.content || article.summary) }}</p>
                <div class="article-meta">
                  <span :aria-label="`${copy.views}: ${article.viewCount || 0}`">
                    <svg viewBox="0 0 24 24" aria-hidden="true"><path d="M2 12s3.5-7 10-7 10 7 10 7-3.5 7-10 7S2 12 2 12Z" /><circle cx="12" cy="12" r="3" /></svg>
                    <span class="article-stat-num">{{ article.viewCount || 0 }}</span>
                  </span>
                  <span :aria-label="`${copy.likeCount}: ${article.likeCount || 0}`">
                    <svg viewBox="0 0 24 24" aria-hidden="true"><path d="M20.8 4.6a5.5 5.5 0 0 0-7.8 0L12 5.7l-1.1-1.1a5.5 5.5 0 0 0-7.8 7.8L12 21l8.8-8.6a5.5 5.5 0 0 0 0-7.8Z" /></svg>
                    <span class="article-stat-num">{{ article.likeCount || 0 }}</span>
                  </span>
                  <time :datetime="article.createdAt || undefined" :aria-label="copy.date">{{ formatDate(article.createdAt) }}</time>
                </div>
              </div>
            </router-link>

            <div v-if="isAdmin" class="article-admin-actions">
              <router-link :to="`/editor?id=${article.id}`" class="life-inline-button">{{ copy.edit }}</router-link>
              <button type="button" class="life-inline-button article-delete-btn" @click="askDelete(article)">{{ copy.remove }}</button>
            </div>
          </li>
        </ol>
      </template>

      <LifePhotoWall v-else ref="photoWallRef" />
    </div>

    <Teleport to="body">
      <dialog ref="deleteDialog" class="life-dialog" aria-labelledby="delete-article-title" @click.self="closeDelete" @cancel="deleting && $event.preventDefault()" @close="articleToDelete = null">
        <div class="life-dialog-content">
          <header class="life-dialog-header">
            <h2 id="delete-article-title">{{ copy.deleteTitle }}</h2>
            <button type="button" class="life-dialog-close" :aria-label="copy.close" :disabled="deleting" @click="closeDelete">×</button>
          </header>
          <p>{{ articleToDelete?.title }}</p>
          <p class="life-dialog-note">{{ copy.deleteHint }}</p>
          <p v-if="deleteError" class="life-dialog-error" role="alert">{{ deleteError }}</p>
          <footer class="life-dialog-actions">
            <button type="button" :disabled="deleting" @click="closeDelete">{{ copy.cancel }}</button>
            <button type="button" class="life-dialog-danger" :disabled="deleting" @click="deleteArticle">{{ deleting ? copy.deleting : copy.confirmDelete }}</button>
          </footer>
        </div>
      </dialog>
    </Teleport>
  </div>
</template>

<style scoped>
/* =====================================================================
   P3R SLANTED DUAL-TAB SWITCHER (NOTES / MEMORIES)
   ===================================================================== */
.life-tabs {
  display: inline-flex;
  flex-wrap: wrap;
  gap: 10px;
  margin-top: 28px;
}

.life-tab {
  position: relative;
  display: inline-flex;
  align-items: baseline;
  gap: 10px;
  min-height: 44px;
  padding: 9px 24px 9px 20px;
  border: 1px solid rgb(92 201 255 / 34%);
  background: linear-gradient(125deg, rgb(7 21 56 / 86%) 0%, rgb(5 14 38 / 90%) 100%);
  color: #cbe3ff;
  cursor: pointer;
  clip-path: polygon(10px 0, 100% 0, calc(100% - 10px) 100%, 0 100%);
  box-shadow: 0 8px 22px rgb(2 8 24 / 36%);
  transition: background-color .14s ease, color .14s ease, border-color .14s ease, transform .14s cubic-bezier(.16, 1.25, .3, 1);
}

.life-tab:hover {
  border-color: var(--p3-cyan);
  color: #ffffff;
  transform: translateY(-2px);
}

.life-tab[aria-selected="true"] {
  background: var(--p3-paper);
  border-color: var(--p3-paper);
  color: var(--p3-ink);
  box-shadow: 5px 5px 0 var(--p3-vermilion), 0 12px 26px rgb(2 8 24 / 42%);
}

.life-tab-code {
  font-family: var(--font-display);
  font-size: 1.06rem;
  font-weight: 900;
  font-style: italic;
  letter-spacing: 0.1em;
  color: var(--p3-cyan);
  transition: color .14s ease;
}

.life-tab[aria-selected="true"] .life-tab-code {
  color: var(--p3-vermilion);
}

.life-tab-label {
  font-size: 0.88rem;
  font-weight: 800;
  letter-spacing: 0.03em;
}

/* =====================================================================
   P3R SORT TOOLBAR
   ===================================================================== */
.article-toolbar {
  display: flex;
  justify-content: space-between;
  align-items: center;
  flex-wrap: wrap;
  gap: 14px;
  margin-top: 22px;
  padding: 10px 18px;
  background: rgb(6 17 44 / 82%);
  backdrop-filter: blur(10px);
  border: 1px solid rgb(92 201 255 / 22%);
  border-inline-start: 4px solid var(--p3-cyan);
  clip-path: polygon(0 0, 100% 0, calc(100% - 12px) 100%, 0 100%);
  box-shadow: 0 10px 26px rgb(2 8 24 / 32%);
}

.article-sort {
  display: flex;
  gap: 8px;
}

.article-sort button {
  position: relative;
  border: 1px solid transparent;
  background: transparent;
  color: #bfd9f8;
  padding: 7px 16px;
  font-size: 0.84rem;
  font-weight: 600;
  clip-path: polygon(6px 0, 100% 0, calc(100% - 6px) 100%, 0 100%);
  transition: background-color .14s ease, color .14s ease;
}

.article-sort button:hover {
  color: #ffffff;
  background: rgb(23 65 156 / 45%);
}

.article-sort button[aria-pressed="true"] {
  background: var(--p3-paper);
  color: var(--p3-ink);
  font-weight: 700;
}

.article-direction {
  background: rgb(10 27 68 / 88%);
  border: 1px solid rgb(92 201 255 / 35%);
  color: #e2f3ff;
  padding: 7px 12px;
  font-size: 0.78rem;
  font-weight: 600;
  clip-path: polygon(6px 0, 100% 0, calc(100% - 6px) 100%, 0 100%);
}

.article-direction option {
  color: #0d1b36;
  background: #f7fbff;
}

/* =====================================================================
   DIRECTION A: COMPOSED DEEP-BLUE P3R ARTICLE CARDS
   ===================================================================== */
.article-list {
  display: grid;
  gap: 20px;
  list-style: none;
  margin: 26px 0 0;
  padding: 0;
}

.article-row {
  --site-focus: var(--p3-cyan);
  position: relative;
  background: linear-gradient(106deg, rgb(6 17 44 / 88%) 0%, rgb(11 30 74 / 72%) 100%);
  backdrop-filter: blur(8px);
  color: var(--p3-paper);
  border: 1px solid rgb(92 201 255 / 22%);
  border-inline-start: 4px solid var(--p3-cyan);
  clip-path: polygon(0 0, 100% 0, 100% calc(100% - 14px), calc(100% - 14px) 100%, 0 100%);
  box-shadow: 0 14px 34px rgb(2 8 24 / 36%);
  transition: transform .18s cubic-bezier(.16, 1.22, .3, 1), border-color .16s ease, background-color .16s ease;
  animation: p3-article-in .36s cubic-bezier(.16, 1, .3, 1) var(--stagger, 0ms) both;
}

@keyframes p3-article-in {
  from { opacity: 0; transform: translateY(10px); }
  to { opacity: 1; transform: translateY(0); }
}

.article-row:hover {
  transform: translateX(5px);
  border-color: rgb(92 201 255 / 44%);
  border-inline-start-color: var(--p3-vermilion);
  background: linear-gradient(106deg, rgb(8 23 58 / 94%) 0%, rgb(15 41 100 / 82%) 100%);
}

.article-row-link {
  display: grid;
  grid-template-columns: 248px minmax(0, 1fr);
  gap: 26px;
  align-items: center;
  padding: 22px 24px;
  text-decoration: none;
  color: inherit;
}

.article-row-link:focus-visible {
  outline-offset: -4px;
}

.article-cover {
  position: relative;
  width: 100%;
  aspect-ratio: 16 / 10;
  overflow: hidden;
  border: 1px solid rgb(92 201 255 / 28%);
  background: linear-gradient(145deg, #071638 0%, #0e2863 100%);
  clip-path: polygon(0 0, calc(100% - 12px) 0, 100% 12px, 100% 100%, 0 100%);
}

.article-cover img {
  width: 100%;
  height: 100%;
  object-fit: cover;
  transition: transform .26s cubic-bezier(.16, 1, .3, 1);
}

.article-row:hover .article-cover img {
  transform: scale(1.045);
}

.article-cover-fallback {
  display: flex;
  height: 100%;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 8px;
  color: #8bc6f8;
  font-size: 0.74rem;
  font-weight: 600;
  letter-spacing: 0.12em;
}

.article-cover-fallback svg {
  width: 36px;
  height: 36px;
  stroke: var(--p3-cyan);
  stroke-width: 1.25;
  opacity: .72;
}

.article-body {
  min-width: 0;
}

.article-row--admin .article-body {
  padding-right: 112px;
}

.article-top-meta {
  display: flex;
  align-items: center;
  gap: 10px;
  margin-bottom: 10px;
}

.article-category {
  display: inline-block;
  margin: 0;
  padding: 2px 10px 2px 8px;
  background: rgb(15 44 108 / 86%);
  border: 1px solid rgb(61 229 255 / 42%);
  color: var(--p3-ice);
  font-size: 0.72rem;
  font-weight: 700;
  letter-spacing: 0.1em;
  clip-path: polygon(5px 0, 100% 0, calc(100% - 5px) 100%, 0 100%);
}

.article-num {
  font-family: var(--font-display);
  font-size: 1.05rem;
  font-weight: 900;
  font-style: italic;
  color: rgb(92 201 255 / 48%);
  letter-spacing: 0.04em;
}

.article-row:hover .article-num {
  color: var(--p3-cyan);
}

.article-body h2 {
  margin: 0;
  color: var(--p3-paper);
  font-size: clamp(1.22rem, 1.85vw, 1.48rem);
  line-height: 1.45;
  letter-spacing: -0.025em;
  font-weight: 700;
  overflow-wrap: anywhere;
  transition: color .14s ease;
}

.article-row:hover .article-body h2 {
  color: var(--p3-ice);
}

.article-excerpt {
  margin: 10px 0 0;
  color: #c2dcf8;
  font-size: 0.89rem;
  line-height: 1.88;
  display: -webkit-box;
  -webkit-line-clamp: 3;
  -webkit-box-orient: vertical;
  overflow: hidden;
  overflow-wrap: anywhere;
}

.article-meta {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 10px 20px;
  color: #9ec8f2;
  margin-top: 16px;
  font-size: 0.76rem;
  line-height: 1.6;
}

.article-meta > span {
  display: inline-flex;
  align-items: center;
  gap: 6px;
}

.article-stat-num,
.article-meta time {
  font-family: var(--font-display);
  font-size: 0.96rem;
  font-weight: 700;
  letter-spacing: 0.04em;
  font-variant-numeric: tabular-nums;
  color: #d6ecff;
}

.article-meta svg {
  width: 14px;
  height: 14px;
  fill: none;
  stroke: var(--p3-cyan);
  stroke-width: 1.6;
  stroke-linecap: round;
  stroke-linejoin: round;
}

.article-admin-actions {
  position: absolute;
  right: 18px;
  bottom: 20px;
  display: flex;
  gap: 7px;
}

.article-delete-btn:hover {
  background: var(--p3-vermilion);
  border-color: var(--p3-vermilion);
  color: #ffffff;
}

@media (max-width: 900px) {
  .article-row-link {
    grid-template-columns: 190px minmax(0, 1fr);
    gap: 20px;
    padding: 20px;
  }
  .article-row--admin .article-body {
    padding-right: 0;
  }
  .article-row--admin .article-meta {
    padding-right: 105px;
  }
}

@media (max-width: 640px) {
  .article-toolbar {
    margin-top: 22px;
    padding: 8px 12px;
    gap: 10px;
  }
  .article-sort button {
    padding: 6px 11px;
    font-size: 0.78rem;
  }
  .article-direction {
    max-width: 100%;
    font-size: 0.72rem;
    padding: 6px 9px;
  }
  .article-list {
    gap: 16px;
    margin-top: 18px;
  }
  .article-row:hover {
    transform: none;
  }
  .article-row-link {
    grid-template-columns: 104px minmax(0, 1fr);
    align-items: start;
    gap: 16px;
    padding: 16px 15px;
  }
  .article-cover {
    aspect-ratio: 1;
  }
  .article-body h2 {
    font-size: 1.08rem;
  }
  .article-top-meta {
    margin-bottom: 6px;
  }
  .article-excerpt {
    font-size: 0.8rem;
    line-height: 1.78;
    -webkit-line-clamp: 2;
    margin-top: 7px;
  }
  .article-meta {
    gap: 6px 12px;
    margin-top: 11px;
  }
  .article-row--admin .article-row-link {
    padding-bottom: 10px;
  }
  .article-row--admin .article-meta {
    padding-right: 0;
  }
  .article-admin-actions {
    position: static;
    justify-content: flex-end;
    padding: 0 12px 12px;
  }
}

@media (max-width: 380px) {
  .article-row-link {
    grid-template-columns: 88px minmax(0, 1fr);
    gap: 12px;
  }
}

@media (prefers-reduced-motion: reduce) {
  .article-row {
    animation: none;
  }
}
</style>
