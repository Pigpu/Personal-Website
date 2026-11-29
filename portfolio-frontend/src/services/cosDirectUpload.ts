import axios from 'axios'

export type CosUploadScope = 'listening' | 'cover' | 'media' | 'attachment' | 'premium' | 'article'

export interface CosPresignResponse {
  directUpload: boolean
  uploadUrl: string
  authorization: string
  key: string
  publicUrl: string
  contentType: string
  cacheControl: string
}

export interface DirectUploadResult {
  key: string
  url: string
}

export function putFileToCos(
  presign: CosPresignResponse,
  file: File,
  onProgress?: (percent: number) => void,
): Promise<void> {
  return new Promise((resolve, reject) => {
    const xhr = new XMLHttpRequest()
    xhr.open('PUT', presign.uploadUrl, true)
    xhr.setRequestHeader('Authorization', presign.authorization)
    if (presign.contentType) {
      xhr.setRequestHeader('Content-Type', presign.contentType)
    }
    if (presign.cacheControl) {
      xhr.setRequestHeader('Cache-Control', presign.cacheControl)
    }

    xhr.upload.onprogress = event => {
      if (onProgress && event.lengthComputable && event.total > 0) {
        onProgress(Math.min(99, Math.round((event.loaded * 100) / event.total)))
      }
    }

    xhr.onload = () => {
      if (xhr.status >= 200 && xhr.status < 300) {
        onProgress?.(100)
        resolve()
      } else {
        reject(new Error(`COS direct upload failed (HTTP ${xhr.status})`))
      }
    }

    xhr.onerror = () => {
      reject(new Error('COS direct upload network or CORS error'))
    }

    xhr.onabort = () => {
      reject(new Error('COS direct upload aborted'))
    }

    xhr.send(file)
  })
}

/**
 * Requests a short-lived admin PUT signature from the backend and uploads the file
 * directly from the browser to Tencent COS (bypassing Nginx/Cloudflare timeouts and server bandwidth).
 * Returns null only when COS direct upload is not configured (or in non-browser tests) so callers can fall back.
 */
export async function tryDirectCosUpload(
  scope: CosUploadScope,
  file: File,
  onProgress?: (percent: number) => void,
): Promise<DirectUploadResult | null> {
  if (typeof XMLHttpRequest === 'undefined') return null
  const presign = (await axios.post<CosPresignResponse>('/api/upload/cos-presign', {
    scope,
    filename: file.name,
    contentType: file.type || '',
  })).data

  if (!presign?.directUpload || !presign.uploadUrl || !presign.authorization || !presign.publicUrl) {
    return null
  }

  await putFileToCos(presign, file, onProgress)
  return { key: presign.key, url: presign.publicUrl }
}
