<script setup>
import { computed, onMounted, ref } from 'vue'
import { AlertTriangle, CheckCircle2, Plus, Settings2 } from 'lucide-vue-next'
import { createTemplateVersion, getInstruments, getTemplateVersions, getTemplates } from '../api'
import { hasRole } from '../store/auth'

const instruments = ref([])
const templates = ref([])
const versions = ref([])
const selectedTemplateId = ref('')
const busy = ref(false)
const notice = ref('')
const error = ref('')

const canManage = hasRole('ADMIN')
const currentTemplate = computed(() => templates.value.find((t) => t.id === Number(selectedTemplateId.value)) || null)
const currentVersion = computed(() => currentTemplate.value?.currentVersion || null)

const newContent = ref('')
const newNote = ref('')

onMounted(loadAll)

async function loadAll() {
  instruments.value = await getInstruments()
  templates.value = await getTemplates()
  if (templates.value[0]) {
    selectedTemplateId.value = templates.value[0].id
    await selectTemplate()
  }
}

async function selectTemplate() {
  if (!selectedTemplateId.value) return
  versions.value = await getTemplateVersions(selectedTemplateId.value)
  newContent.value = JSON.stringify(currentVersion.value?.content || {}, null, 2)
}

async function createVersion() {
  if (!selectedTemplateId.value) return
  busy.value = true
  error.value = ''
  notice.value = ''
  try {
    JSON.parse(newContent.value)
  } catch (err) {
    error.value = '模板内容不是合法 JSON：' + err.message
    busy.value = false
    return
  }
  try {
    await createTemplateVersion(selectedTemplateId.value, newContent.value, newNote.value || '新版本')
    notice.value = '模板新版本已创建'
    newNote.value = ''
    await selectTemplate()
  } catch (err) {
    error.value = err.message || '创建失败'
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
        <span class="icon-chip"><Settings2 :size="18" /></span>
        <h2>处理模板</h2>
      </div>
      <label>
        <span>选择模板</span>
        <select v-model="selectedTemplateId" @change="selectTemplate">
          <option v-for="template in templates" :key="template.id" :value="template.id">
            {{ template.instrument?.code }} · {{ template.methodName }} · {{ template.templateCode }}
          </option>
        </select>
      </label>

      <div class="meta">
        <div><span>模板代码</span><strong>{{ currentTemplate?.templateCode }}</strong></div>
        <div><span>当前版本</span><strong>v{{ currentVersion?.versionNo }}</strong></div>
        <div><span>修订说明</span><strong>{{ currentVersion?.changeNote }}</strong></div>
      </div>

      <h3>历史版本</h3>
      <div class="table-shell">
        <table>
          <thead>
            <tr><th>版本</th><th>修订说明</th><th>创建人</th></tr>
          </thead>
          <tbody>
            <tr v-for="version in versions" :key="version.id">
              <td>v{{ version.versionNo }}</td>
              <td>{{ version.changeNote }}</td>
              <td>{{ version.createdBy }}</td>
            </tr>
            <tr v-if="!versions.length"><td colspan="3" class="empty">暂无版本</td></tr>
          </tbody>
        </table>
      </div>
    </section>

    <section class="panel" v-if="canManage">
      <div class="panel-title">
        <span class="icon-chip"><Plus :size="18" /></span>
        <h2>新建版本（管理员）</h2>
      </div>
      <label>
        <span>修订说明</span>
        <input v-model="newNote" placeholder="例如：新增单位换算规则" />
      </label>
      <label>
        <span>模板内容（JSON）</span>
        <textarea v-model="newContent" rows="14" class="code-area"></textarea>
      </label>
      <div class="panel-actions">
        <button type="button" class="primary-button" :disabled="busy" @click="createVersion">
          <Plus :size="18" />创建版本
        </button>
      </div>
    </section>

    <section class="panel wide" v-if="currentVersion">
      <div class="panel-title"><h2>当前版本内容</h2></div>
      <pre class="code-view">{{ JSON.stringify(currentVersion.content, null, 2) }}</pre>
    </section>
  </div>
</template>
