-- PostgreSQL：将厂内/供方通知现有六节点流程定义改为五节点。
-- 执行前核实连接目标并备份。范围：form_key IN (4,8) 且 del_flag='0'。
-- 不修改 sf_witness_notice、sys_workflow_instance、旧发布快照或任何待办/日志。
-- 原第3/4节点策略、节点模式及部门/角色范围须一致；同一范围内的不同办理人取并集。
-- 合并保留原第3节点编码和办理设置，按钮/抄送名单取并集，默认时限5天。
-- 依赖新版前后端代码及工区质控结构脚本 sfjz_witness_notice_merged_execution_pg_20261126.sql。
-- 指纹仅设置“待重新发布”标记；刷新编辑页即可看到五节点，再点“保存并发布”。
-- 新版后端首次启动新通知时也会识别指纹变化并通过正式发布链路生成新快照。
BEGIN;
SET LOCAL lock_timeout = '5s';
SET LOCAL search_path = public, pg_temp;
LOCK TABLE public.sys_workflow_config IN SHARE ROW EXCLUSIVE MODE;

CREATE TABLE IF NOT EXISTS public.sf_witness_flow_merge_backup_20261126 (
    config_id bigint PRIMARY KEY,
    before_row jsonb NOT NULL,
    after_config_json jsonb NOT NULL,
    after_fingerprint varchar(255) NOT NULL,
    after_update_time timestamp(0) without time zone NOT NULL,
    backed_up_at timestamp with time zone NOT NULL DEFAULT current_timestamp,
    rolled_back_at timestamp with time zone
);
COMMENT ON TABLE public.sf_witness_flow_merge_backup_20261126 IS
    '20261126见证通知合并流程定义备份；回滚后保留以供审计';

-- 仅当前连接中的辅助函数，不创建永久业务函数；按原顺序合并去重。
CREATE OR REPLACE FUNCTION pg_temp.witness_merge_values(a jsonb, b jsonb)
RETURNS jsonb LANGUAGE sql IMMUTABLE AS $fn$
    SELECT coalesce(jsonb_agg(value ORDER BY first_pos), '[]'::jsonb)
    FROM (SELECT value, min(pos) AS first_pos
          FROM jsonb_array_elements(coalesce(a, '[]'::jsonb) || coalesce(b, '[]'::jsonb))
               WITH ORDINALITY AS t(value, pos)
          GROUP BY value) AS unique_values
$fn$;

-- 仅合并同一范围的办理人员，不新增部门、角色或改变或签/会签。
CREATE OR REPLACE FUNCTION pg_temp.witness_merge_operator_config(a jsonb, b jsonb, config_id bigint)
RETURNS jsonb LANGUAGE plpgsql AS $operator$
DECLARE result jsonb; rules jsonb := '[]'::jsonb; one jsonb; other jsonb;
        field text; count_matches integer;
BEGIN
    IF (a-ARRAY['operatorUsers','operatorUserIds','operatorRules'])
       IS DISTINCT FROM (b-ARRAY['operatorUsers','operatorUserIds','operatorRules'])
       OR jsonb_array_length(coalesce(a->'operatorRules','[]'::jsonb))
          <> jsonb_array_length(coalesce(b->'operatorRules','[]'::jsonb)) THEN
        RAISE EXCEPTION '流程配置ID=%原第3/4节点的办理策略或部门/角色范围不同，不能自动合并',config_id;
    END IF;
    result := a;
    FOREACH field IN ARRAY ARRAY['operatorUsers','operatorUserIds'] LOOP
        IF a ? field OR b ? field THEN
            result := jsonb_set(result,ARRAY[field],pg_temp.witness_merge_values(a->field,b->field));
        END IF;
    END LOOP;
    FOR one IN SELECT value FROM jsonb_array_elements(coalesce(a->'operatorRules','[]'::jsonb)) LOOP
        SELECT count(*) INTO count_matches
        FROM jsonb_array_elements(coalesce(b->'operatorRules','[]'::jsonb)) x
        WHERE (x-ARRAY['staff','staffIds'])=(one-ARRAY['staff','staffIds']);
        IF count_matches<>1 OR (SELECT count(*) FROM jsonb_array_elements(a->'operatorRules') x
            WHERE (x-ARRAY['staff','staffIds'])=(one-ARRAY['staff','staffIds']))<>1 THEN
            RAISE EXCEPTION '流程配置ID=%原第3/4节点的部门/角色规则不唯一或范围不同，不能自动合并',config_id;
        END IF;
        SELECT value INTO other FROM jsonb_array_elements(b->'operatorRules')
        WHERE (value-ARRAY['staff','staffIds'])=(one-ARRAY['staff','staffIds']);
        one := one || jsonb_build_object('staffIds',pg_temp.witness_merge_values(one->'staffIds',other->'staffIds'));
        IF one ? 'staff' OR other ? 'staff' THEN
            one := jsonb_set(one,'{staff}',pg_temp.witness_merge_values(one->'staff',other->'staff'));
        END IF;
        rules := rules || jsonb_build_array(one);
    END LOOP;
    IF a ? 'operatorRules' OR b ? 'operatorRules' THEN
        result := jsonb_set(result,'{operatorRules}',rules);
    END IF;
    RETURN result;
