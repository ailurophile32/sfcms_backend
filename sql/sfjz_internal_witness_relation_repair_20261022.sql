-- 厂内见证计划/通知关系一次性修复（仅用于已审计的 sfjzcms_dev 与 sfjzcms）。
-- 执行前输出精确候选；候选数、进行中唯一性或档案附件门禁不匹配时整批中止。
-- 物理删除只覆盖父计划已物理不存在、无法无损恢复的孤儿链；软删除父计划仍视为存在。

DELIMITER $$

DROP PROCEDURE IF EXISTS repair_internal_witness_relations_20261022$$
CREATE PROCEDURE repair_internal_witness_relations_20261022()
BEGIN
  DECLARE expected_status_mismatch INT;
  DECLARE expected_orphan_internal_notice INT;
  DECLARE expected_orphan_supplier_notice INT;
  DECLARE expected_orphan_plan_workflow INT;
  DECLARE expected_orphan_business_notice INT;
  DECLARE expected_dangling_link INT;
  DECLARE expected_orphan_package INT;
  DECLARE expected_orphan_point INT;
  DECLARE actual_count INT;

  DECLARE EXIT HANDLER FOR SQLEXCEPTION
  BEGIN
    ROLLBACK;
    RESIGNAL;
  END;

  IF DATABASE() = 'sfjzcms_dev' THEN
    SET expected_status_mismatch = 5;
    SET expected_orphan_internal_notice = 6;
    SET expected_orphan_supplier_notice = 1;
    SET expected_orphan_plan_workflow = 2;
    SET expected_orphan_business_notice = 0;
    SET expected_dangling_link = 0;
    SET expected_orphan_package = 1;
    SET expected_orphan_point = 2;
  ELSEIF DATABASE() = 'sfjzcms' THEN
    SET expected_status_mismatch = 14;
    SET expected_orphan_internal_notice = 6;
    SET expected_orphan_supplier_notice = 0;
    SET expected_orphan_plan_workflow = 8;
    SET expected_orphan_business_notice = 6;
    SET expected_dangling_link = 2;
    SET expected_orphan_package = 0;
    SET expected_orphan_point = 7;
  ELSE
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = '当前数据库不在本次双库修复白名单中';
  END IF;

  DROP TEMPORARY TABLE IF EXISTS tmp_iwp_orphan_notice;
  CREATE TEMPORARY TABLE tmp_iwp_orphan_notice AS
  SELECT n.notice_id, n.notice_no, n.internal_plan_id, n.supplier_plan_id, n.workflow_instance_id
  FROM sf_witness_notice n
  LEFT JOIN sf_internal_witness_plan ip ON ip.plan_id = n.internal_plan_id
  LEFT JOIN sf_supplier_witness_plan sp ON sp.plan_id = n.supplier_plan_id
  WHERE n.del_flag = '0'
    AND ((n.internal_plan_id IS NOT NULL AND ip.plan_id IS NULL)
      OR (n.supplier_plan_id IS NOT NULL AND sp.plan_id IS NULL));
  ALTER TABLE tmp_iwp_orphan_notice ADD PRIMARY KEY (notice_id);

  DROP TEMPORARY TABLE IF EXISTS tmp_iwp_orphan_plan_instance;
  CREATE TEMPORARY TABLE tmp_iwp_orphan_plan_instance AS
  SELECT i.instance_id, i.business_id
  FROM sys_workflow_instance i
  LEFT JOIN sf_internal_witness_plan p ON p.plan_id = i.business_id
  WHERE i.form_key = 5 AND i.del_flag = '0' AND p.plan_id IS NULL;
  ALTER TABLE tmp_iwp_orphan_plan_instance ADD PRIMARY KEY (instance_id);

  DROP TEMPORARY TABLE IF EXISTS tmp_iwp_candidate_instance;
  CREATE TEMPORARY TABLE tmp_iwp_candidate_instance AS
  SELECT workflow_instance_id AS instance_id
  FROM tmp_iwp_orphan_notice
  WHERE workflow_instance_id IS NOT NULL
  UNION
  SELECT instance_id FROM tmp_iwp_orphan_plan_instance;
  ALTER TABLE tmp_iwp_candidate_instance ADD PRIMARY KEY (instance_id);

  DROP TEMPORARY TABLE IF EXISTS tmp_iwp_candidate_message;
  CREATE TEMPORARY TABLE tmp_iwp_candidate_message AS
  SELECT DISTINCT m.message_id
  FROM sys_workflow_message m
  LEFT JOIN tmp_iwp_candidate_instance ci ON ci.instance_id = m.instance_id
  LEFT JOIN tmp_iwp_orphan_notice n ON m.form_key = 4 AND m.business_id = n.notice_id
  LEFT JOIN tmp_iwp_orphan_plan_instance pi ON m.form_key = 5 AND m.business_id = pi.business_id
  WHERE ci.instance_id IS NOT NULL OR n.notice_id IS NOT NULL OR pi.business_id IS NOT NULL;
  ALTER TABLE tmp_iwp_candidate_message ADD PRIMARY KEY (message_id);

  DROP TEMPORARY TABLE IF EXISTS tmp_iwp_candidate_business_notice;
  CREATE TEMPORARY TABLE tmp_iwp_candidate_business_notice AS
  SELECT DISTINCT b.notification_id
  FROM sys_business_notification b
  LEFT JOIN tmp_iwp_orphan_notice n ON b.form_key = 4 AND b.business_id = n.notice_id
  LEFT JOIN tmp_iwp_orphan_plan_instance pi ON b.form_key = 5 AND b.business_id = pi.business_id
  WHERE n.notice_id IS NOT NULL OR pi.business_id IS NOT NULL;
  ALTER TABLE tmp_iwp_candidate_business_notice ADD PRIMARY KEY (notification_id);

  DROP TEMPORARY TABLE IF EXISTS tmp_iwp_orphan_package;
  CREATE TEMPORARY TABLE tmp_iwp_orphan_package AS
  SELECT a.package_id
  FROM sf_document_archive_package a
  LEFT JOIN sf_internal_witness_plan p ON p.plan_id = a.internal_plan_id
  WHERE a.del_flag = '0' AND a.internal_plan_id IS NOT NULL AND p.plan_id IS NULL;
  ALTER TABLE tmp_iwp_orphan_package ADD PRIMARY KEY (package_id);

  DROP TEMPORARY TABLE IF EXISTS tmp_iwp_orphan_point;
  CREATE TEMPORARY TABLE tmp_iwp_orphan_point AS
  SELECT a.point_id
  FROM sf_document_archive_point a
  LEFT JOIN sf_internal_witness_plan p ON p.plan_id = a.internal_plan_id
  WHERE a.del_flag = '0' AND a.internal_plan_id IS NOT NULL AND p.plan_id IS NULL;
  ALTER TABLE tmp_iwp_orphan_point ADD PRIMARY KEY (point_id);

  DROP TEMPORARY TABLE IF EXISTS tmp_iwp_status_mismatch;
  CREATE TEMPORARY TABLE tmp_iwp_status_mismatch AS
  SELECT p.plan_id
  FROM sf_internal_witness_plan p
  WHERE p.del_flag = '0'
    AND (
      (EXISTS (SELECT 1 FROM sf_witness_notice n WHERE n.internal_plan_id = p.plan_id AND n.del_flag = '0' AND n.status = 1)
        AND p.plan_status != 4)
      OR (NOT EXISTS (SELECT 1 FROM sf_witness_notice n WHERE n.internal_plan_id = p.plan_id AND n.del_flag = '0' AND n.status = 1)
        AND EXISTS (SELECT 1 FROM sf_witness_notice n WHERE n.internal_plan_id = p.plan_id AND n.del_flag = '0' AND n.status = 0)
        AND p.plan_status != 3)
      OR (NOT EXISTS (SELECT 1 FROM sf_witness_notice n WHERE n.internal_plan_id = p.plan_id AND n.del_flag = '0' AND n.status IN (0, 1))
        AND EXISTS (SELECT 1 FROM sf_witness_notice n WHERE n.notice_id = (SELECT MAX(x.notice_id) FROM sf_witness_notice x WHERE x.internal_plan_id = p.plan_id AND x.del_flag = '0') AND n.status = 2)
        AND p.plan_status != 5)
      OR (NOT EXISTS (SELECT 1 FROM sf_witness_notice n WHERE n.internal_plan_id = p.plan_id AND n.del_flag = '0' AND n.status IN (0, 1))
        AND EXISTS (SELECT 1 FROM sf_witness_notice n WHERE n.notice_id = (SELECT MAX(x.notice_id) FROM sf_witness_notice x WHERE x.internal_plan_id = p.plan_id AND x.del_flag = '0') AND n.status = 3)
        AND p.plan_status != 2)
    );
  ALTER TABLE tmp_iwp_status_mismatch ADD PRIMARY KEY (plan_id);

  DROP TEMPORARY TABLE IF EXISTS tmp_iwp_dangling_link;
  CREATE TEMPORARY TABLE tmp_iwp_dangling_link AS
  SELECT p.plan_id
  FROM sf_internal_witness_plan p
  WHERE p.del_flag = '0' AND p.linked_notice_no IS NOT NULL
    AND NOT EXISTS (
      SELECT 1 FROM sf_witness_notice n
      WHERE n.internal_plan_id = p.plan_id AND n.notice_no = p.linked_notice_no AND n.del_flag = '0'
    );
  ALTER TABLE tmp_iwp_dangling_link ADD PRIMARY KEY (plan_id);

  DROP TEMPORARY TABLE IF EXISTS tmp_iwp_plan_update;
  CREATE TEMPORARY TABLE tmp_iwp_plan_update AS
  SELECT p.plan_id
  FROM sf_internal_witness_plan p
  JOIN sf_witness_notice n ON n.notice_id = (
    SELECT MAX(x.notice_id) FROM sf_witness_notice x
    WHERE x.internal_plan_id = p.plan_id AND x.del_flag = '0' AND x.status IN (0, 1)
  )
  WHERE p.del_flag = '0'
    AND (p.plan_status != IF(n.status = 1, 4, 3)
      OR NOT (p.linked_notice_no <=> n.notice_no)
      OR NOT (p.witness_notice_date <=> COALESCE(n.customer_attend_date, n.witness_date)))
  UNION
  SELECT p.plan_id
  FROM sf_internal_witness_plan p
  JOIN sf_witness_notice n ON n.notice_id = (
    SELECT MAX(x.notice_id) FROM sf_witness_notice x
    WHERE x.internal_plan_id = p.plan_id AND x.del_flag = '0'
  )
  WHERE p.del_flag = '0' AND n.status IN (2, 3)
    AND NOT EXISTS (SELECT 1 FROM sf_witness_notice o WHERE o.internal_plan_id = p.plan_id AND o.del_flag = '0' AND o.status IN (0, 1))
    AND (p.plan_status != IF(n.status = 2, 5, 2)
      OR NOT (p.linked_notice_no <=> IF(n.status = 2, n.notice_no, NULL))
      OR NOT (p.witness_notice_date <=> IF(n.status = 2, COALESCE(n.customer_attend_date, n.witness_date), NULL)))
  UNION
  SELECT p.plan_id
  FROM sf_internal_witness_plan p
  WHERE p.del_flag = '0'
    AND NOT EXISTS (SELECT 1 FROM sf_witness_notice n WHERE n.internal_plan_id = p.plan_id AND n.del_flag = '0')
    AND (p.plan_status IN (3, 4, 5) OR p.linked_notice_no IS NOT NULL OR p.witness_notice_date IS NOT NULL);
  ALTER TABLE tmp_iwp_plan_update ADD PRIMARY KEY (plan_id);

  SELECT COUNT(*) INTO actual_count FROM tmp_iwp_status_mismatch;
  IF actual_count != expected_status_mismatch THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = '计划状态错位候选数与审计清单不一致';
  END IF;
  SELECT COUNT(*) INTO actual_count FROM tmp_iwp_orphan_notice WHERE internal_plan_id IS NOT NULL;
  IF actual_count != expected_orphan_internal_notice THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = '厂内孤儿通知候选数与审计清单不一致';
  END IF;
  SELECT COUNT(*) INTO actual_count FROM tmp_iwp_orphan_notice WHERE supplier_plan_id IS NOT NULL;
  IF actual_count != expected_orphan_supplier_notice THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = '供方孤儿通知候选数与审计清单不一致';
  END IF;
  SELECT COUNT(*) INTO actual_count FROM tmp_iwp_orphan_plan_instance;
  IF actual_count != expected_orphan_plan_workflow THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = '孤儿计划流程候选数与审计清单不一致';
  END IF;
  SELECT COUNT(*) INTO actual_count FROM tmp_iwp_candidate_business_notice;
  IF actual_count != expected_orphan_business_notice THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = '孤儿业务通知候选数与审计清单不一致';
  END IF;
  SELECT COUNT(*) INTO actual_count FROM tmp_iwp_dangling_link;
  IF actual_count != expected_dangling_link THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = '悬空通知编号候选数与审计清单不一致';
  END IF;
  SELECT COUNT(*) INTO actual_count FROM tmp_iwp_orphan_package;
  IF actual_count != expected_orphan_package THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = '孤儿资料包候选数与审计清单不一致';
  END IF;
  SELECT COUNT(*) INTO actual_count FROM tmp_iwp_orphan_point;
  IF actual_count != expected_orphan_point THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = '孤儿资料点候选数与审计清单不一致';
  END IF;

  SELECT COUNT(*) INTO actual_count
  FROM sf_document_archive_attachment a
  LEFT JOIN tmp_iwp_orphan_point p ON p.point_id = a.point_id
  LEFT JOIN tmp_iwp_orphan_package g ON g.package_id = a.package_id
  WHERE a.del_flag = '0' AND (p.point_id IS NOT NULL OR g.package_id IS NOT NULL);
  IF actual_count != 0 THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = '孤儿资料存在附件，已中止且不会删除文件';
  END IF;

  SELECT COUNT(*) INTO actual_count
  FROM (
    SELECT internal_plan_id
    FROM sf_witness_notice
    WHERE internal_plan_id IS NOT NULL AND del_flag = '0' AND status IN (0, 1)
    GROUP BY internal_plan_id HAVING COUNT(*) > 1
  ) duplicate_ongoing;
  IF actual_count != 0 THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = '存在一条计划多张进行中通知，已中止修复';
  END IF;

  -- 候选清单在任何写入前输出，JZTZ-2026-025 会随对应孤儿通知链被列出。
  SELECT 'orphan_notice' AS candidate_type, notice_id AS candidate_id, notice_no AS candidate_no
  FROM tmp_iwp_orphan_notice ORDER BY notice_id;
  SELECT 'orphan_plan_workflow' AS candidate_type, instance_id AS candidate_id, business_id AS business_id
  FROM tmp_iwp_orphan_plan_instance ORDER BY instance_id;
  SELECT 'status_mismatch' AS candidate_type, plan_id AS candidate_id FROM tmp_iwp_status_mismatch ORDER BY plan_id;
  SELECT 'dangling_link' AS candidate_type, plan_id AS candidate_id FROM tmp_iwp_dangling_link ORDER BY plan_id;
  SELECT 'plan_update' AS candidate_type, plan_id AS candidate_id FROM tmp_iwp_plan_update ORDER BY plan_id;
  SELECT 'orphan_package' AS candidate_type, package_id AS candidate_id FROM tmp_iwp_orphan_package ORDER BY package_id;
  SELECT 'orphan_point' AS candidate_type, point_id AS candidate_id FROM tmp_iwp_orphan_point ORDER BY point_id;

  -- 审计快照表不是业务表；保留原主键和整行内容，便于人工追溯或定点恢复。
  CREATE TABLE IF NOT EXISTS bak_iwp_relation_20261022_plan LIKE sf_internal_witness_plan;
  CREATE TABLE IF NOT EXISTS bak_iwp_relation_20261022_notice LIKE sf_witness_notice;
  CREATE TABLE IF NOT EXISTS bak_iwp_relation_20261022_workflow_instance LIKE sys_workflow_instance;
  CREATE TABLE IF NOT EXISTS bak_iwp_relation_20261022_workflow_task LIKE sys_workflow_task;
  CREATE TABLE IF NOT EXISTS bak_iwp_relation_20261022_workflow_log LIKE sys_workflow_log;
  CREATE TABLE IF NOT EXISTS bak_iwp_relation_20261022_workflow_message LIKE sys_workflow_message;
  CREATE TABLE IF NOT EXISTS bak_iwp_relation_20261022_workflow_message_recipient LIKE sys_workflow_message_recipient;
  CREATE TABLE IF NOT EXISTS bak_iwp_relation_20261022_business_notification LIKE sys_business_notification;
  CREATE TABLE IF NOT EXISTS bak_iwp_relation_20261022_archive_package LIKE sf_document_archive_package;
  CREATE TABLE IF NOT EXISTS bak_iwp_relation_20261022_archive_point LIKE sf_document_archive_point;

  INSERT IGNORE INTO bak_iwp_relation_20261022_plan
  SELECT p.* FROM sf_internal_witness_plan p
  JOIN tmp_iwp_plan_update c ON c.plan_id = p.plan_id;
  INSERT IGNORE INTO bak_iwp_relation_20261022_notice
  SELECT n.* FROM sf_witness_notice n
  WHERE n.notice_id IN (SELECT notice_id FROM tmp_iwp_orphan_notice)
     OR (n.internal_plan_id IS NOT NULL AND n.del_flag = '0'
       AND ((n.status IN (2, 3) AND n.active_key IS NOT NULL)
         OR (n.status IN (0, 1) AND NOT (n.active_key <=> CONCAT('IWP:', n.internal_plan_id)))));
  INSERT IGNORE INTO bak_iwp_relation_20261022_workflow_instance
  SELECT i.* FROM sys_workflow_instance i JOIN tmp_iwp_candidate_instance c ON c.instance_id = i.instance_id;
  INSERT IGNORE INTO bak_iwp_relation_20261022_workflow_task
  SELECT t.* FROM sys_workflow_task t JOIN tmp_iwp_candidate_instance c ON c.instance_id = t.instance_id;
  INSERT IGNORE INTO bak_iwp_relation_20261022_workflow_log
  SELECT l.* FROM sys_workflow_log l JOIN tmp_iwp_candidate_instance c ON c.instance_id = l.instance_id;
  INSERT IGNORE INTO bak_iwp_relation_20261022_workflow_message
  SELECT m.* FROM sys_workflow_message m JOIN tmp_iwp_candidate_message c ON c.message_id = m.message_id;
  INSERT IGNORE INTO bak_iwp_relation_20261022_workflow_message_recipient
  SELECT r.* FROM sys_workflow_message_recipient r JOIN tmp_iwp_candidate_message c ON c.message_id = r.message_id;
  INSERT IGNORE INTO bak_iwp_relation_20261022_business_notification
  SELECT b.* FROM sys_business_notification b JOIN tmp_iwp_candidate_business_notice c ON c.notification_id = b.notification_id;
  INSERT IGNORE INTO bak_iwp_relation_20261022_archive_package
  SELECT p.* FROM sf_document_archive_package p JOIN tmp_iwp_orphan_package c ON c.package_id = p.package_id;
  INSERT IGNORE INTO bak_iwp_relation_20261022_archive_point
  SELECT p.* FROM sf_document_archive_point p JOIN tmp_iwp_orphan_point c ON c.point_id = p.point_id;

  START TRANSACTION;

  DELETE r FROM sys_workflow_message_recipient r
  JOIN tmp_iwp_candidate_message c ON c.message_id = r.message_id;
  DELETE m FROM sys_workflow_message m
  JOIN tmp_iwp_candidate_message c ON c.message_id = m.message_id;
  DELETE t FROM sys_workflow_task t
  JOIN tmp_iwp_candidate_instance c ON c.instance_id = t.instance_id;
  DELETE l FROM sys_workflow_log l
  JOIN tmp_iwp_candidate_instance c ON c.instance_id = l.instance_id;
  DELETE b FROM sys_business_notification b
  JOIN tmp_iwp_candidate_business_notice c ON c.notification_id = b.notification_id;
  DELETE i FROM sys_workflow_instance i
  JOIN tmp_iwp_candidate_instance c ON c.instance_id = i.instance_id;
  DELETE n FROM sf_witness_notice n
  JOIN tmp_iwp_orphan_notice c ON c.notice_id = n.notice_id;
  DELETE p FROM sf_document_archive_point p
  JOIN tmp_iwp_orphan_point c ON c.point_id = p.point_id;
  DELETE p FROM sf_document_archive_package p
  JOIN tmp_iwp_orphan_package c ON c.package_id = p.package_id;

  -- 终态释放唯一键；进行中通知重新持有 IWP:{planId}，唯一约束继续兜底并发。
  UPDATE sf_witness_notice
  SET active_key = NULL, update_time = SYSDATE()
  WHERE internal_plan_id IS NOT NULL AND del_flag = '0' AND status IN (2, 3) AND active_key IS NOT NULL;
  UPDATE sf_witness_notice
  SET active_key = CONCAT('IWP:', internal_plan_id), update_time = SYSDATE()
  WHERE internal_plan_id IS NOT NULL AND del_flag = '0' AND status IN (0, 1)
    AND NOT (active_key <=> CONCAT('IWP:', internal_plan_id));

  -- 进行中通知优先；若无进行中通知则按最新未删除通知决定完成或回到待发。
  UPDATE sf_internal_witness_plan p
  JOIN sf_witness_notice n ON n.notice_id = (
    SELECT MAX(x.notice_id) FROM sf_witness_notice x
    WHERE x.internal_plan_id = p.plan_id AND x.del_flag = '0' AND x.status IN (0, 1)
  )
  SET p.plan_status = IF(n.status = 1, 4, 3),
      p.linked_notice_no = n.notice_no,
      p.witness_notice_date = COALESCE(n.customer_attend_date, n.witness_date),
      p.update_by = 'relation-repair-20261022', p.update_time = SYSDATE()
  WHERE p.del_flag = '0'
    AND (p.plan_status != IF(n.status = 1, 4, 3)
      OR NOT (p.linked_notice_no <=> n.notice_no)
      OR NOT (p.witness_notice_date <=> COALESCE(n.customer_attend_date, n.witness_date)));

  UPDATE sf_internal_witness_plan p
  JOIN sf_witness_notice n ON n.notice_id = (
    SELECT MAX(x.notice_id) FROM sf_witness_notice x
    WHERE x.internal_plan_id = p.plan_id AND x.del_flag = '0'
  )
  SET p.plan_status = IF(n.status = 2, 5, 2),
      p.linked_notice_no = IF(n.status = 2, n.notice_no, NULL),
      p.witness_notice_date = IF(n.status = 2, COALESCE(n.customer_attend_date, n.witness_date), NULL),
      p.update_by = 'relation-repair-20261022', p.update_time = SYSDATE()
  WHERE p.del_flag = '0' AND n.status IN (2, 3)
    AND NOT EXISTS (
      SELECT 1 FROM sf_witness_notice o
      WHERE o.internal_plan_id = p.plan_id AND o.del_flag = '0' AND o.status IN (0, 1)
    )
    AND (p.plan_status != IF(n.status = 2, 5, 2)
      OR NOT (p.linked_notice_no <=> IF(n.status = 2, n.notice_no, NULL))
      OR NOT (p.witness_notice_date <=> IF(n.status = 2, COALESCE(n.customer_attend_date, n.witness_date), NULL)));

  UPDATE sf_internal_witness_plan p
  SET p.plan_status = IF(p.plan_status IN (3, 4, 5), 2, p.plan_status),
      p.linked_notice_no = NULL,
      p.witness_notice_date = NULL,
      p.update_by = 'relation-repair-20261022', p.update_time = SYSDATE()
  WHERE p.del_flag = '0'
    AND NOT EXISTS (
      SELECT 1 FROM sf_witness_notice n WHERE n.internal_plan_id = p.plan_id AND n.del_flag = '0'
    )
    AND (p.plan_status IN (3, 4, 5) OR p.linked_notice_no IS NOT NULL OR p.witness_notice_date IS NOT NULL);

  -- Postflight：任一核心完整性指标非零则回滚本次事务。
  SELECT COUNT(*) INTO actual_count
  FROM sf_witness_notice n LEFT JOIN sf_internal_witness_plan p ON p.plan_id = n.internal_plan_id
  LEFT JOIN sf_supplier_witness_plan s ON s.plan_id = n.supplier_plan_id
  WHERE n.del_flag = '0' AND ((n.internal_plan_id IS NOT NULL AND p.plan_id IS NULL)
    OR (n.supplier_plan_id IS NOT NULL AND s.plan_id IS NULL));
  IF actual_count != 0 THEN SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Postflight失败：仍存在孤儿通知'; END IF;

  SELECT COUNT(*) INTO actual_count FROM (
    SELECT internal_plan_id FROM sf_witness_notice
    WHERE internal_plan_id IS NOT NULL AND del_flag = '0' AND status IN (0, 1)
    GROUP BY internal_plan_id HAVING COUNT(*) > 1
  ) duplicates_after;
  IF actual_count != 0 THEN SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Postflight失败：仍存在多张进行中通知'; END IF;

  SELECT COUNT(*) INTO actual_count FROM sf_witness_notice
  WHERE internal_plan_id IS NOT NULL AND del_flag = '0' AND status IN (2, 3) AND active_key IS NOT NULL;
  IF actual_count != 0 THEN SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Postflight失败：终态通知仍占用唯一键'; END IF;

  SELECT COUNT(*) INTO actual_count FROM sf_witness_notice
  WHERE internal_plan_id IS NOT NULL AND del_flag = '0' AND status IN (0, 1)
    AND NOT (active_key <=> CONCAT('IWP:', internal_plan_id));
  IF actual_count != 0 THEN SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Postflight失败：进行中通知唯一键错误'; END IF;

  SELECT COUNT(*) INTO actual_count
  FROM sf_internal_witness_plan p
  WHERE p.del_flag = '0' AND p.linked_notice_no IS NOT NULL
    AND NOT EXISTS (SELECT 1 FROM sf_witness_notice n WHERE n.internal_plan_id = p.plan_id AND n.notice_no = p.linked_notice_no AND n.del_flag = '0');
  IF actual_count != 0 THEN SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Postflight失败：仍存在悬空通知编号'; END IF;

  SELECT COUNT(*) INTO actual_count
  FROM sf_internal_witness_plan p
  WHERE p.del_flag = '0'
    AND (
      (EXISTS (SELECT 1 FROM sf_witness_notice n WHERE n.internal_plan_id = p.plan_id AND n.del_flag = '0' AND n.status = 1) AND p.plan_status != 4)
      OR (NOT EXISTS (SELECT 1 FROM sf_witness_notice n WHERE n.internal_plan_id = p.plan_id AND n.del_flag = '0' AND n.status = 1)
        AND EXISTS (SELECT 1 FROM sf_witness_notice n WHERE n.internal_plan_id = p.plan_id AND n.del_flag = '0' AND n.status = 0) AND p.plan_status != 3)
      OR (NOT EXISTS (SELECT 1 FROM sf_witness_notice n WHERE n.internal_plan_id = p.plan_id AND n.del_flag = '0' AND n.status IN (0, 1))
        AND EXISTS (SELECT 1 FROM sf_witness_notice n WHERE n.notice_id = (SELECT MAX(x.notice_id) FROM sf_witness_notice x WHERE x.internal_plan_id = p.plan_id AND x.del_flag = '0') AND n.status = 2) AND p.plan_status != 5)
      OR (NOT EXISTS (SELECT 1 FROM sf_witness_notice n WHERE n.internal_plan_id = p.plan_id AND n.del_flag = '0' AND n.status IN (0, 1))
        AND EXISTS (SELECT 1 FROM sf_witness_notice n WHERE n.notice_id = (SELECT MAX(x.notice_id) FROM sf_witness_notice x WHERE x.internal_plan_id = p.plan_id AND x.del_flag = '0') AND n.status = 3) AND p.plan_status != 2)
      OR (NOT EXISTS (SELECT 1 FROM sf_witness_notice n WHERE n.internal_plan_id = p.plan_id AND n.del_flag = '0') AND p.plan_status IN (3, 4, 5))
    );
  IF actual_count != 0 THEN SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Postflight失败：计划状态仍与通知事实错位'; END IF;

  SELECT COUNT(*) INTO actual_count
  FROM sf_witness_notice n
  JOIN sys_workflow_instance i ON i.instance_id = n.workflow_instance_id AND i.del_flag = '0'
  WHERE n.del_flag = '0'
    AND ((n.status = 0 AND (i.instance_status != 0 OR COALESCE(i.current_node_index, 0) != 0))
      OR (n.status = 1 AND (i.instance_status != 0 OR COALESCE(i.current_node_index, 0) = 0))
      OR (n.status = 2 AND i.instance_status != 1)
      OR (n.status = 3 AND i.instance_status NOT IN (3, 4)));
  IF actual_count != 0 THEN SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Postflight失败：通知状态与通知流程实例不一致'; END IF;

  SELECT COUNT(*) INTO actual_count
  FROM sys_workflow_instance i LEFT JOIN sf_internal_witness_plan p ON p.plan_id = i.business_id
  WHERE i.form_key = 5 AND i.del_flag = '0' AND p.plan_id IS NULL;
  IF actual_count != 0 THEN SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Postflight失败：仍存在无父计划流程'; END IF;

  SELECT COUNT(*) INTO actual_count
  FROM sys_business_notification b LEFT JOIN sf_internal_witness_plan p ON p.plan_id = b.business_id
  WHERE b.form_key = 5 AND p.plan_id IS NULL;
  IF actual_count != 0 THEN SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Postflight失败：仍存在无父计划业务通知'; END IF;

  SELECT COUNT(*) INTO actual_count
  FROM sf_document_archive_point a LEFT JOIN sf_internal_witness_plan p ON p.plan_id = a.internal_plan_id
  WHERE a.del_flag = '0' AND a.internal_plan_id IS NOT NULL AND p.plan_id IS NULL;
  IF actual_count != 0 THEN SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Postflight失败：仍存在孤儿资料点'; END IF;

  SELECT COUNT(*) INTO actual_count
  FROM sf_document_archive_package a LEFT JOIN sf_internal_witness_plan p ON p.plan_id = a.internal_plan_id
  WHERE a.del_flag = '0' AND a.internal_plan_id IS NOT NULL AND p.plan_id IS NULL;
  IF actual_count != 0 THEN SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Postflight失败：仍存在孤儿资料包'; END IF;

  COMMIT;

  SELECT DATABASE() AS repaired_database,
         (SELECT COUNT(*) FROM tmp_iwp_status_mismatch) AS repaired_status_count,
         (SELECT COUNT(*) FROM tmp_iwp_orphan_notice) AS deleted_orphan_notice_count,
         (SELECT COUNT(*) FROM tmp_iwp_candidate_instance) AS deleted_workflow_instance_count,
         (SELECT COUNT(*) FROM tmp_iwp_candidate_business_notice) AS deleted_business_notification_count,
         (SELECT COUNT(*) FROM tmp_iwp_orphan_package) AS deleted_archive_package_count,
         (SELECT COUNT(*) FROM tmp_iwp_orphan_point) AS deleted_archive_point_count;
END$$

CALL repair_internal_witness_relations_20261022()$$
DROP PROCEDURE repair_internal_witness_relations_20261022$$

DELIMITER ;
