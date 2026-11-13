# 计量报告加密整改与最新提交复核

日期：2026-11-13。对应 PDF：CWE325 第 7 条，P62，原 `SfMeteringReportClient.java:50`。

## 结论与基线

- CMS：`Pgsql`，`44ac68682cdf2c647133c90983be3e6d85e051cb`。
- 前端：`c7e85faeb04931a5dbbdd9157b751eb7b987b570`，本轮不修改前端；原有未跟踪包保留。
- 计量：`D:/MyProjects/sfjl/SFJL_dev/sfjl`，`dev`，`4a93a1f04aeb86417b0ca7b615cf910ed86a993b`。原有 `application.yml` 修改保留。
- 最新提交中的 7 处 `DigestUtils.sha256Hex` 仍生成普通 SHA-256，输出兼容原值，但没有增加加密或来源认证；不能据此认定 CWE325 清零或保证自动消警。
- 本批实际增加双方共同支持的 AES-256-GCM 响应加密和认证。原 SHA-256 只保留为文件版本/内容校验，数据库、历史 PDF、历史摘要不迁移。
- 代码完成不等于生产启用，也不等于 Xcheck 复扫通过。所有 PDF 条目继续保留“未复扫，未关闭”。

## 本批 diff 范围

CMS：修改 `SfMeteringReportClient.java`；新增 `WitnessReportEnvelope.java`、`WitnessReportEnvelopeTest.java`、`SfMeteringReportClientTest.java`。

计量：修改 `WitnessReportController.java`、`WitnessReportService.java`；新增 `integration/witness/WitnessReportEnvelope.java`、`WitnessReportTransport.java` 及两个对应测试。

补充本说明、验证记录和原整改台账第 7 条。没有改 YAML、POM、用户登录令牌、SSO、桌面授权、HRP 协议、数据库或前端接口。

## 协议与兼容边界

1. 原接口路径、查询参数、API Key 校验、正式报告选取规则不变。新请求增加版本头和随机请求标识；元数据和文件各生成一次请求标识。
2. 成功元数据整体加密，原外层 `status/body` 保留；加密模式下 `body` 为版本和 Base64 加密帧。业务错误维持原错误结构，由 HTTPS 保护，不宣称所有错误也使用 GCM。
3. 文件成功响应在传输时加密；CMS 认证解密后再校验原 SHA-256 与 PDF 标记，交给原业务保存流程。加密失败时不保存任何部分明文。
4. AES-256-GCM 使用独立 32 字节随机密钥、每次响应随机 12 字节 IV、128 位认证标签。请求标识绑定操作和完整参数，避免响应被替换到另一请求。
5. 加密帧为 4 字节版本标记、12 字节 IV、密文、16 字节标签。AAD 使用大端长度前缀 UTF-8 字段：协议版本、操作、请求标识、参数数量、各参数；查询绑定量具编号，文件绑定履历 ID、报告 ID 和原内容摘要。
6. CMS 配置传输密钥后，成功响应必须有效加密，不回退明文；计量端收到不完整/未知协议头或未配置加密密钥时也不会回退。旧客户端仅在计量端尚未要求加密时兼容。
7. CMS 加密模式要求 HTTPS，只有明确的本机回环主机允许 HTTP 联调；仍使用原证书验证，未关闭 TLS 校验。部署需确认入口证书和代理转发配置。
8. 元数据明文上限 1 MiB、加密外层响应上限 2 MiB；PDF 明文仍为 50 MiB，加密帧多 32 字节。计量端按实际读取字节限制文件大小，避免先检查大小再读取时文件增长造成超限。
9. 两类成功响应均禁止缓存。加密增加 CPU 和临时内存消耗，最大文件并发能力须在部署环境验证。

这是双方同步修改的响应保护协议；请求认证仍使用原 API Key 和 HTTPS，不改变普通用户登录协议。

## 部署配置与切换

仅列配置键名，不写入或输出现场值：

| 系统 | Spring 配置键 | 显式支持的环境变量 |
| --- | --- | --- |
| CMS | `integration.metering.encryption-key` | `METERING_REPORT_ENCRYPTION_KEY` |
| 计量 | `integration.witness-reports.encryption-key` | `WITNESS_REPORTS_ENCRYPTION_KEY` |
| 计量 | `integration.witness-reports.require-encryption` | `WITNESS_REPORTS_REQUIRE_ENCRYPTION` |

两端传输密钥必须相同，内容为独立生成的 32 字节随机值的 Base64 编码；不能复用用户登录密钥或已有 API Key。由 Jenkins 受保护凭据、Docker/容器部署秘密在**服务进程启动阶段**注入。不得作为 Maven 过滤输入、Docker 镜像构建参数或提交到源码。

已有 `integration.metering.base-url`、`integration.metering.api-key`、`integration.witness-reports.enabled`、`integration.witness-reports.api-key` 保持原用途。

切换由用户安排：

