<script setup lang="ts">
import { computed, reactive, ref, watch } from "vue";
import { useRoute } from "vue-router";
import { Plus, CopyDocument, Delete, Edit, Refresh, Search, View } from "@element-plus/icons-vue";
import { ElMessageBox } from "element-plus";
import { notify } from "../../utils/notify";
import { createDeleteConfirmMessage, deleteConfirmOptions } from "../../utils/delete-confirm";
import { confirmBatchDelete } from "../../utils/batch-delete";
import { copyText } from "../../utils/clipboard";
import { createPermission, deletePermission, getPermission, listPermissions, updatePermission } from "../../api/admin";
import type { Permission } from "../../types/models";
import AppContextHeader from "../../components/AppContextHeader.vue";
import { createLatestRequestGuard } from "../../utils/latest-request";
const route = useRoute();
const appId = computed(() => String(route.params.appId));
const rows = ref<Permission[]>([]);
const selectedPermissions = ref<Permission[]>([]);
const batchDeleting = ref(false);
const total = ref(0);
const query = reactive({
  permissionName: "",
  permissionCode: "",
  module: "",
  description: "",
  page: 1,
  size: 10,
});
const open = ref(false);
const detailOpen = ref(false);
const editId = ref("");
const detail = ref<Permission | null>(null);
const form = reactive({ name: "", code: "", module: "", description: "" });
const loading = ref(false);
const loadGuard = createLatestRequestGuard();
async function load() {
  const requestedAppId = appId.value;
  const ticket = loadGuard.begin();
  loading.value = true;
  try {
    const page = await listPermissions(requestedAppId, query);
    if (!loadGuard.isCurrent(ticket)) return;
    rows.value = page.records;
    selectedPermissions.value = [];
    total.value = page.total;
  } catch (reason) {
    if (loadGuard.isCurrent(ticket)) notify.apiError(reason, "加载权限列表失败");
  } finally {
    if (loadGuard.isCurrent(ticket)) loading.value = false;
  }
}

function search() {
  query.page = 1;
  void load();
}

function resetFilters() {
  Object.assign(query, { permissionName: "", permissionCode: "", module: "", description: "", page: 1 });
  void load();
}
function openCreate() {
  editId.value = "";
  Object.assign(form, { name: "", code: "", module: "", description: "" });
  open.value = true;
}
async function showDetail(row: Permission) {
  try {
    detail.value = await getPermission(appId.value, row.id);
    detailOpen.value = true;
  } catch (reason) {
    notify.apiError(reason, "加载权限详情失败");
  }
}
async function openEdit(row: Permission) {
  try {
    const permission = await getPermission(appId.value, row.id);
    editId.value = permission.id;
    // 只挑表单字段赋值，避免把 appId/时间戳等无关字段带进编辑表单与提交体
    Object.assign(form, {
      name: permission.name,
      code: permission.code,
      module: permission.module,
      description: permission.description,
    });
    open.value = true;
  } catch (reason) {
    notify.apiError(reason, "加载权限信息失败");
  }
}
const saving = ref(false);
async function save() {
  if (saving.value) return;
  if (!form.name || !form.code.includes(":") || !form.module)
    return notify.warning("请完整填写信息，权限标识必须包含冒号");
  saving.value = true;
  try {
    const payload = {
      name: form.name,
      code: form.code.toLowerCase(),
      module: form.module,
      description: form.description,
    };
    if (editId.value) await updatePermission(appId.value, editId.value, payload);
    else await createPermission(appId.value, payload);
    open.value = false;
    await load();
    notify.success(editId.value ? "权限已更新" : "权限已创建");
  } catch (reason) {
    notify.apiError(reason, editId.value ? "更新权限失败" : "创建权限失败");
  } finally {
    saving.value = false;
  }
}
function handlePermissionSelectionChange(selection: Permission[]) {
  selectedPermissions.value = selection;
}

async function removeSelectedPermissions() {
  if (!selectedPermissions.value.length || batchDeleting.value) return;
  const targets = [...selectedPermissions.value];
  batchDeleting.value = true;
  try {
    const result = await confirmBatchDelete({
      items: targets,
      title: "批量删除权限",
      detail: `确认删除已选择的 ${targets.length} 个权限？`,
      impact: "仍被角色引用或由权限目录托管的权限可能删除失败。",
      remove: (permission) => deletePermission(appId.value, permission.id),
    });
    if (!result) return;
    await load();
    if (!result.failureCount) notify.success(`已删除 ${result.successCount} 个权限`);
    else if (result.successCount) notify.warning(`已删除 ${result.successCount} 个权限，${result.failureCount} 个删除失败`);
    else notify.error("所选权限均删除失败，请先解除角色关联");
  } finally {
    batchDeleting.value = false;
  }
}

