<script setup>
import { computed, onMounted, ref } from 'vue'
import { AlertTriangle, CheckCircle2, ClipboardCheck, XCircle } from 'lucide-vue-next'
import { getResults, reviewResult } from '../api'
import { hasRole } from '../store/auth'

const results = ref([])
const selectedResultId = ref('')
const busy = ref(false)
const notice = ref('')
const error = ref('')
const comment = ref('')

const canReview = hasRole('REVIEWER', 'ADMIN')
const selectedResult = computed(() => results.value.find((r) => r.id === Number(selectedResultId.value)) || null)
const resultRows = computed(() => selectedResult.value?.result?.rows || [])

onMounted(loadAll)

async function loadAll() {
  results.value = await getResults()
  if (!selectedResultId.value && results.value[0]) selectedResultId.value = results.value[0].id
}

async function submitReview(decision) {
  if (!selectedResultId.value) {
    error.value = '请选择结果'
    return
  }
  busy.value = true
  error.value = ''
  notice.value = ''
  try {
    await reviewResult(selectedResultId.value, {
      decision,
      comment: comment.value || (decision === 'approved' ? '复核通过' : '复核退回')
    })
    notice.value = decision === 'approved' ? '结果已通过复核' : '结果已退回'
    comment.value = ''
    await loadAll()
  } catch (err) {
    error.value = err.message || '复核失败'
  } finally {
    busy.value = false
  }
}
</script>

<template>
  <section v-if="notice || error" class="message-row">
    <div v-if="notice" class="message success"><CheckCircle2 :size="18" />{{ notice }}</div>
    <div v-if="error" class="message danger"><AlertTriangle :size="18" />{{ error }}</div>
  </section>

  <div class="main-grid">
    <section class="panel">
      <div class="panel-title">
        <span class="icon-chip"><ClipboardCheck :size="18" /></span>
        <h2>待复核结果</h2>
      </div>
      <label>
        <span>选择结果</span>
        <select v-model="selectedResultId" @change="notice = ''; error = ''">
          <option value="">未选择</option>
          <option v-for="result in results" :key="result.id" :value="result.id">
            #{{ result.id }} · {{ result.status }} · task {{ result.taskId }}
          </option>
        </select>
      </label>
      <div class="meta">
        <div><span>状态</span><strong>{{ selectedResult?.status }}</strong></div>
        <div><span>创建人</span><strong>{{ selectedResult?.createdBy }}</strong></div>
      </div>
      <label v-if="canReview">
        <span>复核意见</span>
        <input v-model="comment" placeholder="可选" />
      </label>
      <div class="panel-actions">
        <button v-if="canReview" type="button" class="success-button" :disabled="busy" @click="submitReview('approved')">
          <CheckCircle2 :size="18" />通过
        </button>
        <button v-if="canReview" type="button" class="danger-button" :disabled="busy" @click="submitReview('rejected')">
          <XCircle :size="18" />退回
        </button>
        <span v-if="!canReview" class="forbidden">当前角色无复核权限</span>
      </div>
    </section>

    <section class="panel wide">
      <div class="panel-title"><h2>结果明细</h2></div>
      <div class="table-shell">
        <table>
          <thead>
            <tr><th>样品</th><th>校正吸光度</th><th>浓度</th><th>单位</th><th>异常</th></tr>
          </thead>
          <tbody>
            <tr v-for="row in resultRows" :key="row.sample_code">
              <td>{{ row.sample_code }}</td>
              <td>{{ row.corrected_absorbance }}</td>
              <td>{{ row.concentration }}</td>
              <td>{{ row.unit }}</td>
              <td>
                <span :class="row.abnormal ? 'badge danger' : 'badge ok'">{{ row.abnormal ? '是' : '否' }}</span>
              </td>
            </tr>
            <tr v-if="!resultRows.length"><td colspan="5" class="empty">暂无处理结果</td></tr>
          </tbody>
        </table>
      </div>
    </section>
  </div>
</template>
