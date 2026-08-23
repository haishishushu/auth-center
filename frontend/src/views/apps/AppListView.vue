<script setup lang="ts">
import { onMounted, reactive, ref } from "vue";
import { useRouter } from "vue-router";
import { ElMessageBox } from "element-plus";
import type { FormInstance, FormRules } from "element-plus";
import { notify } from "../../utils/notify";
import { createDeleteConfirmMessage, deleteConfirmOptions } from "../../utils/delete-confirm";
import { copyText } from "../../utils/clipboard";
import { permissionSyncLabel, permissionSyncTagType } from "../../utils/permission-sync";
import {
  CopyDocument,
  MoreFilled,
  Plus,
  Refresh,
  Search,
} from "@element-plus/icons-vue";
import {
  createApplication,
  deleteApplication,
  listApplications,
  updateApplicationStatus,
} from "../../api/admin";
import type { Application } from "../../types/models";
import StatusTag from "../../components/StatusTag.vue";

const router = useRouter();
const loading = ref(false);
const drawer = ref(false);
const submitting = ref(false);
const rows = ref<Application[]>([]);
const total = ref(0);
const query = reactive({ name: "", code: "", status: "", page: 1, size: 10 });
const form = reactive({ name: "", code: "", description: "" });
const formRef = ref<FormInstance>();
const rules: FormRules = {
  name: [
    { required: true, message: "请填写应用名称", trigger: "blur" },
    { min: 2, max: 100, message: "应用名称长度必须在 2 至 100 个字符之间", trigger: "blur" },
  ],
  code: [
    { required: true, message: "请填写应用编码", trigger: "blur" },
    {
      pattern: /^[A-Z][A-Z0-9_-]{2,49}$/,
      message: "3–50 位，大写字母开头，仅允许大写字母、数字、下划线和连字符",
      trigger: "blur",
    },
  ],
};

function openCreate() {
  Object.assign(form, { name: "", code: "", description: "" });
  drawer.value = true;
  formRef.value?.clearValidate();
}

async function load() {
  loading.value = true;
  try {
    const page = await listApplications(query);
    rows.value = page.records;
    total.value = page.total;
  } finally {
    loading.value = false;
  }
}

function search() {
  query.page = 1;
  void load();
}

function resetFilters() {
  Object.assign(query, { name: "", code: "", status: "", page: 1 });
  void load();
}

async function save() {
  if (submitting.value) return;
  const valid = await formRef.value?.validate().catch(() => false);
  if (!valid) return;
  submitting.value = true;
  try {
    const app = await createApplication({
      ...form,
      code: form.code.toUpperCase(),
    });
    drawer.value = false;
    notify.success("应用已创建");
    await router.push(`/apps/${app.id}/overview`);
  } catch (reason) {
    notify.apiError(reason, "创建应用失败");
  } finally {
    submitting.value = false;
  }
}

async function action(command: string, row: Application) {
  if (command === "enter") return router.push(`/apps/${row.id}/overview`);
  if (row.reserved) return notify.warning("系统保留应用不允许禁用或删除");
  if (command === "toggle") {
    const nextStatus = row.status === "ENABLED" ? "DISABLED" : "ENABLED";
    const actionText = nextStatus === "ENABLED" ? "启用" : "禁用";
    try {
      await ElMessageBox.confirm(
        row.status === "ENABLED"
          ? "全部 API Key 将立即失效，应用下用户会话将被撤销。"
          : "确认启用该应用？",
        "状态确认",
        { type: "warning" },
      );
    } catch {
      return;
    }
    try {
      await updateApplicationStatus(row.id, nextStatus);
      await load();
      notify.success(`应用已${actionText}`);
    } catch (reason) {
      notify.apiError(reason, `${actionText}应用失败`);
    }
  }
  if (command === "delete") {
    try {
      await ElMessageBox.confirm(
        createDeleteConfirmMessage({
          detail: `确认删除应用“${row.name}”？`,
          impact: "应用内必须没有用户、角色、权限和 API Key，才能删除。",
        }),
        "删除应用",
        deleteConfirmOptions,
      );
    } catch {
      return;
    }
    try {
      await deleteApplication(row.id);
      await load();
      notify.success("应用已删除");
    } catch (reason) {
      notify.apiError(reason, "删除应用失败：请先清空应用内的用户、角色、权限和 API Key");
    }
  }
}

onMounted(load);
</script>

