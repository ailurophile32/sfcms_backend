# 本批整改：短期导入确认与同步分页

## PDF 对应和代码结果

本批处理 `CWE325-缺少必要的加密步骤` 的第 3、5、6、8、12 条，共 5 条。代码已修改，客户复扫状态全部仍为“未复扫，未关闭”。没有将报告外审计或其他条目抵扣这 5 条。

以下实现路径相对 `liangyu-system/src/main/java/com/liangyu/system/`：

| PDF 编号/印刷页 | 报告位置 | 当前修改文件与方法 | 实际整改 |
| --- | --- | --- | --- |
| CWE325-3 / P61 | `SfImportDictionaryConfirmationService.java:242` | `service/impl/SfImportDictionaryConfirmationService.java`，`digest/execute` | 文件绑定由普通 SHA-256 改为服务实例独立密钥的 HMAC，鉴别值采用固定长度与恒定时间比较。 |
| CWE325-5 / P62 | `SfPlanImportSyncService.java:473` | `service/impl/SfPlanImportSyncService.java`，`binding/confirm` | 参数 JSON 与原始文件分段鉴别，消除内外两层普通摘要，保持原参数归一化。 |
| CWE325-6 / P62 | `HrpClient.java:128` | `integration/hrp/HrpClient.java`，`fetch` | 单次完整快照读取生成独立 HMAC 密钥，只保存固定长度分页指纹。HRP 对外签名与传输方法保持原样。 |
| CWE325-8 / P63 | `SfWitnessPointTemplateServiceImpl.java:768` | `service/impl/SfWitnessPointTemplateServiceImpl.java`，`importWitnessPointTemplate` | 文件绑定改为独立 HMAC，保留用户、文件、确认缓存及重复确认行为。 |
| CWE325-12 / P64 | `SfPlanImportSyncService.java:501` | `service/impl/SfPlanImportSyncService.java`，`fingerprint` | 状态基线改为独立用途的 HMAC，继续在事务中重新读取原状态字段并校验。 |

新增共用实现：`utils/ImportConfirmationMac.java`。使用 JDK `KeyGenerator` 生成 256 位密钥，每次计算创建独立 `Mac`；用途和每段长度纳入鉴别输入，避免用途混淆与参数拼接歧义。没有写入固定密钥，没有复用登录密钥。

HRP 本地分页没有采用长期保存完整页文本的方式，避免额外保留大量人事响应；指纹仍为固定长度，原单页响应、完整快照字符、记录数、空页和跨页主键检查均保留。该改动不处理原 MD5 签名条目 `CWE325-2` / `CWE328-1`，两项继续按此前要求暂缓。

## 业务与部署影响

- 三处导入确认状态均为服务实例内的 `ConcurrentHashMap`，没有数据库、Redis 或文件持久化。密钥与各自缓存同生命周期，创建后固定，不在每次确认请求中重新生成。
- 原 UUID 确认标识、用户/菜单/上下文绑定、文件名/周期/标题归一化、10/15 分钟有效期、缓存容量、事务边界和成功结果幂等保持。
- 原公开方法签名、Controller/API、Mapper/SQL、数据库结构及持久化摘要没有变化。RCA 并发版本、旧 Excel 元数据、业务唯一键和流程历史指纹本批未改。
- 重启/重建服务或跨实例时，原确认记录本来就不存在；本次保持要求重新预检的行为。若未来将确认状态迁移到共享存储，必须同时重新设计共享密钥，不能直接复用本工具的实例随机密钥。
- Jenkins/Docker 无需新增变量，YAML 本批未改，未轮换任何生产凭据。原方案的 `security.import-confirmation-hmac-key` 是初步建议；经核对当前缓存生命周期后，本批采用不增加部署依赖的实例随机密钥，不需配置该键。
- 用户登录、SSO、桌面端令牌逻辑和配置保持本批开始时的内容。未提交、未推送、未部署。

## 修改的测试文件

