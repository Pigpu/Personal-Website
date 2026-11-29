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

export interface PackedPhotoItem {
  photo: LifePhoto
  orderIndex: number
}

export interface PhotoCollagePose {
  tilt: string
  shiftX: string
  tapeTilt: string
}

const COLLAGE_TILTS = [-2.2, 1.7, -1.2, 2.3, -1.6, 1.3, -2.0, 1.5]
const COLLAGE_SHIFTS = [-3, 4, -2, 3, 2, -4, 3, -2]
const TAPE_TILTS = [-6, 5, -4, 7, -5, 4, -7, 6]

export function packPhotosIntoColumns(photos: LifePhoto[], columnCount: number): PackedPhotoItem[][] {
  const count = Math.max(1, Math.floor(columnCount))
  const columns: PackedPhotoItem[][] = Array.from({ length: count }, () => [])
  const heights = new Array<number>(count).fill(0)

  for (let i = 0; i < photos.length; i++) {
    const photo = photos[i]!
    let targetCol = 0
    for (let c = 1; c < count; c++) {
      if (heights[c]! < heights[targetCol]!) {
        targetCol = c
      }
    }
    columns[targetCol]!.push({ photo, orderIndex: i })
    const ratio = (photo.width && photo.height && photo.width > 0 && photo.height > 0)
      ? Math.min(1.55, Math.max(0.55, photo.height / photo.width))
      : 0.85
    const captionWeight = (photo.caption || photo.location || photo.tag) ? 0.3 : 0.08
    heights[targetCol] = heights[targetCol]! + ratio + captionWeight
  }
  return columns
}

export function photoCollagePose(photoId: number, orderIndex: number): PhotoCollagePose {
  const seed = Math.abs((photoId * 31) + (orderIndex * 17))
  const tilt = COLLAGE_TILTS[seed % COLLAGE_TILTS.length] ?? 0
  const shiftX = COLLAGE_SHIFTS[(seed >> 2) % COLLAGE_SHIFTS.length] ?? 0
  const tapeTilt = TAPE_TILTS[(seed >> 1) % TAPE_TILTS.length] ?? 0
  return {
    tilt: `${tilt}deg`,
    shiftX: `${shiftX}px`,
    tapeTilt: `${tapeTilt}deg`,
  }
}

export function todayIsoDate(): string {
  const d = new Date()
  const y = d.getFullYear()
  const m = String(d.getMonth() + 1).padStart(2, '0')
  const day = String(d.getDate()).padStart(2, '0')
  return `${y}-${m}-${day}`
}
