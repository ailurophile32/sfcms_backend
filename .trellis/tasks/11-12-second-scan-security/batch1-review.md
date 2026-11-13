# 当前状态：批次 1 已撤回

2026-11-12，用户明确要求不修改 YAML。六份 YAML 已恢复；此前出站白名单的 YAML 增补也已撤回。仅为批次 1 新增的启动门禁、注册、测试及 JAR 检查脚本均已移除，原有配置测试恢复。其他源码整改保留。下文为历史过程记录，不是当前部署要求或当前验证结论。

---

# 批次 1：发布凭据与配置审阅

## 范围与基线

按用户提供的 `sfjzcms-Codex整改提示词.txt` 批次 1 执行。工作区未发现同名文件，读取的是用户指定的 Downloads 附件。文档中的“建议误报复核”不覆盖用户“以 PDF 为准”的要求；233 条告警仍需同口径复扫，批次 1 为报告外的配置缺口，不能据此销掉报告中的告警。HRP 协议仍按前文暂缓。

| 仓库 | 分支 | 本轮起点 HEAD |
| --- | --- | --- |
| sfjzcms | Pgsql | f143997072abe119b6c69f18bb24b3ca41131229 |
| sfjzcms_ui | Pgsql | f7c07cf988778f1f7dddb8ee43b38822a352083d |

保留前文已形成的后端 SQL、文件、网络、日志整改及新增测试，保留前端 `src/requestErrorConfig.ts` 修改和原有未跟踪 `dist.tar.gz`。本批不提交、不推送、不改数据库、不启动业务服务、不发布、不轮换现场凭据。最终 JAR 基于当前工作树，**也包含前文修改，不能视为只含批次 1 的独立生产发布包**。

## 可审阅的 diff 摘要

| 文件 | 本批变化 |
| --- | --- |
| `liangyu-admin/src/main/resources/application.yml` | `token.secret` 改为运行时 `SFJ_TOKEN_SECRET`；修正外置配置注释。此前新增的出站白名单保留，不属于本批。 |
| `application-release.yml` | 数据库账号/口令复用 `BASE_DB_USERNAME`、`BASE_DB_PASSWORD`；SSO 两项秘密取消非空回退；Druid 账号/口令外置，增加显式控制台开关。 |
| `application-dev.yml`、`application-localhost.yml`、`application-test.yml` | 数据库口令取消非空回退，Druid 账号/口令外置，控制台保留原启用策略。 |
| `application-desktop.yml` | 数据库口令、签名密钥保留既有变量名，取消固定回退；不自行生成每次启动变化的密钥。 |
| `liangyu-admin/src/main/java/com/liangyu/config/RequiredCredentialsEnvironmentPostProcessor.java` | 配置加载后、数据源初始化前校验必需配置；SSO、Druid、从库按开关校验，异常只含键名，不附带绑定异常。 |
| `liangyu-admin/src/main/resources/META-INF/spring.factories` | 注册 Spring Boot 配置校验。 |
| `liangyu-admin/src/test/java/com/liangyu/config/RequiredCredentialsConfigurationTest.java` | 配置继承、缺参、空值、未解析占位符、开关、外置覆盖、真实 Boot 配置加载链回归。 |
| `liangyu-admin/src/test/java/com/liangyu/web/controller/system/NauthmConfigurationTest.java` | 改为显式测试注入并隔离构建机环境，不再依赖仓库自带凭据。 |
| `tools/security/verify_packaged_credentials.py` | 核验最终 JAR 所有 application 配置资源与源码一致，只有 Maven profile 替换；检查凭据占位符和构建标记未入包。 |

父 POM 已配置 `maven-resources-plugin.useDefaultDelimiters`，只处理 `@` 构建分隔符，未重复修改 POM。Spring `${…}` 留给运行时解析。

## 部署变量对照表（不记录值）

