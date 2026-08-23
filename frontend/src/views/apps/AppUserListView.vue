<script setup lang="ts">
import { computed, reactive, ref, watch } from "vue";
import { useRoute } from "vue-router";
import { ElMessageBox } from "element-plus";
import type { FormInstance, FormRules, UploadFile } from "element-plus";
import { notify } from "../../utils/notify";
import { createDeleteConfirmMessage, deleteConfirmOptions } from "../../utils/delete-confirm";
import { confirmBatchDelete } from "../../utils/batch-delete";
import {
  Plus,
  Refresh,
  Search,
  View,
  Edit,
  Delete,
} from "@element-plus/icons-vue";
import {
  createApplicationUser,
  deleteApplicationUser,
  getUserDetail,
  listApplicationUserRoles,
  listApplicationUsers,
  listRoles,
  setApplicationUserRoles,
  updateApplicationUser,
} from "../../api/admin";
import type { Role, User } from "../../types/models";
import AppContextHeader from "../../components/AppContextHeader.vue";
import StatusTag from "../../components/StatusTag.vue";
import { createLatestRequestGuard } from "../../utils/latest-request";
import {
  AVATAR_ACCEPT,
  AVATAR_FORMAT_LABEL,
  AVATAR_MAX_BYTES,
  canonicalAvatarMimeType,
  readAvatarAsDataUrl,
} from "../../utils/avatar-upload";

const route = useRoute();
const appId = computed(() => String(route.params.appId));
const loading = ref(false);
const loadGuard = createLatestRequestGuard();
const createDrawerOpen = ref(false);
const detailDrawerOpen = ref(false);
const editDrawerOpen = ref(false);
const avatarPreviewOpen = ref(false);
const selectedUser = ref<User | null>(null);
const editingUser = ref<User | null>(null);
const avatarPreviewUser = ref<User | null>(null);
const records = ref<User[]>([]);
const selectedUsers = ref<User[]>([]);
const batchDeleting = ref(false);
const roles = ref<Role[]>([]);
const selectedRoleIds = ref<string[]>([]);
const total = ref(0);
const AVATAR_DETAIL_CONCURRENCY = 4;
const query = reactive({
  username: "",
  displayName: "",
  status: undefined as "ENABLED" | "DISABLED" | undefined,
  page: 1,
  size: 10,
});
const form = reactive({
  username: "",
  displayName: "",
  avatarBase64: "",
  email: "",
  gender: 0 as 0 | 1 | 2,
  password: "",
  status: "ENABLED" as "ENABLED" | "DISABLED",
});
const editForm = reactive({
  displayName: "",
  avatarBase64: "",
  email: "",
  gender: 0 as 0 | 1 | 2,
});
const formRef = ref<FormInstance>();
const createRules: FormRules = {
  username: [
    { required: true, message: "请填写用户名", trigger: "blur" },
    {
      pattern: /^[a-z0-9@._-]{3,50}$/,
      message: "3–50 位，可用小写字母、数字和 @._-",
      trigger: "blur",
    },
  ],
  displayName: [{ required: true, message: "请填写显示名称", trigger: "blur" }],
  password: [
    { required: true, message: "请填写初始密码", trigger: "blur" },
    { min: 12, max: 64, message: "初始密码长度必须在 12 至 64 个字符之间", trigger: "blur" },
  ],
};
const allRolesSelected = computed(
  () => roles.value.length > 0 && roles.value.every((role) => selectedRoleIds.value.includes(role.id)),
);

function toggleAllRoles() {
  selectedRoleIds.value = allRolesSelected.value
    ? []
    : roles.value.map((role) => role.id);
}

function maskEmail(email?: string | null) {
  if (!email) return "未填写";
  return email.replace(/^(.{2}).*(@.*)$/, "$1***$2");
}

function genderLabel(gender: User["gender"]) {
  return gender === 1 ? "男" : gender === 2 ? "女" : "未知";
}

function avatarFallback(user: Pick<User, "username" | "displayName">) {
  return (user.displayName || user.username || "用").slice(0, 1).toUpperCase();
}

async function previewAvatar(user: User) {
  avatarPreviewUser.value = user;
  avatarPreviewOpen.value = true;
  if (user.avatarBase64) return;
  try {
    const detail = await getUserDetail(appId.value, user.id);
    if (avatarPreviewUser.value?.id === user.id) avatarPreviewUser.value = detail;
  } catch (reason) {
    notify.apiError(reason, "加载用户头像失败");
  }
}

