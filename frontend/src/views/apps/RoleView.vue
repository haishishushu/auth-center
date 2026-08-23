<script setup lang="ts">
import { computed, reactive, ref, watch } from "vue";
import { useRoute } from "vue-router";
import { Delete, Edit, Plus, Refresh, Search, Setting, View } from "@element-plus/icons-vue";
import { ElMessageBox } from "element-plus";
import type { FormInstance, FormRules } from "element-plus";
import { notify } from "../../utils/notify";
import { createDeleteConfirmMessage, deleteConfirmOptions } from "../../utils/delete-confirm";
import { confirmBatchDelete } from "../../utils/batch-delete";
import { createRole, deleteRole, getRole, getRolePermissions, listPermissions, listRoles, setRolePermissions, updateRole } from "../../api/admin";
import type { Permission, Role } from "../../types/models";
import AppContextHeader from "../../components/AppContextHeader.vue";
import { createLatestRequestGuard } from "../../utils/latest-request";
const route = useRoute();
const appId = computed(() => String(route.params.appId));
const rows = ref<Role[]>([]);
const selectedRoles = ref<Role[]>([]);
const batchDeleting = ref(false);
const total = ref(0);
const query = reactive({ roleName: "", roleCode: "", description: "", page: 1, size: 10 });
const permissions = ref<Permission[]>([]);
const formOpen = ref(false);
const detailOpen = ref(false);
const permissionOpen = ref(false);
const selectedRole = ref<Role | null>(null);
const detailRole = ref<Role | null>(null);
const editingRoleId = ref("");
const selected = ref<string[]>([]);
const module = ref("全部模块");
const keyword = ref("");
const form = reactive({ name: "", code: "", description: "" });
const formRef = ref<FormInstance>();
const rules: FormRules = {
  name: [
    { required: true, message: "请填写角色名称", trigger: "blur" },
    { min: 2, max: 100, message: "角色名称长度必须在 2 至 100 个字符之间", trigger: "blur" },
  ],
  code: [
    { required: true, message: "请填写角色编码", trigger: "blur" },
    {
      pattern: /^[A-Z][A-Z0-9_-]{2,49}$/,
      message: "3–50 位，大写字母开头，仅允许大写字母、数字、下划线和连字符",
      trigger: "blur",
    },
  ],
};
const modules = computed(() => [
  "全部模块",
  ...new Set(permissions.value.map((p) => p.module)),
]);
const filtered = computed(() =>
  permissions.value.filter(
    (p) =>
      (module.value === "全部模块" || p.module === module.value) &&
      (!keyword.value ||
        p.name.includes(keyword.value) ||
        p.code.includes(keyword.value)),
  ),
);
const allPermissionsSelected = computed(
  () =>
    permissions.value.length > 0 &&
    permissions.value.every((permission) => selected.value.includes(permission.id)),
);
function toggleAllPermissions() {
  selected.value = allPermissionsSelected.value
    ? []
    : permissions.value.map((permission) => permission.id);
}
const loading = ref(false);
const loadGuard = createLatestRequestGuard();
async function load() {
  const requestedAppId = appId.value;
  const ticket = loadGuard.begin();
  loading.value = true;
  try {
    // 权限取全量用于勾选：大 size 一次拉全，避免默认分页截断可选权限
    const [page, permissionPage] = await Promise.all([
      listRoles(requestedAppId, query),
      listPermissions(requestedAppId, { page: 1, size: 500 }),
    ]);
    if (!loadGuard.isCurrent(ticket)) return;
    rows.value = page.records;
    selectedRoles.value = [];
    total.value = page.total;
    permissions.value = permissionPage.records;
  } catch (reason) {
    if (loadGuard.isCurrent(ticket)) notify.apiError(reason, "加载角色列表失败");
  } finally {
    if (loadGuard.isCurrent(ticket)) loading.value = false;
  }
}

function search() {
  query.page = 1;
  void load();
}

