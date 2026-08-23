import { notify } from './notify'

/**
 * 统一的剪贴板复制：成功与失败都给出提示，兼容剪贴板 API 不可用的环境。
 * @param text 需要复制到剪贴板的文本
 * @param successMsg 复制成功的提示文案
 * @returns 是否复制成功
 */
export async function copyText(text: string, successMsg = '已复制') {
  try {
    if (!navigator.clipboard) throw new Error('clipboard unavailable')
    await navigator.clipboard.writeText(text)
    notify.success(successMsg)
    return true
  } catch {
    notify.error('复制失败，请手动复制')
    return false
  }
}
