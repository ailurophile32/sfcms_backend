package com.liangyu.system.mapper;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.InputStream;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.apache.ibatis.builder.xml.XMLMapperBuilder;
import org.apache.ibatis.mapping.MappedStatement;
import org.apache.ibatis.session.Configuration;
import org.junit.jupiter.api.Test;

/** 业务通知 Mapper XML 契约测试。 */
class SysNotificationMapperXmlTest
{
    private static final String PREFIX = "com.liangyu.system.mapper.SysNotificationMapper.";

    @Test
    void witnessAreaOverdueNotifiesFrozenOwnerWithoutCreatingWorkflowTask() throws Exception
    {
        Configuration configuration = mapperConfiguration();
        String reconcile = sql(configuration, "reconcileWitnessNoticeAreaOverdue", reconcileParams());

        assertTrue(reconcile.contains("INSERT INTO sys_business_notification"));
        assertFalse(reconcile.contains("INSERT INTO sys_workflow_task"));
        assertTrue(reconcile.contains("rule.rule_code = 'WITNESS_NOTICE_AREA_OVERDUE'"));
        assertTrue(reconcile.contains("@> '[\"notice_entry\"]'::jsonb"));
        assertTrue(reconcile.contains("node->>'ownerNoticeUserId'"));
        assertTrue(reconcile.contains("WITH ORDINALITY frozen_node(node, node_order)"));
        assertTrue(reconcile.contains("ORDER BY node_order"));
        assertTrue(reconcile.contains("split_part(a.owner_names, '/', 1)"));
        assertTrue(reconcile.contains("ORDER BY a.update_time DESC NULLS LAST, a.agreement_id DESC"));
        assertTrue(reconcile.contains("u.active_flag = 'Y'"));
        assertTrue(reconcile.contains("i.current_node_index = t.node_index"));
        assertTrue(reconcile.contains("i.current_node_round = t.node_round"));
        assertTrue(reconcile.contains("owner_task.notice_enabled = 1"));
        assertTrue(reconcile.contains("CAST(c.instance_id AS text) || CAST(':' AS text) || CAST(c.node_round AS text)"));
        assertTrue(reconcile.contains("ON CONFLICT (rule_code, business_key, recipient_user_id) DO UPDATE"));
    }

    @Test
    void witnessAreaOverdueClosesWhenNoValidSourceRemains() throws Exception
    {
        Configuration configuration = mapperConfiguration();
        String close = sql(configuration, "closeInvalidWitnessNoticeAreaOverdue", closeParams());

        assertTrue(close.contains("WITH valid_candidates AS"));
        assertTrue(close.contains("n.rule_code = 'WITNESS_NOTICE_AREA_OVERDUE'"));
        assertTrue(close.contains("notification_status = CAST(? AS smallint)"));
        assertTrue(close.contains("AND NOT EXISTS ( SELECT 1 FROM valid_candidates c"));
        assertTrue(close.contains("c.owner_user_id = n.recipient_user_id"));
    }

    @Test
    void dqtCreateAndCloseUseSameProjectOwnersInsteadOfFixedRecipients() throws Exception
    {
        Configuration configuration = mapperConfiguration();
        for (String statement : List.of("reconcileDqtUpload", "closeInvalidDqtUpload"))
        {
            Map<String, Object> params = statement.startsWith("close") ? closeParams() : reconcileParams();
            params.put("businessId", 42L);
            params.put("dqtPendingProcessStatus", 0);
            String query = sql(configuration, statement, params);
            assertTrue(query.contains("SELECT DISTINCT u.user_id, u.nick_name"));
            assertTrue(query.contains("btrim(a.project_name) = nullif(btrim(d.source_project_name), '')"));
            assertTrue(query.contains("split_part(a.owner_names, '/', 1)"));
            assertTrue(query.contains("split_part(a.owner_names, '/', 2)"));
            assertFalse(query.contains("split_part(a.owner_names, '/', 3)"));
            assertFalse(query.contains("sys_notification_rule_recipient"));
        }
    }

