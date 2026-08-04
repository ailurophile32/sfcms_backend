-- 修改中核质量计划变更单表，允许 source_plan_id 为空以支持暂存时未选择源计划
-- 变更原因：支持暂存操作跳过必填项校验，允许用户先创建草稿后再选择关联的源质量计划

-- 执行 SQL
ALTER TABLE sf_cnnc_quality_plan_change
MODIFY COLUMN source_plan_id BIGINT(20) NULL COMMENT '关联的中核质量计划ID';

-- 回滚 SQL
-- ALTER TABLE sf_cnnc_quality_plan_change
-- MODIFY COLUMN source_plan_id BIGINT(20) NOT NULL COMMENT '关联的中核质量计划ID';
