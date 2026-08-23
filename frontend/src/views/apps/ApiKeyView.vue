<script setup lang="ts">
import { computed, reactive, ref, watch } from "vue";
import { useRoute } from "vue-router";
import {
  Plus,
  CopyDocument,
  Delete,
  Edit,
  Download,
  SwitchButton,
  View,
} from "@element-plus/icons-vue";
import { ElMessageBox } from "element-plus";
import { notify } from "../../utils/notify";
import { createDeleteConfirmMessage, deleteConfirmOptions } from "../../utils/delete-confirm";
import { confirmBatchDelete } from "../../utils/batch-delete";
import { createApiKey, deleteApiKey, getApiKey, listApiKeys, updateApiKey, updateApiKeyStatus } from "../../api/admin";
import type { ApiKeyRecord } from "../../types/models";
import { copyText } from "../../utils/clipboard";
import AppContextHeader from "../../components/AppContextHeader.vue";
import StatusTag from "../../components/StatusTag.vue";
import { createLatestRequestGuard } from "../../utils/latest-request";
const route = useRoute();
const appId = computed(() => String(route.params.appId));
const loadGuard = createLatestRequestGuard();
const rows = ref<ApiKeyRecord[]>([]);
const selectedApiKeys = ref<ApiKeyRecord[]>([]);
const batchDeleting = ref(false);
const total = ref(0);
const query = reactive({ page: 1, size: 10, name: "", status: "" as ApiKeyRecord["status"] | "" });
const drawer = ref(false);
const detailOpen = ref(false);
const secretOpen = ref(false);
const saved = ref(false);
const secret = ref("");
const created = ref<ApiKeyRecord | null>(null);
const detail = ref<ApiKeyRecord | null>(null);
const editingKeyId = ref("");
const secretTitle = ref("API Key 已创建");
const scopeOptions = [
  { value: "AUTH", description: "需要登录、发 Token" },
  { value: "INTROSPECT", description: "只判断 Token 是否有效/用户是否登录" },
  { value: "PERMISSION_CHECK", description: "判断具体角色或权限" },
  { value: "PERMISSION_SYNC", description: "同步服务定义的权限目录" },
] as const;
const scopeDescriptionMap: Record<string, string> = Object.fromEntries(
  scopeOptions.map((scope) => [scope.value, scope.description]),
);
const form = reactive({ name: "", scopes: ["AUTH"] as string[] });
const allScopesSelected = computed(
  () =>
    scopeOptions.length > 0 &&
    scopeOptions.every((scope) => form.scopes.includes(scope.value)),
);
function toggleAllScopes() {
  form.scopes = allScopesSelected.value
    ? []
    : scopeOptions.map((scope) => scope.value);
}
async function load() {
  const requestedAppId = appId.value;
  const ticket = loadGuard.begin();
  const page = await listApiKeys(requestedAppId, query);
  if (!loadGuard.isCurrent(ticket)) return;
  rows.value = page.records;
  selectedApiKeys.value = [];
  total.value = page.total;
}
function search() {
  query.page = 1;
  void load();
}
function openCreate() {
  editingKeyId.value = "";
  Object.assign(form, { name: "", scopes: ["AUTH"] });
  drawer.value = true;
}
async function showDetail(row: ApiKeyRecord) {
  try {
    detail.value = await getApiKey(appId.value, row.id);
    detailOpen.value = true;
  } catch (reason) {
    notify.apiError(reason, "加载 API Key 详情失败");
  }
}
async function openEdit(row: ApiKeyRecord) {
  try {
    const key = await getApiKey(appId.value, row.id);
    editingKeyId.value = key.id;
    Object.assign(form, { name: key.name, scopes: [...key.scopes] });
    drawer.value = true;
  } catch (reason) {
    notify.apiError(reason, "加载 API Key 信息失败");
  }
}
const submitting = ref(false);
async function saveKey() {
  if (submitting.value) return;
  if (!form.name || !form.scopes.length)
    return notify.warning("请填写名称并选择授权范围");
  submitting.value = true;
  try {
    if (editingKeyId.value) {
      await updateApiKey(appId.value, editingKeyId.value, { name: form.name, scopes: form.scopes });
      drawer.value = false;
      await load();
      notify.success("API Key 已更新");
      editingKeyId.value = "";
      return;
    }
    const result = await createApiKey(appId.value, form);
    created.value = { ...result, name: form.name, scopes: [...form.scopes] };
    secret.value = result.secret;
    secretTitle.value = "API Key 已创建";
    drawer.value = false;
    saved.value = false;
    secretOpen.value = true;
    await load();
  } catch (reason) {
    notify.apiError(reason, editingKeyId.value ? "更新 API Key 失败" : "创建 API Key 失败");
  } finally {
    submitting.value = false;
  }
}
function download() {
  const blob = new Blob(
    [
      `Auth Center API Key\nKey ID: ${created.value?.id}\nKey: ${secret.value}\n`,
    ],
    { type: "text/plain;charset=utf-8" },
  );
  const a = document.createElement("a");
  a.href = URL.createObjectURL(blob);
  a.download = `${created.value?.name || "api-key"}.txt`;
  a.click();
  URL.revokeObjectURL(a.href);
}
async function closeSecret() {
  if (!saved.value) {
    try {
      await ElMessageBox.confirm(
        "未保存的密钥无法恢复。仍要关闭吗？",
        "关闭确认",
        { type: "warning" },
      );
    } catch {
      return;
    }
  }
  secretOpen.value = false;
  secret.value = "";
  created.value = null;
}
function handleApiKeySelectionChange(selection: ApiKeyRecord[]) {
  selectedApiKeys.value = selection;
}

