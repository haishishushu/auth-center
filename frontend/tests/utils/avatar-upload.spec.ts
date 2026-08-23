import { describe, expect, it } from 'vitest'
import {
  canonicalAvatarMimeType,
  normalizeAvatarDataUrl,
} from '../../src/utils/avatar-upload'

describe('avatar upload', () => {
  it('accepts jpg MIME aliases and normalizes them to image/jpeg', () => {
    const file = new File([new Uint8Array([0xff, 0xd8, 0xff])], 'avatar.jpg', {
      type: 'image/jpg',
    })

    expect(canonicalAvatarMimeType(file)).toBe('image/jpeg')
    expect(normalizeAvatarDataUrl(file, 'data:image/jpg;base64,/9j/'))
      .toBe('data:image/jpeg;base64,/9j/')
  })

  it('accepts jpg by extension when the browser omits MIME', () => {
    const file = new File([new Uint8Array([0xff, 0xd8, 0xff])], 'AVATAR.JPG')

    expect(canonicalAvatarMimeType(file)).toBe('image/jpeg')
    expect(normalizeAvatarDataUrl(file, 'data:;base64,/9j/'))
      .toBe('data:image/jpeg;base64,/9j/')
  })

  it('rejects an explicitly unsupported MIME even with a jpg extension', () => {
    const file = new File(['not-an-image'], 'avatar.jpg', { type: 'application/pdf' })

    expect(canonicalAvatarMimeType(file)).toBeNull()
  })
})