function resetFilters() {
  Object.assign(query, { roleName: "", roleCode: "", description: "", page: 1 });
  void load();
}
async function configure(row: Role) {
  try {
    const assignment = await getRolePermissions(appId.value, row.id);
    selectedRole.value = { ...row, permissionIds: assignment.permissions.map((item) => item.id) };
    selected.value = selectedRole.value.permissionIds;
    permissionOpen.value = true;
  } catch (reason) {
    notify.apiError(reason, "加载角色权限失败");
  }
}
function openCreate() {
  editingRoleId.value = "";
  Object.assign(form, { name: "", code: "", description: "" });
  formOpen.value = true;
  formRef.value?.clearValidate();
}
async function showDetail(row: Role) {
  try {
    detailRole.value = await getRole(appId.value, row.id);
    detailOpen.value = true;
  } catch (reason) {
    notify.apiError(reason, "加载角色详情失败");
  }
}
async function openEdit(row: Role) {
  try {
    const role = await getRole(appId.value, row.id);
    editingRoleId.value = role.id;
    Object.assign(form, { name: role.name, code: role.code, description: role.description });
    formOpen.value = true;
  } catch (reason) {
    notify.apiError(reason, "加载角色信息失败");
  }
}
const saving = ref(false);
async function saveRole() {
  if (saving.value) return;
  const valid = await formRef.value?.validate().catch(() => false);
  if (!valid) return;
  saving.value = true;
  try {
    const payload = { ...form, code: form.code.toUpperCase() };
    if (editingRoleId.value) await updateRole(appId.value, editingRoleId.value, payload);
    else await createRole(appId.value, payload);
    formOpen.value = false;
    Object.assign(form, { name: "", code: "", description: "" });
    await load();
    notify.success(editingRoleId.value ? "角色已更新" : "角色已创建");
    editingRoleId.value = "";
  } catch (reason) {
    notify.apiError(reason, editingRoleId.value ? "更新角色失败" : "创建角色失败");
  } finally {
    saving.value = false;
  }
}
function handleRoleSelectionChange(selection: Role[]) {
  selectedRoles.value = selection;
}

async function removeSelectedRoles() {
  if (!selectedRoles.value.length || batchDeleting.value) return;
  const targets = [...selectedRoles.value];
  batchDeleting.value = true;
  try {
    const result = await confirmBatchDelete({
      items: targets,
      title: "批量删除角色",
      detail: `确认删除已选择的 ${targets.length} 个角色？`,
      impact: "仍关联用户或权限的角色会删除失败，请先解除关联。",
      remove: (role) => deleteRole(appId.value, role.id),
    });
    if (!result) return;
    await load();
    if (!result.failureCount) notify.success(`已删除 ${result.successCount} 个角色`);
    else if (result.successCount) notify.warning(`已删除 ${result.successCount} 个角色，${result.failureCount} 个删除失败`);
    else notify.error("所选角色均删除失败，请先解除用户和权限关联");
  } finally {
    batchDeleting.value = false;
  }
}

