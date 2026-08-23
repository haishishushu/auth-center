import { describe, expect, it } from 'vitest'
import { businessErrorMessages, resolveApiErrorContext, resolveTransportErrorMessage } from '../../src/utils/api-error'

describe('API 错误提示', () => {
  it('优先展示后端返回的具体中文业务详情', () => {
    expect(resolveApiErrorContext({
      code: 40301,
      message: 'error',
      data: { detail: '当前应用已停用，请联系管理员', traceId: 'trace-1' },
    })).toEqual({ message: '当前应用已停用，请联系管理员', traceId: 'trace-1' })
  })

  it('缺少业务详情时按错误码返回中文兜底提示', () => {
    expect(resolveApiErrorContext({ code: 40003, message: 'error', data: null }).message)
      .toBe('验证码错误或已过期，请点击图片刷新后重试')
  })

  it('全部后端业务错误码都有中文提示，不会向用户展示数字码', () => {
    expect(Object.keys(businessErrorMessages).map(Number).sort((left, right) => left - right)).toEqual([
      40001, 40002, 40003, 40004,
      40101, 40102,
      40301, 40302,
      40401,
      40901, 40902,
      42901,
      50000,
    ])
    expect(resolveApiErrorContext({
      code: 40101,
      message: 'error',
      data: { detail: '凭证无效或缺失' },
    }).message).toBe('登录状态已失效，请重新登录')
  })

  it('登录失败明确提示账号或密码不正确，不泄漏账号是否存在', () => {
    expect(resolveApiErrorContext({
      code: 40101,
      message: 'error',
      data: { detail: '账号或密码不正确' },
    }, {
      method: 'post',
      url: '/bff/session/login',
    }).message).toBe('账号或密码不正确')
  })

  it('将 API Key 更新的通用状态冲突翻译为具体业务原因', () => {
    expect(resolveApiErrorContext({
      code: 40901,
      message: 'error',
      data: { detail: '资源状态冲突' },
    }, {
      method: 'post',
      url: '/admin/apps/2/api-keys/key-1/regenerate',
    }).message).toBe('该 API Key 已被删除或已被其他管理员更新，请刷新列表后重试')
  })

  it('网络异常返回中文提示', () => {
    expect(resolveTransportErrorMessage()).toBe('网络连接失败，请确认服务已启动')
  })
})
