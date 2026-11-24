# 清理 15432 的 sfjzcms 库退役迁移 schema

用户已明确要求对 47.120.64.188:15432/sfjzcms 沿用前文范围清理，仅删除退役迁移 schema 和 state 表。目标实例 system_identifier=7703571848586916136，database_oid=16388。其他数据库和所有 public 对象不在删除范围。

先保存原生 schema 备份、SHA-256 和正向/回滚 SQL，采用事务内 RESTRICT 删除；提交前后核对 public 结构、逐表数据摘要和序列值，用新只读连接独立复核。执行资产保存在 Git 外受限目录 D:/liangyu/code/.codex-backups/sfjzcms-retired-schema/20261124-15432-sfjzcms/。

用户中途询问几个库对象数量，已只读核对四库。15432 两库均 10 函数/2存储过程/63序列，5432 两库均缺8函数且有62未绑定序列。这不扩大本次删除范围，不同步或修改5432数据库。