<template>
  <div>
    <div class="content">
      <section class="filter page-section">
        <el-input
          v-model="query.name"
          placeholder="应用名称"
          clearable
        /><el-input
          v-model="query.code"
          placeholder="应用编码"
          clearable
        /><el-select v-model="query.status" placeholder="全部状态" clearable
          ><el-option label="启用" value="ENABLED" /><el-option
            label="禁用"
            value="DISABLED" /></el-select
        ><span /><el-button
          :icon="Refresh"
          @click="resetFilters"
          >重置</el-button
        ><el-button type="primary" :icon="Search" @click="search">查询</el-button
        ><el-button
          class="create-app"
          type="primary"
          :icon="Plus"
          @click="openCreate"
          >新建应用</el-button
        >
      </section>
      <section class="page-section desktop-table">
        <el-table v-loading="loading" :data="rows"
          ><el-table-column prop="name" label="应用名称" min-width="180"
          /><el-table-column label="应用描述" min-width="260"
            ><template #default="{ row }"
              ><span class="app-description" :title="row.description || '未填写描述'">{{ row.description || '未填写描述' }}</span></template
            ></el-table-column
          ><el-table-column label="应用编码" min-width="190"
            ><template #default="{ row }"
              ><span class="mono">{{ row.code }}</span
              ><el-button
                text
                circle
                aria-label="复制应用编码"
                @click="copyText(row.code)"
                ><el-icon
                  ><CopyDocument /></el-icon></el-button></template></el-table-column
          ><el-table-column label="状态" width="100"
            ><template #default="{ row }"
              ><StatusTag :status="row.status" /><el-tag
                v-if="row.reserved"
                size="small"
                type="info"
                class="reserved"
                >系统保留</el-tag
              ></template
            ></el-table-column
          ><el-table-column label="权限同步" min-width="160"
            ><template #default="{ row }"
              ><el-tag :type="permissionSyncTagType(row.permissionSync)" effect="light">{{ permissionSyncLabel(row.permissionSync) }}</el-tag>
              </template
            ></el-table-column
          ><el-table-column
            prop="createdAt"
            label="创建时间"
            min-width="170"
          /><el-table-column
            prop="updatedAt"
            label="更新时间"
            min-width="170"
          /><el-table-column label="操作" width="150" fixed="right"
            ><template #default="{ row }"
              ><el-button link type="primary" @click="action('enter', row)"
                >进入应用</el-button
              ><el-dropdown @command="(c: string) => action(c, row)"
                ><el-button text circle aria-label="更多操作"
                  ><el-icon><MoreFilled /></el-icon></el-button
                ><template #dropdown
                  ><el-dropdown-menu
                    ><el-dropdown-item
                      command="toggle"
                      :disabled="row.reserved"
                      :style="{ color: row.status === 'ENABLED' ? '#f56c6c' : '#67c23a' }"
                      >{{
                        row.status === "ENABLED" ? "禁用" : "启用"
                      }}</el-dropdown-item
                    ><el-dropdown-item
                      command="delete"
                      :disabled="row.reserved"
                      divided
                      class="danger-menu-item"
                      >删除</el-dropdown-item
                    ></el-dropdown-menu
                  ></template
                ></el-dropdown
              ></template
            ></el-table-column
          ></el-table
        >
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
        <article v-for="row in rows" :key="row.id" class="mobile-record">
          <div class="record-head">
            <div>
              <strong>{{ row.name }}</strong>
              <p class="mono">{{ row.code }}</p>
            </div>
            <StatusTag :status="row.status" />
          </div>
          <p class="app-description muted" :title="row.description || '未填写描述'">{{ row.description || '未填写描述' }}</p>
          <p><el-tag :type="permissionSyncTagType(row.permissionSync)" effect="light">权限目录：{{ permissionSyncLabel(row.permissionSync) }}</el-tag></p>
          <el-button link type="primary" @click="action('enter', row)"
            >进入应用</el-button
          >
        </article>
      </div>
    </div>
    <el-dialog
      v-model="drawer"
      title="新建应用"
      width="min(520px, 94vw)"
      align-center
      ><el-form ref="formRef" :model="form" :rules="rules" label-position="top" @submit.prevent="save"
        ><el-form-item label="应用名称" prop="name" required
          ><el-input v-model="form.name" clearable /></el-form-item
        ><el-form-item label="应用编码" prop="code" required
          ><el-input
            v-model="form.code"
            class="mono"
            clearable
            @blur="form.code = form.code.toUpperCase()"
          />
          <p class="hint">
            3–50
            位，大写字母开头，仅允许大写字母、数字和下划线。创建后不可修改。
          </p></el-form-item
        ><el-form-item label="描述"
          ><el-input
            v-model="form.description"
            type="textarea"
            :rows="4"
            maxlength="200"
            show-word-limit
            clearable /></el-form-item></el-form
      ><template #footer
        ><el-button :disabled="submitting" @click="drawer = false">取消</el-button
        ><el-button type="primary" :loading="submitting" @click="save"
          >创建并进入</el-button
        ></template
      ></el-dialog
    >
  </div>
</template>

<style scoped>
.content {
  padding: 24px;
}
.filter {
  padding: 14px;
  margin-bottom: 16px;
  display: grid;
  grid-template-columns: minmax(150px, 200px) minmax(150px, 190px) 140px minmax(
      0,
      1fr
    ) auto auto auto;
  gap: 10px;
}
.filter .el-button {
  white-space: nowrap;
}
.create-app {
  order: 0;
}
.reserved {
  margin-left: 6px;
}
.app-description {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.pagination {
  display: flex;
  justify-content: flex-end;
  padding: 14px 0 0;
}
.record-head {
  display: flex;
  justify-content: space-between;
  gap: 12px;
}
.muted,
.hint {
  color: var(--text-secondary);
}
.hint {
  margin: 4px 0 0;
  font-size: 12px;
}
:deep(.danger-menu-item) {
  color: var(--danger) !important;
}
@media (max-width: 780px) {
  .filter {
    grid-template-columns: 1fr 1fr 1fr;
  }
  .filter > span {
    display: none;
  }
  .create-app {
    grid-column: 1/4;
  }
}
@media (max-width: 767px) {
  .content {
    padding: 14px;
  }
  .desktop-table {
    display: none;
  }
}
@media (max-width: 560px) {
  .filter {
    grid-template-columns: 1fr;
  }
  .create-app {
    grid-column: 1;
  }
}
</style>
