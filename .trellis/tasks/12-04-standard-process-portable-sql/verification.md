# 标准工序模板通用两脚本部署验收

2026-12-04，按用户补充收敛为正常部署只执行两个正向SQL，不再把两份字段升级、同步权限拆开执行。未改前后端运行时代码，也没有新建分支、worktree、提交或推送。

## 交付

1. sql/sfjz_standard_process_template_install_portable_pg.sql：无固定库名/菜单ID，显式public作用域，显示连接目标。新表直接为可空无长度限制的varchar周期，包含有效四字段唯一索引、菜单及查询/新增/编辑/删除/导入/同步6项按钮权限；父菜单及排序从工区设置权限动态解析，支持序列与无序列取号，不自动授权普通角色。已有正确安装可重跑，保留记录及授权；已有不兼容表/菜单会整批拒绝，不猜测改旧表。
2. sql/sfjz_witness_template_orphan_process_cleanup_portable_pg.sql：既有通用清理，内置前后数量、目标连接与备份核验。仅调整入口注释，已逐字比对第一个SELECT之后的内容与HEAD一致，清理SQL逻辑不变。不要求正常部署再运行独立verify文件。

统一入口sql/sfjz_standard_process_template_install_README.md。只在需要恢复时使用install_rollback_portable及既有orphan_process_rollback_portable，不是正常部署的额外步骤。原12月3日SQL、固定726个ID的清理资产保留追溯，不在其他环境执行。

## 验证

- 正式回归：sql/tests/test_standard_process_install_portable.py，6项通过，无跳过（1项静态、5项真实隔离PostgreSQL）。命令：python -m unittest discover -s sql/tests -p test_standard_process_install_portable.py -v，完整输出tests-final.txt。
- 实库只使用显式SFJ_SQL_TEST_DSN及SFJ_SQL_TEST_EXPECTED_DATABASE；本轮从核实开发配置仅向测试子进程提供连接，不在命令/记录打印密码。每例创建sf_std_portable_test_加随机UUID的独有schema，只把原SQL中的public限定替换为该schema；会话search_path故意设为pg_catalog，证明脚本不依赖current_schema。结束逐例销毁，不触碰public业务表。
- 覆盖与生产不同的父菜单ID和排序、序列跳过旧显式ID、无序列max+1、7项权限且普通角色0新增、周期varchar可空且保留长小数和NULL、重跑保留业务行/审计/既有授权、缺失菜单整批回滚建表、不兼容旧表拒绝、已有授权或含删除历史数据拒绝撤销、空表恢复幂等。
- 同一schema实际顺序执行两份正向SQL，验证仅清理缺失工序字典引用、保留停用项/已删模板、完整备份、重复清理不重复备份、按批恢复原行及审计。字典ID与模板ID均为测试数据，不依赖开发库726个ID。
- 开发库public的sys_menu、sys_role_menu、sf_standard_process_template、sf_witness_point_template全行指纹前后一致；测试schema剩余0。其他环境仅交付SQL，未执行。证据verification.json。
- Python测试进程32636、32532均正常退出，本轮没有启动Java/JVM、数据库或开发服务器；未关闭用户既有进程。正式回归和恢复资产保留，清理本轮测试生成的对应pyc。

注释门禁：已检查。SQL已说明目标选择、字段最终状态、动态取号/权限归属、幂等条件、事务与数据范围、回滚限制。无界面改动，无浏览器验收。

后端建议commit：feat: 合并标准工序模板通用安装与同步权限部署。

前端无修改。未进行提交/推送。
