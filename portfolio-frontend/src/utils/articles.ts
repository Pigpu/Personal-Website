export interface Article {
  id: number
  title: string
  content?: string | null
  summary?: string | null
  category: string
  coverUrl?: string | null
  viewCount?: number | null
  likeCount?: number | null
  createdAt?: string | null
}
export type ArticleSort = 'time' | 'likes'
export type SortDirection = 'asc' | 'desc'
export interface ArticleDraft { title: string; content: string; category: string }
export const DRAFT_KEY = 'blog_draft_data'
export const emptyArticle = (): ArticleDraft => ({ title: '', content: '', category: '技术' })

function timestamp(value: string | null | undefined) {
  const parsed = value ? new Date(value).getTime() : 0
  return Number.isFinite(parsed) ? parsed : 0
}
export function sortedArticles(articles: Article[], key: ArticleSort, direction: SortDirection): Article[] {
  const sign = direction === 'asc' ? 1 : -1
  return [...articles].sort((a, b) => {
    const first = key === 'likes' ? Number(a.likeCount || 0) - Number(b.likeCount || 0) : timestamp(a.createdAt) - timestamp(b.createdAt)
    return first * sign || timestamp(b.createdAt) - timestamp(a.createdAt) || b.id - a.id
  })
}
export function plainExcerpt(value: string | null | undefined, length = 160): string {
  const text = (value || '')
    .replace(/<!--[\s\S]*?-->/g, ' ')
    .replace(/<pre[\s\S]*?<\/pre>/gi, ' ')
    .replace(/```[\s\S]*?```|~~~[\s\S]*?~~~/g, ' ')
    .replace(/!\[[^\]]*\]\([^)]*\)/g, ' ')
    .replace(/!\[[^\]]*\]\[[^\]]*\]/g, ' ')
    .replace(/^\s*\[[^\]]+\]:\s*\S+.*$/gm, ' ')
    .replace(/\[([^\]]+)\]\([^)]*\)/g, '$1')
    .replace(/<[^>]*>/g, ' ')
    .replace(/^\s{0,3}(?:#{1,6}\s+|>\s*|[-+*]\s+|\d+\.\s+)/gm, '')
    .replace(/[*_~`]/g, '')
    .replace(/&nbsp;/g, ' ').replace(/&amp;/g, '&').replace(/&lt;/g, '<').replace(/&gt;/g, '>').replace(/&quot;/g, '"').replace(/&#39;/g, "'")
    .replace(/\s+/g, ' ').replace(/\s+([,.;:!?，。；：！？、])/g, '$1').trim()
  const characters = Array.from(text)
  return characters.length > length ? characters.slice(0, length).join('') + '…' : text
}
export function isArticleBodyEmpty(value: string | null | undefined): boolean {
  const raw = (value || '').trim()
  if (!raw || raw === '# 开始你的写作...') return true
  if (/<img\b/i.test(raw)) return false
  return plainExcerpt(raw, 4).length === 0
}
export function articleChanged(value: ArticleDraft, baseline: ArticleDraft): boolean {
  return value.title !== baseline.title || value.content !== baseline.content || value.category !== baseline.category
}
export function parseArticleDraft(value: string | null): ArticleDraft | null {
  if (!value) return null
  try {
    const parsed: unknown = JSON.parse(value)
    if (!parsed || typeof parsed !== 'object') return null
    const draft = parsed as Record<string, unknown>
    if (typeof draft.title !== 'string' || typeof draft.content !== 'string') return null
    if (!draft.title.trim() && isArticleBodyEmpty(draft.content) && (typeof draft.category !== 'string' || draft.category === '技术')) return null
    return { title: draft.title, content: draft.content, category: typeof draft.category === 'string' ? draft.category : '技术' }
  } catch { return null }
}
export function extractFirstImageUrl(content: string | null | undefined): string {
  const source = content || ''
  const mdMatch = source.match(/!\[[^\]]*\]\(\s*<?([^\s)>]+)>?(?:\s+["'][^)]*)?\s*\)/)
  if (mdMatch?.[1]) return mdMatch[1]
  const htmlMatch = source.match(/<img\b[^>]*\bsrc=["']([^"']+)["']/i)
  return htmlMatch?.[1] || ''
}
export function extractAllImageUrls(content: string | null | undefined): Set<string> {
  const urls = new Set<string>()
  const source = content || ''
  for (const match of source.matchAll(/<img\b[^>]*\bsrc=["']([^"']+)["']/gi)) {
    if (match[1]) urls.add(match[1])
  }
  for (const match of source.matchAll(/!\[[^\]]*\]\(\s*<?([^\s)>]+)>?(?:\s+["'][^)]*)?\s*\)/g)) {
    if (match[1]) urls.add(match[1])
  }
  return urls
}
export function findOrphanUploadedUrls(uploadedUrls: Iterable<string>, keptContent: string | null | undefined): string[] {
  const kept = extractAllImageUrls(keptContent)
  const orphans: string[] = []
  for (const url of uploadedUrls) {
    if (url && !kept.has(url)) orphans.push(url)
  }
  return orphans
}
export function articlePayload(value: ArticleDraft) {
  return { ...value, title: value.title.trim(), coverUrl: extractFirstImageUrl(value.content), summary: plainExcerpt(value.content) }
}