    @Test
    void internalAdvanceSubtractsRuleAdvanceDaysFromNoticeDateWithoutAffectingUnlinkedNotice() throws Exception
    {
        Configuration configuration = mapperConfiguration();
        Map<String, Object> reconcileParams = reconcileParams();
        reconcileParams.put("businessId", 10L);
        reconcileParams.put("pendingNotificationStatus", 0);
        reconcileParams.put("internalAdvancePlanStatuses", List.of(2));
        String reconcileSql = sql(configuration, "reconcileInternalAdvance", reconcileParams);
        assertTrue(reconcileSql.contains("DATE(p.notice_date)"));
        assertTrue(reconcileSql.contains("GREATEST(COALESCE(r.advance_days, 0), 0)"));
        assertTrue(reconcileSql.contains("INTERVAL '1 day'"));
        assertTrue(reconcileSql.contains("COALESCE(r.send_time, '08:00:00')"));

        Map<String, Object> syncParams = reconcileParams();
        syncParams.put("planIds", List.of(10L));
        syncParams.put("pendingNotificationStatus", 0);
        syncParams.put("internalAdvancePlanStatuses", List.of(2));
        syncParams.put("cancelledNotificationStatus", 3);
        syncParams.put("openNotificationStatuses", List.of(0, 1));
        syncParams.put("unlinkedNoticePlanStatus", 2);
        syncParams.put("resolvedNotificationStatus", 2);
        String syncSql = sql(configuration, "syncInternalPlanNotifications", syncParams);
        assertTrue(syncSql.contains("GREATEST(COALESCE(r.advance_days, 0), 0)"));

        Map<String, Object> unlinkedParams = reconcileParams();
        unlinkedParams.put("businessId", 10L);
        unlinkedParams.put("pendingNotificationStatus", 0);
        unlinkedParams.put("unlinkedNoticePlanStatus", 2);
        String unlinkedSql = sql(configuration, "reconcileUnlinkedNotice", unlinkedParams);
        assertTrue(unlinkedSql.contains("COALESCE(w.send_time, '08:00:00')"));
        assertFalse(unlinkedSql.contains("w.advance_days"));
    }

    private Map<String, Object> reconcileParams()
    {
        Map<String, Object> params = baseParams();
        params.put("activeNotificationStatus", 1);
        params.put("unreadReadStatus", 0);
        params.put("closedNotificationStatuses", List.of(2, 3));
        return params;
    }

    private Map<String, Object> closeParams()
    {
        Map<String, Object> params = baseParams();
        params.put("resolvedNotificationStatus", 2);
        params.put("openNotificationStatuses", List.of(0, 1));
        return params;
    }

    private Map<String, Object> baseParams()
    {
        Map<String, Object> params = new HashMap<>();
        params.put("activeNotifyStatus", 1);
        params.put("pendingTaskStatus", 0);
        params.put("taskRecordType", 0);
        params.put("runningInstanceStatus", 0);
        params.put("witnessNoticeFormKey", 4);
        params.put("deadlineStageOverdue", 2);
        return params;
    }

    private Configuration mapperConfiguration() throws Exception
    {
        Configuration configuration = new Configuration();
        String resource = "mapper/system/SysNotificationMapper.xml";
        try (InputStream input = getClass().getClassLoader().getResourceAsStream(resource))
        {
            assertNotNull(input);
            new XMLMapperBuilder(input, configuration, resource, configuration.getSqlFragments()).parse();
        }
        return configuration;
    }

    private String sql(Configuration configuration, String statementId, Object parameter)
    {
        MappedStatement statement = configuration.getMappedStatement(PREFIX + statementId);
        return statement.getBoundSql(parameter).getSql().replaceAll("\\s+", " ").trim();
    }
}