async function remove(row: Permission) {
  try {
    await ElMessageBox.confirm(
      createDeleteConfirmMessage({
        detail: `确认删除权限“${row.name}”？`,
        impact: "该权限关联的角色必须先解除关联。",
      }),
      "删除权限",
      deleteConfirmOptions,
    );
  } catch {
    return;
  }
  try {
    await deletePermission(appId.value, row.id);
    await load();
    notify.success("权限已删除");
  } catch (reason) {
    notify.apiError(reason, "删除权限失败：请先解除角色关联");
  }
}
watch(appId, () => {
  rows.value = [];
  total.value = 0;
  detail.value = null;
  open.value = false;
  detailOpen.value = false;
  void load();
}, { immediate: true });
</script>
<template>
  <div>
    <AppContextHeader />
    <div class="page-title">
      <div>
        <h2>权限</h2>
        <p>维护应用内可授权的最小能力单元</p>
      </div>
      <div class="page-actions">
        <el-button type="danger" plain :icon="Delete" :disabled="!selectedPermissions.length" :loading="batchDeleting" @click="removeSelectedPermissions">
          批量删除<span v-if="selectedPermissions.length">（{{ selectedPermissions.length }}）</span>
        </el-button>
        <el-button type="primary" :icon="Plus" @click="openCreate">新建权限</el-button>
      </div>
    </div>
    <div class="content">
      <section class="filter page-section">
        <el-input v-model="query.permissionName" placeholder="权限名称" clearable />
        <el-input v-model="query.permissionCode" placeholder="权限标识" clearable />
        <el-input v-model="query.module" placeholder="所属模块" clearable />
        <el-input v-model="query.description" placeholder="描述" clearable />
        <span class="spacer" />
        <el-button :icon="Refresh" @click="resetFilters">重置</el-button>
        <el-button type="primary" :icon="Search" @click="search">查询</el-button>
      </section>
      <section class="page-section">
        <el-table v-loading="loading" :data="rows" row-key="id" @selection-change="handlePermissionSelectionChange"
          ><el-table-column type="selection" width="48" fixed="left" /><el-table-column
            prop="name"
            label="权限名称"
            min-width="150"
          /><el-table-column label="权限标识" min-width="220"
            ><template #default="{ row }"
              ><span class="mono">{{ row.code }}</span
              ><el-button
                text
                circle
                aria-label="复制权限标识"
                @click="copyText(row.code, '权限标识已复制')"
                ><el-icon
                  ><CopyDocument /></el-icon></el-button></template></el-table-column
          ><el-table-column
            prop="module"
            label="所属模块"
            width="120"
          /><el-table-column
            prop="description"
            label="描述"
            min-width="220"
          /><el-table-column
            prop="createdAt"
            label="创建时间"
            min-width="170"
          /><el-table-column
            prop="updatedAt"
            label="更新时间"
            min-width="170"
          /><el-table-column label="操作" width="240" fixed="right"
            ><template #default="{ row }"
              ><el-button link type="primary" :icon="View" @click="showDetail(row)">查看</el-button
              ><el-button link type="warning" :icon="Edit" @click="openEdit(row)">编辑</el-button
              ><el-button link type="danger" :icon="Delete" @click="remove(row)">删除</el-button
              ></template
            ></el-table-column
          ></el-table
        >
        <div class="pagination">
          <el-pagination v-model:current-page="query.page" v-model:page-size="query.size" :total="total" :page-sizes="[10, 20, 30, 40, 50]" layout="total, sizes, prev, pager, next" @size-change="query.page = 1; load()" @current-change="load" />
        </div>
      </section>
    </div>
    <el-dialog v-model="detailOpen" title="权限详情" width="min(520px, 94vw)" align-center>
      <el-descriptions v-if="detail" :column="1" border>
        <el-descriptions-item label="权限名称">{{ detail.name }}</el-descriptions-item>
        <el-descriptions-item label="权限标识"><span class="mono">{{ detail.code }}</span></el-descriptions-item>
        <el-descriptions-item label="所属模块">{{ detail.module }}</el-descriptions-item>
        <el-descriptions-item label="描述">{{ detail.description || "未填写" }}</el-descriptions-item>
        <el-descriptions-item label="创建时间">{{ detail.createdAt }}</el-descriptions-item>
        <el-descriptions-item label="更新时间">{{ detail.updatedAt }}</el-descriptions-item>
      </el-descriptions>
    </el-dialog>
    <el-dialog
      v-model="open"
      :title="editId ? '编辑权限' : '新建权限'"
      width="min(520px, 94vw)"
      align-center
      ><el-form label-position="top"
        ><el-form-item label="权限名称" required
          ><el-input v-model="form.name" clearable /></el-form-item
        ><el-form-item label="权限标识" required
          ><el-input
            v-model="form.code"
            class="mono"
            placeholder="order:delete"
            clearable
            @blur="form.code = form.code.toLowerCase()"
          />
          <p class="hint">使用小写段和冒号，例如 order:delete</p></el-form-item
        ><el-form-item label="所属模块" required
          ><el-input v-model="form.module" clearable /></el-form-item
        ><el-form-item label="描述"
          ><el-input
            v-model="form.description"
            type="textarea"
            clearable
            :rows="4" /></el-form-item></el-form
      ><template #footer
        ><el-button :disabled="saving" @click="open = false">取消</el-button
        ><el-button type="primary" :loading="saving" @click="save">保存权限</el-button></template
      ></el-dialog
    >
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
.page-actions {
  display: flex;
  flex-wrap: wrap;
  justify-content: flex-end;
  gap: 10px;
}
.content {
  padding: 24px;
}
.filter {
  padding: 14px;
  margin-bottom: 16px;
  display: grid;
  grid-template-columns: 160px 180px 150px 180px minmax(8px, 1fr) auto auto;
  gap: 10px;
}
.spacer {
  min-width: 8px;
}
.hint {
  margin: 4px 0 0;
  color: var(--text-secondary);
  font-size: 12px;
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
}
</style>