async function remove(row: Role) {
  try {
    await ElMessageBox.confirm(
      createDeleteConfirmMessage({
        detail: `确认删除角色“${row.name}”？`,
        impact: "该角色关联的用户和权限必须先解除关联。",
      }),
      "删除角色",
      deleteConfirmOptions,
    );
  } catch {
    return;
  }
  try {
    await deleteRole(appId.value, row.id);
    await load();
    notify.success("角色已删除");
  } catch (reason) {
    notify.apiError(reason, "删除角色失败：请先解除用户和权限关联");
  }
}
const savingPermissions = ref(false);
async function savePermissions() {
  if (savingPermissions.value || !selectedRole.value) return;
  savingPermissions.value = true;
  try {
    await setRolePermissions(appId.value, selectedRole.value.id, selected.value);
    selectedRole.value.permissionIds = [...selected.value];
    permissionOpen.value = false;
    await load();
    notify.success("权限配置已保存");
  } catch (reason) {
    notify.apiError(reason, "保存权限配置失败");
  } finally {
    savingPermissions.value = false;
  }
}
watch(appId, () => {
  rows.value = [];
  permissions.value = [];
  total.value = 0;
  selectedRole.value = null;
  detailRole.value = null;
  formOpen.value = false;
  detailOpen.value = false;
  permissionOpen.value = false;
  void load();
}, { immediate: true });
</script>
<template>
  <div>
    <AppContextHeader />
    <div class="page-title">
      <div>
        <h2>角色</h2>
        <p>组合权限并分配给应用用户</p>
      </div>
      <div class="page-actions">
        <el-button type="danger" plain :icon="Delete" :disabled="!selectedRoles.length" :loading="batchDeleting" @click="removeSelectedRoles">
          批量删除<span v-if="selectedRoles.length">（{{ selectedRoles.length }}）</span>
        </el-button>
        <el-button type="primary" :icon="Plus" @click="openCreate">新建角色</el-button>
      </div>
    </div>
    <div class="content">
      <section class="filter page-section">
        <el-input v-model="query.roleName" placeholder="角色名称" clearable />
        <el-input v-model="query.roleCode" placeholder="角色编码" clearable />
        <el-input v-model="query.description" placeholder="描述" clearable />
        <span class="spacer" />
        <el-button :icon="Refresh" @click="resetFilters">重置</el-button>
        <el-button type="primary" :icon="Search" @click="search">查询</el-button>
      </section>
      <section class="page-section">
        <el-table v-loading="loading" :data="rows" row-key="id" @selection-change="handleRoleSelectionChange"
          ><el-table-column type="selection" width="48" fixed="left" /><el-table-column
            prop="name"
            label="角色名称"
            min-width="150" /><el-table-column label="角色编码" min-width="170"
            ><template #default="{ row }"
              ><span class="mono">{{ row.code }}</span></template
            ></el-table-column
          ><el-table-column
            prop="description"
            label="描述"
            min-width="220" /><el-table-column
            prop="createdAt"
            label="创建时间"
            min-width="170" /><el-table-column
            prop="updatedAt"
            label="更新时间"
            min-width="170" /><el-table-column label="操作" width="330" fixed="right"
            ><template #default="{ row }"
              ><el-button link type="primary" :icon="View" @click="showDetail(row)">查看</el-button
              ><el-button link type="warning" :icon="Edit" @click="openEdit(row)">编辑</el-button
              ><el-button link type="danger" :icon="Delete" @click="remove(row)">删除</el-button
              ><el-button link type="primary" :icon="Setting" @click="configure(row)">配置权限</el-button
              ></template></el-table-column
        ></el-table>
        <div class="pagination">
          <el-pagination v-model:current-page="query.page" v-model:page-size="query.size" :total="total" :page-sizes="[10, 20, 30, 40, 50]" layout="total, sizes, prev, pager, next" @size-change="query.page = 1; load()" @current-change="load" />
        </div>
      </section>
    </div>
    <el-dialog v-model="detailOpen" title="角色详情" width="min(520px, 94vw)" align-center>
      <el-descriptions v-if="detailRole" :column="1" border>
        <el-descriptions-item label="角色名称">{{ detailRole.name }}</el-descriptions-item>
        <el-descriptions-item label="角色编码"><span class="mono">{{ detailRole.code }}</span></el-descriptions-item>
        <el-descriptions-item label="描述">{{ detailRole.description || "未填写" }}</el-descriptions-item>
        <el-descriptions-item label="创建时间">{{ detailRole.createdAt }}</el-descriptions-item>
        <el-descriptions-item label="更新时间">{{ detailRole.updatedAt }}</el-descriptions-item>
      </el-descriptions>
    </el-dialog>
    <el-dialog
      v-model="formOpen"
      :title="editingRoleId ? '编辑角色' : '新建角色'"
      width="min(520px, 94vw)"
      align-center
      ><el-form ref="formRef" :model="form" :rules="rules" label-position="top" @submit.prevent="saveRole"
        ><el-form-item label="角色名称" prop="name" required
          ><el-input v-model="form.name" clearable /></el-form-item
        ><el-form-item label="角色编码" prop="code" required
          ><el-input
            v-model="form.code"
            class="mono"
            clearable
            @blur="form.code = form.code.toUpperCase()" />
          <p class="hint">3–50 位，大写字母开头，仅允许大写字母、数字、下划线和连字符</p></el-form-item
        ><el-form-item label="描述"
          ><el-input
            v-model="form.description"
            type="textarea"
            clearable
            :rows="4" /></el-form-item></el-form
      ><template #footer
        ><el-button :disabled="saving" @click="formOpen = false">取消</el-button
        ><el-button type="primary" :loading="saving" @click="saveRole"
          >{{ editingRoleId ? "保存修改" : "创建角色" }}</el-button
        ></template
      ></el-dialog
    ><el-dialog
      v-model="permissionOpen"
      title="配置权限"
      width="min(900px, 94vw)"
      align-center
      :close-on-click-modal="!savingPermissions"
      :close-on-press-escape="!savingPermissions"
      ><template v-if="selectedRole"
        ><div class="role-summary">
          <div>
            <strong>{{ selectedRole.name }}</strong
            ><span class="mono">{{ selectedRole.code }}</span>
          </div>
        </div>
        <div class="permission-layout">
          <aside>
            <button
              v-for="item in modules"
              :key="item"
              :class="{ active: module === item }"
              @click="module = item"
            >
              {{ item }}
            </button>
          </aside>
          <section>
            <div class="permission-tools">
              <el-input
                v-model="keyword"
                placeholder="搜索权限名称或标识"
                :prefix-icon="Search"
                clearable
              />
              <div class="permission-selection">
                <span>已选择 {{ selected.length }} 项</span>
                <el-button
                  link
                  type="primary"
                  :disabled="!permissions.length"
                  @click="toggleAllPermissions"
                  >{{ allPermissionsSelected ? "全不选" : "全选" }}</el-button
                >
              </div>
            </div>
            <el-checkbox-group v-model="selected" class="permissions"
              ><el-checkbox
                v-for="item in filtered"
                :key="item.id"
                :value="item.id"
                ><span
                  ><strong>{{ item.name }}</strong
                  ><small class="mono">{{ item.code }}</small></span
                ></el-checkbox
              ></el-checkbox-group
            >
          </section>
        </div></template
      ><template #footer
        ><el-button :disabled="savingPermissions" @click="permissionOpen = false">取消</el-button
        ><el-button type="primary" :loading="savingPermissions" @click="savePermissions"
          >保存配置</el-button
        ></template
      ></el-dialog>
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
  display: grid;
  grid-template-columns: 160px 160px 180px minmax(8px, 1fr) auto auto;
  gap: 10px;
  padding: 14px;
  margin-bottom: 16px;
}
.spacer {
  min-width: 8px;
}
.role-summary {
  padding: 0 0 16px;
  display: flex;
  justify-content: space-between;
  border-bottom: 1px solid var(--border);
}
.role-summary div {
  display: flex;
  gap: 12px;
}
.permission-layout {
  height: min(560px, calc(100vh - 300px));
  display: grid;
  grid-template-columns: 180px 1fr;
}
.permission-layout aside {
  padding: 16px 10px;
  border-right: 1px solid var(--border);
}
.permission-layout aside button {
  width: 100%;
  padding: 9px 12px;
  border: 0;
  border-radius: 4px;
  background: transparent;
  text-align: left;
  cursor: pointer;
}
.permission-layout aside button.active {
  background: #eff6ff;
  color: var(--primary);
}
.permission-layout section {
  padding: 16px;
}
.permission-tools {
  display: grid;
  grid-template-columns: minmax(180px, 1fr) auto;
  align-items: center;
  gap: 12px;
}
.permission-selection {
  display: flex;
  align-items: center;
  gap: 8px;
  white-space: nowrap;
  color: var(--text-secondary);
  font-size: 13px;
}
.permissions {
  margin-top: 14px;
  display: grid;
  gap: 8px;
}
.permissions .el-checkbox {
  height: auto;
  margin: 0;
  padding: 10px;
  border: 1px solid var(--border);
  border-radius: 5px;
}
.permissions strong,
.permissions small {
  display: block;
}
.permissions small {
  margin-top: 3px;
  color: var(--text-secondary);
}
@media (max-width: 600px) {
  .page-title {
    padding: 12px 14px;
  }
  .content {
    padding: 14px;
  }
  .filter {
    grid-template-columns: 1fr;
  }
  .permission-layout {
    grid-template-columns: 1fr;
  }
  .permission-layout aside {
    display: flex;
    overflow: auto;
    border-right: 0;
    border-bottom: 1px solid var(--border);
  }
  .permission-layout aside button {
    width: auto;
    white-space: nowrap;
  }
  .permission-tools {
    grid-template-columns: 1fr;
  }
  .permission-selection {
    justify-content: flex-end;
  }
  .permission-layout {
    height: auto;
  }
}
</style>
