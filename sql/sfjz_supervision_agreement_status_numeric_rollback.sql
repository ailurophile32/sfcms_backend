-- 监造协议签订情况数字编码回滚 SQL。
-- 仅在应用代码同步回滚为 String 字段后执行。

ALTER TABLE sf_supervision_agreement
  MODIFY agreement_status varchar(100) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL DEFAULT ''
    COMMENT '监造协议/ITP/MQCP签订情况';

UPDATE sf_supervision_agreement
SET agreement_status = CASE agreement_status
  WHEN '0' THEN '监造协议已签订'
  WHEN '1' THEN '监造协议待签订'
  WHEN '2' THEN '监造协议洽谈中'
  WHEN '3' THEN '无监造'
  WHEN '4' THEN '核电MQCP'
  WHEN '5' THEN '项目MPP，由服务事业部负责'
  WHEN '6' THEN '预投工号，事业部负责'
  ELSE agreement_status
END;

UPDATE sf_dict_data d
JOIN sf_dict_type t ON t.dict_id = d.dict_id
SET d.dict_value = CASE d.dict_value
      WHEN '0' THEN '监造协议已签订'
      WHEN '1' THEN '监造协议待签订'
      WHEN '2' THEN '监造协议洽谈中'
      WHEN '3' THEN '无监造'
      WHEN '4' THEN '核电MQCP'
      WHEN '5' THEN '项目MPP，由服务事业部负责'
      WHEN '6' THEN '预投工号，事业部负责'
      ELSE d.dict_value
    END,
    d.update_by = 'admin',
    d.update_time = sysdate()
WHERE t.dict_type = 'agreement_status';

UPDATE sf_dict_data d
JOIN sf_dict_type t ON t.dict_id = d.dict_id
SET d.dict_value = CASE d.dict_value
      WHEN '0' THEN '监造协议已签订'
      WHEN '1' THEN '监造协议待签订'
      WHEN '2' THEN '监造协议洽谈中'
      WHEN '3' THEN '无监造'
      WHEN '4' THEN '核电MQCP'
      WHEN '5' THEN '项目MPP，由服务事业部负责'
      WHEN '6' THEN '预投工号，事业部负责'
      ELSE d.dict_value
    END,
    d.update_by = 'admin',
    d.update_time = sysdate()
WHERE t.dict_type = 'sf_agreement_risk_status';
