# 设备指纹独立构建摘除记录

日期：2026-11-13。当前工作分支：`Pgsql`。基线：`44ac68682cdf2c647133c90983be3e6d85e051cb`。

## 范围与结果

用户确认将设备指纹独立构建内容从服务器上线分支摘除，保留到独立 Git 分支。此前 `docs/device-fingerprint-v2-plan / c8fe471c` 仅新增方案文档，不代表已摘除实现；以本记录为本次摘除的最终状态。

- [完成] 核对两仓库状态、设备指纹调用方、桌面专属配置与 Maven 构建入口。
- [完成] 创建 `archive/device-fingerprint-standalone`，指向上述基线，保留设备指纹源码、桌面健康检查、两个 POM 的原始配置以及原始桌面 YAML；逐一核对与原 Git blob 一致。
- [完成] 在当前 `Pgsql` 工作树完成以下摘除，保留此前未提交整改。
- [完成] POM XML 结构、残留引用、原修改与 YAML 文件哈希、Git 暂存区及前端状态检查。
- [未执行] 构建、JAR 检查、部署、运行态联调和客户复扫，遵循本轮不构建要求。

当前分支没有独立的设备指纹 Maven 子模块；相关独立构建能力由 `desktop` profile 和外部授权 starter 提供。归档分支保留的是本仓库原有实现及依赖声明，并未下载或重新打包外部 starter。当前未提交的计量和 HMAC 整改没有混入归档快照。

## 可审阅 diff

| 文件 | 本次变更 |
| --- | --- |
| `liangyu-common/src/main/java/com/liangyu/common/license/DeviceFingerprintV1.java` | 删除服务器工作树中的设备指纹采集/计算类。仓库内无其他源码调用方。 |
| `liangyu-admin/src/main/java/com/liangyu/web/controller/common/DesktopHealthController.java` | 删除仅在 `desktop` profile 注册的本机启动器健康检查。 |
| `pom.xml` | 移除桌面授权版本属性、starter 的依赖管理声明及 `desktop` profile。其他模块、依赖、profile 和插件配置保持。 |
| `liangyu-admin/pom.xml` | 移除引入授权 starter 的 `desktop` profile；在既有资源过滤规则基础上排除 `application-desktop.yml`。 |

源码和 POM 共 4 个文件，新增 10 行、删除 325 行。另新增本说明与验证记录。没有变更 YAML 内容、用户登录令牌、SSO、HRP、数据库、前端或其他业务代码。

## 影响与验证

服务器业务没有设备指纹类的源码依赖，原服务器 profile 不注册桌面专属健康接口；本次不会新增服务器业务接口或改变其参数。当前分支不再支持原 `-Pdesktop` 独立构建，需要维护旧桌面版本时使用归档分支，不要将该分支整体合并回上线分支。

- XML 结构对比通过：父 POM 除三项桌面声明外相同，admin POM 除桌面 profile 和指定资源排除外相同。
- 全部现行 Java、POM、仓库构建脚本未发现设备指纹类、桌面健康控制器及授权 starter 的残留引用；历史审计文档保留原记录。
- 归档分支中的 5 个相关文件与原提交一致；此前 50 个受保护文件（已有修改及 YAML 等）逐字节保留，暂存区与前端状态保持。
- `git diff --check` 通过。当前 `Pgsql` 摘除尚未提交，归档分支未推送。
- 本轮不执行编译或测试，不将静态检查表述为完整运行验证。已有 `target` 与 JAR 未修改；后续获准构建时应从干净工作区打包，并检查包内不存在上述两个类、桌面配置及授权 starter，避免复用旧产物。

审查结论：BLOCKER 未发现静态依赖阻断；WARN 为尚未构建和运行验证；NIT 无。配置文件仍保留在源码目录，仅从后续 Maven 服务器资源打包中排除。

验证明细：[device-fingerprint-extraction-validation.json](device-fingerprint-extraction-validation.json)。建议后续提交说明：`chore: 从服务器分支摘除设备指纹与桌面授权构建入口`。本轮未执行提交。
