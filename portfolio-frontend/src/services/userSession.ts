import { reactive } from 'vue'
import axios from 'axios'

export interface UserProfile {
  id: number | null
  username: string
  role: string
  avatarUrl: string
  createdAt: string | null
}

const AVATAR_CACHE_KEY = 'user_avatar'

export function safeAvatarUrl(raw: string | null | undefined): string {
  const value = (raw || '').trim()
  if (!value || /[\u0000-\u001f\u007f\\]/.test(value)) return ''
  if (value.startsWith('/uploads/')) {
    return value.includes('..') || value.includes('//') ? '' : value
  }
  try {
    const parsed = new URL(value)
    if (parsed.protocol !== 'https:' || parsed.username || parsed.password) return ''
    if (!parsed.pathname || parsed.pathname === '/') return ''
    return parsed.toString()
  } catch {
    return ''
  }
}

export function formatMemberNo(id: number | null | undefined): string {
  if (!id || !Number.isFinite(id) || id < 1) return 'NO. ----'
  return `NO. ${String(Math.floor(id)).padStart(4, '0')}`
}

export function daysSinceJoined(createdAt: string | null | undefined, now: Date = new Date()): number | null {
  if (!createdAt) return null
  const parsed = new Date(createdAt)
  if (!Number.isFinite(parsed.getTime())) return null
  const startUtc = Date.UTC(parsed.getFullYear(), parsed.getMonth(), parsed.getDate())
  const nowUtc = Date.UTC(now.getFullYear(), now.getMonth(), now.getDate())
  const diffDays = Math.floor((nowUtc - startUtc) / 86_400_000)
  return Math.max(1, diffDays + 1)
}

function readStorage(key: string): string {
  try {
    return typeof localStorage !== 'undefined' ? (localStorage.getItem(key) || '') : ''
  } catch {
    return ''
  }
}

function writeStorage(key: string, value: string | null) {
  try {
    if (typeof localStorage === 'undefined') return
    if (value) localStorage.setItem(key, value)
    else localStorage.removeItem(key)
  } catch { /* Storage unavailable. */ }
}

export const userSession = reactive({
  id: null as number | null,
  username: readStorage('username'),
  role: readStorage('user_role'),
  avatarUrl: safeAvatarUrl(readStorage(AVATAR_CACHE_KEY)),
  createdAt: null as string | null,
  loading: false,
  loaded: false,
})

let inflightRefresh: Promise<UserProfile | null> | null = null

export function applyUserProfile(profile: Partial<UserProfile>) {
  if (profile.id !== undefined) userSession.id = profile.id
  if (typeof profile.username === 'string') {
    userSession.username = profile.username
    writeStorage('username', profile.username || null)
  }
  if (typeof profile.role === 'string') {
    userSession.role = profile.role
    writeStorage('user_role', profile.role || null)
  }
  if (profile.avatarUrl !== undefined) {
    const clean = safeAvatarUrl(profile.avatarUrl)
    userSession.avatarUrl = clean
    writeStorage(AVATAR_CACHE_KEY, clean || null)
  }
  if (profile.createdAt !== undefined) {
    userSession.createdAt = profile.createdAt
  }
}

export function clearUserSession() {
  writeStorage('token', null)
  writeStorage('username', null)
  writeStorage('user_role', null)
  writeStorage(AVATAR_CACHE_KEY, null)
  userSession.id = null
  userSession.username = ''
  userSession.role = ''
  userSession.avatarUrl = ''
  userSession.createdAt = null
  userSession.loaded = false
  userSession.loading = false
}

export async function refreshUserSession(force = false): Promise<UserProfile | null> {
  const token = readStorage('token')
  if (!token) {
    userSession.username = ''
    userSession.role = ''
    userSession.avatarUrl = ''
    userSession.id = null
    userSession.createdAt = null
    userSession.loaded = true
    return null
  }
  if (userSession.loaded && !force && userSession.id !== null) {
    return {
      id: userSession.id,
      username: userSession.username,
      role: userSession.role,
      avatarUrl: userSession.avatarUrl,
      createdAt: userSession.createdAt,
    }
  }
  if (inflightRefresh && !force) return inflightRefresh

  userSession.loading = true
  inflightRefresh = (async () => {
    try {
      const response = await axios.get<UserProfile>('/api/user/me')
      applyUserProfile(response.data)
      userSession.loaded = true
      return response.data
    } catch (cause) {
      if (axios.isAxiosError(cause) && [401, 403].includes(cause.response?.status || 0)) {
        clearUserSession()
      }
      return null
    } finally {
      userSession.loading = false
      inflightRefresh = null
    }
  })()

  return inflightRefresh
}

export async function uploadUserAvatar(file: File): Promise<UserProfile> {
  const form = new FormData()
  form.append('avatar', file)
  const response = await axios.post<UserProfile>('/api/user/avatar', form)
  applyUserProfile(response.data)
  userSession.loaded = true
  return response.data
}

export async function resetUserAvatar(): Promise<UserProfile> {
  const response = await axios.delete<UserProfile>('/api/user/avatar')
  applyUserProfile(response.data)
  userSession.loaded = true
  return response.data
}
