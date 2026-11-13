# 第三方固定令牌专项核对

## 本轮范围与结果

按用户最新授权检查第三方固定认证值，能明确定位的才迁移到后端 YAML；用户登录令牌不动、不构建、保留已有修改。HRP 签名协议继续暂缓变更。

检查时两个仓库均为 `Pgsql` 分支：后端 `f143997072abe119b6c69f18bb24b3ca41131229`，前端 `4f13cf1b53f267c361c28527e870ee7ed82e7ee3`。

本次静态检查未在生产 Java、JS、TS、TSX 中找到可以明确迁移的固定第三方认证值。计量、HRP、NAUTHM 和 SMTP 的认证值已由后端配置提供。不能为了产生代码变更而新建重复配置，或把动态用户令牌变成所有用户共享的配置值。

第三方令牌专项核对阶段仅新增本审查记录，未改业务源码、YAML、部署脚本或测试。随后用户要求按客户报告全量整改，新增方案与模板补充修复见 `customer-scan-remediation-plan.md`；此前未提交修改和前端已有制品均保留。

## 调用链证据

以下路径相对各自仓库；仅列配置键和环境变量名，不记录凭据值或内部地址。

| 接口/用途 | 源码证据 | 配置来源 | 结论 |
| --- | --- | --- | --- |
| 计量报告 | 后端 `liangyu-system/src/main/java/com/liangyu/system/service/SfMeteringReportClient.java:21`、`:78` | `integration.metering.api-key` → `METERING_API_KEY`，`application.yml:136` | 已通过 YAML 读取，代码和 YAML 均无固定密钥回退值 |
| HRP | 后端 `liangyu-system/src/main/java/com/liangyu/system/integration/hrp/HrpProperties.java:24`、`HrpClient.java:161` | `integration.hrp.sign-salt` → `HRP_SIGN_SALT`，`application-release.yml:72`、`application-test.yml:89` | Java 空默认，YAML 空回退；签名协议不变 |
| NAUTHM | 后端 `liangyu-framework/src/main/java/com/liangyu/framework/config/properties/NauthmProperties.java:20`、`:21`；`framework/web/service/NauthmLoginService.java:40`、`:49`、`:62`（同一 Java 源码根） | `sso.nauthm.password` → `SSO_NAUTHM_PASSWORD`；`sso.nauthm.app-auth-key` → `SSO_NAUTHM_APP_AUTH_KEY`，`application-release.yml:97`、`:98` | Java 默认为空，凭据已在 YAML，但 YAML 仍有固定回退值 |
| SMTP | 后端 `liangyu-system/src/main/java/com/liangyu/system/service/impl/SmtpMailClient.java:199`、`:200` | `spring.mail.username`、`spring.mail.password`；test profile 使用 `SFJZ_TEST_MAIL_PASSWORD`，`application-test.yml:8` | 客户端读取配置；test profile 的密码仍有固定回退值 |
| 归档链接 | 后端 `liangyu-system/src/main/java/com/liangyu/system/service/SfArchiveLinkClient.java:24`、`:34` | `archive.generateLinkUrl`、`archive.allowed-origins` | 当前调用没有固定认证令牌；账户参数来自当前登录用户 |
| IP 位置查询 | 后端 `liangyu-common/src/main/java/com/liangyu/common/utils/ip/AddressUtils.java:22`、`http/HttpUtils.java:82`（同一 utils 目录） | 通用 HTTP 请求 | 未发现第三方认证秘密 |

前端核对了 `src`、`config`、`public`、`mock`、`scripts`、`e2e`：

- `src/utils/sessionRequest.ts:53`、`src/services/planManagement/rca.ts:205`、`:226` 从当前用户会话读取令牌，本轮未改。
- `src/component/myOfficeEdit.tsx:40` 的插件绑定参数来自运行时存储，未发现固定值；当前仓库未定位其写入端，不能据此认定整条插件链路已验证。
- mock 登录凭据已由 `SFJZ_MOCK_*` 提供；测试/验收夹具中的令牌不能迁移为生产共享凭据。
- 外部脚本、图片、开发代理及 OpenAPI 配置未发现附带固定第三方认证值。未检查依赖包、历史提交、忽略文件及构建制品中的内容。

## 部署、兼容性和待处理凭据

本轮没有新增 Jenkins/Docker 变量，也没有修改登录、SSO、桌面端、接口或数据库行为。现有第三方凭据继续在后端进程/容器启动时通过环境或外置配置提供，不应注入前端编译环境。

仍需由现场管理的固定回退凭据单列如下：

- `sso.nauthm.password` / `SSO_NAUTHM_PASSWORD`。
- `sso.nauthm.app-auth-key` / `SSO_NAUTHM_APP_AUTH_KEY`。
- `spring.mail.password` / `SFJZ_TEST_MAIL_PASSWORD`（test profile）。

这三项已经在后端 YAML，不属于“从 Java/JS 移入 YAML”的新增迁移项。本轮未删除回退、未轮换、未切换部署配置。若要消除仓库中的固定秘密，应由现场先确认对应凭据是否有效及部署使用情况，安排注入/切换，再清理旧回退；仅改变存放文件不能消除凭据泄露风险。用户登录 `token.secret` 保持原状。

## 实际验证与限制

- 执行前后端源码检索和认证值来源追踪，复核上述客户端调用点及全部 application profile 的相关配置。
- 运行一次 Python 内存静态核验，共 10 项通过：计量配置绑定和环境引用、HRP Java 空默认和环境引用、NAUTHM 两项 Java 空默认及环境引用、Maven 过滤器两个配置约束。检查的是源码配置，不等同于运行时测试。
- `pom.xml:174` 的 `useDefaultDelimiters` 和 `pom.xml:176` 的 `delimiters` 表明现有资源过滤保留 Spring 运行时占位符。本轮未运行 Maven，未生成或检查新 JAR，不能宣称验证了新包中的实际内容。
- 本轮未运行单元测试、构建、浏览器测试、第三方联调或漏洞复扫；没有业务代码变更，不重复执行上一轮测试。
- 通过任务前文件摘要核对已有修改是否保持，审查记录不包含任何真实凭据值。

本结论只回答当前源码中可明确定位的第三方固定令牌，不将 PDF 的 JS 硬编码告警判为误报，也不减少未闭环告警数量。全部告警仍须按原报告逐项复核并取得复扫结果。
