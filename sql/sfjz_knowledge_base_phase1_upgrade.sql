-- ----------------------------------------------------------------------
-- 问题知识库一期升级脚本（不包含 RCA 业务接缝）
-- 数据库：MySQL 8.0+
-- 约束：业务文档、修订和已绑定附件只允许逻辑删除；附件物理路径不通过接口暴露。
-- ----------------------------------------------------------------------

START TRANSACTION;

-- 记录升级前配置归属，供回滚脚本避免误删部署前已有的字典和编号规则。
CREATE TABLE IF NOT EXISTS sf_kb_migration_state (
  migration_key varchar(100) NOT NULL COMMENT '迁移标识',
  dict_type_created tinyint unsigned NOT NULL DEFAULT 0 COMMENT '本迁移是否创建文档类型字典',
  form_rule_created tinyint unsigned NOT NULL DEFAULT 0 COMMENT '本迁移是否创建编号规则',
  create_time datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (migration_key)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='知识库迁移安全状态';

INSERT INTO sf_kb_migration_state(migration_key, dict_type_created, form_rule_created, create_time)
SELECT 'knowledge-base-phase1',
       IF(EXISTS(SELECT 1 FROM sf_dict_type WHERE dict_type = 'knowledge_document_type'), 0, 1),
       IF(EXISTS(SELECT 1 FROM sys_form_code WHERE rule_code = 'KB_CODE'), 0, 1),
       SYSDATE()
WHERE NOT EXISTS (SELECT 1 FROM sf_kb_migration_state WHERE migration_key = 'knowledge-base-phase1');

CREATE TABLE IF NOT EXISTS sf_kb_document (
  document_id bigint NOT NULL AUTO_INCREMENT COMMENT '知识文档ID',
  document_no varchar(32) NOT NULL COMMENT '永久文档编号',
  title varchar(200) NOT NULL COMMENT '标题',
  document_type_value varchar(32) NOT NULL COMMENT '文档类型字典值',
  document_type_label varchar(100) NOT NULL COMMENT '文档类型历史标签快照',
  business_version varchar(50) NOT NULL COMMENT '用户维护业务版本号',
  dept_id bigint NULL COMMENT '所属部门ID，仅用于归属展示',
  dept_name varchar(100) NULL COMMENT '所属部门名称快照',
  publish_date date NOT NULL COMMENT '发布日期',
  summary text NOT NULL COMMENT '摘要',
  content longtext NULL COMMENT 'Markdown正文',
  product_type varchar(100) NULL COMMENT '产品类型展示值',
  job_no varchar(100) NULL COMMENT '工号',
  witness_point varchar(100) NULL COMMENT '见证点',
  work_area varchar(100) NULL COMMENT '工区',
  component_name varchar(200) NULL COMMENT '部件名称',
  current_revision_no int unsigned NOT NULL DEFAULT 1 COMMENT '当前系统修订序号兼并发令牌',
  view_count bigint unsigned NOT NULL DEFAULT 0 COMMENT '累计有效打开次数',
  author_id bigint NOT NULL COMMENT '固定作者用户ID',
  author_name varchar(100) NOT NULL COMMENT '固定作者名称快照',
  last_modified_by_id bigint NOT NULL COMMENT '最近修改用户ID',
  last_modified_by_name varchar(100) NOT NULL COMMENT '最近修改人名称快照',
  del_flag varchar(20) NOT NULL DEFAULT '0' COMMENT '删除标记：0未删除，删除后写入本行自增主键值',
  deleted_by_id bigint NULL COMMENT '删除人ID',
  deleted_by_name varchar(100) NULL COMMENT '删除人名称快照',
  delete_reason varchar(500) NULL COMMENT '删除原因',
  deleted_time datetime NULL COMMENT '删除时间',
  create_by varchar(64) NOT NULL DEFAULT '' COMMENT '创建账号',
  create_time datetime NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  update_by varchar(64) NOT NULL DEFAULT '' COMMENT '更新账号',
  update_time datetime NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (document_id),
  UNIQUE KEY uk_sf_kb_document_no (document_no, del_flag),
  KEY idx_sf_kb_document_type (document_type_value, del_flag),
  KEY idx_sf_kb_document_product (product_type, del_flag),
  KEY idx_sf_kb_document_publish (del_flag, publish_date, document_id),
  KEY idx_sf_kb_document_updated (del_flag, update_time, document_id),
  KEY idx_sf_kb_document_hot (del_flag, view_count, document_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='知识文档当前态';

CREATE TABLE IF NOT EXISTS sf_kb_document_revision (
  revision_id bigint NOT NULL AUTO_INCREMENT COMMENT '修订ID',
  document_id bigint NOT NULL COMMENT '知识文档ID',
  revision_no int unsigned NOT NULL COMMENT '系统修订序号',
  business_version varchar(50) NOT NULL COMMENT '当时业务版本号',
  snapshot_json longtext NOT NULL COMMENT '不含物理路径的完整逻辑快照JSON',
  diff_summary varchar(1000) NOT NULL COMMENT '系统差异摘要',
  change_note varchar(500) NULL COMMENT '用户修改说明',
  revised_by_id bigint NOT NULL COMMENT '修订人ID',
  revised_by_name varchar(100) NOT NULL COMMENT '修订人名称快照',
  create_by varchar(64) NOT NULL DEFAULT '' COMMENT '修订账号',
  create_time datetime NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '修订时间',
  PRIMARY KEY (revision_id),
  UNIQUE KEY uk_sf_kb_revision_document_no (document_id, revision_no),
  KEY idx_sf_kb_revision_time (document_id, create_time)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='知识文档不可变修订';

CREATE TABLE IF NOT EXISTS sf_kb_document_tag (
  tag_id bigint NOT NULL AUTO_INCREMENT COMMENT '标签引用ID',
  document_id bigint NOT NULL COMMENT '知识文档ID',
  tag_name varchar(30) NOT NULL COMMENT '标签名称',
  del_flag varchar(20) NOT NULL DEFAULT '0' COMMENT '删除标记：0未删除，删除后写入本行自增主键值',
  create_by varchar(64) NOT NULL DEFAULT '' COMMENT '创建账号',
  create_time datetime NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  update_by varchar(64) NOT NULL DEFAULT '' COMMENT '更新账号',
  update_time datetime NULL COMMENT '更新时间',
  PRIMARY KEY (tag_id),
  KEY idx_sf_kb_tag_document (document_id, del_flag, tag_id),
  KEY idx_sf_kb_tag_name (tag_name, del_flag, document_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='知识文档当前标签引用';

CREATE TABLE IF NOT EXISTS sf_kb_attachment (
  attachment_id bigint NOT NULL AUTO_INCREMENT COMMENT '附件稳定ID',
  document_id bigint NULL COMMENT '绑定知识文档ID，临时态为空',
  original_name varchar(100) NOT NULL COMMENT '原始文件名',
  storage_name varchar(100) NOT NULL COMMENT 'UUID服务器文件名',
  physical_path varchar(500) NOT NULL COMMENT '知识库私有根目录相对路径',
  extension varchar(16) NOT NULL COMMENT '服务端校验扩展名',
  mime_type varchar(150) NOT NULL COMMENT '服务端规范化MIME',
  file_size bigint unsigned NOT NULL COMMENT '服务端真实文件大小',
  description varchar(500) NULL COMMENT '附件说明',
  bind_status tinyint unsigned NOT NULL DEFAULT 0 COMMENT '0未绑定临时文件 1已绑定业务附件',
  uploaded_by_id bigint NOT NULL COMMENT '上传用户ID',
  uploaded_by_name varchar(100) NOT NULL COMMENT '上传人名称快照',
  del_flag varchar(20) NOT NULL DEFAULT '0' COMMENT '删除标记：0未删除，删除后写入本行自增主键值',
  create_by varchar(64) NOT NULL DEFAULT '' COMMENT '上传账号',
  create_time datetime NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '上传时间',
  update_by varchar(64) NOT NULL DEFAULT '' COMMENT '更新账号',
  update_time datetime NULL COMMENT '更新时间',
  PRIMARY KEY (attachment_id),
  UNIQUE KEY uk_sf_kb_attachment_storage (storage_name),
  KEY idx_sf_kb_attachment_current (document_id, bind_status, del_flag),
  KEY idx_sf_kb_attachment_temp (bind_status, del_flag, create_time),
  KEY idx_sf_kb_attachment_uploader (uploaded_by_id, bind_status, del_flag)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='知识库私有附件对象';

CREATE TABLE IF NOT EXISTS sf_kb_attachment_access_audit (
  audit_id bigint NOT NULL AUTO_INCREMENT COMMENT '审计ID',
  document_id bigint NOT NULL COMMENT '知识文档ID',
  revision_no int unsigned NULL COMMENT '历史修订序号，当前附件为空',
  attachment_id bigint NOT NULL COMMENT '附件ID',
  operator_id bigint NOT NULL COMMENT '操作用户ID',
  operator_name varchar(100) NOT NULL COMMENT '操作人名称快照',
  operation_type tinyint unsigned NOT NULL COMMENT '0预览 1下载',
  result_code tinyint unsigned NOT NULL COMMENT '0成功 1失败',
  result_message varchar(500) NULL COMMENT '结果说明',
  operate_time datetime NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '操作时间',
  PRIMARY KEY (audit_id),
  KEY idx_sf_kb_access_document (document_id, operate_time),
  KEY idx_sf_kb_access_attachment (attachment_id, operate_time),
  KEY idx_sf_kb_access_operator (operator_id, operate_time)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='知识库附件访问审计';

-- 文档类型字典。0永久保留给 RCA；普通类型从1起递增且不得复用。
SET @kb_dict_id := (SELECT dict_id FROM sf_dict_type WHERE dict_type = 'knowledge_document_type' LIMIT 1);
INSERT INTO sf_dict_type(menu_id, dict_name, dict_type, status, remark, create_by, create_time, update_time)
SELECT 0, '知识文档类型', 'knowledge_document_type', '0',
       'dict_value使用数字字符串递增；0永久保留为RCA案例', 'admin', SYSDATE(), SYSDATE()
WHERE @kb_dict_id IS NULL;
SET @kb_dict_id := (SELECT dict_id FROM sf_dict_type WHERE dict_type = 'knowledge_document_type' LIMIT 1);

INSERT INTO sf_dict_data(dict_id, dict_sort, dict_label, dict_value, is_default, status, remark, create_by, create_time, update_time)
SELECT @kb_dict_id, 0, 'RCA案例', '0', 0, '0', 'RCA来源模块接入后启用创建入口', 'admin', SYSDATE(), SYSDATE()
WHERE NOT EXISTS (SELECT 1 FROM sf_dict_data WHERE dict_id = @kb_dict_id AND dict_value = '0');
INSERT INTO sf_dict_data(dict_id, dict_sort, dict_label, dict_value, is_default, status, create_by, create_time, update_time)
SELECT @kb_dict_id, 1, '技术文件', '1', 1, '0', 'admin', SYSDATE(), SYSDATE()
WHERE NOT EXISTS (SELECT 1 FROM sf_dict_data WHERE dict_id = @kb_dict_id AND dict_value = '1');
INSERT INTO sf_dict_data(dict_id, dict_sort, dict_label, dict_value, is_default, status, create_by, create_time, update_time)
SELECT @kb_dict_id, 2, '法规标准', '2', 0, '0', 'admin', SYSDATE(), SYSDATE()
WHERE NOT EXISTS (SELECT 1 FROM sf_dict_data WHERE dict_id = @kb_dict_id AND dict_value = '2');
INSERT INTO sf_dict_data(dict_id, dict_sort, dict_label, dict_value, is_default, status, create_by, create_time, update_time)
SELECT @kb_dict_id, 3, '经验反馈', '3', 0, '0', 'admin', SYSDATE(), SYSDATE()
WHERE NOT EXISTS (SELECT 1 FROM sf_dict_data WHERE dict_id = @kb_dict_id AND dict_value = '3');
INSERT INTO sf_dict_data(dict_id, dict_sort, dict_label, dict_value, is_default, status, create_by, create_time, update_time)
SELECT @kb_dict_id, 4, '培训资料', '4', 0, '0', 'admin', SYSDATE(), SYSDATE()
WHERE NOT EXISTS (SELECT 1 FROM sf_dict_data WHERE dict_id = @kb_dict_id AND dict_value = '4');

-- 复用表单编号服务，按年重置并在服务端创建事务中取号。
INSERT INTO sys_form_code(rule_code, rule_name, form_type, template, prefix, seq_length, reset_cycle,
  start_seq, current_seq, current_period, legacy_enabled, legacy_template, status, del_flag,
  create_by, create_time, remark)
SELECT 'KB_CODE', '知识文档编号', 7, '{PREFIX}-{YYYY}-{SEQ:5}', 'KB', 5, '每年',
  1, 1, DATE_FORMAT(SYSDATE(), '%Y'), 'N', '', '0', '0', 'admin', SYSDATE(), 'KB-{YYYY}-{SEQ:5}'
WHERE NOT EXISTS (SELECT 1 FROM sys_form_code WHERE rule_code = 'KB_CODE');

-- 动态菜单和按钮权限。ID从执行时最大值开始严格逐项递增，不预留号段。
SET @kb_parent_id := (SELECT menu_id FROM sys_menu WHERE path = 'knowledge-management' AND menu_type = 'M' LIMIT 1);
SET @next_menu_id := (SELECT COALESCE(MAX(menu_id), 0) + 1 FROM sys_menu);
INSERT INTO sys_menu(menu_id, menu_name, parent_id, order_num, path, component, query, route_name,
  is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, update_by, update_time, remark)
SELECT @next_menu_id, '资料与知识管理', 0, 20, 'knowledge-management', '', '', 'KnowledgeManagement',
  1, 0, 'M', '0', '0', '', 'folder', 'admin', SYSDATE(), '', NULL, '资料与知识管理目录'
WHERE @kb_parent_id IS NULL;
SET @kb_parent_id := (SELECT menu_id FROM sys_menu WHERE path = 'knowledge-management' AND menu_type = 'M' LIMIT 1);

SET @kb_menu_id := (SELECT menu_id FROM sys_menu WHERE perms = 'knowledgeBase:document:list' LIMIT 1);
SET @next_menu_id := (SELECT COALESCE(MAX(menu_id), 0) + 1 FROM sys_menu);
INSERT INTO sys_menu(menu_id, menu_name, parent_id, order_num, path, component, query, route_name,
  is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, update_by, update_time, remark)
SELECT @next_menu_id, '问题知识库', @kb_parent_id, 1, 'knowledge-base', 'KnowledgeBase/index', '', 'KnowledgeBase',
  1, 0, 'C', '0', '0', 'knowledgeBase:document:list', 'documentation', 'admin', SYSDATE(), '', NULL, '问题知识库一期普通文档'
WHERE @kb_menu_id IS NULL;
SET @kb_menu_id := (SELECT menu_id FROM sys_menu WHERE perms = 'knowledgeBase:document:list' LIMIT 1);

SET @next_menu_id := (SELECT COALESCE(MAX(menu_id), 0) + 1 FROM sys_menu);
INSERT INTO sys_menu(menu_id, menu_name, parent_id, order_num, path, component, query, route_name,
  is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, update_by, update_time, remark)
SELECT @next_menu_id, '知识文档查看', @kb_menu_id, 1, '#', '', '', '', 1, 0, 'F', '0', '0',
  'knowledgeBase:document:query', '#', 'admin', SYSDATE(), '', NULL, '知识文档详情和修订查看'
WHERE NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'knowledgeBase:document:query');
SET @next_menu_id := (SELECT COALESCE(MAX(menu_id), 0) + 1 FROM sys_menu);
INSERT INTO sys_menu(menu_id, menu_name, parent_id, order_num, path, component, query, route_name,
  is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, update_by, update_time, remark)
SELECT @next_menu_id, '知识文档新建', @kb_menu_id, 2, '#', '', '', '', 1, 0, 'F', '0', '0',
  'knowledgeBase:document:add', '#', 'admin', SYSDATE(), '', NULL, ''
WHERE NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'knowledgeBase:document:add');
SET @next_menu_id := (SELECT COALESCE(MAX(menu_id), 0) + 1 FROM sys_menu);
INSERT INTO sys_menu(menu_id, menu_name, parent_id, order_num, path, component, query, route_name,
  is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, update_by, update_time, remark)
SELECT @next_menu_id, '知识文档编辑', @kb_menu_id, 3, '#', '', '', '', 1, 0, 'F', '0', '0',
  'knowledgeBase:document:edit', '#', 'admin', SYSDATE(), '', NULL, ''
WHERE NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'knowledgeBase:document:edit');
SET @next_menu_id := (SELECT COALESCE(MAX(menu_id), 0) + 1 FROM sys_menu);
INSERT INTO sys_menu(menu_id, menu_name, parent_id, order_num, path, component, query, route_name,
  is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, update_by, update_time, remark)
SELECT @next_menu_id, '知识文档删除', @kb_menu_id, 4, '#', '', '', '', 1, 0, 'F', '0', '0',
  'knowledgeBase:document:remove', '#', 'admin', SYSDATE(), '', NULL, '普通软删除'
WHERE NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'knowledgeBase:document:remove');
SET @next_menu_id := (SELECT COALESCE(MAX(menu_id), 0) + 1 FROM sys_menu);
INSERT INTO sys_menu(menu_id, menu_name, parent_id, order_num, path, component, query, route_name,
  is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, update_by, update_time, remark)
SELECT @next_menu_id, '知识附件上传', @kb_menu_id, 5, '#', '', '', '', 1, 0, 'F', '0', '0',
  'knowledgeBase:attachment:upload', '#', 'admin', SYSDATE(), '', NULL, ''
WHERE NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'knowledgeBase:attachment:upload');
SET @next_menu_id := (SELECT COALESCE(MAX(menu_id), 0) + 1 FROM sys_menu);
INSERT INTO sys_menu(menu_id, menu_name, parent_id, order_num, path, component, query, route_name,
  is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, update_by, update_time, remark)
SELECT @next_menu_id, '知识附件预览', @kb_menu_id, 6, '#', '', '', '', 1, 0, 'F', '0', '0',
  'knowledgeBase:attachment:preview', '#', 'admin', SYSDATE(), '', NULL, ''
WHERE NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'knowledgeBase:attachment:preview');
SET @next_menu_id := (SELECT COALESCE(MAX(menu_id), 0) + 1 FROM sys_menu);
INSERT INTO sys_menu(menu_id, menu_name, parent_id, order_num, path, component, query, route_name,
  is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, update_by, update_time, remark)
SELECT @next_menu_id, '知识附件下载', @kb_menu_id, 7, '#', '', '', '', 1, 0, 'F', '0', '0',
  'knowledgeBase:attachment:download', '#', 'admin', SYSDATE(), '', NULL, ''
WHERE NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'knowledgeBase:attachment:download');

-- 仅为超级管理员角色初始化权限，其他角色由角色管理显式授权。
INSERT IGNORE INTO sys_role_menu(role_id, menu_id)
SELECT 1, menu_id FROM sys_menu
WHERE menu_id = @kb_parent_id OR menu_id = @kb_menu_id OR perms LIKE 'knowledgeBase:%';

COMMIT;

-- 部署后建议在目标数据量下执行：
-- EXPLAIN SELECT document_id FROM sf_kb_document
-- WHERE del_flag='0' AND document_type_value='1'
-- ORDER BY update_time DESC, document_id DESC LIMIT 0, 12;