async function selectAvatar(target: { avatarBase64: string }, uploadFile: UploadFile) {
  const file = uploadFile.raw;
  if (!file) return;
  if (!canonicalAvatarMimeType(file)) {
    notify.warning(`头像仅支持 ${AVATAR_FORMAT_LABEL} 格式`);
    return;
  }
  if (file.size > AVATAR_MAX_BYTES) {
    notify.warning("头像图片不能超过 10 MB");
    return;
  }
  try {
    target.avatarBase64 = await readAvatarAsDataUrl(file);
  } catch (reason) {
    notify.apiError(reason, "读取头像失败");
  }
}

function selectCreateAvatar(uploadFile: UploadFile) {
  return selectAvatar(form, uploadFile);
}

function selectEditAvatar(uploadFile: UploadFile) {
  return selectAvatar(editForm, uploadFile);
}

async function hydratePageAvatars(requestedAppId: string, ticket: number, users: User[]) {
  let nextIndex = 0;
  const workerCount = Math.min(AVATAR_DETAIL_CONCURRENCY, users.length);
  const workers = Array.from({ length: workerCount }, async () => {
    while (nextIndex < users.length) {
      const user = users[nextIndex++];
      if (!user || user.avatarBase64) continue;
      try {
        const detail = await getUserDetail(requestedAppId, user.id);
        if (!loadGuard.isCurrent(ticket) || appId.value !== requestedAppId) return;
        const current = records.value.find((record) => record.id === user.id);
        if (current) current.avatarBase64 = detail.avatarBase64;
      } catch {
        // 头像加载失败不阻断列表，保留名称首字兜底。
      }
    }
  });
  await Promise.all(workers);
}

async function load() {
  const requestedAppId = appId.value;
  const ticket = loadGuard.begin();
  loading.value = true;
  try {
    const page = await listApplicationUsers(requestedAppId, query);
    if (!loadGuard.isCurrent(ticket)) return;
    records.value = page.records;
    selectedUsers.value = [];
    total.value = page.total;
    void hydratePageAvatars(requestedAppId, ticket, page.records);
  } finally {
    if (loadGuard.isCurrent(ticket)) loading.value = false;
  }
}

function search() {
  query.page = 1;
  void load();
}

function resetFilters() {
  Object.assign(query, { username: "", displayName: "", status: undefined, page: 1 });
  void load();
}

const saving = ref(false);
async function save() {
  if (saving.value) return;
  const valid = await formRef.value?.validate().catch(() => false);
  if (!valid) return;
  saving.value = true;
  try {
    await createApplicationUser(appId.value, form);
    createDrawerOpen.value = false;
    Object.assign(form, {
      username: "",
      displayName: "",
      avatarBase64: "",
      email: "",
      gender: 0,
      password: "",
      status: "ENABLED",
    });
    notify.success("用户已创建");
    await load();
  } catch (reason) {
    notify.apiError(reason, "创建用户失败");
  } finally {
    saving.value = false;
  }
}

async function showDetail(user: User) {
  selectedUser.value = user;
  detailDrawerOpen.value = true;
  try {
    // 列表不返回头像且邮箱脱敏：详情从 getUserDetail 取全量；
    // 角色取全量用于勾选：大 size 一次拉全，避免默认分页截断可选角色
    const [detail, rolePage, assignment] = await Promise.all([
      getUserDetail(appId.value, user.id),
      listRoles(appId.value, { page: 1, size: 500 }),
      listApplicationUserRoles(appId.value, user.id),
    ]);
    if (selectedUser.value?.id !== user.id) return;
    selectedUser.value = detail;
    roles.value = rolePage.records;
    selectedRoleIds.value = assignment.roleIds;
  } catch (reason) {
    notify.apiError(reason, "加载用户详情失败");
  }
}

async function openEdit(user: User) {
  try {
    const detail = await getUserDetail(appId.value, user.id);
    editingUser.value = detail;
    Object.assign(editForm, {
      displayName: detail.displayName,
      avatarBase64: detail.avatarBase64,
      email: "",
      gender: detail.gender,
    });
    editDrawerOpen.value = true;
  } catch (reason) {
    notify.apiError(reason, "加载用户信息失败");
  }
}

