export const AVATAR_ACCEPT = [
  '.jpg',
  '.jpeg',
  '.png',
  '.webp',
  'image/jpeg',
  'image/jpg',
  'image/pjpeg',
  'image/png',
  'image/webp',
].join(',')

export const AVATAR_MAX_BYTES = 10 * 1024 * 1024
export const AVATAR_FORMAT_LABEL = 'JPG/JPEG、PNG、WebP'

const canonicalMimeTypes: Record<string, string> = {
  'image/jpeg': 'image/jpeg',
  'image/jpg': 'image/jpeg',
  'image/pjpeg': 'image/jpeg',
  'image/png': 'image/png',
  'image/webp': 'image/webp',
}

const extensionMimeTypes: Record<string, string> = {
  jpg: 'image/jpeg',
  jpeg: 'image/jpeg',
  png: 'image/png',
  webp: 'image/webp',
}

/** 兼容浏览器对 JPG 返回 image/jpg、image/pjpeg 或空 MIME 的差异。 */
export function canonicalAvatarMimeType(file: File): string | null {
  const reportedType = file.type.trim().toLowerCase()
  if (reportedType) return canonicalMimeTypes[reportedType] ?? null

  const extension = file.name.split('.').pop()?.toLowerCase() ?? ''
  return extensionMimeTypes[extension] ?? null
}

/** 将兼容 MIME 统一为标准 Data URL；真实文件签名仍由后端校验。 */
export function normalizeAvatarDataUrl(file: File, dataUrl: string): string {
  const mimeType = canonicalAvatarMimeType(file)
  const separatorIndex = dataUrl.indexOf(',')
  const header = separatorIndex < 0 ? '' : dataUrl.slice(0, separatorIndex).toLowerCase()
  if (!mimeType || !header.endsWith(';base64')) throw new Error('读取头像失败')
  return `data:${mimeType};base64,${dataUrl.slice(separatorIndex + 1)}`
}

export function readAvatarAsDataUrl(file: File): Promise<string> {
  return new Promise((resolve, reject) => {
    const reader = new FileReader()
    reader.onload = () => typeof reader.result === 'string'
      ? resolve(normalizeAvatarDataUrl(file, reader.result))
      : reject(new Error('读取头像失败'))
    reader.onerror = () => reject(new Error('读取头像失败'))
    reader.readAsDataURL(file)
  })
}
