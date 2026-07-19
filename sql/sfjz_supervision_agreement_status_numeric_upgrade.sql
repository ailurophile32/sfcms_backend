-- 监造协议签订情况数字编码升级 SQL。
-- 目标：业务表使用 tinyint，agreement_status 与 sf_agreement_risk_status 字典使用数字字符串编码。
-- 执行前必须确认下面三项检查均无结果；重复字典项需先人工合并，不在迁移中物理删除。

SELECT agreement_status, COUNT(*) AS row_count
FROM sf_supervision_agreement
WHERE COALESCE(TRIM(CAST(agreement_status AS CHAR)), '') NOT IN (
  '', '0', '1', '2', '3', '4', '5', '6',
  '监造协议已签订', '监造协议待签订', '监造协议洽谈中', '无监造',
  '核电MQCP', '项目MPP，由服务事业部负责', '预投工号，事业部负责'
)
GROUP BY agreement_status;

SELECT t.dict_type, d.dict_label, d.dict_value
FROM sf_dict_data d
JOIN sf_dict_type t ON t.dict_id = d.dict_id
WHERE t.dict_type IN ('agreement_status', 'sf_agreement_risk_status')
  AND d.dict_value NOT IN (
    '0', '1', '2', '3', '4', '5', '6',
    '监造协议已签订', '监造协议待签订', '监造协议洽谈中', '无监造',
    '核电MQCP', '项目MPP，由服务事业部负责', '预投工号，事业部负责'
  );

SELECT normalized.dict_type, normalized.target_value, COUNT(*) AS duplicate_count
FROM (
  SELECT t.dict_type,
         CASE d.dict_value
           WHEN '监造协议已签订' THEN '0'
           WHEN '监造协议待签订' THEN '1'
           WHEN '监造协议洽谈中' THEN '2'
           WHEN '无监造' THEN '3'
           WHEN '核电MQCP' THEN '4'
           WHEN '项目MPP，由服务事业部负责' THEN '5'
           WHEN '预投工号，事业部负责' THEN '6'
           ELSE d.dict_value
         END AS target_value
  FROM sf_dict_data d
  JOIN sf_dict_type t ON t.dict_id = d.dict_id
  WHERE t.dict_type IN ('agreement_status', 'sf_agreement_risk_status')
) normalized
GROUP BY normalized.dict_type, normalized.target_value
HAVING COUNT(*) > 1;

UPDATE sf_supervision_agreement
SET agreement_status = CASE TRIM(CAST(agreement_status AS CHAR))
  WHEN '监造协议已签订' THEN '0'
  WHEN '监造协议待签订' THEN '1'
  WHEN '监造协议洽谈中' THEN '2'
  WHEN '无监造' THEN '3'
  WHEN '核电MQCP' THEN '4'
  WHEN '项目MPP，由服务事业部负责' THEN '5'
  WHEN '预投工号，事业部负责' THEN '6'
  WHEN '' THEN NULL
  ELSE agreement_status
END
WHERE TRIM(CAST(agreement_status AS CHAR)) IN (
  '', '监造协议已签订', '监造协议待签订', '监造协议洽谈中', '无监造',
  '核电MQCP', '项目MPP，由服务事业部负责', '预投工号，事业部负责'
);

ALTER TABLE sf_supervision_agreement
  MODIFY agreement_status tinyint unsigned NULL DEFAULT NULL
    COMMENT '签订情况（0监造协议已签订 1监造协议待签订 2监造协议洽谈中 3无监造 4核电MQCP 5项目MPP由服务事业部负责 6预投工号事业部负责）';

UPDATE sf_dict_data d
JOIN sf_dict_type t ON t.dict_id = d.dict_id
SET d.dict_value = CASE d.dict_value
      WHEN '监造协议已签订' THEN '0'
      WHEN '监造协议待签订' THEN '1'
      WHEN '监造协议洽谈中' THEN '2'
      WHEN '无监造' THEN '3'
      WHEN '核电MQCP' THEN '4'
      WHEN '项目MPP，由服务事业部负责' THEN '5'
      WHEN '预投工号，事业部负责' THEN '6'
      ELSE d.dict_value
    END,
    d.update_by = 'admin',
    d.update_time = sysdate()
WHERE t.dict_type IN ('agreement_status', 'sf_agreement_risk_status')
  AND d.dict_value IN (
    '监造协议已签订', '监造协议待签订', '监造协议洽谈中', '无监造',
    '核电MQCP', '项目MPP，由服务事业部负责', '预投工号，事业部负责'
  );
