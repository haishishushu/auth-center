# Auth Center Spring Boot Starter

业务服务通过 Maven 依赖、YAML 配置和 `@AccessControl` 注解接入 Auth Center 的远程权限校验。

## 安装与依赖

在本模块目录执行：

```powershell
mvn install
```

### Windows 安装到本地 Maven 仓库

在 Windows PowerShell 中进入本模块目录后执行以下命令，即可编译并安装当前
Starter 到本机 Maven 仓库：

```powershell
cd C:\Users\ning\Desktop\develop\auth-center\auth-center-spring-boot
mvn clean install
```

安装成功后，构件会位于本机仓库的以下目录：

```text
C:\Users\ning\.m2\repository\io\github\haishishushu\auth-center-spring-boot\0.1.0-SNAPSHOT\
```

业务服务添加依赖：

```xml
<dependency>
    <groupId>io.github.haishishushu</groupId>
    <artifactId>auth-center-spring-boot</artifactId>
    <version>0.1.0-SNAPSHOT</version>
</dependency>
```

每次修改本模块代码后，都需要再次执行 `mvn clean install`，以更新本地仓库中
的 `0.1.0-SNAPSHOT` 构件。若业务服务仍使用旧缓存，可在业务服务目录执行：

```powershell
mvn clean package -U
```

`-U` 会强制 Maven 检查并更新本地的 SNAPSHOT 依赖。

## 配置

```yaml
auth-center-service:
  server-url: http://auth-center:8080
  api-key: ${AUTH_CENTER_PERMISSION_SYNC_KEY}
  # 连接/读取超时（默认 2s / 3s），认证中心无响应时受保护接口返回 503
  connect-timeout: 2s
  read-timeout: 3s
```

`api-key` 必须是当前业务应用自己的 Key，不能使用管理应用 Key。生产环境应从环境变量或密钥管理服务注入，禁止写入代码仓库。

如果业务接口使用了具体权限，API Key 需具备 `PERMISSION_CHECK` 范围；仅使用“需要登录”模式时，API Key 需具备 `INTROSPECT` 范围。

## 注解用法

```java
// 只要求登录
@AccessControl
@GetMapping("/orders/mine")
public List<Order> mine() {
}

// 要求指定权限
@AccessControl(permission = "order:delete")
@DeleteMapping("/orders/{id}")
public void delete(@PathVariable Long id) {
}

// 完全公开
@AccessControl(mode = AccessMode.PUBLIC)
@GetMapping("/products")
public List<Product> products() {
}
```

注解也可放在 Controller 类上作为默认规则；方法上的注解优先级更高。未标注注解的接口不会被 Starter 改变访问行为。

远程认证中心不可用时，Starter 返回 `503` 并拒绝受保护接口，避免鉴权故障导致越权放行。
