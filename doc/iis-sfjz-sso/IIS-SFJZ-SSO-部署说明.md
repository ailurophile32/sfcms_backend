# AUTH_USER 登录与 JWT Header/Cookie 双通道部署说明

> 历史说明：2026-11-11 起当前代码改用 LtpaToken + NAUTHM，已不接受 AUTH_USER 登录。当前配置、域名要求及验收见 [NAUTHM 接入说明](../NAUTHM-SSO-接入说明.md)。下文保留用于追溯，不能作为新版 SSO 部署步骤。

## 历史 AUTH_USER SSO 方式

客户现有上游提供可信 `AUTH_USER=<工号>` Cookie。浏览器同源 POST `/api/sso/login`，代理转到 Java `/sso/login`；Java 按工号查询本地用户，调用原 `SysLoginService.ssoLogin()`、`TokenService` 返回 `{code,msg,token}`，同时下发包含同一个 JWT 的 `AuthToken` Cookie。

不再提供 `/sso/challenge`、`/sso/start`、`/sso/callback`、`/sso/exchange`，没有可切换的 ticket/bridge 模式；不需要部署本项目 `.ashx` 身份应用、配置桥接密钥或引入 Java LDAP/NTLM。现有 Spring Security、JWT 签名、会话缓存、角色/菜单/按钮/数据权限和密码登录均保留；密码登录成功也会下发同一种 JWT Cookie。

上线前逐项核对 [现场部署前提](现场部署前提.md)，特别是 AUTH_USER 来源、同源代理和同名 Cookie 隔离。后端信任客户提供的工号，不因“内网”而额外获得不可伪造保证。

## 配置和路由

后端只需按现场启用：

```text
SSO_ENABLED=true
```

默认 false，Desktop profile 固定关闭 SSO。可选 `SSO_FRONTEND_LOGIN_PATH` 只用于误访问后端 GET `/login` 时跳回前端，默认 `/user/login`，不是第二种 SSO 配置。原 `token.header/secret/expireTime` 继续沿用；不新增或替换 JWT 密钥。

移除部署环境遗留的 `SSO_MODE`、`SSO_BRIDGE_*`、`SSO_TICKET_SECRET` 以及 `sso.iis-check-url/ticket-ttl-seconds` 等旧参数。前端 `/api/sso/login` 与普通 `/api` 一样代理到 Java，必须移除此前给签名桥接配置的专用 IIS 子应用映射/代理排除规则，不能继续转给 login.ashx。

代理要保留原 Host、Origin、Cookie、Set-Cookie；前端、API 同源，不放开跨源 Cookie/CORS。现有 HTTP/IP 环境可以使用，不强制增加网站域名、证书。HTTPS 下 Secure 取决于后端感知到的安全连接；TLS 终止代理需按既有可信代理边界设置容器 scheme 信息。

## 两类 Cookie 与三种凭据携带方式

| 名称/方式 | 用途 |
| --- | --- |
| AUTH_USER Cookie | 客户提供的工号，只用于 SSO 登录，不作为业务请求凭据 |
| Authorization: Bearer &lt;JWT&gt; | 原有方式，优先级最高 |
| AuthToken: &lt;JWT&gt; Header | 兼容理化式请求头名称，但内容仍必须是监造 JWT，不接受理化 UUID |
| AuthToken=&lt;JWT&gt; Cookie | 两个 Header 都缺失时回退；HttpOnly、Path=/、SameSite=Lax、Max-Age=21600 |

显式 Header 无效不会回退 Cookie，也不会回退 AUTH_USER。Cookie 内不是 UUID，而是原 JWT；服务端仍使用 JWT 中的会话索引查原缓存、加载原权限。Cookie 六小时及业务请求续写不改变服务端会话有效期或缓存实现。原 RedisCache 当前实际使用进程内 MyCache，本次未修复其 TTL 行为或支持多实例。

