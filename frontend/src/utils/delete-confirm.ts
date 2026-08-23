import { h } from "vue";

interface DeleteConfirmMessageOptions {
  detail: string;
  impact: string;
}

const normalTextStyle = {
  margin: "0",
  color: "#606266",
  lineHeight: "1.7",
};

const dangerTextStyle = {
  margin: "0",
  color: "#f56c6c",
  fontWeight: "600",
  lineHeight: "1.7",
};

/** 统一删除确认内容：明确业务影响，并以红色标出不可逆风险。 */
export function createDeleteConfirmMessage({
  detail,
  impact,
}: DeleteConfirmMessageOptions) {
  return h(
    "div",
    { style: { display: "grid", gap: "4px" } },
    [
      h("p", { style: normalTextStyle }, detail),
      h("p", { style: dangerTextStyle }, impact),
      h("p", { style: dangerTextStyle }, "删除后无法恢复。"),
    ],
  );
}

export const deleteConfirmOptions = {
  type: "error" as const,
  confirmButtonText: "删除",
  cancelButtonText: "取消",
  confirmButtonClass: "el-button--danger",
};
