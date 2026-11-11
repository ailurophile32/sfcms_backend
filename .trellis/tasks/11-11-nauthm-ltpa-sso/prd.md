# NAUTHM 门户令牌单点登录

## 已确认需求与范围

- 用户要求先实现接口，域名与门户入口随后在内网配置；本轮不访问真实内网接口。
- 后续补充：业务域名为 `http://sgpcms.shanghai-electric.com/`，已同步接入说明和现场 DNS/Nginx 配置目标；未核验内网解析或实际 Cookie 属性。
- 保留 `POST /sso/login`（前端 `/api/sso/login`）及原有 AjaxResult/JWT 响应。
- 仅从请求 Cookie 读取 `LtpaToken`，兼容接口资料中的名称大小写；不接受 AUTH_USER、请求体或 Header 中的工号作为认证依据。
- 后端 POST NAUTHM_ACCOUNT_01 login，按用户最终调通结果使用 `xapi.db.ad01.sec.com/apigateway`，Basic 原文为 `SGPSPC:SGPSPC2AUTH:接口密码`，网关 Key 编码后附加为查询参数 `X-Sec-App-Auth-Key`。完整 SSO 配置及最新接口凭据统一放入 application-release.yml，从通用 application.yml 移除，保留环境变量覆盖；本文和测试不重复真实凭据。
- 请求包含 token、hasCompanyInfo=false、hasAuthInfo=false、logInfo.ip/host；认证成功后按字符串 account.code 匹配 `sys_user.user_name`。
- 保留本地删除/停用校验、权限加载、Token 签发及单次登录审计。不新增用户，不改表；复用 sys_user、既有角色权限关系和 sys_auth_audit。
- 现有前端自动登录、密码登录、退出保护保持不变。旧 AUTH_USER 信任模式被替换，不设失败回退。

## 实施与验证

- [x] 核对现有前后端调用、接口资料和 JDK 21 / Spring Boot 4.0.6 / Maven 3.9.15。
- [x] 新增 NAUTHM 客户端与配置，接入 SysLoginController。
- [x] 验证 Cookie 边界、Basic/Header/body、上游拒绝/异常/超时、本地用户状态及权限复用。
- [x] 补充接入说明并完成聚焦 Maven 与前端登录测试、独立审查。

## 验收边界

未携带、重复或无效门户令牌不得请求本地账号登录；上游仅明确成功且提供有效工号、未锁定未离职时允许匹配；上游响应和异常不得将令牌/凭据写入响应或日志。保留跨源请求拒绝。配置不全时明确拒绝 SSO，不影响密码登录启动。

用户已通过工具调通新地址，当前代码调用及域名/Cookie 实际传递仍需在现场验收，不以模拟测试代替。原始起始 Git 状态：后端干净；前端仅有已有未跟踪 dist.tar.gz，保留。本次更新前后端仅 application-release.yml 已有用户修改（接口地址已换为 xapi），原样保留该地址及无关配置。

## 交付与验证结果

- 后端：NAUTHM 客户端、配置、SSO Controller、应用 Cookie 注释、回归测试及接入说明；未改 SQL/Mapper/本地角色权限算法。
- 前端：仅更新 `src/services/system/auth.ts` 的 SSO 注释；请求路径、参数、超时、路由、菜单、退出保护均复用。
- Maven：`mvn -o -Prelease -pl liangyu-admin -am test "-Dtest=NauthmConfigurationTest,NauthmLoginServiceTest,SysLoginControllerSsoTest,SysLoginServiceSsoTest" "-Dsurefire.failIfNoSpecifiedTests=false"`，最新 SGPSPC/网关查询参数调整后 BUILD SUCCESS，36 项测试通过；覆盖实际 release 配置、账号凭据环境覆盖、Basic 动态生成及网关 Key 特殊字符编码。
- Jest：既有 auth.sso、登录页、sso utils、requestErrorConfig.sso、AvatarDropdown.sso 五组聚焦测试，30 项通过。
- 实际 YAML 配置绑定、接口地址/应用编码/账号、凭据非空及环境覆盖通过；测试不输出真实凭据。
- 独立只读审查：BLOCKER 0、WARN 0、NIT 0；主代理核对关键认证、配置和审计路径。未访问真实内网接口，未执行浏览器验收，未部署。
- 后续按用户要求将整组 SSO 配置迁入 application-release.yml，默认启用；通用配置不含 SSO，未配置时按代码默认关闭，Desktop 保留显式关闭。现场须确保激活 release 且未被更高优先级外置配置关闭。旧 AUTH_USER 部署文档已标记历史并指向当前接入说明。
- 规范同步判断：外部接口事实集中记录于 `doc/NAUTHM-SSO-接入说明.md`；未修改与本需求无关的通用流程/数据库契约。
- 建议后端提交：`feat: 接入NAUTHM门户令牌单点登录`；前端提交：`docs: 更新门户令牌SSO请求说明`。未执行提交或推送。
- 本次最新接口配置调整仅影响后端；前端未修改，未重复前端测试。本次主代理聚焦复查：未发现阻塞问题；查询参数仅由单独网关 Key 配置构建，不接受 login-url 自带查询参数，不打印含 Key 的请求 URL，原有状态/权限/审计路径保持不变。建议本次提交：`fix: 更新NAUTHM正式接口配置及网关密钥传递`。
