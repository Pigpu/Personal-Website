import { test } from 'node:test'
import assert from 'node:assert/strict'
import { extractPhotoTags, filterPhotosByTag, formatPhotoCalendar, safePhotoUrl } from '../src/utils/lifePhotos.ts'

test('safePhotoUrl accepts HTTPS COS/CDN and /uploads paths and rejects unsafe values', () => {
  assert.equal(
    safePhotoUrl('https://kaede-audio-1406202479.cos.ap-guangzhou.myqcloud.com/photos/full/2026/11/a.webp'),
    'https://kaede-audio-1406202479.cos.ap-guangzhou.myqcloud.com/photos/full/2026/11/a.webp',
  )
  assert.equal(safePhotoUrl('/uploads/photos/a.webp'), '/uploads/photos/a.webp')
  for (const bad of [
    '',
    'javascript:alert(1)',
    'http://kaede-audio-1406202479.cos.ap-guangzhou.myqcloud.com/a.webp',
    'https://user@cos.example.com/a.webp',
    'https://cos.example.com:8080/a.webp',
    'https://cos.example.com/',
    '/uploads/../secret.webp',
  ]) {
    assert.equal(safePhotoUrl(bad), null)
  }
})

test('extractPhotoTags counts non-empty tags by frequency and filterPhotosByTag filters cleanly', () => {
  const photos = [
    { id: 1, imageUrl: 'https://a.test/1.webp', thumbUrl: 'https://a.test/1.webp', caption: '', location: '', tag: '日常', takenDate: '2026-11-28', pinned: false, width: 1920, height: 1080, createdAt: '2026-11-28T10:00:00' },
    { id: 2, imageUrl: 'https://a.test/2.webp', thumbUrl: 'https://a.test/2.webp', caption: '', location: '', tag: '游戏截图', takenDate: '2026-11-27', pinned: true, width: 1920, height: 1080, createdAt: '2026-11-27T10:00:00' },
    { id: 3, imageUrl: 'https://a.test/3.webp', thumbUrl: 'https://a.test/3.webp', caption: '', location: '', tag: '游戏截图', takenDate: '2026-11-26', pinned: false, width: 1200, height: 1600, createdAt: '2026-11-26T10:00:00' },
    { id: 4, imageUrl: 'https://a.test/4.webp', thumbUrl: 'https://a.test/4.webp', caption: '', location: '', tag: '  ', takenDate: null, pinned: false, width: null, height: null, createdAt: '2026-11-25T10:00:00' },
  ]
  assert.deepEqual(extractPhotoTags(photos), [
    { tag: '游戏截图', count: 2 },
    { tag: '日常', count: 1 },
  ])
  assert.equal(filterPhotosByTag(photos, '').length, 4)
  assert.deepEqual(filterPhotosByTag(photos, '游戏截图').map(p => p.id), [2, 3])
})

test('formatPhotoCalendar renders M/D and year from takenDate or createdAt fallback', () => {
  assert.deepEqual(formatPhotoCalendar('2026-04-09', '2026-11-28T10:00:00'), {
    monthDay: '4/9',
    year: '2026',
    fullDate: '2026-04-09',
  })
  assert.deepEqual(formatPhotoCalendar(null, '2026-11-28T10:00:00'), {
    monthDay: '11/28',
    year: '2026',
    fullDate: '2026-11-28',
  })
  assert.deepEqual(formatPhotoCalendar(null, null), {
    monthDay: '--/--',
    year: '',
    fullDate: '',
  })
})