| 配置键 | 环境变量 | 适用范围 | 注入时机与位置 |
| --- | --- | --- | --- |
| `token.secret` | `SFJ_TOKEN_SECRET` | 所有 profile 必需 | 应用启动前，受控服务环境或受限外置配置；多实例保持一致 |
| `spring.datasource.druid.master.username` | `BASE_DB_USERNAME` | release 必需；dev/localhost/test 沿用已有变量 | 同上 |
| `spring.datasource.druid.master.password` | `BASE_DB_PASSWORD` | release/dev/localhost/test 必需 | 同上 |
| `spring.datasource.druid.master.username` | `SFJ_PG_USERNAME` | desktop 沿用已有变量 | 安装器/桌面启动器或现有外置配置 |
| `spring.datasource.druid.master.password` | `SFJ_PG_PASSWORD` | desktop 必需 | 安装后保存，由每次启动读取；需与该安装的数据库一致 |
| `spring.mail.password` | `SFJZ_TEST_MAIL_PASSWORD` | test，邮件启用且未暂停、SMTP 认证开启时必需 | 应用启动前注入；停用时不要求 |
| `spring.datasource.druid.statViewServlet.enabled` | `DRUID_STAT_VIEW_ENABLED` | release/dev/localhost/test，保留原启用策略 | 启动前显式设置；desktop 原配置继续关闭 |
| `spring.datasource.druid.statViewServlet.login-username` | `DRUID_LOGIN_USERNAME` | 控制台启用时必需 | 应用启动前注入 |
| `spring.datasource.druid.statViewServlet.login-password` | `DRUID_LOGIN_PASSWORD` | 控制台启用时必需 | 应用启动前注入 |
| `sso.enabled` | `SSO_ENABLED` | release，保留原默认策略 | 应用启动前设置 |
| `sso.nauthm.password` | `SSO_NAUTHM_PASSWORD` | SSO 启用时必需 | 对端准备好后、应用启动前注入 |
| `sso.nauthm.app-auth-key` | `SSO_NAUTHM_APP_AUTH_KEY` | SSO 启用时必需 | 同上 |
| `sso.nauthm.login-url`、`sso.nauthm.app-code`、`sso.nauthm.username` | `SSO_NAUTHM_LOGIN_URL`、`SSO_NAUTHM_APP_CODE`、`SSO_NAUTHM_USERNAME` | 复用既有配置；SSO 启用时校验完整性 | 现场按原集成策略覆盖 |

从库启用时，同时要求 `spring.datasource.druid.slave.username`、`spring.datasource.druid.slave.password`，由受限外置配置或对应 Spring 环境变量提供。未增加从库功能或修改其默认开关。

**Jenkins：** 当前两个仓库没有 Jenkinsfile。本批不虚构流水线接入。生产秘密保存在 Jenkins 凭据库或部署平台，仅在部署/服务启动阶段注入目标进程；不要在 Maven 构建阶段注入，也不要通过 Maven `-D`、构建日志或制品保存真实值。Jenkins 临时环境不会自动成为已安装 Windows 服务或远程服务的环境，必须由部署步骤配置目标服务并重启。

**Docker：** 当前仓库没有 Dockerfile/Compose。容器创建/启动时注入上述变量，或挂载受限外置配置并通过 `SPRING_CONFIG_ADDITIONAL_LOCATION` 指定。不要写入 Dockerfile、构建参数或镜像层；仅挂载 secret 文件不会自动赋值给这些变量，需要配置挂载文件的 Spring 加载方式。

**配置优先级：** Maven profile 只设置打包默认 `spring.profiles.active`，运行时可覆盖。实际校验读取 Spring 合并后的环境，支持环境变量和外置 YAML；直接环境属性优先于配置文件，间接变量占位符还要服从对应属性最终来源。`application.yml` 的 `spring.config.activate.on-profile` 条件为非 release，因此 dev/localhost/test/desktop 继续导入用户目录下既有外置配置；release 不自动导入该文件。未读取或修改用户实际凭据文件。

## 业务影响、桌面端及切换

- 登录接口、JWT 算法、Cookie/Authorization 优先级、权限与数据库结构不变。`token.secret` 与原值相同时可维持既有签名兼容；安全轮换为新值后，旧 JWT 无法继续使用，需重新登录。不要为兼容把泄露的旧值写回源码。
- `token.secret` 同时用于 `SfWitnessMaterialService` 的上传回执。轮换时尚未保存的旧回执需要重新获取；已保存附件文件及数据库记录不因改配置删除。部署窗口需同时处理登录和在途回执。
- SSO 启用时，缺少必要凭据将提前阻止启动；正确注入时沿用原对端认证协议。SSO 关闭时无需 SSO 凭据，普通账号登录仍可用。未改 HRP 签名协议。
- Druid 控制台仍遵循原启用、认证及网络入口策略。启用却缺少账号或口令时不启动；关闭时不要求这两项。未擅自修改代理、网络白名单或生产运维入口；现场仍需核对实际暴露范围。
- dev/localhost/test 也不能再依赖仓库内的共享口令或默认签名密钥；需要已有外置配置/环境提供，或显式关闭不用的可选功能。
- desktop 未发现安装器工程或既有签名密钥生成实现。现有非 release 外置配置导入可以复用，但需补充 `SFJ_TOKEN_SECRET`。安装侧设计为：每次安装首次生成独立随机密钥（建议安全随机 64 字节的 Base64），写入该安装专用、仅运行身份可读的持久配置，启动时注入；升级/重启复用，克隆部署不共享。**当前代码不会自动生成该密钥，缺参会停止启动。** 安装器接入及真实许可证环境尚未验证。

切换顺序：由运维准备凭据及对端/数据库切换窗口 → 配置目标服务的运行环境 → 停止或排空旧实例 → 配合对端切换并启动新实例 → 核验普通登录、SSO、监控和在途资料 → 再扩容。不要混跑不同签名密钥的实例。失败时回退应用版本但继续沿用已验证的外部凭据；数据库或 SSO 凭据若已在对端轮换，回退应用不等于回退对端凭据，须按运维预案处理。

