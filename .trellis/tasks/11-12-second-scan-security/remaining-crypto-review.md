# 剩余业务完整性整改审阅

日期：2026-11-13。基线：CMS `Pgsql / 44ac68682cdf2c647133c90983be3e6d85e051cb`。

## 范围与结果

本批实现 PDF CWE325 第 1、4、9、10、11 条。HRP MD5 对应 CWE325-2 / CWE328-1 继续暂缓；设备指纹已从当前方案表移除，独立 Git 分支 `docs/device-fingerprint-v2-plan` 保存方案，文档提交为 `c8fe471c`，暂不实施。该分支基于本轮开始时的 HEAD，仅新增 `docs/security/device-fingerprint-v2-plan.md`；没有切换当前分支、暂存当前修改或推送远端。

原有计量双端整改保持。本轮没有修改前端、计量仓库、YAML、用户登录令牌、SSO、桌面授权或 HRP 协议。

| PDF | 修改文件 | 实际处理 |
| --- | --- | --- |
| CWE325-1，P61 | `SfInternalWitnessPlanServiceImpl.java` | 新计划唯一键与核电候选标识使用 HMAC；确认重复仍生成随机区分键，原规范化及业务查重口径保持。 |
| CWE325-4，P62 | `SfRcaReportServiceImpl.java` | 节点编辑版本改为带版本和密钥标识的 HMAC，按原服务端最新快照验证；保留行锁、阶段、节点轮次、权限和字段合并。 |
| CWE325-9，P63 | `ExcelImportErrorFileUtils.java` | 新错误文件元数据升级 v3 HMAC；验证通过后才执行恢复。旧 v1/v2 仅作为普通业务输入处理，不执行其隐藏恢复指令。 |
| CWE325-10，P63 | `SysWorkflowConfigServiceImpl.java` | 运行配置指纹改为 HMAC；当前配置和历史快照均按原规范化规则重新计算，保留发布比较、编号及冻结实例逻辑。 |
| CWE325-11，P63 | `SfSupplierWitnessPlanServiceImpl.java` | 新计划键使用固定版本 HMAC，原业务字段查重、确认重复、编辑保留原键逻辑不变。 |

公共实现：`liangyu-common/src/main/java/com/liangyu/common/utils/security/IntegrityKeyRing.java` 和 `BusinessIntegrity.java`。HMAC-SHA-256 的输入含协议版本、密钥标识、用途、字段数量和长度前缀；空值与空字符串分开，签名按固定格式恒定时间比较。

这批增加的是密钥鉴别能力，不是对业务字段进行可逆加密。计划键仍承担查重用途，流程指纹仍承担运行配置变化比较用途；不将其表述为整个数据库或全部历史数据的防篡改签名。告警仍须按原范围复扫，不通过 API 改名或“误报”判断销项。

## 历史数据及业务影响

- **计划**：复用两张见证计划表的 `active_key varchar(64)`。新标签最长 63 字符；旧行不批量改写，业务字段未变化的编辑仍保留旧键。查重实际按工号读取有效行，再对双方业务字段重新生成键，不以旧 `active_key` 与新标签直接相等作判断。已确认两个 `select...ByActiveKey` Mapper 没有 Java 调用。
- **计划并发**：保留原唯一索引和事务。所有写节点必须使用同一固定计划密钥标识及密钥，禁止新旧程序或不同计划密钥混合写入。普通签名轮换使用另一个活动密钥标识，计划键固定使用 `security.integrity.plan-key-id`。后续若要轮换计划密钥，必须另行做停写、冲突核验和迁移，不直接修改该标识或替换其密钥内容。
- **RCA**：`nodeEditVersion` 不落数据库。升级前已打开的协作编辑页携带旧摘要时，返回原编辑冲突提示，刷新后继续；不长期接受可自行重算的旧摘要。核电候选预览页也需在升级或活动签名密钥切换后重新加载候选。
- **Excel**：业务单元格不参加 HMAC，用户可以继续修正值、保留批注并重新导入。新元数据篡改、未知密钥或普通 SHA 冒充签名均拒绝。旧 v1/v2 不执行样式/坐标恢复，删除的是工作副本内工具元数据页，业务值、当前样式及批注不删除。旧标色可能残留，下一次错误文件生成新 v3 元数据；不能承诺恢复旧样式。
- **流程**：复用 `sys_workflow_config.config_fingerprint` 和 `sys_workflow_config_snapshot.config_fingerprint`，均为 `varchar(255)`，现有容量足够。历史值及运行中实例不重算；普通保存/发布/冻结流程规则保持。内容相同的自动编号快照继续复用，不因算法改动升版。旧手工版本显式发布时的原有自动编号行为保持。
- 没有增加表、列、索引或修改 SQL，不执行数据库迁移，因此本批无需正向/回滚 SQL。历史数据备份和生产切换继续由用户安排。
- 原 `SysNotificationRuleEngine` 的通知幂等键不在这五条 PDF 中，本轮保持其确定性，避免通知重复。

## 运行时配置与上线顺序

所有实例在启动阶段注入以下配置，不能通过 Maven 过滤或镜像构建写入包。只记录键名，不记录现场值：

