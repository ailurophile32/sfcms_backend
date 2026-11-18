-- 目标：47.120.64.188:15432 / sfjzcms_dev / public。
-- 用户已授权补齐来源质量计划415、416、417的W/H工序原文到供方工序及见证点字典。
-- 仅补缺失项，复用启用同名项；新编码高于本字典所有历史编码，单事务且可重复执行。
-- 只读核验：两字典各14个来源名称均有一个有效项；本轮新增应为见证点13项、工序14项。
WITH labels(ordinal,label) AS (VALUES
    (1, '冷却器水压试验-B版'),
    (2, '开工先决条件检查'),
    (3, '焊接'),
    (4, '焊接外观,尺寸检查'),
    (5, '焊缝着色探伤'),
    (6, '防异物检查'),
    (7, '冷却器水压试验'),
    (8, '气密试验'),
    (9, '冷却器外形尺寸检查'),
    (10, '外观检查'),
    (11, '完工文件审查'),
    (12, '清理'),
    (13, '外观,安装尺寸检验'),
    (14, '完工文件(质量篇)审查')
)
SELECT t.dict_id,t.dict_type,l.ordinal,l.label,count(d.dict_code) AS active_count,min(d.dict_value COLLATE "C") AS dict_value
FROM labels l CROSS JOIN sf_dict_type t
LEFT JOIN sf_dict_data d ON d.dict_id=t.dict_id AND d.status='0' AND d.del_flag='0'
  AND lower(btrim(d.dict_label) COLLATE "C")=lower(l.label COLLATE "C")
WHERE t.dict_id IN(4,5) AND t.status='0' AND t.del_flag='0'
GROUP BY t.dict_id,t.dict_type,l.ordinal,l.label ORDER BY t.dict_id,l.ordinal;
SELECT dict_id,count(*) AS added_count FROM sf_dict_data WHERE remark='codex-supplier-dict-20261118-415-416-417' AND del_flag='0' GROUP BY dict_id ORDER BY dict_id;
