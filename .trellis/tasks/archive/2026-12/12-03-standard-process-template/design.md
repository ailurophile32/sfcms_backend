# 已确认实现设计

sf_standard_process_template 每行一条工序；四项文本有效记录部分唯一索引，周期 numeric(12,2)，逻辑删除写主键文本。导入先解析，之后同事务批量 ON CONFLICT DO NOTHING，任何已有记录不更新；无效组记录原 Excel 坐标并跳过。复用公共原工作簿错误标注与下载生命周期。接口 /basicSettings/standardProcessTemplate；列表列偏好 basic-standard-process-template 前后端一致。正式 PostgreSQL 正向、回滚及核验脚本，目标 sfjzcms_dev.public，菜单挂基础设置第三项，普通角色不自动授权。
