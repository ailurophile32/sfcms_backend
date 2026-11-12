-- PostgreSQL：意见整改单七节点配置升级，生产执行版。
-- 本次用户确认的目标数据库：sfjzcms；执行前仍须核对生产实例、端口及连接。
-- 在专用 SQL 编辑器中从头执行整个脚本；第一句 ROLLBACK 会撤销该连接尚未提交的事务。
-- 使用执行 SQL 脚本模式，遇到错误立即停止，不要选择跳过错误或继续提交。
-- 仅改配置草稿及阶段注释，不改业务单据、发布快照、实例、任务或日志。
-- 沿用 20261111 备份表及对应回滚脚本，不创建另一套备份。
ROLLBACK;
SET sfjzcms.target_database = 'sfjzcms';
SELECT inet_server_addr() AS server_ip, inet_server_port() AS server_port,
       current_database() AS actual_database, current_user AS execution_user,
       current_setting('sfjzcms.target_database', true) AS expected_database;
BEGIN;
DO $$ BEGIN
    IF current_setting('sfjzcms.target_database', true) IS DISTINCT FROM current_database() THEN
        RAISE EXCEPTION '目标库不匹配：当前连接为 %，本次指定为 %；请切换到已核定的生产连接后从头执行脚本',
            current_database(), current_setting('sfjzcms.target_database', true);
    END IF;
END $$;
CREATE TABLE IF NOT EXISTS public.rca_measure_plan_config_backup_20261111 (
    config_id bigint PRIMARY KEY, before_row jsonb NOT NULL, after_row jsonb NOT NULL,
    stage_comment text, applied boolean NOT NULL DEFAULT true
);
DO $$
DECLARE c sys_workflow_config%ROWTYPE; changed jsonb; nodes jsonb; sections jsonb;
        codes jsonb; saved jsonb; old_comment text;
BEGIN
    IF NOT EXISTS (SELECT 1 FROM sys_workflow_config WHERE form_key = 3 AND del_flag = '0') THEN
        RAISE EXCEPTION '未找到意见整改单配置；新环境请通过七节点默认模板创建';
    END IF;
    SELECT col_description('sf_rca_report'::regclass, attnum) INTO old_comment
    FROM pg_attribute WHERE attrelid = 'sf_rca_report'::regclass AND attname = 'stage';
    FOR c IN SELECT * FROM sys_workflow_config WHERE form_key = 3 AND del_flag = '0' FOR UPDATE LOOP
        SELECT jsonb_agg(n->>'nodeCode' ORDER BY ord) INTO codes
        FROM jsonb_array_elements(c.config_json::jsonb->'nodes') WITH ORDINALITY AS x(n, ord);
        IF codes = '["PROBLEM","ANALYSIS","MEASURE_PLAN","MEASURE_PLAN_APPROVAL","DUTY_MEASURE","CLOSE_VERIFY","COMPLETED"]'::jsonb THEN
            CONTINUE;
        END IF;
        IF codes IS DISTINCT FROM '["PROBLEM","ANALYSIS","DUTY_MEASURE","CLOSE_VERIFY","COMPLETED"]'::jsonb THEN
            RAISE EXCEPTION '配置 % 非预期五节点，禁止猜测修改', c.config_id;
        END IF;
        IF EXISTS (SELECT 1 FROM public.rca_measure_plan_config_backup_20261111 WHERE config_id = c.config_id) THEN
            RAISE EXCEPTION '配置 % 已处理或已回滚，不覆盖备份', c.config_id;
        END IF;
        changed := c.config_json::jsonb;
        nodes := changed->'nodes';
        nodes := jsonb_set(nodes, '{1,submitButtonText}', '"提交至制定纠正方案"'::jsonb);
        nodes := jsonb_set(nodes, '{2,actions}',
            CASE WHEN (nodes#>'{2,actions}') ? 'rollback' THEN nodes#>'{2,actions}'
                 ELSE coalesce(nodes#>'{2,actions}', '[]'::jsonb) || '["rollback"]'::jsonb END);
        nodes := jsonb_set(nodes, '{2,rollbackRule}', '{"range":"specified","targetNodeCode":"MEASURE_PLAN","resubmitMode":"normal"}'::jsonb);
        changed := jsonb_set(changed, '{nodes}', jsonb_build_array(nodes->0, nodes->1)
            || '[{"nodeCode":"MEASURE_PLAN","name":"制定纠正方案","type":0,"role":"","operatorStrategy":1,"operatorConfigs":{"1":{"role":"","operatorUserIds":[],"operatorUsers":[],"operatorRules":[]}},"sectionKeys":["measure_plan"],"actions":["submit","withdraw","transfer","communicate","cc"],"allowReject":false,"signMode":0,"deadlineDays":0,"submitButtonText":"提交至纠正方案审批"},{"nodeCode":"MEASURE_PLAN_APPROVAL","name":"纠正方案审批","type":1,"role":"","operatorStrategy":1,"operatorConfigs":{"1":{"role":"","operatorUserIds":[],"operatorUsers":[],"operatorRules":[]}},"sectionKeys":["measure_plan_approval"],"actions":["submit","reject","transfer","communicate","cc"],"allowReject":true,"signMode":0,"deadlineDays":0,"submitButtonText":"通过"}]'::jsonb || jsonb_build_array(nodes->2, nodes->3, nodes->4));
        sections := changed->'sections';
        IF (SELECT jsonb_agg(s->>'key' ORDER BY ord) FROM jsonb_array_elements(sections) WITH ORDINALITY AS x(s,ord))
            IS DISTINCT FROM '["problem","analysis","duty_measure","close_verify"]'::jsonb THEN
            RAISE EXCEPTION '配置 % 的业务分区不正确', c.config_id;
        END IF;
        changed := jsonb_set(changed, '{sections}', jsonb_build_array(sections->0, sections->1)
            || '[{"key":"measure_plan","name":"制定纠正方案","required":true},{"key":"measure_plan_approval","name":"纠正方案审批","required":true}]'::jsonb
            || jsonb_build_array(sections->2, sections->3));
        -- 缺少新节点办理人时必须停用；补充配置后通过现有服务正式发布，不伪造版本或指纹。
        UPDATE sys_workflow_config SET config_json = changed::text, status = '1',
            update_by = 'rca-plan-migration', update_time = localtimestamp WHERE config_id = c.config_id;
        SELECT to_jsonb(t) INTO saved FROM sys_workflow_config t WHERE config_id = c.config_id;
        INSERT INTO public.rca_measure_plan_config_backup_20261111 VALUES (c.config_id,to_jsonb(c),saved,old_comment,true);
    END LOOP;
END $$;
COMMENT ON COLUMN sf_rca_report.stage IS '阶段：0问题登记 1组织原因分析 2制定纠正方案 3纠正方案审批 4纠正措施 5关闭验证 6完成';
SELECT current_database() AS target_database, count(*) AS changed_configs
FROM public.rca_measure_plan_config_backup_20261111 WHERE applied;
COMMIT;
