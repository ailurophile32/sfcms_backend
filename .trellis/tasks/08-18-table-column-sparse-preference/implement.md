# Implementation

## 完成范围

- 后端新增 `GET /system/table-column/preference/{tableName}/layers`，返回系统默认原始层、当前用户原始层和最终有效层。
- 保留旧有效偏好 GET 的列表响应，分层接口和全部用户写操作继续从服务端登录上下文取得用户 ID。
- SETTINGS 继续使用事务性“清空设置字段 → 写入完整个人稀疏状态 → 清理空记录”，并移除基于稀疏请求误判全部列隐藏的校验。
- 前端以代码列分别生成继承基线和最终有效列；分层响应不完整或请求失败时回退代码列并禁止 SETTINGS 保存。
- 用户设置只保存相对继承基线的显隐、固定位置和顺序差异；顺序变化时保存规范化全序。
- 已有顺序覆盖时，新代码列按固定分组追加到对应分组末尾。
- `MyTable`、Toolbar 和三分区列设置组件完成继承基线与加载状态传递。
- 未注册表格继续使用旧 `/column/*` 链路，WIDTH、重置和三分区交互保持不变。

## 文件范围

### 后端 `sfjzcms` / `master`

- `liangyu-admin/src/main/java/com/liangyu/web/controller/system/SysTableColumnController.java`
- `liangyu-admin/src/test/java/com/liangyu/web/controller/system/SysTableColumnControllerTest.java`
- `liangyu-system/src/main/java/com/liangyu/system/domain/vo/SysTableColumnPreferenceLayersVo.java`
- `liangyu-system/src/main/java/com/liangyu/system/service/ISysTableColumnPreferenceService.java`
- `liangyu-system/src/main/java/com/liangyu/system/service/impl/SysTableColumnPreferenceServiceImpl.java`
- `liangyu-system/src/test/java/com/liangyu/system/service/impl/SysTableColumnPreferenceServiceImplTest.java`
- `.trellis/tasks/08-18-table-column-sparse-preference/*`

### 前端 `sfjzcms_ui` / `master`

- `src/component/tableColumnPreference/service.ts`
- `src/component/tableColumnPreference/service.test.ts`
- `src/component/tableColumnPreference/preference.ts`
- `src/component/tableColumnPreference/preference.test.ts`
- `src/component/registeredTableColumnSetting.tsx`
- `src/component/registeredTableColumnSetting.test.tsx`
- `src/component/myTable.tsx`
- `src/component/myTable.columnPreference.test.tsx`
- `src/component/myTableToolbarActions.tsx`
- `src/component/myTableToolbarActions.columnPreference.test.tsx`

### 跨前后端文档

- `CONTEXT.md`
- `docs/adr/0002-dynamic-column-persistence-architecture.md`
- `docs/adr/0003-static-columns-admin-defaults-user-preferences.md`

## 验证结果

- 后端 JDK 21 聚焦测试：`SysTableColumnPreferenceServiceImplTest` 12 项通过，`SysTableColumnControllerTest` 1 项通过。
- 后端 JDK 21 打包：`mvn -DskipTests package` 通过。
- 后端全量测试：共 216 项，5 失败、10 错误；失败位于既有字典、生产调度、见证点模板、工作联系单测试，与本工单改动文件无交集。
- 前端相关 Jest：6 个套件、36 项通过。
- 前端 Biome：除遗留 `myTable.tsx` 外的 9 个触达文件通过；`myTable.tsx` 存在大量既有 lint 问题，本工单未扩大修复范围。
- 前端增量 TypeScript：本工单触达的可检查文件无报错；全仓仍有既有类型错误。
- 前端 Umi 构建：通过。
- `git diff --check`：前后端通过。
- 最终 Standards 复核：无 BLOCKER/WARN/NIT。

## 数据库与提交

- 本工单无数据库 DDL，因此无新增 SQL 和回滚 SQL。
- 未修改或删除现有未跟踪文档。
- 未执行 Git commit、push、GitHub Issue 或 PR。