import { reactive } from 'vue'

const STORAGE_KEY = 'icp_last_result_id'

/**
 * ICP 链路共享状态（reactive 单例，参照 store/auth.js 风格）。
 *
 * lastResultId 用于「ICP 报告」页面：左侧菜单入口是干净的 /icp-report（不带
 * resultId query），从历史模块点菜单回来时 route.query.resultId 为空。这里把
 * 最近一次生成 / 查看的报告 id 持久化到 localStorage，使得从菜单进入也能
 * 凭 lastResultId 重新从后端拉取报告，切换模块不再丢失。
 */
export const icpState = reactive({
  lastResultId: localStorage.getItem(STORAGE_KEY) || ''
})

/** 记录最近一次 resultId，并持久化到 localStorage。 */
export function setLastResultId(id) {
  const value = id == null ? '' : String(id)
  icpState.lastResultId = value
  if (value) {
    localStorage.setItem(STORAGE_KEY, value)
  } else {
    localStorage.removeItem(STORAGE_KEY)
  }
}
