import { test } from 'node:test'
import assert from 'node:assert/strict'
import { daysSinceJoined, formatMemberNo, safeAvatarUrl } from '../src/services/userSession.ts'

test('safeAvatarUrl accepts HTTPS COS URLs and local uploads while rejecting unsafe schemes', () => {
  assert.equal(
    safeAvatarUrl('https://kaede-audio-1406202479.cos.ap-guangzhou.myqcloud.com/avatars/2026/11/a.webp'),
    'https://kaede-audio-1406202479.cos.ap-guangzhou.myqcloud.com/avatars/2026/11/a.webp'
  )
  assert.equal(safeAvatarUrl('/uploads/avatars/a.png'), '/uploads/avatars/a.png')
  assert.equal(safeAvatarUrl(''), '')
  assert.equal(safeAvatarUrl('javascript:alert(1)'), '')
  assert.equal(safeAvatarUrl('http://example.com/a.png'), '')
  assert.equal(safeAvatarUrl('https://user:pass@example.com/a.png'), '')
  assert.equal(safeAvatarUrl('/uploads/../secret.png'), '')
})

test('formatMemberNo pads numeric IDs and falls back cleanly', () => {
  assert.equal(formatMemberNo(1), 'NO. 0001')
  assert.equal(formatMemberNo(42), 'NO. 0042')
  assert.equal(formatMemberNo(12345), 'NO. 12345')
  assert.equal(formatMemberNo(null), 'NO. ----')
})

test('daysSinceJoined counts inclusive local calendar days since registration', () => {
  const now = new Date(2026, 10, 29, 16, 0, 0) // 2026-11-29
  assert.equal(daysSinceJoined('2026-11-29T08:30:00', now), 1)
  assert.equal(daysSinceJoined('2026-11-20T23:59:59', now), 10)
  assert.equal(daysSinceJoined('invalid-date', now), null)
  assert.equal(daysSinceJoined(null, now), null)
})