| Spring 配置键 | 环境变量 |
| --- | --- |
| `security.integrity.active-key-id` | `SFJZ_INTEGRITY_ACTIVE_KEY_ID` |
| `security.integrity.plan-key-id` | `SFJZ_INTEGRITY_PLAN_KEY_ID` |
| `security.integrity.key-ring` | `SFJZ_INTEGRITY_KEY_RING` |

密钥环为分号分隔的“标识=Base64编码”条目；每条解码后必须是独立生成的 32 字节随机密钥。标识只允许字母、数字、下划线、连字符，最长 16 字符；活动标识和计划标识必须都能在密钥环中找到。标识不是秘密，但同一个标识对应的密钥内容不可直接替换。

Jenkins 在受保护的部署凭据中保存密钥环；Docker/服务管理器在服务进程启动时注入，不提交到 YAML、Dockerfile、源码或命令日志。不复用 `token.secret`、计量接口密钥、计量传输密钥或 HRP 凭据。

1. 先准备并核对所有写节点的三个配置键，备份现有部署配置；本轮没有生成或轮换生产密钥。
2. 在维护窗口停止旧版本相关写入，统一部署新版本及相同计划密钥配置，再开放写入。不能混跑旧 SHA 与新 HMAC 写节点。
3. 现场验证旧计划查重、确认重复、编辑、批量创建、RCA 冲突提示、旧/新错误文件重导和流程重复发布；随后进行客户同口径复扫。
4. 普通签名密钥轮换时，密钥环保留仍需验证的旧标识，切换活动标识；计划标识保持不变。旧 Excel 需要对应旧密钥才能恢复元数据，RCA 旧签名仅在保留旧标识时可验证。
5. 缺失/非法配置会拒绝需要生成或验证完整性标签的业务操作，不使用固定值、普通 SHA 或每次随机密钥回退。只部署代码而未注入配置会影响这些功能，不能直接上线。

回退需统一停止新版本写入后协调所有实例，不混跑密钥或算法。数据库未迁移，但旧程序不认识新 v3 Excel 元数据；需要保留兼容读取代码，或把已修正业务内容转入普通导入模板，不能承诺旧二进制直接处理所有新文件。

## 验证

- 新增 12 项测试全部通过：密钥环配置、用途/字段绑定、轮换与计划键固定、旧计划查重、RCA 旧/过期版本拒绝、流程规范化兼容、Excel v3 篡改拒绝及 v1/v2 普通输入兼容。
- 7 个相关既有测试类，共 241 项全部通过：厂内协议/核电预览、RCA 必填与措施/分析批次、流程岗位、工作联系单导入与错误文件重导。
- 使用 JDK 21 内存编译选定当前源码，依赖现有本地库及已编译项目依赖，执行 JUnit；没有运行 Maven 构建、生成应用 class/JAR、启动完整服务或连接生产数据库。
- 当前工作树 36 个变更 Java 文件语法解析通过（含前批保留的计量文件）；`git diff --check` 通过。21 个既有测试类只增加随机测试密钥 fixture 注解，原断言不变。
- 未验证：完整应用构建、所有实例启动与部署注入、数据库并发、真实接口性能、现场联调、客户 Xcheck 复扫。聚焦测试通过不等于上线或漏洞销项通过。

正式回归资产保留：`IntegrityTestSupport.java`、`IntegrityKeyRingTest.java`、`ExcelMetadataIntegrityTest.java`、`BusinessFingerprintCompatibilityTest.java`。测试密钥每次随机生成，仅在测试 JVM 生效，结束恢复原属性。

允许构建后，可在后端仓库运行：

```powershell
mvn -pl liangyu-system -am '-Dtest=IntegrityKeyRingTest,ExcelMetadataIntegrityTest,BusinessFingerprintCompatibilityTest,SfInternalWitnessAgreementPointOptionsTest,SfInternalWitnessNuclearPreviewTest,SfRcaDraftRequiredFieldsTest,SfRcaMeasurePlanWorkflowTest,SfRcaAnalysisBatchesTest,SysWorkflowPostAssigneeTest,SfWorkContactServiceImplTest' '-Dsurefire.failIfNoSpecifiedTests=false' test
```

生产凭据现场轮换项沿用前批计量说明；本批没有改动或输出任何旧凭据值。


## 最终审查与保留检查

- BLOCKER：未发现代码级阻断项。
- WARN：密钥惰性校验，进程启动成功不证明配置有效；部署 readiness/验收须实际覆盖这三项配置及一次相关业务校验。禁止混版或不同计划密钥写入。旧 key-id 需保留到对应文件/页面不再需要验证。
- WARN：旧 Excel 样式不恢复、历史流程指纹不自动重写，均为上述兼容策略；不能把存量全部已升级作为交付结论。
- 前批计量源码及测试等 5 个既有未提交文件与本轮基线逐字节一致；前批审阅文档只移除设备指纹行，台账按本批编号追加状态。前端仍仅保留原有未跟踪制品。
- 当前分支仍为 Pgsql，业务改动未提交；设备指纹文档提交只在独立分支，未推送。一次性验证器、临时索引和运行清单已清理。
- 建议后端提交说明：`fix: 以版本化HMAC保护业务完整性并兼容历史数据`。本轮没有执行该业务代码提交。
