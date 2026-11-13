# 推送前合并复核

日期：2026-11-13。本地父提交 `d29395a8`；远程父提交 `7e06a80a`。

远程增加厂内见证列表批量读取与流程权限优化，正常推送被拒绝后执行合并，保留双方历史，不使用强制推送。设备指纹归档分支与计量 `dev` 已分别推送。

## 语义冲突与处理

自动合并无文本冲突，但独立复查发现：`SfDictDataMapper.activeDictionaryByTypeSql` 在已有安全整改中固定绑定 `dictType`；批量列表查询传入的却是 `workAreaType`、`planProcessType`、`witnessPointType`。原测试只比较问号化 SQL，不能发现参数名不匹配。原详情组合查询存在同类引用，同步处理。

- 在 `SfInternalWitnessPlanMapper.xml` 中使用三份固定参数名的字典片段，列表和详情共用；不恢复 SQL 文本替换。
- 每份片段保留原有启用/软删条件、重复字典类型保护与排序，仍由一次组合 SQL 完成读取。单项字典 Mapper 保持不变。
- 在 `SfInternalWitnessListReadContextMapperTest` 中增加真实 `ParamMap` 与 JDBC 参数绑定检查，验证三种字典值分别绑定，避免只比较 SQL 字符串漏检。

## 实际验证

- 新增测试在修复前复现 `Parameter 'dictType' not found`；修复后 3 项聚焦测试均通过，包括列表/详情参数绑定、原查询等价及空集合边界。
- 使用 JDK 21 内存编译当前测试类并调用其 JUnit 测试方法；加载当前 Mapper XML、本地缓存依赖和已有项目类。不执行 Maven 生命周期、应用编译/打包或数据库请求，不等同完整应用回归。
- 53 个 Mapper XML 解析及静态 include 引用检查通过；合并前已核对 23 个非交叠文件与远程 blob 一致。
- HMAC、数据权限与参数绑定整改保留；远程 YAML 原样接入，本轮未编辑其内容；`git diff --check` 通过。
- 既有完整性与计量测试记录仍属于对应修改时点，本次合并没有重跑全量测试。客户复扫、完整构建和现场验证仍未执行。

本次新增修复只涉及上述 Mapper XML 和测试。临时测试启动器及依赖清单在提交前清理，正式测试保留。
