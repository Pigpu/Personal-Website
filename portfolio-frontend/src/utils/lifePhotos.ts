export interface LifePhoto {
  id: number
  imageUrl: string
  thumbUrl: string
  caption: string
  location: string
  tag: string
  takenDate: string | null
  pinned: boolean
  width: number | null
  height: number | null
  createdAt: string
}

export interface PhotoCalendarBadge {
  monthDay: string
  year: string
  fullDate: string
}

export function safePhotoUrl(value: string | null | undefined): string | null {
  if (!value) return null
  const trimmed = value.trim()
  if (!trimmed || /[\u0000-\u001f\u007f\\]/.test(trimmed)) return null
  if (trimmed.startsWith('/uploads/')) {
    return trimmed.length > '/uploads/'.length && !trimmed.includes('..') && !trimmed.includes('//') ? trimmed : null
  }
  try {
    const parsed = new URL(trimmed)
    return parsed.protocol === 'https:'
      && !parsed.username && !parsed.password
      && (!parsed.port || parsed.port === '443')
      && parsed.pathname.length > 1
      ? trimmed : null
  } catch {
    return null
  }
}

export function extractPhotoTags(photos: LifePhoto[]): { tag: string; count: number }[] {
  const counts = new Map<string, number>()
  for (const photo of photos) {
    const t = (photo.tag || '').trim()
    if (!t) continue
    counts.set(t, (counts.get(t) ?? 0) + 1)
  }
  return [...counts.entries()]
    .map(([tag, count]) => ({ tag, count }))
    .sort((a, b) => b.count - a.count || a.tag.localeCompare(b.tag))
}

export function filterPhotosByTag(photos: LifePhoto[], activeTag: string): LifePhoto[] {
  const target = activeTag.trim()
  if (!target) return photos
  return photos.filter(photo => (photo.tag || '').trim() === target)
}

export function formatPhotoCalendar(takenDate: string | null | undefined, createdAt?: string | null): PhotoCalendarBadge {
  const raw = (takenDate && /^\d{4}-\d{2}-\d{2}$/.test(takenDate.trim()))
    ? takenDate.trim()
    : (createdAt && /^\d{4}-\d{2}-\d{2}/.test(createdAt.trim()) ? createdAt.trim().slice(0, 10) : '')
  if (raw) {
    const [year, month, day] = raw.split('-')
    return {
      monthDay: `${Number(month)}/${Number(day)}`,
      year: year ?? '',
      fullDate: raw,
    }
  }
  return { monthDay: '--/--', year: '', fullDate: '' }
}

export function todayIsoDate(): string {
  const d = new Date()
  const y = d.getFullYear()
  const m = String(d.getMonth() + 1).padStart(2, '0')
  const day = String(d.getDate()).padStart(2, '0')
  return `${y}-${m}-${day}`
}