路径相对 `liangyu-system/src/test/java/com/liangyu/system/`。新增 14 个 `@Test` 用例，尚未执行：

| 文件 | 新增用例数 | 预期覆盖 |
| --- | ---: | --- |
| `utils/ImportConfirmationMacTest.java`（新增） | 5 | 同缓存重算、缓存密钥隔离、用途/分段边界、缺失/篡改鉴别值、并发计算。 |
| `service/impl/SfImportDictionaryConfirmationServiceTest.java` | 2 | 文件、用户、菜单、上下文替换及过期确认不得写字典。 |
| `service/impl/SfDispatchPlanImportRegressionTest.java` | 1 | 文件名、内容、标题、菜单及用户替换在计划写入前拒绝；保留已有状态漂移与幂等回归。 |
| `service/impl/SfWitnessTemplateConfirmationSecurityTest.java`（新增） | 3 | 隔离成功回执分支，验证幂等回执副本、用户/文件替换、过期及重建缓存。此组不替代完整模板解析测试。 |
| `integration/hrp/HrpClientTest.java` | 3 | 重复分页、普通字符串哈希碰撞下的不同页、跨页主键重叠；保留原签名与正常分页回归。 |

后续允许执行 Java 测试时，可从后端仓库运行以下聚焦命令；本轮没有执行：

```powershell
mvn -pl liangyu-system -am "-Dtest=ImportConfirmationMacTest,SfImportDictionaryConfirmationServiceTest,SfDispatchPlanImportRegressionTest,SfWitnessTemplateConfirmationSecurityTest,HrpClientTest" "-Dsurefire.failIfNoSpecifiedTests=false" test
```

该命令没有启用 `sfj.planImportDatabaseCheck`；真实数据库回归需另行确认授权测试库。

## 实际验证结果

- JDK 21.0.10、Maven 3.9.15；项目 Java 21、Spring Boot 4.0.6，未新增依赖。
- 使用 JDK `JavacTask.parse()` 对 5 个实现文件及 5 个测试文件做语法解析：10 文件，0 语法错误。仅解析项目源码，没有执行项目编译、注解处理或生成项目 class/JAR。一次性解析工具已删除。
- 19 项源码合同检查通过：旧普通摘要移除、实例密钥生命周期、UUID/TTL/公开签名保持，以及 HRP 签名、传输、预算和固定长度分页鉴别缓存。
- `git diff --check` 通过。已有修改和受保护文件通过本批开始时的 SHA-256 摘要核对；证据见 `batch2-baseline.json`、`batch2-validation.json`。
- 独立只读审查未发现新增功能阻断项。审查提出的完整分页文本内存占用问题已通过固定长度 HMAC 指纹方案消除；主代理随后复核调用范围并重新执行语法解析。
- 按用户要求未构建、未执行 Java 单元测试、未访问生产/第三方接口、未做客户复扫。语法解析不是类型检查或运行回归，不能据此保证所有业务测试通过。

## JS 硬编码补充检查

按用户明确的定义检查实际固定敏感值：API 密钥、数据库密码、认证令牌、加密密钥及内部 URL；没有将 `Basic` 等普通标识自动等同为秘密，也没有将相关 PDF 条目关闭。

本批对 `src` 中 502 个非测试 JS/TS 文件做字面量 AST 检查，并复核 `config`、`public`、`mock` 和环境文件。绝对地址候选核对为公开资源/标准 XML 命名空间；认证名称字面量候选为表单字段类型，未发现新增可明确外置的固定敏感值。开发代理使用已有 `API_TARGET`，mock 凭据使用既有 `SFJZ_MOCK_*`；未发现 `.env*` 文件。

该检查不包含构建产物或依赖目录，也不替代扫描器的完整数据流。前端本批无新增代码修改；142 条 JS 原编号及客户复扫状态保持。不会通过改变业务类型、菜单文案或权限字段名称来抵扣漏洞数量。

建议后端提交说明：`使用独立临时HMAC保护导入确认与同步分页校验`。前端本批无新增提交内容。
