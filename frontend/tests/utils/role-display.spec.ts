import { describe, expect, it } from 'vitest'
import { roleDisplayName } from '../../src/utils/role-display'

describe('roleDisplayName', () => {
  it('displays the reserved super administrator role in Chinese', () => {
    expect(roleDisplayName('SYSTEM_SUPER_ADMIN')).toBe('系统超级管理员')
  })

  it('keeps unknown role codes visible', () => {
    expect(roleDisplayName('ORDER_ADMIN')).toBe('ORDER_ADMIN')
  })
})