Cookie-only 的 POST/PUT/PATCH/DELETE 等写请求要求同源：浏览器 Origin 与代理保留的 Host 对应，拒绝跨站及 same-site 跨源；无 Origin 的非浏览器 Cookie 客户端需显式 `X-SFJZ-Request: 1`。该 Header 是防跨源表单标记，不是密钥。原显式 JWT Header 客户端仍沿原方式工作。SSO 和 Cookie 注销同样检查来源，包括误用 GET 注销的情况。

## 前端和退出行为

- 前端不使用 JS 读取 AUTH_USER/HttpOnly JWT，登录请求 body 不提交账号；原 SSO 自动一次、手动重试、失败回退密码、Desktop 不 SSO 的行为保留。
- 有本窗口 Token 时继续发 Bearer；只有 JWT Cookie 时先隔离探测 `/api/getInfo`，确认已有会话再加载原用户和动态菜单。匿名首次访问不当成过期，不阻止首次 SSO；失效 Cookie 则进入过期登录页。
- 登录成功仍返回 token 并保留原 sessionStorage 流程。Header 优先保障原窗口身份；浏览器 Cookie 由同 Host 窗口共享，不承诺不同窗口的 Cookie 身份相互隔离。
- 注销撤销当前选定的应用会话并清除 AuthToken，不删除 AUTH_USER 或注销 Windows。退出/过期标记阻止本窗口自动 SSO，也阻止从残余 Cookie 启动；手动点击 SSO 或密码登录成功后解除。
- 服务端不可达时前端无法删除 HttpOnly Cookie，必须提示服务端注销未确认，不能声称全浏览器/所有设备均已退出。Cookie 恢复不会绕过本窗口退出标记。

## 验收、构建和回退

现场核验：已有可信 AUTH_USER 的正常用户成功；无 Cookie、重复 Cookie、Header/body 假工号失败；不存在/删除/停用用户失败；密码和 SSO 权限一致；只有 AuthToken Cookie 也能刷新业务页；无效 Header + 有效 Cookie 仍返回原 401；Cookie 写请求跨源失败；退出成功 Cookie 清除，退出失败本窗口不重入；关闭 SSO 后密码登录可用。

本地命令：

```powershell
# sfjzcms（JDK 21、Maven 3.9.15、Spring Boot 4.0.6；没有新增依赖/SQL）
mvn -pl liangyu-admin -am "-Dtest=*Sso*Test,SysAuthAuditControllerTest" "-Dsurefire.failIfNoSpecifiedTests=false" test
# sfjzcms_ui
.\node_modules\.bin\jest.cmd src/services/system/auth.sso.test.ts src/pages/User/Login/index.test.tsx src/utils/sso.test.ts src/requestErrorConfig.sso.test.ts src/components/RightContent/AvatarDropdown.sso.test.tsx src/routePermission.test.ts --runInBand
.\node_modules\.bin\max.cmd build
.\node_modules\.bin\playwright.cmd test -c e2e/sso.config.ts
```

浏览器回归运行真实构建页面、模拟 API，不连接客户 AD/IIS/数据库。实际结果、完整 diff 和后续提交状态见 [任务记录](../../../docs/changes/2026-10-22-cookie-sso.md)。代码提交不代表已部署，本说明不授权自动部署。

关闭 `SSO_ENABLED` 只停止新的 AUTH_USER 登录，不禁用已有 JWT 或密码登录 Cookie；若需撤回整个双通道功能，前后端回退到改造前配套版本，并由原应用会话管理方式撤销需要失效的会话。没有数据库迁移或回滚 SQL。

## 历史资产

原有 `check.ashx`、根 `web.config`、`deploy-sfjz-iis-sso-ticket.ps1` 和虚拟机 AD 实验文档保留作历史追溯，不代表当前后端仍支持旧票据端点，不能用于本次部署。此前本线程新增的 bridge 目录、桥接脚本、挑战/签名类和专属测试已清理，不能只切 mode 恢复。
