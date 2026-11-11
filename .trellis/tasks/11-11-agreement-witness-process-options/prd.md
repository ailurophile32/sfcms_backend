# 协议来源新增见证点工序选项

主任务及验收：[前端 PRD](../../../../sfjzcms_ui/.scratch/agreement-witness-process-options/PRD.md)。

后端仅新增授权远程选项接口，复用有效模板和菜单有效工序字典查询。产品类型使用 COMPACT 业务归一化比较，工序以既有 plan_process_value 对应 dict_value，沿用既有保存口径。不改表、Mapper SQL、历史数据及保存接口；无需数据库迁移或回滚脚本。接口回退可通过撤销新增入口完成。

验证采用 JUnit/MockMvc 方法鉴权及真实 Mapper/H2，不连接或写入业务数据库，不启动应用服务。

## 实施与验证结果

新增接口复用 `selectActiveTemplateProductTypes`、`selectTemplatesByProductType`、`selectWitnessPointTemplateMetaOptions`；删除模板、停用/删除字典及菜单拥有/引用边界由现有真实 SQL 约束。产品类型按 COMPACT 归一化后精确比较，不做模糊匹配。关联工序去重后按有效已选值优先、名称或编码完全/前缀/包含匹配排序，默认及上限 50 条，空关联返回空列表。

执行命令（仓库根目录）：

```powershell
mvn.cmd -pl liangyu-admin -am test '-Dtest=SfWitnessPointTemplateProcessOptionsTest,SfWitnessPointTemplateProcessOptionsControllerTest,SfWitnessPointTemplateUniqueKeyTest,SfWitnessPointTemplateMapperUniqueKeyTest,SfWitnessPointTemplateControllerCurrentViewExportTest' '-Dsurefire.failIfNoSpecifiedTests=false' -q
```

结果：14 个测试通过（新工序 Service/真实 Mapper 4、Controller 权限/HTTP 1、既有唯一口径 5、Mapper 唯一口径 1、Controller 导出 3），0 失败。当前 JDK 21、Maven 3.9.9、Spring Boot 4.0.6，未新增依赖。新查询覆盖产品归一化隔离、去重、删除与启停/授权范围、空关联、中文名称/编码搜索、搜索优先级、已选值越界、50 条上限及后续页。

测试通过后命令正常退出；本轮记录的 Maven 测试进程 PID 51476 及其测试子进程已退出，不保留后台实例。未关闭用户或 IDE 进程。两仓 diff 检查通过。

未验证：真实登录/数据库完整 HTTP 性能。当前运行实例并未由本任务重启或部署，不以旧实例、MockMvc 或 H2 耗时宣称普通接口 <1000ms 达标。
