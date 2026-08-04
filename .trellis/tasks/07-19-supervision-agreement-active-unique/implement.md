# 实现记录

## Diff 范围

- 项目：`sfjzcms` 后端仓库
- 分支：`master`（开始实施时相对 `origin/master` ahead 1）
- 前端仓库：未修改
- 说明：仓库开始实施前已有大量未提交改动，下列相关文件也包含既有改动；本任务仅对软删除唯一规则做补丁式调整，未清理或覆盖其他改动。

### 本任务涉及文件

- `liangyu-system/src/main/java/com/liangyu/system/mapper/SfSupervisionAgreementMapper.java`
- `liangyu-system/src/main/java/com/liangyu/system/service/impl/SfSupervisionAgreementServiceImpl.java`
- `liangyu-system/src/main/resources/mapper/system/SfSupervisionAgreementMapper.xml`
- `liangyu-system/src/test/java/com/liangyu/system/service/impl/SfSupervisionAgreementServiceImplTest.java`
- `sql/sfjz_supervision_agreement.sql`
- `sql/sfjz_supervision_agreement_hardcode_upgrade.sql`
- `sql/sfjz_supervision_agreement_hardcode_rollback.sql`
- `sql/sfjz_supervision_agreement_active_unique_upgrade.sql`
- `sql/sfjz_supervision_agreement_active_unique_rollback.sql`
- `.trellis/spec/backend/database-guidelines.md`
- `.trellis/spec/backend/module-metadata-contracts.md`

## 变更摘要

- 业务键查询统一过滤 `del_flag = '0'`，移除监造协议软删除记录恢复查询和恢复更新。
- 手工新增及 Excel 导入在只有软删除历史时插入新记录；有效记录的导入覆盖行为保持不变。
- 以生成列 `active_unique_flag` 和三列唯一索引实现“最多一条有效记录、允许多条软删除历史”。
- 同步建表、升级、回滚 SQL，并保留升级及回滚前冲突检查。
- 另提供仅包含本次唯一约束变更的独立升级和回滚脚本，避免执行硬编码治理脚本中的其他变更。
- 新增软删除后新建、导入新增、有效记录不覆盖拒绝和覆盖更新的回归断言。

## 自检结果

- JDK：项目要求 21；命令使用 `D:\JDK\jdk21` 临时设置 `JAVA_HOME`。
- 聚焦测试：`mvn.cmd -pl liangyu-system -am "-Dtest=SfSupervisionAgreementServiceImplTest" "-Dsurefire.failIfNoSpecifiedTests=false" test`，14 个测试全部通过。
- 模块编译：`mvn.cmd -pl liangyu-admin -am "-DskipTests" compile`，5 个 Reactor 模块全部成功。
- 静态检查：相关源码无 `selectSupervisionAgreementByBusinessKeyForRestore`、`restoreSupervisionAgreement` 遗留引用；`git diff --check` 通过。
- 数据库：开发库已由用户手工完成目标结构迁移，本次未重复执行升级或回滚 SQL。

## 审查结论

- BLOCKER：0
- WARN：0
- NIT：0
- Git：尚未提交，等待用户审批 commit message。
