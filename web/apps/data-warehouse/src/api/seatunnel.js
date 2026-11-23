// @AI-GEN:2026-11-23 [NEW] by [Codex] vue_developer - SeaTunnel 作业 API：列表 GET（pageNum/pageSize/keyword/status），停止/重启/详情 POST body { jobId }（ADV-110 61:2）
import request from '@web/shared/src/request'

export function getSeatunnelJobs(params, config = {}) {
  return request({ url: '/warehouse/seatunnel/jobs', method: 'get', params, ...config })
}

export function getSeatunnelJobDetail(jobId) {
  return request({ url: '/warehouse/seatunnel/jobs/detail', method: 'post', data: { jobId } })
}

export function stopSeatunnelJob(jobId) {
  return request({ url: '/warehouse/seatunnel/jobs/stop', method: 'post', data: { jobId } })
}

export function restartSeatunnelJob(jobId) {
  return request({ url: '/warehouse/seatunnel/jobs/restart', method: 'post', data: { jobId } })
}
