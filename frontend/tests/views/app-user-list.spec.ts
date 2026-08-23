import { flushPromises, shallowMount } from '@vue/test-utils'
import { beforeEach, describe, expect, it, vi } from 'vitest'

import AppUserListView from '../../src/views/apps/AppUserListView.vue'

const api = vi.hoisted(() => ({
  createApplicationUser: vi.fn(),
  deleteApplicationUser: vi.fn(),
  getUserDetail: vi.fn(),
  listApplicationUserRoles: vi.fn(),
  listApplicationUsers: vi.fn(),
  listRoles: vi.fn(),
  setApplicationUserRoles: vi.fn(),
  updateApplicationUser: vi.fn(),
}))

vi.mock('../../src/api/admin', () => api)
vi.mock('vue-router', () => ({
  useRoute: () => ({ params: { appId: 'app-order' } }),
}))

const listedUser = {
  id: 'user-1',
  appId: 'app-order',
  appName: '订单服务',
  username: 'order.user',
  displayName: '订单用户',
  avatarBase64: '',
  email: 'or***@example.com',
  gender: 0 as const,
  status: 'ENABLED' as const,
  createdAt: '2026-08-22 10:00:00',
  updatedAt: '2026-08-22 10:00:00',
  roleIds: [],
}

describe('AppUserListView', () => {
  beforeEach(() => {
    vi.clearAllMocks()
    api.listApplicationUsers.mockResolvedValue({ records: [listedUser], total: 1, page: 1, size: 10 })
    api.getUserDetail.mockResolvedValue({
      ...listedUser,
      avatarBase64: 'data:image/jpeg;base64,real-avatar',
      email: 'order.user@example.com',
    })
  })

  it('用详情接口中的真实头像补全当前页表格记录', async () => {
    const wrapper = shallowMount(AppUserListView, {
      global: {
        stubs: {
          AppContextHeader: true,
          StatusTag: true,
          'el-table-column': { template: '<div />' },
        },
      },
    })

    await flushPromises()

    expect(api.getUserDetail).toHaveBeenCalledWith('app-order', 'user-1')
    expect((wrapper.vm as unknown as { records: typeof listedUser[] }).records[0].avatarBase64)
      .toBe('data:image/jpeg;base64,real-avatar')
  })
})
