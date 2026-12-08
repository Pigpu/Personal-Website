import { test, afterEach } from 'node:test'
import assert from 'node:assert/strict'
import axios from 'axios'
import {
  clearQuoteCache,
  deleteInterestTag,
  getInterestTags,
  getRandomQuote,
  localizeInterestTag,
  reorderInterestTags,
  saveInterestTag,
  saveQuote,
  siteLanguage,
  songLink,
} from '../src/services/homepage.ts'
import {
  _resetListeningPlayerForTest,
  listeningPlayerState,
  seekListening,
  syncListeningTrack,
  toggleListeningPlay,
} from '../src/services/listeningPlayer.ts'

const originalGet = axios.get
const originalPost = axios.post
const originalPut = axios.put
const originalDelete = axios.delete
afterEach(() => {
  axios.get = originalGet
  axios.post = originalPost
  axios.put = originalPut
  axios.delete = originalDelete
  clearQuoteCache()
})

test('keeps one quote per language during navigation and refreshes after cache reset', async () => {
  let calls = 0
  axios.get = async (_url, { params }) => ({ status: 200, data: { id: ++calls, language: params.lang } })
  const first = await getRandomQuote('zh')
  assert.equal(await getRandomQuote('zh'), first)
  assert.equal(calls, 1)
  assert.equal((await getRandomQuote('en')).language, 'en')
  assert.equal(calls, 2)
  clearQuoteCache()
  assert.notEqual((await getRandomQuote('zh')).id, first.id)
})

test('an empty quote stays empty for this visit without repeated requests', async () => {
  let calls = 0
  axios.get = async () => { calls++; return { status: 204 } }
  assert.equal(await getRandomQuote('ja'), null)
  assert.equal(await getRandomQuote('ja'), null)
  assert.equal(calls, 1)
})

test('a failed quote request can be retried', async () => {
  let calls = 0
  axios.get = async () => {
    if (++calls === 1) throw new Error('unavailable')
    return { status: 200, data: { id: 1 } }
  }
  await assert.rejects(getRandomQuote('zh'))
  assert.equal((await getRandomQuote('zh')).id, 1)
})

test('editing a quote uses its update endpoint and invalidates cached selection', async () => {
  let reads = 0
  axios.get = async () => ({ status: 200, data: { id: ++reads } })
  const value = { id: 42, content: 'A quote', source: '', language: null, enabled: false }
  axios.put = async (url, body) => {
    assert.equal(url, '/api/home/admin/quotes/42')
    assert.equal('id' in body, false)
    assert.equal(body.enabled, false)
    return { data: value }
  }
  await getRandomQuote('zh')
  assert.equal(await saveQuote(value), value)
  await getRandomQuote('zh')
  assert.equal(reads, 2)
})

test('creating a quote uses the create endpoint', async () => {
  axios.post = async (url, body) => {
    assert.equal(url, '/api/home/admin/quotes')
    assert.equal(body.content, 'A new quote')
    return { data: { id: 43, ...body } }
  }
  assert.equal((await saveQuote({ content: 'A new quote', source: '', language: 'en', enabled: true })).id, 43)
})

test('song links accept safe HTTPS COS/CDN and uploaded audio URLs and reject unsafe values', () => {
  assert.equal(songLink('https://bucket-1250000000.cos.ap-shanghai.myqcloud.com/music/track.mp3'), 'https://bucket-1250000000.cos.ap-shanghai.myqcloud.com/music/track.mp3')
  assert.equal(songLink('https://bucket-1250000000.cos.ap-tokyo.myqcloud.com/audio/song.flac?sign=abc'), 'https://bucket-1250000000.cos.ap-tokyo.myqcloud.com/audio/song.flac?sign=abc')
  assert.equal(songLink('/uploads/media/bgm.mp3'), '/uploads/media/bgm.mp3')
  for (const value of [
    'javascript:alert(1)',
    'http://bucket.cos.ap-shanghai.myqcloud.com/music/track.mp3',
    'https://user@bucket.cos.ap-shanghai.myqcloud.com/music/track.mp3',
    'https://bucket.cos.ap-shanghai.myqcloud.com:9999/music/track.mp3',
    'https://bucket.cos.ap-shanghai.myqcloud.com/',
    '/uploads/../secret.mp3',
    '',
  ]) {
    assert.equal(songLink(value), null)
  }
})

test('unsupported site languages fall back to Chinese', () => {
  assert.equal(siteLanguage('en'), 'en')
  assert.equal(siteLanguage('ja'), 'ja')
  assert.equal(siteLanguage('unknown'), 'zh')
})

test('localizeInterestTag selects active language and gracefully falls back across languages', () => {
  const full = {
    labelZh: '音MAD',
    labelEn: 'OtoMAD',
    labelJa: '音MAD制作',
    descriptionZh: '中文介绍',
    descriptionEn: 'English copy',
    descriptionJa: '日本語の紹介',
  }
  assert.deepEqual(localizeInterestTag(full, 'zh'), { label: '音MAD', description: '中文介绍' })
  assert.deepEqual(localizeInterestTag(full, 'en'), { label: 'OtoMAD', description: 'English copy' })
  assert.deepEqual(localizeInterestTag(full, 'ja'), { label: '音MAD制作', description: '日本語の紹介' })

  const partial = {
    labelZh: '摄影',
    labelEn: '',
    labelJa: '  ',
    descriptionZh: '喜欢拍街景',
    descriptionEn: '',
    descriptionJa: '',
  }
  assert.deepEqual(localizeInterestTag(partial, 'en'), { label: '摄影', description: '喜欢拍街景' })
  assert.deepEqual(localizeInterestTag(partial, 'ja'), { label: '摄影', description: '喜欢拍街景' })
})

