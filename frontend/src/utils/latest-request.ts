/** 为异步加载生成递增票据，只允许最后发起的请求提交界面状态。 */
export function createLatestRequestGuard() {
  let current = 0
  return {
    begin: () => ++current,
    isCurrent: (ticket: number) => ticket === current,
    invalidate: () => { current += 1 },
  }
}
