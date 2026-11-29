import { test } from 'node:test'
import assert from 'node:assert/strict'
import {
  canSubmitGuestbookMessage,
  countMessageChars,
  floorNumberForIndex,
  hasCheckedInToday,
  localCalendarDayKey,
} from '../src/services/guestbook.ts'

test('daily check-in tracking matches same local calendar day and resets next day', () => {
  const today = new Date(2026, 10, 29, 16, 30, 0)
  const tomorrow = new Date(2026, 10, 30, 0, 5, 0)
  const key = localCalendarDayKey(today)
  assert.equal(key, '2026-11-29')
  assert.equal(hasCheckedInToday(key, today), true)
  assert.equal(hasCheckedInToday(key, tomorrow), false)
  assert.equal(hasCheckedInToday(null, today), false)
})

test('guestbook message validation enforces non-empty content and 100-character limit', () => {
  assert.equal(canSubmitGuestbookMessage(''), false)
  assert.equal(canSubmitGuestbookMessage('   \n\t  '), false)
  assert.equal(canSubmitGuestbookMessage('到此一游！'), true)

  const exact100 = '枫'.repeat(100)
  const exact100Emoji = '✨'.repeat(100)
  const over101 = '枫'.repeat(101)
  assert.equal(countMessageChars(exact100), 100)
  assert.equal(countMessageChars(exact100Emoji), 100)
  assert.equal(canSubmitGuestbookMessage(exact100), true)
  assert.equal(canSubmitGuestbookMessage(exact100Emoji), true)
  assert.equal(canSubmitGuestbookMessage(over101), false)
})

test('floorNumberForIndex assigns descending floor numbers for newest-first order', () => {
  assert.equal(floorNumberForIndex(12, 0), 12)
  assert.equal(floorNumberForIndex(12, 11), 1)
  assert.equal(floorNumberForIndex(1, 0), 1)
})