function isApiKeySelected(row: ApiKeyRecord) {
  return selectedApiKeys.value.some((item) => item.id === row.id);
}

function toggleMobileApiKeySelection(row: ApiKeyRecord, checked: boolean) {
  selectedApiKeys.value = checked
    ? [...selectedApiKeys.value.filter((item) => item.id !== row.id), row]
    : selectedApiKeys.value.filter((item) => item.id !== row.id);
}

async function removeSelectedApiKeys() {
  if (!selectedApiKeys.value.length || batchDeleting.value) return;
  const targets = [...selectedApiKeys.value];
  batchDeleting.value = true;
  try {
    const result = await confirmBatchDelete({
      items: targets,
      title: "批量删除 API Key",
      detail: `请输入“DELETE”确认删除已选择的 ${targets.length} 个 API Key。`,
      impact: "删除成功的 API Key 将立即失效，调用方会被拒绝访问。",
      confirmationText: "DELETE",
      remove: (item) => deleteApiKey(appId.value, item.id),
    });
    if (!result) return;
    await load();
    if (!result.failureCount) notify.success(`已删除 ${result.successCount} 个 API Key`);
    else if (result.successCount) notify.warning(`已删除 ${result.successCount} 个 API Key，${result.failureCount} 个删除失败`);
    else notify.error("所选 API Key 均删除失败，请稍后重试");
  } finally {
    batchDeleting.value = false;
  }
}

