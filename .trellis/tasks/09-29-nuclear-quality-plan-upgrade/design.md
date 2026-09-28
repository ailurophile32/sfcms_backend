# 实施设计

实测开发库 MySQL 主表 revision 为 varchar(50)，主键 bigint。新增 version_root_id、previous_plan_id、next_plan_id；前序/后继唯一约束及系列+版本唯一约束，主表锁串行化升版和新业务来源创建。历史只读，通过 next_plan_id 判定。
POST /{id}/upgrade 新权限，GET /{id}/versions 沿用查看权限；删除 copy 接口及权限。正文 JSON 独立反序列化，旧内容不改。
厂内见证新建校验来源，既有引用保留；中核变更单保持独立。正反向 SQL 同交付。
