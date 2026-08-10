<script setup>
import { onMounted, ref } from 'vue'
import { AlertTriangle, CheckCircle2, Database, FlaskConical, Users, Waves } from 'lucide-vue-next'
import { displayRole } from '../store/auth'
import { getInstruments, getSamples, getUsers, uploadLiquidStd } from '../api'

const instruments = ref([])
const samples = ref([])
const users = ref([])
const tab = ref('instruments')

const siPdf = ref(null)
const srPdf = ref(null)
const liquidBusy = ref(false)
const liquidNotice = ref('')
const liquidError = ref('')
const liquidResult = ref(null)

onMounted(loadAll)

async function loadAll() {
  instruments.value = await getInstruments()
  samples.value = await getSamples()
  users.value = await getUsers()
}

function onSiPdfChange(e) {
  siPdf.value = e.target.files?.[0] || null
}
function onSrPdfChange(e) {
  srPdf.value = e.target.files?.[0] || null
}

async function submitLiquidStd() {
  const files = [siPdf.value, srPdf.value].filter(Boolean)
  if (!files.length) {
    liquidError.value = '请选择至少一个液相标准差 PDF'
    return
  }
  liquidBusy.value = true
  liquidNotice.value = ''
  liquidError.value = ''
  try {
    liquidResult.value = await uploadLiquidStd({ files })
    liquidNotice.value = liquidResult.value.source === 'PDF'
      ? 'PDF 已解析，检出限按 k×SD 推导'
      : 'PDF 未解析到有效数字，已回退模板默认检出限'
  } catch (err) {
    liquidError.value = err.message || '解析失败'
  } finally {
    liquidBusy.value = false
  }
}
</script>

<template>
  <div class="main-grid">
    <section class="panel wide">
      <div class="tabs">
        <button :class="{ active: tab === 'instruments' }" @click="tab = 'instruments'">
          <FlaskConical :size="16" />仪器
        </button>
        <button :class="{ active: tab === 'samples' }" @click="tab = 'samples'">
          <Database :size="16" />样品
        </button>
        <button :class="{ active: tab === 'users' }" @click="tab = 'users'">
          <Users :size="16" />用户
        </button>
        <button :class="{ active: tab === 'liquidStd' }" @click="tab = 'liquidStd'">
          <Waves :size="16" />液相标准差
        </button>
      </div>

      <div v-if="tab === 'instruments'" class="table-shell">
        <table>
          <thead><tr><th>代码</th><th>名称</th><th>类型</th><th>解析器</th><th>状态</th></tr></thead>
          <tbody>
            <tr v-for="item in instruments" :key="item.id">
              <td>{{ item.code }}</td><td>{{ item.name }}</td><td>{{ item.instrumentType }}</td>
              <td>{{ item.parserKey }}</td><td>{{ item.status }}</td>
            </tr>
          </tbody>
        </table>
      </div>

      <div v-if="tab === 'samples'" class="table-shell">
        <table>
          <thead><tr><th>样品代码</th><th>名称</th><th>说明</th></tr></thead>
          <tbody>
            <tr v-for="item in samples" :key="item.id">
              <td>{{ item.sampleCode }}</td><td>{{ item.name }}</td><td>{{ item.description }}</td>
            </tr>
          </tbody>
        </table>
      </div>

      <div v-if="tab === 'users'" class="table-shell">
        <table>
          <thead><tr><th>用户名</th><th>显示名</th><th>角色</th></tr></thead>
          <tbody>
            <tr v-for="item in users" :key="item.id">
              <td>{{ item.username }}</td><td>{{ item.displayName }}</td><td>{{ displayRole(item.role) }}</td>
            </tr>
          </tbody>
        </table>
      </div>

      <div v-if="tab === 'liquidStd'" class="liquid-std">
        <section v-if="liquidNotice || liquidError" class="message-row">
          <div v-if="liquidNotice" class="message success"><CheckCircle2 :size="18" />{{ liquidNotice }}</div>
          <div v-if="liquidError" class="message danger"><AlertTriangle :size="18" />{{ liquidError }}</div>
        </section>

        <div class="form-grid">
          <label>
            <span>Si 标准差 PDF</span>
            <input type="file" accept="application/pdf" @change="onSiPdfChange" />
          </label>
          <label>
            <span>Sr 标准差 PDF</span>
            <input type="file" accept="application/pdf" @change="onSrPdfChange" />
          </label>
        </div>
        <div class="file-row">
          <button type="button" class="ghost-button" :disabled="liquidBusy" @click="submitLiquidStd">
            <Waves :size="18" />解析并推导检出限
          </button>
        </div>

        <div v-if="liquidResult" class="meta">
          <div>
            <span>检出限来源</span>
            <strong :class="{ warn: liquidResult.source === 'TEMPLATE_FALLBACK' }">
              {{ liquidResult.source === 'PDF' ? 'PDF（k×SD）' : liquidResult.source === 'TEMPLATE_FALLBACK' ? '模板默认（回退）' : liquidResult.source }}
            </strong>
          </div>
          <div v-for="(v, k) in liquidResult.detectionLimit" :key="k">
            <span>检出限 {{ k }}</span><strong>{{ v }}</strong>
          </div>
          <div v-for="(d, i) in liquidResult.details" :key="i">
            <span>{{ d.fileName }}</span>
            <strong :class="{ warn: d.fallback }">
              {{ d.fallback ? '回退' : (d.element + ' SD=' + d.sd) }}
            </strong>
          </div>
        </div>
      </div>
    </section>
  </div>
</template>

<style scoped>
.liquid-std {
  display: grid;
  gap: var(--s-4);
}
.meta {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: var(--s-2);
}
.meta > div {
  display: flex;
  flex-direction: column;
  gap: 4px;
  padding: 8px 12px;
  border-radius: var(--r-sm);
  background: linear-gradient(180deg, var(--accent-050), transparent);
  border: 1px solid var(--line-200);
}
.meta span {
  color: var(--ink-500);
  font-size: var(--fs-xs);
}
.meta strong {
  font-size: var(--fs-base);
  color: var(--ink-900);
}
.meta strong.warn {
  color: var(--warn-500);
}
</style>
