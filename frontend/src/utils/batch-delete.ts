import { ElMessageBox } from "element-plus";
import { createDeleteConfirmMessage, deleteConfirmOptions } from "./delete-confirm";

export interface BatchDeleteResult {
  successCount: number;
  failureCount: number;
}

interface ConfirmBatchDeleteOptions<T> {
  items: T[];
  title: string;
  detail: string;
  impact: string;
  remove: (item: T) => Promise<unknown>;
  confirmationText?: string;
}

/** 统一执行批量删除确认，并统计成功与失败数量，允许页面处理部分成功的结果。 */
export async function confirmBatchDelete<T>({
  items,
  title,
  detail,
  impact,
  remove,
  confirmationText,
}: ConfirmBatchDeleteOptions<T>): Promise<BatchDeleteResult | null> {
  if (!items.length) return null;

  try {
    const message = createDeleteConfirmMessage({ detail, impact });
    if (confirmationText) {
      await ElMessageBox.prompt(message, title, {
        ...deleteConfirmOptions,
        inputPlaceholder: `请输入 ${confirmationText} 确认`,
        inputValidator: (value) => value === confirmationText || "确认内容不匹配",
      });
    } else {
      await ElMessageBox.confirm(message, title, deleteConfirmOptions);
    }
  } catch {
    return null;
  }

  const results = await Promise.allSettled(items.map((item) => remove(item)));
  const successCount = results.filter((result) => result.status === "fulfilled").length;

  return {
    successCount,
    failureCount: results.length - successCount,
  };
}
