-- 审批节点编辑留痕；不改业务主表，不新增并发版本字段。部署新版后端前执行。
-- 重复执行保留已有历史；已存在同名表时须先核对 SHOW CREATE TABLE 的字段和索引。
CREATE TABLE IF NOT EXISTS sf_nuclear_quality_plan_edit_record (
  record_id BIGINT NOT NULL AUTO_INCREMENT COMMENT '修改记录主键',
  plan_id BIGINT NOT NULL COMMENT '质量计划ID',
  workflow_instance_id BIGINT NOT NULL COMMENT '本次修改所在流程实例ID',
  node_code VARCHAR(100) NOT NULL COMMENT '实例节点编码快照',
  node_name VARCHAR(200) NOT NULL COMMENT '实例节点名称快照',
  operator_user_id BIGINT NOT NULL COMMENT '修改人用户ID',
  operator_user_name VARCHAR(200) NOT NULL COMMENT '修改人名称快照',
  before_snapshot_json LONGTEXT NOT NULL COMMENT '修改前正文和附件JSON',
  after_snapshot_json LONGTEXT NOT NULL COMMENT '修改后正文和附件JSON',
  create_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '修改时间',
  del_flag VARCHAR(20) NOT NULL DEFAULT '0' COMMENT '删除标记：0未删除，删除后写入本行自增主键值',
  PRIMARY KEY (record_id),
  KEY idx_nqp_edit_history (plan_id, del_flag, record_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='核电质量计划正文及附件修改记录';

-- 使用实际计划 ID 检查分页查询使用 idx_nqp_edit_history。
-- EXPLAIN SELECT record_id FROM sf_nuclear_quality_plan_edit_record
-- WHERE plan_id = 1 AND del_flag = '0' ORDER BY record_id DESC LIMIT 10;