async function remove(row: ApiKeyRecord) {
  try {
    await ElMessageBox.prompt(
      createDeleteConfirmMessage({
        detail: `请输入“${row.name}”确认删除。`,
        impact: "该 API Key 将立即失效。",
      }),
      "删除 API Key",
      {
        ...deleteConfirmOptions,
        inputValidator: (v) => v === row.name || "名称不匹配",
      },
    );
  } catch {
    return;
  }
  try {
    await deleteApiKey(appId.value, row.id);
    await load();
    notify.success("API Key 已删除");
  } catch (reason) {
    notify.apiError(reason, "删除 API Key 失败");
  }
}
async function toggleStatus(row: ApiKeyRecord) {
  const nextStatus = row.status === "ENABLED" ? "DISABLED" : "ENABLED";
  const action = nextStatus === "ENABLED" ? "启用" : "禁用";
  try {
    await ElMessageBox.confirm(
      nextStatus === "ENABLED"
        ? "启用后该 API Key 将恢复调用权限。是否继续？"
        : "禁用后该 API Key 将立即无法调用服务。是否继续？",
      `${action} API Key`,
      { type: nextStatus === "ENABLED" ? "success" : "warning", confirmButtonText: action, cancelButtonText: "取消" },
    );
  } catch {
    return;
  }
  try {
    await updateApiKeyStatus(appId.value, row.id, nextStatus);
    await load();
    notify.success(`API Key 已${action}`);
  } catch (reason) {
    notify.apiError(reason, `${action} API Key 失败`);
  }
}
watch(appId, () => {
  rows.value = [];
  total.value = 0;
  detail.value = null;
  created.value = null;
  secret.value = "";
  drawer.value = false;
  detailOpen.value = false;
  secretOpen.value = false;
  void load();
}, { immediate: true });
</script>
<template>
  <div>
    <AppContextHeader />
    <div class="page-title">
      <div>
        <h2>API Key</h2>
        <p>管理业务系统接入认证中心的服务凭证</p>
      </div>
      <div class="page-actions">
        <el-button type="danger" plain :icon="Delete" :disabled="!selectedApiKeys.length" :loading="batchDeleting" @click="removeSelectedApiKeys">
          批量删除<span v-if="selectedApiKeys.length">（{{ selectedApiKeys.length }}）</span>
        </el-button>
        <el-button type="primary" :icon="Plus" @click="openCreate">创建 API Key</el-button>
      </div>
    </div>
    <div class="content">
      <section class="filter page-section">
        <el-input v-model="query.name" placeholder="名称" clearable @keyup.enter="search" /><el-select
          v-model="query.status"
          placeholder="全部状态"
          clearable
          ><el-option label="启用" value="ENABLED" /><el-option
            label="禁用"
            value="DISABLED" /></el-select
        ><span /><el-button type="primary" @click="search">查询</el-button>
      </section>
      <section class="page-section desktop-table">
        <el-table :data="rows" row-key="id" @selection-change="handleApiKeySelectionChange">
          <el-table-column type="selection" width="48" fixed="left" />
          <el-table-column prop="name" label="名称" min-width="160" />
          <el-table-column label="API Key" min-width="180">
            <template #default="{ row }">
              <span class="mono">{{ row.keyHint }}</span>
            </template>
          </el-table-column>
          <el-table-column label="授权范围" min-width="220">
            <template #default="{ row }">
              <el-tooltip
                v-for="scope in row.scopes.slice(0, 2)"
                :key="scope"
                :content="scopeDescriptionMap[scope] ?? scope"
                placement="top"
              >
                <el-tag size="small" effect="plain" class="scope">{{ scope }}</el-tag>
              </el-tooltip>
              <el-tag v-if="row.scopes.length > 2" size="small">
                +{{ row.scopes.length - 2 }}
              </el-tag>
            </template>
          </el-table-column>
          <el-table-column label="状态" width="100">
            <template #default="{ row }">
              <StatusTag :status="row.status" />
            </template>
          </el-table-column>
          <el-table-column prop="lastUsedAt" label="最近使用" min-width="170">
            <template #default="{ row }">
              {{ row.lastUsedAt || "从未使用" }}
            </template>
          </el-table-column>
          <el-table-column prop="createdAt" label="创建时间" min-width="170" />
          <el-table-column prop="updatedAt" label="更新时间" min-width="170" />
          <el-table-column label="操作" width="310" fixed="right">
            <template #default="{ row }">
              <el-button link type="primary" :icon="View" @click="showDetail(row)">查看</el-button>
              <el-button link type="warning" :icon="Edit" @click="openEdit(row)">编辑</el-button>
              <el-button
                link
                :type="row.status === 'ENABLED' ? 'danger' : 'success'"
                :icon="SwitchButton"
                @click="toggleStatus(row)"
              >{{ row.status === "ENABLED" ? "禁用" : "启用" }}</el-button>
              <el-button link type="danger" :icon="Delete" @click="remove(row)">删除</el-button>
            </template>
          </el-table-column>
        </el-table>
        <div class="pagination">
          <el-pagination v-model:current-page="query.page" v-model:page-size="query.size" :total="total" :page-sizes="[10, 20, 30, 40, 50]" layout="total, sizes, prev, pager, next" @size-change="query.page = 1; load()" @current-change="load" />
        </div>
      </section>
      <div class="mobile-records">
        <article v-for="row in rows" :key="row.id" class="mobile-record">
          <div class="record-head">
            <strong>{{ row.name }}</strong>
            <div class="record-status">
              <el-checkbox
                :model-value="isApiKeySelected(row)"
                :aria-label="`选择 API Key ${row.name}`"
                @change="toggleMobileApiKeySelection(row, Boolean($event))"
              />
              <StatusTag :status="row.status" />
            </div>
          </div>
          <p class="mono">{{ row.keyHint }}</p>
          <div>
            <el-tooltip
              v-for="s in row.scopes"
              :key="s"
              :content="scopeDescriptionMap[s] ?? s"
              placement="top"
            >
              <el-tag size="small" effect="plain" class="scope">{{ s }}</el-tag>
            </el-tooltip>
          </div>
          <div class="record-actions">
            <el-button link type="primary" :icon="View" @click="showDetail(row)">查看</el-button>
            <el-button link type="warning" :icon="Edit" @click="openEdit(row)">编辑</el-button>
            <el-button
              link
              :type="row.status === 'ENABLED' ? 'danger' : 'success'"
              :icon="SwitchButton"
              @click="toggleStatus(row)"
            >{{ row.status === "ENABLED" ? "禁用" : "启用" }}</el-button>
            <el-button link type="danger" :icon="Delete" @click="remove(row)">删除</el-button>
          </div>
        </article>
      </div>
    </div>
    <el-dialog v-model="detailOpen" title="API Key 详情" width="min(560px, 94vw)" align-center>
      <el-descriptions v-if="detail" :column="1" border>
        <el-descriptions-item label="名称">{{ detail.name }}</el-descriptions-item>
        <el-descriptions-item label="API Key"><span class="mono">{{ detail.keyHint }}</span></el-descriptions-item>
        <el-descriptions-item label="授权范围">
          <el-tooltip
            v-for="scope in detail.scopes"
            :key="scope"
            :content="scopeDescriptionMap[scope] ?? scope"
            placement="top"
          >
            <el-tag class="scope" size="small" effect="plain">{{ scope }}</el-tag>
          </el-tooltip>
        </el-descriptions-item>
        <el-descriptions-item label="状态"><StatusTag :status="detail.status" /></el-descriptions-item>
        <el-descriptions-item label="最近使用">{{ detail.lastUsedAt || "从未使用" }}</el-descriptions-item>
        <el-descriptions-item label="创建时间">{{ detail.createdAt }}</el-descriptions-item>
        <el-descriptions-item label="更新时间">{{ detail.updatedAt }}</el-descriptions-item>
      </el-descriptions>
    </el-dialog>
    <el-dialog
      v-model="drawer"
      :title="editingKeyId ? '编辑 API Key' : '创建 API Key'"
      width="min(520px, 94vw)"
      align-center
    >
      <el-form label-position="top">
        <el-form-item label="名称" required>
          <el-input v-model="form.name" placeholder="例如：生产网关" clearable />
        </el-form-item>
        <el-form-item label="授权范围" required>
          <div class="scope-selection">
            <div class="scope-tools">
              <span>已选择 {{ form.scopes.length }} 项</span>
              <el-button link type="primary" @click="toggleAllScopes">
                {{ allScopesSelected ? "全不选" : "全选" }}
              </el-button>
            </div>
            <el-checkbox-group v-model="form.scopes" class="scope-list">
              <el-checkbox
                v-for="scope in scopeOptions"
                :key="scope.value"
                :value="scope.value"
              >
                <span>
                  <strong>{{ scope.value }}</strong>
                  <small>{{ scope.description }}</small>
                </span>
              </el-checkbox>
            </el-checkbox-group>
          </div>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button :disabled="submitting" @click="drawer = false">取消</el-button>
        <el-button type="primary" :loading="submitting" @click="saveKey">
          {{ editingKeyId ? "保存修改" : "创建密钥" }}
        </el-button>
      </template>
    </el-dialog>
    <el-dialog
      :model-value="secretOpen"
      width="min(680px, 94vw)"
      align-center
      :show-close="false"
      :close-on-click-modal="false"
    >
      <template #header><h2 class="dialog-title">{{ secretTitle }}</h2></template>
      <el-alert
        title="完整密钥仅显示这一次，关闭后无法找回。"
        type="warning"
        :closable="false"
        show-icon
      />
      <div class="secret-box">
        <code>{{ secret }}</code>
        <el-button text circle aria-label="复制完整密钥" @click="copyText(secret)">
          <el-icon><CopyDocument /></el-icon>
        </el-button>
      </div>
      <el-descriptions :column="2">
        <el-descriptions-item label="Key ID">{{ created?.id }}</el-descriptions-item>
        <el-descriptions-item label="状态">
          <el-tag type="success">已启用</el-tag>
        </el-descriptions-item>
      </el-descriptions>
      <div class="secret-actions">
        <el-button :icon="CopyDocument" @click="copyText(secret)">复制密钥</el-button>
        <el-button :icon="Download" @click="download">下载为 TXT</el-button>
      </div>
      <el-checkbox v-model="saved">我已将密钥保存到安全位置</el-checkbox>
      <template #footer>
        <el-button @click="closeSecret">关闭</el-button>
        <el-button
          type="primary"
          :disabled="!saved"
          @click="closeSecret"
        >完成</el-button>
      </template>
    </el-dialog>
  </div>
