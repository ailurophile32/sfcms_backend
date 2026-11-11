# NAUTHM 门户单点登录接入说明

适用于 2026-11-11 的 LtpaToken 接入。替换历史 AUTH_USER 工号 Cookie 登录，不提供 AUTH_USER 回退；原 JWT、应用 Cookie、账号密码登录和权限体系继续复用。不新增依赖，不变更数据库。

## 登录链路

1. 用户登录集团门户，在新标签页打开 `http://sgpcms.shanghai-electric.com/` 进入监造系统。
2. 前端同源 `POST /api/sso/login`，body 为 `{}`，浏览器自动携带 Cookie。前端不读取门户令牌、不调用集团接口、不持有接口密码或网关 Key。
3. Nginx 将 `/api/sso/login` 转发到 Java `/sso/login`，保留 Host、Origin、Cookie 和 Set-Cookie。接口沿用 `X-SFJZ-Request: 1` / Fetch Metadata / Origin 的同源保护，不通过放开 CORS 解决 Cookie 问题。
4. 后端读取唯一的 `LtpaToken`，名称大小写兼容接口资料中的 `Ltpatoken`。多个匹配 Cookie、空值、控制字符或超过 8192 字符均拒绝；令牌原值不做 URL 解码或空白修剪。
5. 后端向配置的 NAUTHM_ACCOUNT_01 地址发送 JSON POST。`Authorization` 为 `Basic Base64(应用编码:接口账号:接口密码)`；网关 Key 从独立配置项读取，经 URL 编码后拼接为查询参数 `?X-Sec-App-Auth-Key=...`，不重复放入 Header。按用户最新确认的成功请求使用应用编码 `SGPSPC`、接口账号 `SGPSPC2AUTH`。
6. 请求包含 `token`、`hasCompanyInfo=false`、`hasAuthInfo=false`、`logInfo.ip`、`logInfo.host`。不提交用户域密码；不转发整组浏览器 Cookie。
7. 仅接受 HTTP 200、JSON 布尔 `isError=false`、有效字符串 `account.code`，并要求 `account.isLocked=false`、`account.isLeaved=false`。缺字段、错误类型、锁定或离职均拒绝；不使用上游 `token` 代替本地 JWT，不将上游 message 原样回显。
8. 工号按字符串匹配 `sys_user.user_name`，保留前导零和字母。不自动创建用户、不自动授权；用户不存在/删除/停用时沿用本地拒绝逻辑。成功复用现有角色权限、登录审计、JWT 签发和 `AuthToken` HttpOnly Cookie。

公开接口仍返回原 `{code,msg,token}`，成功 code 为 200；失败不返回 token。门户校验之前的失败只记一次 SSO 阶段审计，本地账号验证的成功或失败继续由 `SysLoginService` 记录。

## 后端配置

完整 SSO 配置统一放在 `application-release.yml`，默认 `sso.enabled=true`，激活 `release` 后加载；通用 `application.yml` 不再保存 SSO 配置或凭据。未配置 SSO 的环境按代码默认关闭，Desktop 继续显式关闭。若服务器有更高优先级的外置配置写了 `sso.enabled: false`，需要同步修改该有效值。以下片段仅供需要完整外置配置时合并使用，不要覆盖数据库、token 或其他配置，也不要创建两个同名 `sso:` 顶层节点。

```yaml
sso:
  enabled: true
  frontend-login-path: /user/login
  nauthm:
    # 只填写基础地址，网关 Key 由客户端自动拼接。
    login-url: http://xapi.db.ad01.sec.com/apigateway/NAUTHM/NAUTHM/services/api/account/login
    app-code: SGPSPC
    username: SGPSPC2AUTH
    password: "${SSO_NAUTHM_PASSWORD}"
    app-auth-key: "${SSO_NAUTHM_APP_AUTH_KEY}"
    # 服务器名或IP，可按实际部署填写；留空使用请求到达的本机地址。
    log-host: ""
    connect-timeout-ms: 2000
    read-timeout-ms: 5000
```

按用户本次明确要求，后端 `liangyu-admin/src/main/resources/application-release.yml` 已填写提供的接口账号、密码和网关 Key，保留环境变量覆盖能力；本说明和测试不重复保存真实凭据。上方是外置配置示例，如采用此片段，需设置两个环境变量，或在服务器 YAML 对应字段中填写实际值。凭据只供后端使用，不传给前端。配置修改后以 `--spring.profiles.active=release` 重启 Java。原 `token.secret` 与上述接口密码不是同一个配置，不需要因本次接入更换。

JAR 内同时支持 `SSO_ENABLED`、`SSO_NAUTHM_LOGIN_URL`、`SSO_NAUTHM_APP_CODE`、`SSO_NAUTHM_USERNAME`、`SSO_NAUTHM_LOG_HOST`、`SSO_NAUTHM_CONNECT_TIMEOUT_MS`、`SSO_NAUTHM_READ_TIMEOUT_MS` 环境变量。地址及整组接口凭据已按用户最新调通结果更新为 `xapi.db.ad01.sec.com/apigateway` 和 SGPSPC 账号，不再沿用此前的 UAT 配置。