## 现场旧凭据轮换清单（仅键名）

实际使用过下列源码固定值/回退值的环境由运维单独安排轮换；本批没有执行轮换。

- `token.secret`
- `spring.datasource.druid.master.password`
- `spring.datasource.druid.statViewServlet.login-password`
- `sso.nauthm.password`
- `sso.nauthm.app-auth-key`
- `spring.mail.password`

涉及环境：release、dev、localhost、test，以及实际采用过旧默认值的 desktop。账号键名可作为凭据归属核对依据，本文不列旧值。

## 验证

最终测试与包检查结果见同目录 `batch1-validation.json`、`batch1-jar-audit.txt`。

实际执行了清理构建目录后的重编译，以及以下最终打包命令（从后端根目录运行，测试代理为本机已有依赖）：

```powershell
mvn -Prelease -pl liangyu-admin -am package `
  '-Dtest=RequiredCredentialsConfigurationTest,NauthmConfigurationTest,SysLoginControllerSsoTest,SysLoginServiceSsoTest,NauthmLoginServiceTest' `
  '-Dsurefire.failIfNoSpecifiedTests=false' `
  '-DargLine=-javaagent:C:/Users/ikunm/.m2/repository/net/bytebuddy/byte-buddy-agent/1.17.8/byte-buddy-agent-1.17.8.jar -DSFJ_LOG_DIR=target/batch1-test-logs' -q
```

构建进程额外注入了上述九个变量名对应的随机测试标记，同时覆盖同名 Maven 属性；未使用真实凭据。每次标记仅存在于该构建子进程，没有持久化其值。

| 测试类 | 数量 | 结果 |
| --- | --- | --- |
| `RequiredCredentialsConfigurationTest` | 21 | 全部通过 |
| `NauthmConfigurationTest` | 3 | 全部通过 |
| `SysLoginControllerSsoTest` | 11 | 全部通过 |
| `SysLoginServiceSsoTest` | 11 | 全部通过 |
| `NauthmLoginServiceTest` | 11 | 全部通过 |

总计 **57 项，失败 0、错误 0、跳过 0**。其中包括实际 Spring Boot 配置加载、真实临时外置 YAML 和隔离的 `SystemEnvironmentPropertySource` 环境变量映射优先级测试。所有测试凭据由夹具显式注入，不读取用户 Home 或构建机秘密。

包检查命令：

```powershell
python tools/security/verify_packaged_credentials.py `
  --jar liangyu-admin/target/liangyu-admin.jar --profile release --check-build-markers `
  --forbidden-env SFJ_TOKEN_SECRET BASE_DB_USERNAME BASE_DB_PASSWORD SFJ_PG_PASSWORD DRUID_LOGIN_USERNAME DRUID_LOGIN_PASSWORD SSO_NAUTHM_PASSWORD SSO_NAUTHM_APP_AUTH_KEY SFJZ_TEST_MAIL_PASSWORD
```

结果通过：六份 application 配置除构建 profile 替换外与源码逐字相同；检查所有秘密键无固定值/非空回退；应用资源及嵌套依赖中无构建测试标记。`META-INF/spring.factories` 和校验类均在最终 JAR 中。另以临时夹具验证正常包通过、配置被注入时拒绝、嵌套依赖被注入时拒绝，三项通过且夹具已清理。Python 语法检查及 `git diff --check` 通过。

调试中出现过 Mockito 动态挂载权限、测试日志目录权限、增量测试编译以及宿主环境污染旧配置测试的问题。最终采用显式测试代理、测试日志目录、清理构建后重编译，并隔离配置测试环境；最终结果以上表为准，不将中断/失败轮次算作通过。包检查器也已适配 Boot 将 `spring.factories` 放到 JAR 根目录的实际布局。

独立审查后的状态：本批配置无剩余已知 BLOCKER。WARN：当前仓库缺少实际 Jenkins/Docker/桌面安装器及授权运行库，现场切换待部署方；既有 `localdev` Maven profile 缺少对应配置文件，未把它当作受支持的 localhost 运行配置；`spring-boot:run` 的既有 `addResources` 与构建占位符组合尚未验证，本轮验收针对已过滤的配置和可执行 release JAR。未扩大修改这些历史构建入口。

未做真实 PostgreSQL 迁移门禁后的全应用启动、生产登录/SSO 联调、真实 Druid 浏览器验收、桌面安装/许可证回归或 Xcheck 复扫。配置启动夹具不等于业务系统完整启动成功。

注释门禁：已检查。本批未修改前端路由、页面、样式和接口，不新增前端构建要求；前文前端修改继续留待对应批次验证。

建议独立提交说明：`修复运行凭据默认值并增加启动与制品校验`。尚未提交；选择文件时需将 `application.yml` 的本批凭据修改与前文出站白名单修改分开审阅。