</template>
<style scoped>
.page-title {
  height: 72px;
  padding: 14px 24px;
  display: flex;
  align-items: center;
  justify-content: space-between;
  background: #fff;
  border-bottom: 1px solid var(--border);
}
.page-title h2,
.page-title p {
  margin: 0;
}
.page-title p {
  margin-top: 3px;
  color: var(--text-secondary);
  font-size: 12px;
}
.page-actions,
.record-status {
  display: flex;
  align-items: center;
  gap: 10px;
}
.page-actions {
  flex-wrap: wrap;
  justify-content: flex-end;
}
.content {
  padding: 24px;
}
.filter {
  padding: 14px;
  margin-bottom: 16px;
  display: grid;
  grid-template-columns: 220px 150px 1fr auto;
  gap: 10px;
}
.scope {
  margin-right: 5px;
}
.scope-list {
  display: grid;
  gap: 12px;
}
.scope-selection {
  width: 100%;
  display: grid;
  gap: 10px;
}
.scope-tools {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  padding-bottom: 8px;
  border-bottom: 1px solid var(--border);
  color: var(--text-secondary);
  font-size: 13px;
}
.scope-list .el-checkbox {
  height: auto;
  padding: 11px;
  border: 1px solid var(--border);
  border-radius: 5px;
}
.scope-list strong,
.scope-list small {
  display: block;
}
.scope-list small {
  color: var(--text-secondary);
  margin-top: 3px;
}
.dialog-title {
  margin: 0;
  font-size: 18px;
}
.secret-box {
  margin: 18px 0;
  padding: 15px;
  display: grid;
  grid-template-columns: 1fr auto;
  align-items: center;
  background: #f4f6f8;
  border: 1px solid var(--border);
  border-radius: 5px;
  overflow: hidden;
}
.secret-box code {
  overflow-wrap: anywhere;
  color: #1d3557;
}
.secret-actions {
  margin: 16px 0;
  display: flex;
}
.record-head {
  display: flex;
  justify-content: space-between;
}
.record-actions {
  display: flex;
  align-items: center;
}
.record-actions :deep(.el-button) {
  margin-left: 0;
}
.record-actions {
  margin-top: 10px;
  justify-content: flex-end;
}
@media (max-width: 767px) {
  .page-title {
    padding: 12px 14px;
  }
  .content {
    padding: 14px;
  }
  .filter {
    grid-template-columns: 1fr;
  }
  .page-title p {
    display: none;
  }
}
</style>
