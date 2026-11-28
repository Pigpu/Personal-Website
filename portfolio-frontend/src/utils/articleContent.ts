import { marked } from 'marked'
import DOMPurify from 'dompurify'

export interface ArticleTocItem {
  id: string
  text: string
  level: number
}

const BLOCK_HTML_RE = /^\s*<(?:p|h[1-6]|ul|ol|li|blockquote|pre|figure|div|hr|table|img)\b/i

export function isLikelyRichHtml(raw: string | null | undefined): boolean {
  const trimmed = (raw || '').trim()
  if (!trimmed) return false
  return BLOCK_HTML_RE.test(trimmed) || /<\/(?:p|h[1-6]|ul|ol|blockquote|pre|div)>/i.test(trimmed)
}

const ALLOWED_TAGS = [
  'p', 'br', 'h1', 'h2', 'h3', 'h4', 'h5', 'h6',
  'strong', 'b', 'em', 'i', 'u', 's', 'del', 'mark', 'code', 'pre',
  'blockquote', 'ul', 'ol', 'li', 'hr',
  'a', 'img', 'figure', 'figcaption',
  'table', 'thead', 'tbody', 'tr', 'th', 'td', 'span', 'div',
]

const ALLOWED_ATTR = [
  'href', 'target', 'rel', 'src', 'alt', 'title', 'width', 'height',
  'class', 'id', 'style', 'loading', 'decoding', 'colspan', 'rowspan', 'data-align',
]

function sanitizeHtml(dirty: string): string {
  const clean = DOMPurify.sanitize(dirty, {
    ALLOWED_TAGS,
    ALLOWED_ATTR,
    ALLOWED_URI_REGEXP: /^(?:(?:https?|mailto):|\/uploads\/|#)/i,
  })
  return clean
}

/**
 * Converts either legacy Markdown or Tiptap rich HTML into sanitized HTML
 * suitable for both the Tiptap editor and the magazine reader.
 */
export function normalizeArticleHtml(raw: string | null | undefined): string {
  const source = (raw || '').trim()
  if (!source) return ''
  const html = isLikelyRichHtml(source)
    ? source
    : (marked.parse(source, { async: false, gfm: true, breaks: true }) as string)
  return sanitizeHtml(html)
}

/**
 * Produces sanitized HTML with heading anchors, lazy images, safe external links,
 * and an extracted Table of Contents list for the reading view.
 */
export function renderArticleForReader(raw: string | null | undefined): { html: string; toc: ArticleTocItem[] } {
  const clean = normalizeArticleHtml(raw)
  if (!clean || typeof DOMParser === 'undefined') {
    return { html: clean, toc: [] }
  }
  const doc = new DOMParser().parseFromString(clean, 'text/html')
  const toc: ArticleTocItem[] = []
  let headingIdx = 0

  doc.body.querySelectorAll('h1, h2, h3').forEach(el => {
    const text = (el.textContent || '').trim()
    if (!text) return
    const id = `sec-${++headingIdx}`
    el.setAttribute('id', id)
    toc.push({ id, text, level: Number(el.tagName.slice(1)) })
  })

  doc.body.querySelectorAll('img').forEach(img => {
    img.setAttribute('loading', 'lazy')
    img.setAttribute('decoding', 'async')
    img.classList.add('reader-img')
  })

  doc.body.querySelectorAll('a[href]').forEach(link => {
    const href = link.getAttribute('href') || ''
    if (/^https?:/i.test(href)) {
      link.setAttribute('target', '_blank')
      link.setAttribute('rel', 'noopener noreferrer')
    }
  })

  // Restrict inline style strictly to safe image widths or text-align so pasted styles never break theme contrast.
  doc.body.querySelectorAll('[style]').forEach(el => {
    if (el.tagName === 'IMG') {
      const width = (el as HTMLElement).style.width?.trim()
      if (width && /^\d+(?:\.\d+)?(?:%|px)$/.test(width)) {
        el.setAttribute('style', `width: ${width};`)
      } else {
        el.removeAttribute('style')
      }
      return
    }
    const align = (el as HTMLElement).style.textAlign
    if (align && ['left', 'center', 'right', 'justify'].includes(align)) {
      el.setAttribute('style', `text-align: ${align}`)
    } else {
      el.removeAttribute('style')
    }
  })

  return { html: doc.body.innerHTML, toc }
}
