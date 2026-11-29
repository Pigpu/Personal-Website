import axios from 'axios'

export const GUESTBOOK_MAX_LENGTH = 100
export const CHECKIN_DAY_STORAGE_KEY = 'kaede_guestbook_checkin_day'

export interface GuestbookMessage {
  id: number
  userId: number | null
  username: string
  role: string
  avatarUrl: string
  content: string
  createdAt: string | null
}

export interface GuestbookSnapshot {
  checkInCount: number
  messages: GuestbookMessage[]
}

export function localCalendarDayKey(date: Date = new Date()): string {
  const yyyy = date.getFullYear()
  const mm = String(date.getMonth() + 1).padStart(2, '0')
  const dd = String(date.getDate()).padStart(2, '0')
  return `${yyyy}-${mm}-${dd}`
}

export function hasCheckedInToday(storedDay: string | null | undefined, now: Date = new Date()): boolean {
  return Boolean(storedDay && storedDay === localCalendarDayKey(now))
}

export function countMessageChars(raw: string | null | undefined): number {
  return Array.from((raw || '').replace(/\r\n/g, '\n').replace(/\r/g, '\n')).length
}

export function canSubmitGuestbookMessage(raw: string | null | undefined): boolean {
  const trimmed = (raw || '').replace(/\r\n/g, '\n').replace(/\r/g, '\n').trim()
  const len = Array.from(trimmed).length
  return len > 0 && len <= GUESTBOOK_MAX_LENGTH
}

export function floorNumberForIndex(total: number, index: number): number {
  return Math.max(1, total - index)
}

export async function fetchGuestbook(): Promise<GuestbookSnapshot> {
  const res = await axios.get<GuestbookSnapshot>('/api/guestbook')
  return {
    checkInCount: Number(res.data?.checkInCount || 0),
    messages: Array.isArray(res.data?.messages) ? res.data.messages : [],
  }
}

export async function triggerGuestbookCheckIn(): Promise<number> {
  const res = await axios.post<{ checkInCount: number }>('/api/guestbook/check-in')
  return Number(res.data?.checkInCount || 0)
}

export async function postGuestbookMessage(content: string): Promise<GuestbookMessage> {
  const res = await axios.post<GuestbookMessage>('/api/guestbook/messages', { content })
  return res.data
}

export async function deleteGuestbookMessage(id: number): Promise<void> {
  await axios.delete(`/api/guestbook/messages/${id}`)
}