1. 先部署计量端新代码和独立传输密钥，暂保留旧客户端兼容，验证既有调用。
2. 确认 HTTPS 可用，再部署 CMS 新代码并注入相同传输密钥，验证最新报告查询、文件关联、摘要竞态及错误提示。
3. 完成联调后，计量端启用要求加密，验证无协商头请求被拒绝。此阶段才禁止旧明文模式。
4. 密钥不一致会阻断新的计量报告获取；先修复两端配置。需要业务回滚时，应由部署人员明确协调计量兼容开关和 CMS 配置，代码不会静默降级。历史已保存报告保持原格式。

未配置新键时保持旧行为，因此仅部署代码不能视为已启用安全整改。运行时注入的新键不会被本次代码主动写入包；本轮按要求未构建或检查新 JAR，不能对实际发布包作出核验结论。

需现场轮换的旧凭据单列：`integration.metering.api-key`、`integration.witness-reports.api-key` 为原共享接口凭据，历史联调材料曾包含其值，建议由用户协调两端同时轮换。本轮未改变这些值，也不轮换用户登录令牌。

独立复查同时确认计量端现有 YAML 的 `integration.witness-reports.api-key` 有非空固定回退。本轮遵守不改 YAML 的约束，保留用户原修改；上线前须确认部署变量确实覆盖该回退，不能依靠仓库默认凭据。该配置问题不计作本批已修复。

## 其余条目的可执行方案

| PDF 条目 / 类 | 当前事实 | 推荐后续整改及业务约束 |
| --- | --- | --- |
| CWE325-1 / `SfInternalWitnessPlanServiceImpl` | 普通 SHA-256 同时用于临时候选键和持久化 `active_key` | 分离两种用途；临时校验可版本化 HMAC。持久化键需先设计新旧键查重、存量冲突检查、正向/回滚迁移；不能直接替换造成重复计划。 |
| CWE325-4 / `SfRcaReportServiceImpl` | 非持久化的节点编辑版本 | 可改独立 HMAC，并继续基于服务端当前快照验证；明确已打开页面的过渡/刷新策略，保留冲突提示及原权限检查。 |
| CWE325-9 / `ExcelImportErrorFileUtils` | 隐藏元数据摘要可被公开重算，不能证明来源 | 新工作簿使用带版本的 HMAC；旧工作簿需重新生成，或经服务端可信记录验证后转换，不能让任意旧摘要绕过新验证。保留可修正业务单元格及重导入规则。 |
| CWE325-10 / `SysWorkflowConfigServiceImpl` | 指纹已进入历史快照/运行实例 | 新格式增加版本和鉴别能力；旧指纹只用于受控兼容读取。先验证不重复升版、运行中实例和历史快照，不批量直接重算。 |
| CWE325-11 / `SfSupplierWitnessPlanServiceImpl` | 持久化唯一键参与查重 | 与第 1 条一样，先完成旧键兼容、冲突核查与可回滚迁移，再切换新键。 |
| `SysNotificationRuleEngine` | 通知持久化幂等键；不在原 CWE325 的 12 条内 | 保持跨重试确定性，不用随机或轮换密钥破坏幂等。如客户提出额外鉴别需求，应单独新增认证字段并保持原去重键。 |
| CWE325-2 / CWE328-1 / `HrpClient.sign` | 外部 HRP 仍要求旧 MD5 签名 | 不是永久无法优化；可与对端确定带版本的 HMAC-SHA-256、规范化规则和测试向量后双方切换。本批继续暂缓。若暂不能升级，应由客户批准例外及补偿措施；不能承诺自动扫描消警或替客户决定豁免。 |

此前 CWE325-3/5/6/8/12 已有 HMAC 改动，本批不重复计数；仍须复扫。HRP 分页 HMAC 只用于本次同步过程的重复页检测，不能代替 HRP 请求签名升级。

## 验证与待验收

- 实际执行：选定源码内存编译后的 CMS JUnit 11 项、计量 JUnit 9 项全部通过；两份真实加密工具类的元数据/文件双向互通 4 项通过；10 个变更 Java 文件语法解析通过。
- 用例包含随机 IV、中文参数、错误密钥、篡改帧头/IV/密文/标签、错误操作/请求标识/报告参数、长度边界、明文降级、旧客户端兼容、完整 CMS 取报告链路和 HTTPS 限制。
- 未运行 Maven、前端构建、应用打包、完整 Spring 容器测试、数据库/现场接口联调或 Xcheck 复扫；独立单测不等于完整应用编译和上线验收。
- 后续允许构建时，可在 CMS 运行 `mvn -pl liangyu-system -am -Dtest=WitnessReportEnvelopeTest,SfMeteringReportClientTest -Dsurefire.failIfNoSpecifiedTests=false test`，计量运行 `mvn -Dtest=WitnessReportEnvelopeTest,WitnessReportTransportTest test`；再用部署配置开展真实 HTTPS 联调。
- 审查关注点：BLOCKER 为两端协议不一致、静默降级或覆盖原配置；WARN 为现场证书/密钥切换、并发容量及复扫尚未验证。具体执行结果见 `metering-crypto-validation.json`。