const savingEdit = ref(false);
async function saveEdit() {
  if (savingEdit.value || !editingUser.value || !editForm.displayName.trim()) {
    if (!editForm.displayName.trim()) notify.warning("请填写显示名称");
    return;
  }
  savingEdit.value = true;
  try {
    await updateApplicationUser(appId.value, editingUser.value.id, {
      ...editForm,
      email: editForm.email.trim() || undefined,
    });
    editDrawerOpen.value = false;
    notify.success("用户信息已更新");
    await load();
  } catch (reason) {
    notify.apiError(reason, "更新用户信息失败");
  } finally {
    savingEdit.value = false;
  }
}

const savingRoles = ref(false);
async function saveRoles() {
  if (savingRoles.value || !selectedUser.value) return;
  savingRoles.value = true;
  try {
    await setApplicationUserRoles(appId.value, selectedUser.value.id, selectedRoleIds.value);
    notify.success("角色授权已保存");
    await load();
  } catch (reason) {
    notify.apiError(reason, "保存角色授权失败");
  } finally {
    savingRoles.value = false;
  }
}

function handleUserSelectionChange(selection: User[]) {
  selectedUsers.value = selection;
}

function isUserSelected(user: User) {
  return selectedUsers.value.some((item) => item.id === user.id);
}

function toggleMobileUserSelection(user: User, checked: boolean) {
  selectedUsers.value = checked
    ? [...selectedUsers.value.filter((item) => item.id !== user.id), user]
    : selectedUsers.value.filter((item) => item.id !== user.id);
}

async function removeSelectedUsers() {
  if (!selectedUsers.value.length || batchDeleting.value) return;
  const targets = [...selectedUsers.value];
  batchDeleting.value = true;
  try {
    const result = await confirmBatchDelete({
      items: targets,
      title: "批量删除用户",
      detail: `确认删除已选择的 ${targets.length} 个用户？`,
      impact: "删除成功的用户，其登录会话将立即失效。",
      remove: (user) => deleteApplicationUser(appId.value, user.id),
    });
    if (!result) return;
    await load();
    if (!result.failureCount) notify.success(`已删除 ${result.successCount} 个用户`);
    else if (result.successCount) notify.warning(`已删除 ${result.successCount} 个用户，${result.failureCount} 个删除失败`);
    else notify.error("所选用户均删除失败，请稍后重试");
  } finally {
    batchDeleting.value = false;
  }
}

async function removeUser(user: User) {
  try {
    await ElMessageBox.confirm(
      createDeleteConfirmMessage({
        detail: `确认删除用户“${user.username}”？`,
        impact: "删除后，该用户的登录会话将立即失效。",
      }),
      "删除用户",
      deleteConfirmOptions,
    );
  } catch {
    return;
  }
  try {
    await deleteApplicationUser(appId.value, user.id);
    notify.success("用户已删除");
    await load();
  } catch (reason) {
    notify.apiError(reason, "删除用户失败，请稍后重试");
  }
}

watch(appId, () => {
  records.value = [];
  roles.value = [];
  total.value = 0;
  selectedUser.value = null;
  editingUser.value = null;
  createDrawerOpen.value = false;
  detailDrawerOpen.value = false;
  editDrawerOpen.value = false;
  void load();
}, { immediate: true });
</script>

