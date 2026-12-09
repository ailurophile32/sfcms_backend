# 缺失工序字典引用的见证点模板清理

适用 PostgreSQL，业务表位于 `public`。不写死数据库名称、字典ID或菜单ID。请先在客户端连接需要处理的目标库；不要连错环境。

1. 运行 `sfjz_witness_template_orphan_process_cleanup_portable_pg.sql` 全文。脚本已包含目标库及清理前后数量核验，在事务中按原系统规则逻辑删除，并将完整原记录保存到 `public.sf_witness_template_orphan_process_backup`。只有 COMMIT 成功才算完成；记下输出的 `cleanup_batch`。
2. 检查脚本末尾 `remaining_orphans`，正常为0。并发新建异常记录时可能再次出现新候选，应重新核对后处理。需要额外查看全部候选明细时，可选运行已有 `verify_portable_pg.sql`，不是必执行步骤。
3. 需要恢复时，在 `sfjz_witness_template_orphan_process_rollback_portable_pg.sql` 的唯一批次号占位行填入清理输出的批次，再运行全文。清理0条时无需回滚。

标准工序模板新环境部署只需先运行一份合并安装SQL，再运行上述清理SQL，见[两脚本部署说明](sfjz_standard_process_template_install_README.md)。不再额外执行旧字段升级或单独同步权限SQL。

处理范围是**有效见证点模板的 plan_process_value 找不到未删除的 plan_process 字典项**。字典类型或项仅停用不会被删除；已删除模板不重复处理。不会修改字典 value、其他字典、标准工序模板或模板其他业务内容。

为避免误将未迁移环境全部清空，工序字典类型缺失、不唯一或未删除字典项为空时，脚本主动拒绝执行。恢复时若记录缺失、被后续改动，或与后来新增的有效模板发生唯一键冲突，整批回滚；不会覆盖新数据。

本次开发库已按用户要求完成的726条定向清理采用独立恢复资产：`sfjz_witness_template_orphan_process_cleanup_20261203_192523_rollback_pg.sql`。通用批次回滚脚本只对应通用清理脚本写入的数据库备份批次。

三个通用脚本已经在开发库独有的隔离schema中验证：仅清理缺失项、保留停用引用、重复执行不重复清理、原记录及审计精确恢复、恢复冲突或后续修改拒绝部分写入、空字典禁止清理。未在其他环境代执行。
