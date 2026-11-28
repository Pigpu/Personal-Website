import axios from 'axios'
import type { LifePhoto } from '../utils/lifePhotos'

export interface PhotoStorageStatus {
  cosConfigured: boolean
  bucket: string
  region: string
}

export interface PreparedPhotoUpload {
  fullFile: File
  thumbFile: File | null
  width: number | null
  height: number | null
}

export interface UploadPhotoMetadata {
  caption: string
  location: string
  tag: string
  takenDate: string
  pinned: boolean
}

export interface CreatePhotoLinkPayload extends UploadPhotoMetadata {
  imageUrl: string
  thumbUrl?: string
  width?: number | null
  height?: number | null
}

export async function getLifePhotos(): Promise<LifePhoto[]> {
  return (await axios.get<LifePhoto[]>('/api/life-photos')).data
}

export async function getPhotoStorageStatus(): Promise<PhotoStorageStatus> {
  return (await axios.get<PhotoStorageStatus>('/api/life-photos/admin/status')).data
}

export async function uploadLifePhoto(
  prepared: PreparedPhotoUpload,
  meta: UploadPhotoMetadata,
): Promise<LifePhoto> {
  const form = new FormData()
  form.append('image', prepared.fullFile)
  if (prepared.thumbFile) form.append('thumb', prepared.thumbFile)
  form.append('caption', meta.caption)
  form.append('location', meta.location)
  form.append('tag', meta.tag)
  if (meta.takenDate) form.append('takenDate', meta.takenDate)
  form.append('pinned', String(meta.pinned))
  if (prepared.width) form.append('width', String(prepared.width))
  if (prepared.height) form.append('height', String(prepared.height))
  return (await axios.post<LifePhoto>('/api/life-photos/admin/upload', form, {
    headers: { 'Content-Type': 'multipart/form-data' },
  })).data
}

export async function createLifePhotoFromLink(payload: CreatePhotoLinkPayload): Promise<LifePhoto> {
  return (await axios.post<LifePhoto>('/api/life-photos/admin/link', payload)).data
}

export async function updateLifePhoto(id: number, meta: UploadPhotoMetadata): Promise<LifePhoto> {
  return (await axios.put<LifePhoto>(`/api/life-photos/admin/${id}`, meta)).data
}

export async function deleteLifePhoto(id: number): Promise<void> {
  await axios.delete(`/api/life-photos/admin/${id}`)
}

function loadImageBitmap(file: File): Promise<HTMLImageElement> {
  return new Promise((resolve, reject) => {
    const url = URL.createObjectURL(file)
    const img = new Image()
    img.onload = () => {
      URL.revokeObjectURL(url)
      resolve(img)
    }
    img.onerror = () => {
      URL.revokeObjectURL(url)
      reject(new Error('Image decode failed'))
    }
    img.src = url
  })
}

function canvasToWebpBlob(
  img: HTMLImageElement,
  maxSide: number,
  quality: number,
): Promise<{ blob: Blob; width: number; height: number } | null> {
  const srcW = img.naturalWidth
  const srcH = img.naturalHeight
  if (!srcW || !srcH) return Promise.resolve(null)
  const scale = Math.min(1, maxSide / Math.max(srcW, srcH))
  const width = Math.max(1, Math.round(srcW * scale))
  const height = Math.max(1, Math.round(srcH * scale))
  const canvas = document.createElement('canvas')
  canvas.width = width
  canvas.height = height
  const ctx = canvas.getContext('2d')
  if (!ctx) return Promise.resolve(null)
  ctx.imageSmoothingEnabled = true
  ctx.imageSmoothingQuality = 'high'
  ctx.drawImage(img, 0, 0, width, height)
  return new Promise(resolve => {
    canvas.toBlob(
      blob => resolve(blob ? { blob, width, height } : null),
      'image/webp',
      quality,
    )
  })
}

/**
 * Generates an HD WebP (max 2048px) and lightweight thumbnail WebP (max 720px) in browser
 * before uploading to Tencent COS. Preserves animated GIFs untouched.
 */
export async function preparePhotoForUpload(file: File): Promise<PreparedPhotoUpload> {
  if (file.type === 'image/gif') {
    try {
      const img = await loadImageBitmap(file)
      return { fullFile: file, thumbFile: null, width: img.naturalWidth || null, height: img.naturalHeight || null }
    } catch {
      return { fullFile: file, thumbFile: null, width: null, height: null }
    }
  }
  try {
    const img = await loadImageBitmap(file)
    const baseName = file.name.replace(/\.[^.]+$/, '') || 'photo'
    const fullResult = await canvasToWebpBlob(img, 2048, 0.88)
    const thumbResult = await canvasToWebpBlob(img, 720, 0.82)
    const fullFile = fullResult
      ? new File([fullResult.blob], `${baseName}.webp`, { type: 'image/webp' })
      : file
    const thumbFile = thumbResult
      ? new File([thumbResult.blob], `${baseName}-thumb.webp`, { type: 'image/webp' })
      : null
    return {
      fullFile,
      thumbFile,
      width: fullResult?.width ?? (img.naturalWidth || null),
      height: fullResult?.height ?? (img.naturalHeight || null),
    }
  } catch {
    return { fullFile: file, thumbFile: null, width: null, height: null }
  }
}
