# 修复本地打包的厂内见证计划过期测试断言

## 目标与失败证据

用户 2026-11-12 11:43 本地 Maven package 在 `liangyu-system` 失败。同期 Surefire 报告包含两个断言失败：

- `SfInternalWitnessAgreementPointOptionsTest.mapsCurrentAndLegacyWorkflowNodesToPublicPlanStatuses`：预期状态 `[0,2,3,4,5,7]`，实际 `[0,2,3,4,5,7,8]`。
- `SfPlanListOrderByCoverageTest.shouldResolveEveryRegisteredBusinessColumn`：仍要求已退役 `witnessResult`、`isOverPoint` 排序映射。

## 核实与修改

- `SfInternalWitnessPlanStatus.REISSUE_REQUIRED(8)` 由当前见证不合格重发逻辑使用，并已有 `SfWitnessNoticeInternalPlanStateTest` 覆盖；更新状态选项测试，保留完整编码列表断言。
- 厂内见证前后端列注册、实体与排序白名单均已删除 `witnessResult`、`isOverPoint`；只从该模块覆盖清单移除这两个字段，见证通知和供方计划的同名字段继续覆盖。
- `nuclearPlanRevision` 当前页面显式 `sorter: false`，本次不添加其排序要求。
- `liangyu-admin` 在完整构建时发现第三个旧断言：导出仍预期“NCR/关联单号”。代码历史 `0edfffc` 已删除该字段，同步完整表头及 25 列说明，保留全部剩余列名、顺序及是否核电数据断言。
- 仅改三份正式测试，不改业务实现、接口、表结构、数据或构建跳过测试配置。开始时两仓库无已跟踪文件改动，保留既有未跟踪文件。

## 验收

- [x] 不跳过测试执行 `mvn.cmd -pl liangyu-admin -am package -B -ntp`，分别记录首次失败与最终成功日志。
- [x] 所有参与模块测试及打包通过；核对可执行 jar。
- [x] `git diff --check` 通过，任务临时 Maven/JVM 及其测试子进程已退出。

## 运行约束与进程归属

- POM：Java 21 / Spring Boot 4.0.6；使用本机 Maven 3.9.9、JDK 21.0.11。
- 构建使用默认 dev profile，不部署、不修改业务数据库、不启动应用服务；不创建分支/worktree，不提交、不推送。
- 构建 Maven JVM PID `30348`（父 PID `35100`），用途为上述 package 命令；Surefire fork 由其子进程启动，结束后核实退出。
- 开始时唯一既有 Java PID `39272` 为 IDEA Maven server，不归本任务，不终止。

## 执行记录

- 首次完整构建：`liangyu-system` 1069 项测试无失败（其中 4 项已有跳过），`liangyu-framework` 23 项无失败；`liangyu-admin` 85 项中 1 项表头旧断言失败。日志保留于 [package.log](package.log)。Maven PID `30348` 及已核实测试子进程 PID `40016`、`40540` 均已退出。
- 修正导出旧断言后以同一命令重新完整打包，日志改为 [package-final.log](package-final.log)；本轮 Maven PID `37616`（父 PID `23264`），结束后核实退出。

## 最终验证

- 最终 Maven 退出码 0，`BUILD SUCCESS`，五个 reactor 项目均成功；总耗时 1 分 7 秒，结束时间 2026-11-12 11:50:51（Asia/Shanghai）。
- `liangyu-system`：1069 项，0 失败/错误，4 项原有跳过；`liangyu-framework`：23 项全通过；`liangyu-admin`：85 项全通过。合计 1173 项通过、4 项跳过。
- 产物 `liangyu-admin/target/liangyu-admin.jar`（92,405,867 字节）；Manifest 为 Spring Boot `JarLauncher`，启动类 `com.liangyu.LiangYuApplication`，含 `BOOT-INF/classes` 和依赖，非 `.jar.original`；PDFBox/FontBox 2.0.31 均在包内。
- `git diff --check` 通过。前端无本轮修改，后端仅三份测试变化（5 行新增/5 行删除）。
- Maven PID `37616` 及其测试父进程 PID `35136` 已退出；首次构建相关 PID 亦不存在，未启动应用服务、无本任务服务端口。IDEA 原有 Maven server 保留。
- 未部署、未运行真实页面验收、未修改业务库；构建使用默认 dev profile，如需 release 包应显式使用 `-Prelease` 重新构建。
- 建议 commit message：`同步厂内见证计划状态、排序和导出测试断言以修复打包失败`。
