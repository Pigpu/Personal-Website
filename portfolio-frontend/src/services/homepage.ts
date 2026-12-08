import axios from 'axios'
import { tryDirectCosUpload } from './cosDirectUpload.ts'

export type SiteLanguage = 'zh' | 'en' | 'ja'
export type EditorSection = 'profile' | 'quotes' | 'listening'
export interface HomeTranslation {
  greeting?: string
  intro?: string
  desc1: string
  desc2: string
  contactPublic: string
  contactProf: string
  welcomeTitle?: string
  welcomeSubtitle?: string
}
export interface InterestTag {
  id: number
  sortOrder: number
  labelZh: string
  labelEn: string
  labelJa: string
  descriptionZh: string
  descriptionEn: string
  descriptionJa: string
}
export type InterestTagDraft = Omit<InterestTag, 'id' | 'sortOrder'> & { id?: number }
export interface Listening { artist: string; title: string; url: string; enabled: boolean }
export interface HomeContent {
  translations: Partial<Record<SiteLanguage, HomeTranslation>>
  listening: Listening | null
  interestTags?: InterestTag[]
}
export interface Quote { id: number; content: string; source: string; language: SiteLanguage | null; enabled: boolean }
export type QuoteDraft = Omit<Quote, 'id'> & { id?: number }

export const siteLanguages: { value: SiteLanguage; label: string }[] = [
  { value: 'zh', label: '中文' }, { value: 'en', label: 'English' }, { value: 'ja', label: '日本語' },
]
export function siteLanguage(value: string): SiteLanguage {
  return value === 'en' || value === 'ja' ? value : 'zh'
}

export function localizeInterestTag(
  tag: Pick<InterestTag, 'labelZh' | 'labelEn' | 'labelJa' | 'descriptionZh' | 'descriptionEn' | 'descriptionJa'>,
  language: SiteLanguage,
): { label: string; description: string } {
  const labels: Record<SiteLanguage, string> = {
    zh: tag.labelZh?.trim() || '',
    en: tag.labelEn?.trim() || '',
    ja: tag.labelJa?.trim() || '',
  }
  const descriptions: Record<SiteLanguage, string> = {
    zh: tag.descriptionZh?.trim() || '',
    en: tag.descriptionEn?.trim() || '',
    ja: tag.descriptionJa?.trim() || '',
  }
  return {
    label: labels[language] || labels.zh || labels.en || labels.ja || '',
    description: descriptions[language] || descriptions.zh || descriptions.en || descriptions.ja || '',
  }
}

// Kept in memory so navigation preserves the quote; a full page refresh selects anew.
const quoteCache = new Map<SiteLanguage, Promise<Quote | null>>()
export function getRandomQuote(language: SiteLanguage): Promise<Quote | null> {
  const cached = quoteCache.get(language)
  if (cached) return cached
  const request = axios.get<Quote>('/api/home/quote', { params: { lang: language } })
    .then(response => response.status === 204 ? null : response.data)
    .catch(error => { quoteCache.delete(language); throw error })
  quoteCache.set(language, request)
  return request
}
export function clearQuoteCache() { quoteCache.clear() }
export async function getHomeContent() { return (await axios.get<HomeContent>('/api/home')).data }
export async function getListening() { return (await axios.get<Listening>('/api/home/admin/listening')).data }
export async function getQuotes() { return (await axios.get<Quote[]>('/api/home/admin/quotes')).data }
export async function saveProfile(translations: Record<SiteLanguage, HomeTranslation>) {
  return (await axios.put<HomeContent>('/api/home/admin/profile', { translations })).data
}
export async function saveListening(value: Listening) {
  return (await axios.put<Listening>('/api/home/admin/listening', value)).data
}
export async function uploadListeningAudio(
  file: File,
  onProgress?: (percent: number) => void,
): Promise<{ key: string; url: string }> {
  const direct = await tryDirectCosUpload('listening', file, onProgress)
  if (direct) return direct

  const body = new FormData()
  body.append('file', file)
  return (await axios.post<{ key: string; url: string }>('/api/home/admin/listening/upload', body, {
    headers: { 'Content-Type': 'multipart/form-data' },
    onUploadProgress: event => {
      if (onProgress && event.total) {
        onProgress(Math.min(99, Math.round((event.loaded * 100) / event.total)))
      }
    },
  })).data
}
export async function saveQuote(value: QuoteDraft) {
  const { id, ...body } = value
  const response = id === undefined
    ? await axios.post<Quote>('/api/home/admin/quotes', body)
    : await axios.put<Quote>(`/api/home/admin/quotes/${id}`, body)
  clearQuoteCache()
  return response.data
}

export async function getInterestTags() {
  return (await axios.get<InterestTag[]>('/api/home/admin/interest-tags')).data
}

export async function saveInterestTag(value: InterestTagDraft) {
  const { id, ...body } = value
  const response = id === undefined
    ? await axios.post<InterestTag>('/api/home/admin/interest-tags', body)
    : await axios.put<InterestTag>(`/api/home/admin/interest-tags/${id}`, body)
  return response.data
}

export async function deleteInterestTag(id: number) {
  await axios.delete(`/api/home/admin/interest-tags/${id}`)
}

export async function reorderInterestTags(ids: number[]) {
  return (await axios.put<InterestTag[]>('/api/home/admin/interest-tags/reorder', { ids })).data
}

export function songLink(value: string | undefined): string | null {
  if (!value) return null
  const trimmed = value.trim()
  if (!trimmed || /[\u0000-\u001f\u007f\\]/.test(trimmed)) return null
  if (trimmed.startsWith('/uploads/')) {
    return trimmed.length > '/uploads/'.length && !trimmed.includes('..') && !trimmed.includes('//') ? trimmed : null
  }
  try {
    const url = new URL(trimmed)
    return url.protocol === 'https:'
      && !url.username && !url.password
      && (!url.port || url.port === '443')
      && url.pathname.length > 1
      ? trimmed : null
  } catch { return null }
}
