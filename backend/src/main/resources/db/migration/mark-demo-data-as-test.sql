-- 自动生成的演示数据统一追加“（测试）”后缀，便于在管理端明确识别。
-- 仅处理 app_code 以 DEMO_ 开头的应用；系统保留管理应用及真实业务数据不受影响。
-- 每条更新均为幂等操作，后端启动时重复执行不会重复追加后缀。

UPDATE sys_application
SET app_name = CONCAT(app_name, '（测试）')
WHERE LEFT(app_code, 5) = 'DEMO_'
  AND app_name NOT LIKE '%（测试）';

UPDATE sys_user AS user_record
JOIN sys_application AS application_record ON application_record.id = user_record.app_id
SET user_record.display_name = CONCAT(user_record.display_name, '（测试）')
WHERE LEFT(application_record.app_code, 5) = 'DEMO_'
  AND user_record.display_name IS NOT NULL
  AND user_record.display_name NOT LIKE '%（测试）';

UPDATE sys_role AS role_record
JOIN sys_application AS application_record ON application_record.id = role_record.app_id
SET role_record.role_name = CONCAT(role_record.role_name, '（测试）')
WHERE LEFT(application_record.app_code, 5) = 'DEMO_'
  AND role_record.role_name NOT LIKE '%（测试）';

UPDATE sys_permission AS permission_record
JOIN sys_application AS application_record ON application_record.id = permission_record.app_id
SET permission_record.permission_name = CONCAT(permission_record.permission_name, '（测试）')
WHERE LEFT(application_record.app_code, 5) = 'DEMO_'
  AND permission_record.permission_name NOT LIKE '%（测试）';

UPDATE sys_api_key AS api_key_record
JOIN sys_application AS application_record ON application_record.id = api_key_record.app_id
SET api_key_record.name = CONCAT(api_key_record.name, '（测试）')
WHERE LEFT(application_record.app_code, 5) = 'DEMO_'
  AND api_key_record.name NOT LIKE '%（测试）';