END;
$operator$;

DO $merge$
DECLARE
    c record; cfg jsonb; nodes jsonb; next_nodes jsonb; next_sections jsonb;
    internal_node jsonb; execution_node jsonb; merged jsonb; n jsonb; section jsonb; merged_operator jsonb;
    merged_code text; removed_code text; customer_code text; strategy text;
    fingerprint text; field text; i integer; total integer := 0; changed integer := 0;
    cc_internal boolean; cc_execution boolean;
    changed_at timestamp(0) := date_trunc('second', clock_timestamp())::timestamp;
    old_keys text[] := ARRAY['notice_entry','cust_attend','int_attend','exec_entry','notice_close'];
    new_keys text[] := ARRAY['notice_entry','cust_attend','exec_entry','notice_close'];
BEGIN
    FOR c IN SELECT * FROM public.sys_workflow_config
             WHERE form_key IN (4,8) AND del_flag = '0' ORDER BY config_id FOR UPDATE
    LOOP
        total := total + 1;
        cfg := c.config_json::jsonb;
        nodes := cfg->'nodes';
        IF jsonb_typeof(cfg) IS DISTINCT FROM 'object'
           OR jsonb_typeof(nodes) IS DISTINCT FROM 'array' THEN
            RAISE EXCEPTION '流程配置ID=%的config_json/nodes无效，未做任何修改', c.config_id;
        END IF;
        IF jsonb_array_length(nodes) = 5 THEN
            FOR i IN 0..3 LOOP
                IF nodes->i->'sectionKeys' IS DISTINCT FROM jsonb_build_array(new_keys[i+1])
                   OR nodes->i->>'type' IS DISTINCT FROM (CASE WHEN i=3 THEN '1' ELSE '0' END)
                   OR (nodes->i ? 'stage' AND nodes->i->>'stage' IS DISTINCT FROM i::text) THEN
                    RAISE EXCEPTION '流程配置ID=%不是支持的新版五节点布局，请检查后处理', c.config_id;
                END IF;
            END LOOP;
            IF nodes->4->>'type' IS DISTINCT FROM '3'
               OR coalesce(nodes->4->'sectionKeys','[]'::jsonb) <> '[]'::jsonb
               OR (nodes->4 ? 'stage' AND nodes->4->>'stage' IS DISTINCT FROM '4') THEN
                RAISE EXCEPTION '流程配置ID=%的完成节点无效', c.config_id;
            END IF;
            RAISE NOTICE '流程配置ID=%已为新版五节点，跳过', c.config_id;
            CONTINUE;
        END IF;
        IF jsonb_array_length(nodes) <> 6 THEN
            RAISE EXCEPTION '流程配置ID=%的节点数量不是6，拒绝猜测转换', c.config_id;
        END IF;
        FOR i IN 0..4 LOOP
            IF nodes->i->'sectionKeys' IS DISTINCT FROM jsonb_build_array(old_keys[i+1])
               OR nodes->i->>'type' IS DISTINCT FROM (CASE WHEN i=4 THEN '1' ELSE '0' END) THEN
                RAISE EXCEPTION '流程配置ID=%第%节点的区块或类型不符合原六节点契约', c.config_id, i+1;
            END IF;
        END LOOP;
        IF nodes->5->>'type' IS DISTINCT FROM '3'
           OR coalesce(nodes->5->'sectionKeys','[]'::jsonb) <> '[]'::jsonb
           OR EXISTS (SELECT 1 FROM jsonb_array_elements(nodes) x
                      WHERE coalesce(x->>'nodeCode','') COLLATE "C" !~ '^[A-Z][A-Z0-9_]{1,63}$')
           OR (SELECT count(DISTINCT x->>'nodeCode') FROM jsonb_array_elements(nodes) x) <> 6 THEN
            RAISE EXCEPTION '流程配置ID=%的完成节点或稳定节点编码无效', c.config_id;
        END IF;
        internal_node := nodes->2; execution_node := nodes->3;
        strategy := internal_node->>'operatorStrategy';
        IF strategy IS NULL OR strategy IS DISTINCT FROM execution_node->>'operatorStrategy'
           OR internal_node->'signMode' IS DISTINCT FROM execution_node->'signMode'
           OR internal_node->'roleId' IS DISTINCT FROM execution_node->'roleId'
           OR (internal_node->'roleId' IS NULL AND internal_node->'role' IS DISTINCT FROM execution_node->'role')
           OR coalesce(internal_node->'operatorUserIds','[]'::jsonb)
              IS DISTINCT FROM coalesce(execution_node->'operatorUserIds','[]'::jsonb)
           OR coalesce(internal_node->'operatorRules','[]'::jsonb)
              IS DISTINCT FROM coalesce(execution_node->'operatorRules','[]'::jsonb)
           OR coalesce(internal_node->'operatorUsers','[]'::jsonb)
              IS DISTINCT FROM coalesce(execution_node->'operatorUsers','[]'::jsonb) THEN
            RAISE EXCEPTION '流程配置ID=%原第3/4节点办理策略、角色或节点模式不同，不能自动合并', c.config_id;
        END IF;
        merged_operator := pg_temp.witness_merge_operator_config(
            coalesce(internal_node#>ARRAY['operatorConfigs',strategy], '{}'::jsonb),
            coalesce(execution_node#>ARRAY['operatorConfigs',strategy], '{}'::jsonb),c.config_id);
        IF internal_node->'rollbackRule' IS NOT NULL AND execution_node->'rollbackRule' IS NOT NULL
           AND internal_node->'rollbackRule' IS DISTINCT FROM execution_node->'rollbackRule' THEN
            RAISE EXCEPTION '流程配置ID=%原第3/4节点退回规则不同，请先统一后重跑', c.config_id;
        END IF;
        cc_internal := coalesce((internal_node->>'ccEnabled')::boolean,false)
                       OR coalesce((internal_node->'actions') ? 'cc',false);
        cc_execution := coalesce((execution_node->>'ccEnabled')::boolean,false)
                        OR coalesce((execution_node->'actions') ? 'cc',false);
        IF cc_internal AND cc_execution AND coalesce(internal_node->>'ccTiming','')
           IS DISTINCT FROM coalesce(execution_node->>'ccTiming','') THEN
            RAISE EXCEPTION '流程配置ID=%原第3/4节点抄送时机不同，请先统一后重跑', c.config_id;
        END IF;
        merged_code := internal_node->>'nodeCode'; removed_code := execution_node->>'nodeCode';
        customer_code := nodes->1->>'nodeCode';
        merged := internal_node || jsonb_build_object(
            'name','内部出席安排及见证执行', 'type',0, 'sectionKeys',jsonb_build_array('exec_entry'),
            'deadlineDays',5, 'actions',pg_temp.witness_merge_values(internal_node->'actions',execution_node->'actions'),
            'submitButtonText',coalesce(execution_node->>'submitButtonText',''),
            'ccEnabled',cc_internal OR cc_execution,
            'ccTiming',CASE WHEN cc_internal THEN coalesce(internal_node->>'ccTiming','')
                           WHEN cc_execution THEN coalesce(execution_node->>'ccTiming','') ELSE '' END);
        merged := merged || jsonb_build_object(
            'allowReject', (merged->'actions') ? 'reject',
            'operatorConfigs',coalesce(internal_node->'operatorConfigs','{}'::jsonb)
                              || jsonb_build_object(strategy,merged_operator));
        FOREACH field IN ARRAY ARRAY['ccTargets','ccTargetIds','ccPosts','ccPostKeys','ccPostIds'] LOOP
            IF internal_node ? field OR execution_node ? field THEN
                merged := jsonb_set(merged,ARRAY[field],
                    pg_temp.witness_merge_values(internal_node->field,execution_node->field));
            END IF;
        END LOOP;
        IF merged->'rollbackRule' IS NULL AND execution_node->'rollbackRule' IS NOT NULL THEN
            merged := jsonb_set(merged,'{rollbackRule}',execution_node->'rollbackRule');
        END IF;
        next_nodes := jsonb_build_array(nodes->0,nodes->1,merged,nodes->4,nodes->5);
        FOR i IN 0..4 LOOP
            n := next_nodes->i;
            n := jsonb_set(n,'{stage}',to_jsonb(i));
            IF n#>>'{rollbackRule,targetNodeCode}' = removed_code THEN
                n := jsonb_set(n,'{rollbackRule,targetNodeCode}',to_jsonb(merged_code));
            END IF;
            -- 合并节点不能退回自己；原执行退回内部安排改为退回合并节点的上一节点。
            IF i=2 AND n#>>'{rollbackRule,targetNodeCode}' = merged_code THEN
                n := jsonb_set(n,'{rollbackRule,targetNodeCode}',to_jsonb(customer_code));
            END IF;
            IF i=1 AND coalesce(internal_node->>'name','') <> '' AND n ? 'submitButtonText' THEN
                n := jsonb_set(n,'{submitButtonText}',to_jsonb(replace(n->>'submitButtonText',
                               internal_node->>'name','内部出席安排及见证执行')));
            END IF;
            next_nodes := jsonb_set(next_nodes,ARRAY[i::text],n);
        END LOOP;
        IF cfg ? 'sections' AND (jsonb_typeof(cfg->'sections') IS DISTINCT FROM 'array'
           OR EXISTS (SELECT 1 FROM jsonb_array_elements(cfg->'sections') x
                      WHERE NOT (coalesce(x->>'key','') = ANY(old_keys)))
           OR (SELECT count(*) <> count(DISTINCT x->>'key')
               FROM jsonb_array_elements(cfg->'sections') x)) THEN
            RAISE EXCEPTION '流程配置ID=%包含未知区块，拒绝丢弃自定义配置', c.config_id;
        END IF;
        next_sections := '[]'::jsonb;
        FOR i IN 0..3 LOOP
            SELECT value INTO section FROM jsonb_array_elements(coalesce(cfg->'sections','[]'::jsonb))
                WHERE value->>'key'=new_keys[i+1] LIMIT 1;
            section := coalesce(section,jsonb_build_object('key',new_keys[i+1],'required',true));
            section := section || jsonb_build_object('name',next_nodes->i->>'name');
            next_sections := next_sections || jsonb_build_array(section);
        END LOOP;
        cfg := cfg || jsonb_build_object('nodes',next_nodes,'sections',next_sections);
        fingerprint := 'witness-merge-20261126:' || md5(cfg::text);
        IF EXISTS (SELECT 1 FROM public.sf_witness_flow_merge_backup_20261126 WHERE config_id=c.config_id) THEN
            RAISE EXCEPTION '流程配置ID=%已有本次迁移备份但当前仍为六节点，请检查是否已回滚或被修改', c.config_id;
        END IF;
        INSERT INTO public.sf_witness_flow_merge_backup_20261126
            (config_id,before_row,after_config_json,after_fingerprint,after_update_time)
        VALUES (c.config_id,to_jsonb(c),cfg,fingerprint,changed_at);
        UPDATE public.sys_workflow_config SET config_json=cfg::text, config_fingerprint=fingerprint,
            update_by='sql:witness-merge-20261126', update_time=changed_at WHERE config_id=c.config_id;
        changed := changed + 1;
        RAISE NOTICE '已合并流程配置ID=%，名称=%；原节点编码%保留，%移除',
            c.config_id,c.flow_name,merged_code,removed_code;
    END LOOP;
    IF total=0 THEN RAISE EXCEPTION '当前数据库没有厂内/供方通知配置，请检查连接目标'; END IF;
    RAISE NOTICE '检查%份配置，转换%份；旧通知、实例和发布快照未修改',total,changed;
END;
$merge$;
COMMIT;

SELECT config_id,flow_name,form_key,version,
       jsonb_array_length(config_json::jsonb->'nodes') AS node_count,
       config_json::jsonb#>>'{nodes,2,name}' AS merged_node_name,
       config_fingerprint
FROM public.sys_workflow_config WHERE form_key IN (4,8) AND del_flag='0' ORDER BY config_id;
