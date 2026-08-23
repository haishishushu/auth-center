const roleNames: Readonly<Record<string, string>> = {
  SYSTEM_SUPER_ADMIN: '系统超级管理员',
}

export function roleDisplayName(roleCode: string) {
  return roleNames[roleCode] ?? roleCode
}