以后更换接口配置，只修改 `application-release.yml` 中的 `login-url`、`app-code`、`username`、`password`、`app-auth-key`；不要手写 Authorization，也不要把网关 Key 同时写入 login-url 查询串。修改服务器实际加载的外置 YAML 后重启即可；修改源码资源文件时需要重新打包并部署。环境变量若有同名覆盖，应一并更新。

缺少认证配置时 SSO 返回明确错误，不影响未启用 SSO 环境的应用启动或密码登录。默认连接 2 秒、读取 5 秒，前端现有等待上限 8 秒；若调整后端超时，应同时核对前端和反代超时。客户端不重试、不跟随 HTTP 重定向；响应上限 64 KiB，不落库保存门户令牌、NAUTHM 返回令牌或用户资料。

## 域名与代理就绪条件

用户已确认业务入口为 `http://sgpcms.shanghai-electric.com/`。该主机名符合门户 Cookie 的 `.shanghai-electric.com` 域名范围，后端无需写死域名。浏览器还会检查 Cookie 的 Path、Secure 等属性；若 LtpaToken 设置了 Secure，必须使用 HTTPS 入口，HTTP 不会携带该 Cookie。直接访问 `10.16.88.235` 不会自动携带门户 Cookie，即使使用同一浏览器的新标签页。

现场配置目标如下，DNS 解析和 Nginx 生效状态尚未通过内网核验：

| 项目 | 配置目标 |
| --- | --- |
| 门户新标签页链接 | `http://sgpcms.shanghai-electric.com/` |
| 内网 DNS | `sgpcms.shanghai-electric.com` 指向现部署服务器 `10.16.88.235`；如另有入口网关，由现场按实际拓扑配置 |
| Nginx 站点 | 对应站点 `server_name sgpcms.shanghai-electric.com;`，当前入口使用端口 80 |
| 浏览器 SSO 请求 | `POST http://sgpcms.shanghai-electric.com/api/sso/login` |
| Java 上游 | `http://127.0.0.1:8080/sso/login`，沿用 `/api/` 去前缀代理 |

业务域名与 `sso.nauthm.login-url` 是两个不同用途的地址；不要把 NAUTHM 配置改成业务域名，也不需要修改相对路径 `/user/login`。如现场启用 HTTPS，应同步更新门户链接与站点协议。

Java 后端仍可监听本机 `127.0.0.1:8080`。反代保留 Cookie 和原 Host/Origin，正确传递真实客户端 IP 及协议，按已有可信代理边界设置；不要让客户端直接访问后端并伪造转发头。`logInfo.ip` 复用项目 `IpUtils`；如不能接受本机环回地址作为服务器日志地址，显式配置 `log-host`。

新系统不会把 LtpaToken 转为 AUTH_USER，也不依赖旧 IIS Windows Authentication/桥接票据脚本。退出仅清除本系统 AuthToken 和会话，不删除门户 Cookie、不声称集团全局退出；保留前端主动退出及过期后的自动回登阻止。

## 失败与验收

| 情况 | 结果 |
| --- | --- |
| SSO 关闭或配置不全 | 503，不调用本地账号登录 |
| 缺失/重复/非法 Cookie、来源不合法 | 403，不调用 NAUTHM 或本地账号登录 |
| NAUTHM isError=true、锁定或离职 | 403，不签发本地 Token |
| NAUTHM 非 200、重定向、连接失败、无效/过大响应 | 502，不回显外部响应或凭据 |
| 连接或读取超时 | 504，不自动重试 |
| 本地工号不存在、删除或停用 | 沿用本地登录异常和审计，不签发 Token |

同源 SSO 验证失败会清除应用 AuthToken，不清除门户 LtpaToken；跨源请求直接拒绝，不改浏览器 Cookie。

本地验证命令（JDK 21，全部集团调用由本机 HTTP stub 替代）：

```powershell
# 后端仓库
mvn -o -Prelease -pl liangyu-admin -am test "-Dtest=NauthmConfigurationTest,NauthmLoginServiceTest,SysLoginControllerSsoTest,SysLoginServiceSsoTest" "-Dsurefire.failIfNoSpecifiedTests=false"
# 前端仓库
.\node_modules\.bin\jest.cmd src/services/system/auth.sso.test.ts src/pages/User/Login/index.test.tsx src/utils/sso.test.ts src/requestErrorConfig.sso.test.ts src/components/RightContent/AvatarDropdown.sso.test.tsx --runInBand --silent
```

现场仍需验证：真实接口连通及凭据、成功/过期门户令牌、Cookie 随业务域名请求传递、本地不存在/停用工号、权限一致性、密码登录及退出后不会立即自动回登。只记录脱敏结果，不保存 Cookie、Authorization、请求体或原始 NAUTHM 响应。本地测试通过不等于生产已部署或内网联调通过。

回退时将有效配置 `sso.enabled` 改为 false 并重启，恢复仅密码登录入口；这不撤销已有 JWT 会话。无需数据库回滚 SQL，不通过恢复 AUTH_USER 信任模式绕过认证。