test('interest tag admin helpers call create, update, delete, list, and reorder endpoints', async () => {
  const sample = {
    id: 7,
    sortOrder: 0,
    labelZh: 'DTM',
    labelEn: 'DTM',
    labelJa: 'DTM',
    descriptionZh: '编曲',
    descriptionEn: 'Music production',
    descriptionJa: '作曲',
  }
  axios.get = async (url) => {
    assert.equal(url, '/api/home/admin/interest-tags')
    return { data: [sample] }
  }
  assert.deepEqual(await getInterestTags(), [sample])

  axios.post = async (url, body) => {
    assert.equal(url, '/api/home/admin/interest-tags')
    assert.equal('id' in body, false)
    return { data: sample }
  }
  const { id: _id, sortOrder: _sortOrder, ...draft } = sample
  assert.deepEqual(await saveInterestTag(draft), sample)

  axios.put = async (url, body) => {
    if (url === '/api/home/admin/interest-tags/7') {
      assert.equal('id' in body, false)
      return { data: sample }
    }
    assert.equal(url, '/api/home/admin/interest-tags/reorder')
    assert.deepEqual(body, { ids: [7, 8] })
    return { data: [sample] }
  }
  assert.deepEqual(await saveInterestTag({ id: 7, ...draft }), sample)
  assert.deepEqual(await reorderInterestTags([7, 8]), [sample])

  let deletedUrl = ''
  axios.delete = async (url) => { deletedUrl = url }
  await deleteInterestTag(7)
  assert.equal(deletedUrl, '/api/home/admin/interest-tags/7')
})

test('global listening player keeps playback on same track, pauses when another media plays, and resumes from paused position', async () => {
  const originalAudio = globalThis.Audio
  const originalDocument = globalThis.document
  const originalMediaElement = globalThis.HTMLMediaElement

  class FakeMediaElement {
    listeners = new Map()
    paused = true
    currentTime = 0
    duration = 225
    volume = 0.7
    muted = false
    src = ''
    preload = ''
    addEventListener(type, fn) {
      if (!this.listeners.has(type)) this.listeners.set(type, [])
      this.listeners.get(type).push(fn)
    }
    emit(type) {
      for (const fn of this.listeners.get(type) ?? []) fn({ target: this })
    }
    getAttribute(name) { return name === 'src' ? (this.src || null) : null }
    removeAttribute(name) { if (name === 'src') this.src = '' }
    load() {}
    async play() { this.paused = false; this.emit('play') }
    pause() { if (!this.paused) { this.paused = true; this.emit('pause') } }
  }

  let docPlayHandler = null
  const created = []
  globalThis.HTMLMediaElement = FakeMediaElement
  globalThis.Audio = class extends FakeMediaElement {
    constructor() { super(); created.push(this) }
  }
  globalThis.document = {
    addEventListener(type, fn, capture) {
      if (type === 'play' && capture === true) docPlayHandler = fn
    },
  }

  try {
    _resetListeningPlayerForTest()
    const trackUrl = 'https://bucket-1250000000.cos.ap-shanghai.myqcloud.com/music/salamandra.mp3'
    syncListeningTrack(trackUrl)
    const bgm = created[0]
    bgm.emit('loadedmetadata')
    await toggleListeningPlay()
    assert.equal(listeningPlayerState.isPlaying, true)

    seekListening(69)
    assert.equal(listeningPlayerState.currentTime, 69)

    // Returning to Home with the same track URL keeps playback alive at 69s
    syncListeningTrack(trackUrl)
    assert.equal(listeningPlayerState.isPlaying, true)
    assert.equal(listeningPlayerState.currentTime, 69)

    // Another <video>/<audio> playing on Works or Exclusive Audio pauses BGM at 69s
    const workVideo = new FakeMediaElement()
    assert.ok(docPlayHandler)
    docPlayHandler({ target: workVideo })
    assert.equal(listeningPlayerState.isPlaying, false)
    assert.equal(bgm.paused, true)
    assert.equal(bgm.currentTime, 69)
    assert.equal(listeningPlayerState.currentTime, 69)

    // Returning to Home does not auto-resume; clicking Play resumes from 69s
    syncListeningTrack(trackUrl)
    assert.equal(listeningPlayerState.isPlaying, false)
    await toggleListeningPlay()
    assert.equal(listeningPlayerState.isPlaying, true)
    assert.equal(bgm.currentTime, 69)

    // Admin switching to a different song resets playback to 0
    syncListeningTrack('https://bucket-1250000000.cos.ap-shanghai.myqcloud.com/music/next.mp3')
    assert.equal(listeningPlayerState.isPlaying, false)
    assert.equal(listeningPlayerState.currentTime, 0)
  } finally {
    _resetListeningPlayerForTest()
    globalThis.Audio = originalAudio
    globalThis.document = originalDocument
    globalThis.HTMLMediaElement = originalMediaElement
  }
})
