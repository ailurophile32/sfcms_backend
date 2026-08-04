# 实施清单

1. 修改三张表领域对象、Mapper/Service/Controller，完成正常过滤、软删除、恢复和统计。
2. 修正部套件工区导入与导出，补充服务级正式回归测试。
3. 更新建表脚本，新增独立升级/回滚 SQL，并校验冲突与回滚保护。
4. 扩展 `MyTableDelete` 公共链路，替换三个菜单的单条/批量删除入口。
5. 复用 `MyUpload` 完成协议附件弹窗，调整备注编辑态和明细抽屉布局。
6. 运行后端定向测试/编译、前端聚焦 lint/tsc/build 和相关 Playwright 回归。
7. 按项目审查清单检查权限、导入、附件来源、字典回显和未提交文件范围。

## 重点验证命令

```powershell
mvn -pl liangyu-admin -am -Dtest=SfComponentPlanServiceImplTest,SfSupervisionAgreementServiceImplTest "-Dsurefire.failIfNoSpecifiedTests=false" test
mvn -pl liangyu-admin -am -DskipTests compile
.\node_modules\.bin\biome.cmd lint <触达的前端文件>
.\node_modules\.bin\tsc.cmd --noEmit --pretty false
npm.cmd run build
```

## 风险点

- 前端仓库已有用户未提交的 E2E 和依赖文件改动，必须保留并只做补丁式修改。
- SQL DDL 会隐式提交，所有冲突检查必须先于 DDL 和数据更新执行。
- 不得在恢复或导入时清空协议附件引用。
