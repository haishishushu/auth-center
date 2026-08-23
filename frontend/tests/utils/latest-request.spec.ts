import { describe, expect, it } from 'vitest'
import { createLatestRequestGuard } from '../../src/utils/latest-request'

describe('createLatestRequestGuard', () => {
  it('只允许最后发起的请求提交状态', () => {
    const guard = createLatestRequestGuard()
    const oldRequest = guard.begin()
    const latestRequest = guard.begin()

    expect(guard.isCurrent(oldRequest)).toBe(false)
    expect(guard.isCurrent(latestRequest)).toBe(true)

    guard.invalidate()
    expect(guard.isCurrent(latestRequest)).toBe(false)
  })
})
