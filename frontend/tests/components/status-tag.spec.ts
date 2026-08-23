import { mount } from '@vue/test-utils'
import ElementPlus from 'element-plus'
import { describe, expect, it } from 'vitest'
import StatusTag from '../../src/components/StatusTag.vue'

describe('StatusTag', () => {
  it('renders accessible Chinese status text', () => {
    const wrapper = mount(StatusTag, { props: { status: 'ENABLED' }, global: { plugins: [ElementPlus] } })
    expect(wrapper.text()).toContain('启用')
    expect(wrapper.find('.el-tag--success').exists()).toBe(true)
  })
})