<template>
  <div>
    <AppContextHeader />
    <div class="page-title">
      <div>
        <h2>用户</h2>
        <p>管理当前应用的成员账号与角色授权</p>
      </div>
      <div class="page-actions">
        <el-button
          type="danger"
          plain
          :icon="Delete"
          :disabled="!selectedUsers.length"
          :loading="batchDeleting"
          @click="removeSelectedUsers"
        >批量删除<span v-if="selectedUsers.length">（{{ selectedUsers.length }}）</span></el-button>
        <el-button type="primary" :icon="Plus" @click="createDrawerOpen = true">新建用户</el-button>
      </div>
    </div>
    <div class="content">
      <section class="filter page-section">
        <el-input v-model="query.username" placeholder="账号" clearable />
        <el-input v-model="query.displayName" placeholder="名称" clearable />
        <el-select
          v-model="query.status"
          class="status-filter"
          placeholder="全部状态"
          clearable
          :value-on-clear="undefined"
          ><el-option label="启用" value="ENABLED" /><el-option
            label="禁用"
            value="DISABLED"
        /></el-select>
        <span class="spacer" />
        <el-button
          :icon="Refresh"
          @click="resetFilters"
          >重置</el-button
        >
        <el-button
          type="primary"
          :icon="Search"
          @click="search"
          >查询</el-button
        >
      </section>
      <section class="page-section desktop-table">
        <el-table v-loading="loading" :data="records" row-key="id" @selection-change="handleUserSelectionChange">
          <el-table-column type="selection" width="48" fixed="left" />
          <el-table-column label="头像" width="92" align="center"
            ><template #default="{ row }"
              ><button class="avatar-preview-trigger" type="button" :aria-label="`查看 ${row.username} 的头像`" @click="previewAvatar(row)">
                <el-avatar :size="50" :src="row.avatarBase64 || undefined">{{ avatarFallback(row) }}</el-avatar>
                <span class="avatar-preview-mask" aria-hidden="true"><el-icon><View /></el-icon></span>
              </button></template
            ></el-table-column
          >
          <el-table-column prop="username" label="账号" min-width="140" />
          <el-table-column prop="displayName" label="名称" min-width="130" />
          <el-table-column label="邮箱" min-width="190"
            ><template #default="{ row }">{{ maskEmail(row.email) }}</template></el-table-column
          >
          <el-table-column label="性别" width="90"><template #default="{ row }">{{ genderLabel(row.gender) }}</template></el-table-column>
          <el-table-column label="状态" width="90"
            ><template #default="{ row }"
              ><StatusTag :status="row.status" /></template
          ></el-table-column>
          <el-table-column prop="updatedAt" label="更新时间" min-width="160" />
          <el-table-column label="操作" width="210" fixed="right"
            ><template #default="{ row }"
              ><el-button
                link
                type="primary"
                :icon="View"
                @click="showDetail(row)"
                >查看</el-button
              ><el-button link type="warning" :icon="Edit" @click="openEdit(row)">编辑</el-button
              ><el-button link type="danger" :icon="Delete" @click="removeUser(row)">删除</el-button></template
            ></el-table-column
          >
        </el-table>
        <div class="pagination">
          <el-pagination
            v-model:current-page="query.page"
            v-model:page-size="query.size"
            :total="total"
            :page-sizes="[10, 20, 30, 40, 50]"
            layout="total, sizes, prev, pager, next"
            @size-change="
              query.page = 1;
              load();
            "
            @current-change="load"
          />
        </div>
      </section>
      <div class="mobile-records">
        <article v-for="row in records" :key="row.id" class="mobile-record">
          <div class="record-head">
            <div class="user-summary">
              <button class="avatar-preview-trigger" type="button" :aria-label="`查看 ${row.username} 的头像`" @click="previewAvatar(row)">
                <el-avatar :size="50" :src="row.avatarBase64 || undefined">{{ avatarFallback(row) }}</el-avatar>
                <span class="avatar-preview-mask" aria-hidden="true"><el-icon><View /></el-icon></span>
              </button>
              <div><strong>{{ row.username }}</strong><p>{{ row.displayName }}</p></div>
            </div>
            <div class="record-status">
              <el-checkbox
                :model-value="isUserSelected(row)"
                :aria-label="`选择用户 ${row.username}`"
                @change="toggleMobileUserSelection(row, Boolean($event))"
              />
              <StatusTag :status="row.status" />
            </div>
          </div>
          <div class="record-meta"><span>{{ row.appName }} · {{ maskEmail(row.email) }} · {{ genderLabel(row.gender) }}</span><span>更新于 {{ row.updatedAt }}</span></div>
          <div class="record-actions"><el-button link type="primary" :icon="View" @click="showDetail(row)">查看</el-button><el-button link type="warning" :icon="Edit" @click="openEdit(row)">编辑</el-button><el-button link type="danger" :icon="Delete" @click="removeUser(row)">删除</el-button></div>
        </article>
      </div>
    </div>
    <el-dialog
      v-model="createDrawerOpen"
      title="新建用户"
      width="min(560px, 94vw)"
      align-center
    >
      <el-form
        ref="formRef"
        :model="form"
        :rules="createRules"
        label-position="top"
        @submit.prevent="save"
        ><el-form-item label="用户名" prop="username" required
          ><el-input
            v-model="form.username"
            clearable
            @blur="form.username = form.username.toLowerCase()"
          />
          <p class="hint">3–50 位，可用小写字母、数字和 @._-</p></el-form-item
        ><el-form-item label="显示名称" prop="displayName" required
          ><el-input v-model="form.displayName" clearable
        /></el-form-item>
        <el-form-item label="头像">
          <div class="avatar-upload">
            <el-avatar :size="56" :src="form.avatarBase64">{{ avatarFallback(form) }}</el-avatar>
            <div>
              <el-upload :auto-upload="false" :show-file-list="false" :accept="AVATAR_ACCEPT" :on-change="selectCreateAvatar"
                ><el-button>选择图片</el-button></el-upload>
            <p class="hint">仅支持 JPG/JPEG、PNG、WebP，图片不超过 10 MB</p>
            </div>
          </div>
        </el-form-item>
        <div class="form-grid">
          <el-form-item label="邮箱"
            ><el-input v-model="form.email" clearable /></el-form-item
          ><el-form-item label="性别"
            ><el-select v-model="form.gender"><el-option label="未知" :value="0" /><el-option label="男" :value="1" /><el-option label="女" :value="2" /></el-select
          ></el-form-item>
        </div>
        <el-form-item label="初始密码" prop="password" required
          ><el-input v-model="form.password" type="password" show-password />
          <p class="hint">12–64 个字符，UTF-8 不超过 72 字节</p></el-form-item
        ><el-form-item label="状态"
          ><el-radio-group v-model="form.status"
            ><el-radio-button value="ENABLED">启用</el-radio-button
            ><el-radio-button value="DISABLED"
              >禁用</el-radio-button
            ></el-radio-group
          ></el-form-item
        ></el-form
      >
      <template #footer
        ><el-button :disabled="saving" @click="createDrawerOpen = false">取消</el-button
        ><el-button type="primary" :loading="saving" @click="save">创建用户</el-button></template
      >
    </el-dialog>
    <el-dialog v-model="editDrawerOpen" title="编辑用户" width="min(520px, 94vw)" align-center>
      <el-form label-position="top">
        <el-form-item label="显示名称" required><el-input v-model="editForm.displayName" clearable /></el-form-item>
        <el-form-item label="头像">
          <div class="avatar-upload">
            <el-avatar :size="56" :src="editForm.avatarBase64">{{ avatarFallback({ username: editingUser?.username || '', displayName: editForm.displayName }) }}</el-avatar>
            <div>
              <el-upload :auto-upload="false" :show-file-list="false" :accept="AVATAR_ACCEPT" :on-change="selectEditAvatar"><el-button>选择图片</el-button></el-upload>
            <p class="hint">仅支持 JPG/JPEG、PNG、WebP，图片不超过 10 MB</p>
            </div>
          </div>
        </el-form-item>
        <el-form-item label="邮箱"><el-input v-model="editForm.email" placeholder="填写新邮箱；留空则不修改" clearable /><p class="hint">出于隐私保护，当前邮箱不会回显。</p></el-form-item>
        <el-form-item label="性别"><el-select v-model="editForm.gender"><el-option label="未知" :value="0" /><el-option label="男" :value="1" /><el-option label="女" :value="2" /></el-select></el-form-item>
      </el-form>
      <template #footer><el-button :disabled="savingEdit" @click="editDrawerOpen = false">取消</el-button><el-button type="primary" :loading="savingEdit" @click="saveEdit">保存</el-button></template>
    </el-dialog>
    <el-dialog v-model="avatarPreviewOpen" title="头像预览" width="min(420px, 94vw)" align-center>
      <div v-if="avatarPreviewUser" class="avatar-preview-content">
        <el-avatar class="avatar-preview-image" :size="280" :src="avatarPreviewUser.avatarBase64">{{ avatarFallback(avatarPreviewUser) }}</el-avatar>
        <strong>{{ avatarPreviewUser.displayName || avatarPreviewUser.username }}</strong>
        <span class="mono">{{ avatarPreviewUser.username }}</span>
      </div>
    </el-dialog>
    <el-dialog
      v-model="detailDrawerOpen"
      title="用户详情"
      width="min(700px, 94vw)"
      align-center
    >
      <template v-if="selectedUser"
        ><div class="detail-title">
          <div class="user-summary">
            <el-avatar :size="48" :src="selectedUser.avatarBase64">{{ avatarFallback(selectedUser) }}</el-avatar>
            <div>
            <h2>{{ selectedUser.username }}</h2>
            <p>{{ selectedUser.displayName }}</p>
            </div>
          </div>
          <StatusTag :status="selectedUser.status" />
        </div>
        <el-tabs
          ><el-tab-pane label="基本资料"
            ><el-descriptions :column="1" border
              ><el-descriptions-item label="所属应用">{{ selectedUser.appName }}</el-descriptions-item
              ><el-descriptions-item label="邮箱">{{
                selectedUser.email
              }}</el-descriptions-item
              ><el-descriptions-item label="性别">{{
                genderLabel(selectedUser.gender)
              }}</el-descriptions-item
              ><el-descriptions-item label="更新时间">{{
                selectedUser.updatedAt
              }}</el-descriptions-item></el-descriptions
            ></el-tab-pane
          ><el-tab-pane label="角色"
            ><el-alert
              title="角色只可从当前应用中选择；保存后立即生效。"
              type="info"
              :closable="false"
            />
            <div class="role-tools">
              <span>已选择 {{ selectedRoleIds.length }} 项</span>
              <el-button
                link
                type="primary"
                :disabled="!roles.length"
                @click="toggleAllRoles"
                >{{ allRolesSelected ? "全不选" : "全选" }}</el-button
              >
            </div>
            <el-checkbox-group v-model="selectedRoleIds" class="role-list"
              ><el-checkbox
                v-for="role in roles"
                :key="role.id"
                :value="role.id"
                >{{ role.name }}（{{ role.code }}）</el-checkbox
              ></el-checkbox-group
            ><el-button type="primary" class="save-roles" :loading="savingRoles" @click="saveRoles"
              >保存角色授权</el-button
            ></el-tab-pane
          ></el-tabs
        ></template
      >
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
  grid-template-columns: 160px 140px 120px minmax(8px, 1fr) auto auto;
  gap: 10px;
}
.spacer {
  min-width: 8px;
}
.status-filter :deep(.el-select__placeholder) {
  color: var(--text-secondary);
}
.pagination {
  display: flex;
  justify-content: flex-end;
  padding: 14px 0 0;
}
.record-head,
.record-meta,
.detail-title {
  display: flex;
  justify-content: space-between;
  gap: 12px;
}
.record-actions {
  display: flex;
  gap: 12px;
  margin-top: 10px;
}
.user-summary,
.avatar-upload {
  display: flex;
  align-items: center;
  gap: 10px;
}
.avatar-preview-trigger {
  position: relative;
  display: inline-flex;
  width: 50px;
  height: 50px;
  padding: 0;
  overflow: hidden;
  border: 0;
  border-radius: 50%;
  background: transparent;
  cursor: pointer;
}
.avatar-preview-mask {
  position: absolute;
  inset: 0;
  display: grid;
  place-items: center;
  color: #fff;
  background: rgb(15 23 42 / 62%);
  opacity: 0;
  transition: opacity 0.18s ease;
}
.avatar-preview-trigger:hover .avatar-preview-mask,
.avatar-preview-trigger:focus-visible .avatar-preview-mask {
  opacity: 1;
}
.avatar-preview-trigger:focus-visible {
  outline: 2px solid var(--primary);
  outline-offset: 2px;
}
.avatar-preview-content {
  display: grid;
  justify-items: center;
  gap: 10px;
  padding: 4px 0 12px;
}
.avatar-preview-image {
  border: 1px solid var(--border);
}
.avatar-upload {
  min-height: 56px;
}
.record-head p,
.record-meta {
  margin: 4px 0 0;
  color: var(--text-secondary);
}
.form-grid {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 12px;
}
.hint {
  margin: 4px 0 0;
  color: var(--text-secondary);
  font-size: 12px;
}
.role-list {
  display: grid;
  gap: 8px;
  margin-top: 14px;
}
.role-tools {
  display: flex;
  align-items: center;
  gap: 12px;
  margin-top: 14px;
  color: var(--text-secondary);
  font-size: 13px;
}
.save-roles {
  margin-top: 16px;
}
@media (max-width: 900px) {
  .filter {
    grid-template-columns: 1fr 1fr;
  }
}
@media (max-width: 767px) {
  .content {
    padding: 14px;
  }
  .filter {
    grid-template-columns: 1fr;
  }
  .desktop-table {
    display: none;
  }
  .form-grid {
    grid-template-columns: 1fr;
  }
}
</style>
