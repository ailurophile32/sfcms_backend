package com.liangyu.system.registry;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;
import com.liangyu.common.exception.ServiceException;

/**
 * 表格与表单配置显式注册中心回归测试。
 *
 * 功能职责：验证正式表格、列表字段白名单及生产调度表单元数据完整且不可变。
 * 输入：代码约定的表格、列、表单阶段、区域、控件和属性标识。
 * 输出：只允许显式注册的列表与表单配置范围通过校验。
 * 约束：不扫描 Controller、实体、数据库或前端路由推导注册项。
 */
class TableConfigurationRegistryTest
{
    @Test
    void workAreaIncludesIndependentQualityStaffColumn()
    {
        assertTrue(TableConfigurationRegistry.getRegisteredColumnKeys("basic-work-area-staff").contains("qualityNames"));
        assertFalse(TableConfigurationRegistry.getRegisteredColumnKeys("basic-work-area-staff").contains("action"));
        assertFalse(TableConfigurationRegistry.getRegisteredColumnKeys("basic-work-area-staff").contains("qualityUserIds"));
    }

    @Test
    void supplierNuclearPickerTablesHaveIndependentBusinessColumns()
    {
        var candidates = TableConfigurationRegistry.requireDefinition("overlay-supplier-nuclear-witness-candidates");
        var preview = TableConfigurationRegistry.requireDefinition("overlay-supplier-nuclear-witness-preview");
        assertEquals(List.of("componentName", "serialNo", "procedure", "sourcePointName", "sourcePointType", "nuclearPlanRevision", "remark"),
                List.copyOf(candidates.listColumnKeys()));
        assertEquals(List.of("jobNo", "componentName", "serialNo", "witnessPoint"),
                List.copyOf(preview.listColumnKeys()));
        assertEquals("见证点", candidates.listColumns().get("procedure").codeDisplayName());
        for (var table : List.of(candidates, preview))
        {
            assertFalse(table.listColumnKeys().contains("action"));
            assertFalse(table.listColumnKeys().contains("select"));
            assertFalse(table.listColumnKeys().contains("__sfj_table_filler__"));
            assertFalse(table.supportsFormStage(TableConfigurationRegistry.FormStage.ADD));
        }
    }

    @Test
    void supplierQualityHasNoWorkflowOrChangeOrderColumns()
    {
        var keys = TableConfigurationRegistry.requireDefinition("plan-supplier-nuclear-quality-plan").listColumnKeys();
        assertTrue(keys.contains("status"));
        assertTrue(TableConfigurationRegistry.isRegisteredColumn("plan-nuclear-quality-plan", "productType"));
        for (String key : List.of("productType", "stage", "currentNodeName", "currentAssigneeName", "hasChange", "relatedChangeNo", "action"))
            assertFalse(keys.contains(key));
    }

    @Test
    void correctionPlanHasIndependentFourBusinessColumns()
    {
        var plan = TableConfigurationRegistry.requireDefinition("overlay-rca-measure-plan");
        assertEquals(List.of("responsibleDeptName", "executorUserName", "content", "planCompleteDate"), List.copyOf(plan.listColumnKeys()));
        assertFalse(plan.listColumnKeys().contains("index"));
        assertFalse(plan.listColumnKeys().contains("action"));
        assertTrue(TableConfigurationRegistry.requireDefinition("overlay-rca-duty-measures").listColumnKeys().contains("completionEvidence"));
    }

    @Test
    void nuclearWitnessVersionsAndDatePreviewAreRegisteredWithoutAuxiliaryColumns()
    {
        assertTrue(TableConfigurationRegistry.isRegisteredColumn("plan-internal-witness-plan", "nuclearPlanRevision"));
        var candidates = TableConfigurationRegistry.requireDefinition("overlay-nuclear-witness-candidates");
        assertEquals(List.of("componentName", "planProcessValue", "sourcePointName", "sourcePointType", "serialNo", "witnessPointName",
                "nuclearPlanRevision", "basisFileNo", "recordNo", "remark"), List.copyOf(candidates.listColumnKeys()));
        assertFalse(TableConfigurationRegistry.isRegisteredColumn("overlay-nuclear-witness-candidates", "version"));
        var preview = TableConfigurationRegistry.requireDefinition("overlay-nuclear-witness-preview");
        assertEquals(List.of("jobNo", "componentName", "planProcessValue", "sourcePointName", "sourcePointType", "serialNo", "witnessPointName",
                "matchedPlanSourceLabel", "matchedPlanBaseDate", "matchOffset", "plannedWitnessDate"), List.copyOf(preview.listColumnKeys()));
        assertFalse(preview.listColumnKeys().contains("candidateKey"));
        assertFalse(preview.listColumnKeys().contains("select"));
        assertFalse(preview.listColumnKeys().contains("action"));
    }

    @Test
    void witnessNoticeVersionsHaveIndependentColumns()
    {
        var table = TableConfigurationRegistry.requireDefinition("overlay-witness-notice-versions");
        assertEquals(List.of("revisionNo", "noticeNo", "statusLabel", "createByName", "createTime"),
                List.copyOf(table.listColumnKeys()));
        assertFalse(table.listColumnKeys().contains("action"));
    }

    /** 分析人员单独保存偏好，仅开放五个业务列；默认配置与前端一致，操作列不参与设置。 */
    @Test
    void rcaAnalysisParticipantsHaveIndependentListDefaults()
    {
        var table = TableConfigurationRegistry.requireDefinition("overlay-rca-analysis-participants");
        assertEquals(List.of("deptName", "analystUserName", "professionalOpinion", "attachments", "fillDate"),
                List.copyOf(table.listColumnKeys()));
        var names = List.of("部门/条线/事业部", "分析人员", "回复意见", "附件", "填写日期");
        var widths = List.of(260, 180, 340, 240, 160);
        int index = 0;
        for (var column : table.listColumns().values())
        {
            assertEquals(names.get(index), column.codeDisplayName());
            assertEquals(widths.get(index).intValue(), column.defaultWidth());
            assertEquals(++index, column.defaultOrder());
        }
        assertFalse(table.listColumnKeys().contains("action"));
        assertFalse(table.listColumnKeys().contains("__sfj_table_filler__"));
        assertFalse(table.supportsFormStage(TableConfigurationRegistry.FormStage.ADD));
        assertFalse(table.supportsFormStage(TableConfigurationRegistry.FormStage.EDIT));
    }

    /** 措施正文复用列偏好存储，仅开放六个业务列；默认列名、宽度和顺序与前端保持一致。 */
    @Test
    void rcaDutyMeasuresHaveIndependentListDefaults()
    {
        var table = TableConfigurationRegistry.requireDefinition("overlay-rca-duty-measures");
        assertEquals(List.of("responsibleDeptName", "executorUserName", "content",
                "planCompleteDate", "completionEvidence", "status"), List.copyOf(table.listColumnKeys()));
        var names = List.of("纠正部门", "执行人", "措施内容", "计划完成", "完成依据", "状态");
        var widths = List.of(260, 180, 300, 160, 300, 140);
        int index = 0;
        for (var column : table.listColumns().values())
        {
            assertEquals(names.get(index), column.codeDisplayName());
            assertEquals(widths.get(index).intValue(), column.defaultWidth());
            assertEquals(++index, column.defaultOrder());
        }
        assertFalse(table.supportsFormStage(TableConfigurationRegistry.FormStage.ADD));
        assertFalse(table.supportsFormStage(TableConfigurationRegistry.FormStage.EDIT));
    }

    /** 非 JSON 文本列同批注册；列表补列不能开放 JSON 或表单配置。 */
    @Test
    void textColumnsAreRegisteredWithoutJsonOrFormScopes()
    {
        Map<String, Set<String>> expected = Map.of(
                "plan-internal-witness-plan", Set.of("remark"),
                "system-dict-data", Set.of("cssClass", "listClass"),
                "system-menu", Set.of("path", "query", "isFrame", "isCache", "parentName"));
        expected.forEach((tableName, keys) -> {
            assertTrue(TableConfigurationRegistry.getRegisteredColumnKeys(tableName).containsAll(keys));
            for (String excluded : List.of("action", "formJson", "responsibleAreaJson"))
            {
                assertFalse(TableConfigurationRegistry.isRegisteredColumn(tableName, excluded));
            }
            assertFalse(TableConfigurationRegistry.requireDefinition(tableName)
                    .supportsFormStage(TableConfigurationRegistry.FormStage.ADD));
            assertFalse(TableConfigurationRegistry.requireDefinition(tableName)
                    .supportsFormStage(TableConfigurationRegistry.FormStage.EDIT));
        });
    }

    private static final List<String> BUSINESS_MAIN_TABLES_WITH_STANDARD_AUDIT_COLUMNS = List.of(
            "basic-work-area-staff",
            "basic-witness-template",
            "basic-supervision-agreement",
            "plan-nuclear-quality-plan", "plan-supplier-nuclear-quality-plan",
            "plan-witness-notice", "plan-supplier-witness-notice",
            "plan-internal-witness-plan",
            "plan-supplier-witness-plan",
            "plan-cnnc-quality-plan-change",
            "plan-component-plan",
            "plan-rca",
            "plan-quality-monitor-release",
            "plan-production-schedule",
            "work-contact-internal-contact",
            "knowledge-base-document-archive",
            "knowledge-base-documents");

    /** 数据库已具备标准审计字段的业务主表必须完整开放四个审计列。 */
    @Test
    void businessMainTablesRegisterStandardAuditColumns()
    {
        for (String tableName : BUSINESS_MAIN_TABLES_WITH_STANDARD_AUDIT_COLUMNS)
        {
            Set<String> keys = TableConfigurationRegistry.getRegisteredColumnKeys(tableName);
            assertTrue(keys.containsAll(Set.of("createBy", "createTime", "updateBy", "updateTime")), tableName);
            assertFalse(keys.contains("action"), tableName);
            assertFalse(keys.contains("__sfj_table_filler__"), tableName);
        }
    }

    /** 新接入主表仅开放六个真实列表字段，不开放动态表单。 */
    @Test
    void tableColumnViewRegistersOnlyBusinessColumns()
    {
        String tableName = "system-table-column-view";
        assertEquals(Set.of("menuName", "tableName", "preferenceCount", "preferenceUpdateTime",
                "defaultUpdateTime", "status"), TableConfigurationRegistry.getRegisteredColumnKeys(tableName));
        assertFalse(TableConfigurationRegistry.isRegisteredColumn(tableName, "action"));
        assertFalse(TableConfigurationRegistry.isRegisteredColumn(tableName, "__sfj_table_filler__"));
        assertFalse(TableConfigurationRegistry.requireDefinition(tableName).supportsFormStage(
                TableConfigurationRegistry.FormStage.ADD));
        assertFalse(TableConfigurationRegistry.requireDefinition(tableName).supportsFormStage(
                TableConfigurationRegistry.FormStage.EDIT));
    }

    /** 两端保持相同默认：所有已注册表格均随所在页面或弹层内容滚动。 */
    @Test
    void registeredTablesDefaultToPageScroll()
    {
        for (String tableName : TableConfigurationRegistry.getRegisteredTableNames())
        {
            assertEquals(1, TableConfigurationRegistry.getCodeDefaultScrollMode(tableName), tableName);
        }
    }
    @Test
    void businessDictItemsRegistersOnlyDetailColumns()
    {
        assertEquals(Set.of("dictLabel", "dictSort", "status", "isDefault"),
            TableConfigurationRegistry.getRegisteredColumnKeys("system-business-dict-items"));
        assertFalse(TableConfigurationRegistry.isRegisteredColumn("system-business-dict-items", "dictValue"));
        assertFalse(TableConfigurationRegistry.isRegisteredColumn("system-business-dict-items", "action"));
        assertFalse(TableConfigurationRegistry.isRegisteredColumn("system-business-dict-items", "index"));
    }

    /** 厂内列键与页面共享定义保持一致，只开放真实业务列。 */
    @Test
    void internalWitnessPlanRegistersCurrentBusinessColumns()
    {
        String tableName = "plan-internal-witness-plan";
        assertEquals(Set.of("jobNo", "capacityMw", "projectName", "productType", "planBasis", "componentName", "isNuclear",
                "planProcessValue",
                "witnessPointValue", "witnessPointType", "sourcePointName", "plannedWitnessDate", "noticeDays", "noticeDate",
                "ownerName", "sourceType", "nuclearPlanRevision", "planStatus", "workAreaValue", "planFinishDate",
                "isAb", "serialNo", "witnessNoticeDate", "linkedNoticeNo", "linkedWorkOrderNo",
                "reason", "onlineFlowFlag", "remark", "createBy", "createTime", "updateBy", "updateTime"),
                TableConfigurationRegistry.getRegisteredColumnKeys(tableName));
        assertFalse(TableConfigurationRegistry.isRegisteredColumn(tableName, "action"));
        assertFalse(TableConfigurationRegistry.isRegisteredColumn(tableName, "__sfj_table_filler__"));
        TableConfigurationRegistry.TableDefinition table = TableConfigurationRegistry.requireDefinition(tableName);
        assertFalse(table.supportsFormStage(TableConfigurationRegistry.FormStage.ADD));
        assertFalse(table.supportsFormStage(TableConfigurationRegistry.FormStage.EDIT));
    }

    @Test
    void witnessProductAndCustomerSourceColumnsAreRegistered()
    {
        assertTrue(TableConfigurationRegistry.isRegisteredColumn(
                "basic-supervision-agreement", "productType"));
        assertTrue(TableConfigurationRegistry.isRegisteredColumn(
                "basic-supervision-agreement", "isNuclear"));
        assertTrue(TableConfigurationRegistry.isRegisteredColumn(
                "basic-supervision-agreement", "contractNo"));
        assertTrue(TableConfigurationRegistry.isRegisteredColumn(
                "basic-supervision-agreement", "purchasePackageNo"));
        assertTrue(TableConfigurationRegistry.isRegisteredColumn(
                "plan-nuclear-quality-plan", "productType"));
        assertTrue(TableConfigurationRegistry.isRegisteredColumn(
                "plan-internal-witness-plan", "sourcePointName"));
        assertTrue(TableConfigurationRegistry.isRegisteredColumn(
                "plan-internal-witness-plan", "productType"));
        assertTrue(TableConfigurationRegistry.isRegisteredColumn(
                "plan-internal-witness-plan", "witnessPointType"));
    }

    /** 核电质量计划只注册列表业务列，并包含关联变更单派生列。 */
    @Test
    void nuclearQualityPlanRegistersChangeSummaryColumns()
    {
        String tableName = "plan-nuclear-quality-plan";
        assertEquals(Set.of("template", "productType", "projectName", "planTitle", "planNo", "subject",
                "revision", "status", "updateTime", "hasChange", "relatedChangeNo", "currentNodeName",
                "currentAssigneeName", "stage", "createTime", "remark", "createBy", "updateBy"),
                TableConfigurationRegistry.getRegisteredColumnKeys(tableName));
        assertFalse(TableConfigurationRegistry.isRegisteredColumn(tableName, "action"));
        assertFalse(TableConfigurationRegistry.isRegisteredColumn(tableName, "__sfj_table_filler__"));
    }

    /** 供方见证计划只开放列表业务列，避免漏注册或误开放表单配置。 */
    @Test
    void supplierWitnessPlanRegistersOnlyBusinessColumns()
    {
        String tableName = "plan-supplier-witness-plan";
        assertEquals(Set.of("jobNo", "projectName", "planBasis", "componentName", "planProcess",
                "serialNo", "witnessPoint", "plannedWitnessDate", "noticeDays", "noticeDate", "ownerName",
                "supplierName", "planStatus", "witnessResult", "supplierContact", "supplierPhone",
                "supervisionUnit", "supervisionRepresentative", "supervisionPhone", "purchaseOwnerName",
                "productStorageDate", "mqcpFlag", "isNuclear", "currentNoticeNo", "actualWitnessDate",
                "exceptionNote", "remark", "createBy", "createTime", "updateBy", "updateTime"),
                TableConfigurationRegistry.getRegisteredColumnKeys(tableName));
        assertFalse(TableConfigurationRegistry.isRegisteredColumn(tableName, "action"));
        assertFalse(TableConfigurationRegistry.isRegisteredColumn(tableName, "__sfj_table_filler__"));
        TableConfigurationRegistry.TableDefinition table = TableConfigurationRegistry.requireDefinition(tableName);
        assertEquals("供方见证计划", table.menuName());
        assertFalse(table.supportsFormStage(TableConfigurationRegistry.FormStage.ADD));
        assertFalse(table.supportsFormStage(TableConfigurationRegistry.FormStage.EDIT));
    }

    @Test
    void registryContainsExactlyExpectedExplicitTables()
    {
        List<String> expectedTableNames = List.of(
                "system-user",
                "system-table-column",
                "system-table-column-view",
                "system-role",
                "system-role-auth-user",
                "system-dict",
                "system-dict-data",
                "system-business-dict",
                "system-business-dict-items",
                "system-form-code",
                "system-workflow-config",
                "basic-work-area-staff",
                "basic-standard-process-template",
                "basic-witness-template",
                "basic-supervision-agreement",
                "plan-nuclear-quality-plan", "plan-supplier-nuclear-quality-plan",
                "plan-witness-notice", "plan-supplier-witness-notice",
                "plan-internal-witness-plan",
                "plan-supplier-witness-plan",
                "plan-cnnc-quality-plan-change",
                "plan-component-plan",
                "plan-component-plan-detail",
                "plan-rca",
                "plan-quality-monitor-release",
                "plan-production-schedule",
                "plan-production-schedule-detail",
                "work-contact-internal-contact",
                "work-contact-dqt-upload",
                "system-menu",
                "system-workflow-task-todo",
                "system-workflow-task-due-soon",
                "system-workflow-task-notice",
                "system-workflow-task-done",
                "system-workflow-log",
                "knowledge-base-document-archive",
                "system-auth-audit",
                "system-mail-task",
                "knowledge-base-documents",
                "overlay-dispatch-import-sync", "overlay-component-import-sync", "overlay-rca-analysis-participants",
                "overlay-rca-measure-plan",
                "overlay-rca-duty-measures",
                "overlay-nuclear-witness-candidates",
                "overlay-nuclear-witness-preview",
                "overlay-supplier-nuclear-witness-candidates",
                "overlay-supplier-nuclear-witness-preview",
                "overlay-agreement-witness-candidates",
                "overlay-witness-notice-versions",
                "overlay-nuclear-quality-versions",
                "overlay-nuclear-quality-cnnc-revisions",
                "overlay-nuclear-quality-cgn-revisions",
                "overlay-nuclear-quality-edits",
                "overlay-nuclear-quality-diff",
                "overlay-agreement-dictionary",
                "overlay-archive-candidates",
                "overlay-knowledge-diff",
                "overlay-statistics-contacts",
                "overlay-statistics-witness",
                "overlay-statistics-date-issues",
                "overlay-statistics-rca",
                "overlay-statistics-units",
                "overlay-dispatch-witness-candidates",
                "overlay-dispatch-witness-preview",
                "overlay-back-template-preview",
                "overlay-witness-notice-candidates",
                "overlay-role-user-selector",
                "overlay-document-templates");

        assertEquals(expectedTableNames, TableConfigurationRegistry.getRegisteredTableNames());
        assertEquals(expectedTableNames.size(), TableConfigurationRegistry.getRegisteredTableNames().size());
    }

    @Test
    void dqtUploadRegistersExactlyBusinessColumns()
    {
        assertEquals(Set.of("externalSupervisorName", "sourceProjectName", "problemDescription",
                "uploaderName", "createTime", "processStatus", "linkedContactNo",
                "ignoreReason", "remark", "updateTime"),
            TableConfigurationRegistry.getRegisteredColumnKeys("work-contact-dqt-upload"));
        assertFalse(TableConfigurationRegistry.isRegisteredColumn("work-contact-dqt-upload", "action"));
        assertFalse(TableConfigurationRegistry.isRegisteredColumn("work-contact-dqt-upload", "mainDocumentJson"));
    }

    @Test
    void authAuditRegistersExactlyReadOnlyBusinessColumns()
    {
        assertEquals(Set.of("nickName", "eventType", "loginMethod", "ipAddress", "clientInfo", "occurredAt",
                "status", "userName", "failureReason"),
            TableConfigurationRegistry.getRegisteredColumnKeys("system-auth-audit"));
        assertFalse(TableConfigurationRegistry.isRegisteredColumn("system-auth-audit", "action"));
        assertFalse(TableConfigurationRegistry.isRegisteredColumn("system-auth-audit", "detail"));
    }

    @Test
    void mailTaskRegistersExactlyReadOnlyBusinessColumns()
    {
        assertEquals(Set.of("businessNo", "businessName", "mailType", "recipientName", "recipientEmail",
                "mailStatus", "attemptCount", "createTime", "updateTime", "statusReason", "subject"),
            TableConfigurationRegistry.getRegisteredColumnKeys("system-mail-task"));
        assertFalse(TableConfigurationRegistry.isRegisteredColumn("system-mail-task", "action"));
        assertFalse(TableConfigurationRegistry.isRegisteredColumn("system-mail-task", "bodyHtml"));
    }

    /** 两个重点明细使用稳定表名，部套件工序只允许真实业务字段。 */
    @Test
    void componentDetailRegistersOnlyBusinessColumns()
    {
        assertEquals(Set.of("jobNo", "productType", "refDrawingNo", "componentName", "processName", "startDate",
                "finishDate", "workArea", "remark", "updateTime", "createTime"),
                TableConfigurationRegistry.requireDefinition("plan-component-plan-detail").listColumnKeys());
        assertFalse(TableConfigurationRegistry.requireDefinition("plan-component-plan-detail").listColumnKeys().contains("action"));
        assertFalse(TableConfigurationRegistry.requireDefinition("plan-component-plan-detail").listColumnKeys().contains("__table_preference__"));
    }

    @Test
    void dictDataRegistersListBusinessColumnsIncludingStyles()
    {
        Set<String> expectedColumnKeys = Set.of(
                "dictCode",
                "dictLabel",
                "dictValue",
                "dictSort",
                "status",
                "remark",
                "createTime",
                "dictType",
                "isDefault",
                "updateTime", "cssClass", "listClass");

        assertEquals(expectedColumnKeys,
                TableConfigurationRegistry.getRegisteredColumnKeys("system-dict-data"));
        assertFalse(TableConfigurationRegistry.isRegisteredColumn(
                "system-dict-data", "action"));
    }

    @Test
    void rcaRegistersListBusinessColumnsWithoutStatus()
    {
        Set<String> expectedColumnKeys = Set.of(
                "reportNo",
                "projectName",
                "issueCategory",
                "issueLevel",
                "stage",
                "progress",
                "compilerUserName",
                "compileDate",
                "componentName", "productType", "currentNodeName", "jobNo", "workContactNo", "problemDescription", "processName", "witnessPointName",
                "currentAssigneeName", "updateTime", "createTime", "remark", "createBy", "updateBy");

        assertEquals(expectedColumnKeys,
                TableConfigurationRegistry.getRegisteredColumnKeys("plan-rca"));
        assertFalse(TableConfigurationRegistry.isRegisteredColumn("plan-rca", "status"));
        assertFalse(TableConfigurationRegistry.isRegisteredColumn("plan-rca", "action"));
    }

    @Test
    void qualityMonitorReleaseRegistersOnlyListBusinessColumns()
    {
        String tableName = "plan-quality-monitor-release";
        assertEquals(Set.of("releaseNo", "projectName", "contractNo", "purchasePackageNo",
                "boxNo", "supplier", "releaseConclusion", "enableMonitor", "updateTime", "status",
                "manufacturer", "monitorStatus", "stage", "initiator",
                "currentAssigneeName", "createTime", "remark", "createBy", "updateBy"),
                TableConfigurationRegistry.getRegisteredColumnKeys(tableName));
        for (String excluded : List.of("action", "__sfj_table_filler__"))
        {
            assertFalse(TableConfigurationRegistry.isRegisteredColumn(tableName, excluded));
        }
        TableConfigurationRegistry.TableDefinition table =
                TableConfigurationRegistry.requireDefinition(tableName);
        assertFalse(table.supportsFormStage(TableConfigurationRegistry.FormStage.ADD));
        assertFalse(table.supportsFormStage(TableConfigurationRegistry.FormStage.EDIT));
    }

    @Test
    void productionScheduleDetailRegistersOnlyEightBusinessColumns()
    {
        Set<String> expectedColumnKeys = Set.of(
                "jobNo",
                "productType",
                "productionLine",
                "processName",
                "planStartDate",
                "planFinishDate",
                "planStartText",
                "planFinishText",
                "witnessPlanStatus",
                "workArea",
                "remark",
                "updateTime",
                "createTime");

        assertEquals(expectedColumnKeys,
                TableConfigurationRegistry.getRegisteredColumnKeys(
                        "plan-production-schedule-detail"));
        assertFalse(TableConfigurationRegistry.isRegisteredTable(
                "plan-production-schedule-detail-edit"));
        assertFalse(TableConfigurationRegistry.isRegisteredColumn(
                "plan-production-schedule-detail", "action"));
        assertFalse(TableConfigurationRegistry.isRegisteredColumn(
                "plan-production-schedule-detail", "__sfj_table_filler__"));
    }

    @Test
    void registryRejectsUnknownTablesAndColumns()
    {
        ServiceException tableError = assertThrows(ServiceException.class,
                () -> TableConfigurationRegistry.requireTable("unknown-table"));
        ServiceException columnError = assertThrows(ServiceException.class,
                () -> TableConfigurationRegistry.requireColumn(
                        "system-user", "unknownColumn"));

        assertEquals("表格未在代码注册中心登记：unknown-table", tableError.getMessage());
        assertEquals("列未在表格代码注册中心登记：system-user.unknownColumn",
                columnError.getMessage());
        assertTrue(TableConfigurationRegistry.isRegisteredTable("system-user"));
        assertTrue(TableConfigurationRegistry.isRegisteredColumn(
                "system-user", "userName"));
    }

    @Test
    void productionScheduleRegistersCompleteListAddAndEditFormMetadata()
    {
        TableConfigurationRegistry.TableDefinition table =
                TableConfigurationRegistry.requireDefinition("plan-production-schedule");

        assertTrue(table.supportsFormStage(TableConfigurationRegistry.FormStage.ADD));
        assertTrue(table.supportsFormStage(TableConfigurationRegistry.FormStage.EDIT));
        assertEquals("生产调度计划", table.menuName());
        assertEquals(Set.of(
                "planCycle",
                "meetingTitle",
                "sourceFileName",
                "manufacturingPlanCount",
                "createTime", "meetingDate", "remark", "updateTime", "createBy", "updateBy"),
                table.listColumnKeys());
        assertEquals(Set.of(
                "planCycle",
                "meetingTitle",
                "meetingDate",
                "sourceFileName",
                "remark"), table.formFields()
                        .get(TableConfigurationRegistry.FormStage.ADD).keySet());
        assertEquals(Set.of(
                "planCycle",
                "meetingDate",
                "sourceFileName",
                "createTime"), table.formFields()
                        .get(TableConfigurationRegistry.FormStage.EDIT).keySet());

        TableConfigurationRegistry.ColumnDefinition planCycle =
                TableConfigurationRegistry.requireListColumn(
                        "plan-production-schedule", "planCycle");
        assertEquals("调度日期", planCycle.codeDisplayName());
        assertEquals(140, planCycle.defaultWidth());
        assertEquals(1, planCycle.defaultOrder());
        assertEquals(TableConfigurationRegistry.FixedPosition.NONE,
                planCycle.defaultPosition());
        assertTrue(planCycle.defaultVisible());
        assertTrue(planCycle.userCustomizable());
        assertTrue(TableConfigurationRegistry.isRegisteredColumn(
                "plan-production-schedule", "meetingDate"));
        assertTrue(TableConfigurationRegistry.requireListColumn(
                "plan-production-schedule", "meetingDate").defaultVisible());
        assertFalse(TableConfigurationRegistry.isRegisteredColumn(
                "plan-production-schedule", "actionItemCount"));
        assertFalse(TableConfigurationRegistry.isRegisteredColumn(
                "plan-production-schedule", "externalServiceCount"));
        assertFalse(TableConfigurationRegistry.isRegisteredColumn(
                "plan-production-schedule", "equipmentRepairCount"));
        assertFalse(TableConfigurationRegistry.isRegisteredColumn(
                "plan-production-schedule", "staffCapabilityCount"));

        TableConfigurationRegistry.FormFieldDefinition meetingDate =
                TableConfigurationRegistry.requireFormField(
                        "plan-production-schedule",
                        TableConfigurationRegistry.FormStage.EDIT,
                        "meetingDate");
        assertEquals("会议日期", meetingDate.displayName());
        assertEquals("plan-basic-info", meetingDate.regionKey());
        assertTrue(meetingDate.codeRequired());
        assertEquals(TableConfigurationRegistry.FormComponent.DATE_PICKER,
                meetingDate.defaultComponent());

        TableConfigurationRegistry.FormFieldDefinition createTime =
                TableConfigurationRegistry.requireFormField(
                        "plan-production-schedule",
                        TableConfigurationRegistry.FormStage.EDIT,
                        "createTime");
        assertTrue(createTime.readOnly());
        assertEquals(TableConfigurationRegistry.FormComponent.READ_ONLY,
                createTime.defaultComponent());

        TableConfigurationRegistry.FormFieldDefinition meetingTitle =
                TableConfigurationRegistry.requireFormField(
                        "plan-production-schedule",
                        TableConfigurationRegistry.FormStage.ADD,
                        "meetingTitle");
        assertTrue(meetingTitle.codeRequired());
        assertEquals(TableConfigurationRegistry.FormComponent.INPUT,
                meetingTitle.defaultComponent());

        TableConfigurationRegistry.FormFieldDefinition remark =
                TableConfigurationRegistry.requireFormField(
                        "plan-production-schedule",
                        TableConfigurationRegistry.FormStage.ADD,
                        "remark");
        assertEquals(TableConfigurationRegistry.FormComponent.TEXTAREA,
                remark.defaultComponent());
        assertEquals(Set.of("placeholder", "maxLength", "rows", "showCount"),
                remark.allowedProperties().get(
                        TableConfigurationRegistry.FormComponent.TEXTAREA));
        assertThrows(ServiceException.class,
                () -> TableConfigurationRegistry.requireFormField(
                        "plan-production-schedule",
                        TableConfigurationRegistry.FormStage.EDIT,
                        "meetingTitle"));
    }

    @Test
    void productionScheduleDetailRestrictsRegionsComponentsAndProperties()
    {
        TableConfigurationRegistry.TableDefinition table =
                TableConfigurationRegistry.requireDefinition(
                        "plan-production-schedule-detail");

        assertTrue(table.supportsFormStage(TableConfigurationRegistry.FormStage.ADD));
        assertTrue(table.supportsFormStage(TableConfigurationRegistry.FormStage.EDIT));
        assertEquals(1, table.regions().size());
        Set<String> expectedFormFields = Set.of(
                "jobNo",
                "productType",
                "productionLine",
                "processName",
                "planStartDate",
                "planFinishDate",
                "planStartText",
                "planFinishText",
                "witnessPlanStatus",
                "workArea");
        assertEquals(expectedFormFields, table.formFields()
                .get(TableConfigurationRegistry.FormStage.ADD).keySet());
        assertEquals(expectedFormFields, table.formFields()
                .get(TableConfigurationRegistry.FormStage.EDIT).keySet());

        TableConfigurationRegistry.FormFieldDefinition jobNo =
                TableConfigurationRegistry.requireFormField(
                        "plan-production-schedule-detail",
                        TableConfigurationRegistry.FormStage.ADD,
                        "jobNo");
        assertTrue(jobNo.codeRequired());
        assertEquals(TableConfigurationRegistry.FormComponent.INPUT,
                jobNo.defaultComponent());

        TableConfigurationRegistry.FormFieldDefinition workArea =
                TableConfigurationRegistry.requireFormField(
                        "plan-production-schedule-detail",
                        TableConfigurationRegistry.FormStage.EDIT,
                        "workArea");
        assertFalse(workArea.codeRequired());
        assertEquals(TableConfigurationRegistry.FormComponent.SELECT,
                workArea.defaultComponent());

        assertEquals("manufacturing-plan-detail",
                TableConfigurationRegistry.requireRegion(
                        "plan-production-schedule-detail",
                        TableConfigurationRegistry.FormStage.EDIT,
                        "manufacturing-plan-detail").regionKey());
        assertEquals(TableConfigurationRegistry.FormComponent.SELECT,
                TableConfigurationRegistry.requireComponent(
                        "plan-production-schedule-detail",
                        TableConfigurationRegistry.FormStage.EDIT,
                        "workArea",
                        "select"));
        assertEquals("allowClear",
                TableConfigurationRegistry.requireProperty(
                        "plan-production-schedule-detail",
                        TableConfigurationRegistry.FormStage.EDIT,
                        "workArea",
                        "select",
                        "allowClear"));

        assertThrows(ServiceException.class,
                () -> TableConfigurationRegistry.requireRegion(
                        "plan-production-schedule-detail",
                        TableConfigurationRegistry.FormStage.EDIT,
                        "unknown-region"));
        assertThrows(ServiceException.class,
                () -> TableConfigurationRegistry.requireComponent(
                        "plan-production-schedule-detail",
                        TableConfigurationRegistry.FormStage.EDIT,
                        "workArea",
                        "input"));
        assertThrows(ServiceException.class,
                () -> TableConfigurationRegistry.requireProperty(
                        "plan-production-schedule-detail",
                        TableConfigurationRegistry.FormStage.EDIT,
                        "workArea",
                        "select",
                        "requestUrl"));
    }

    @Test
    void nonTrialTablesKeepWhitelistButDoNotExposeFormConfiguration()
    {
        TableConfigurationRegistry.TableDefinition table =
                TableConfigurationRegistry.requireDefinition("system-user");

        assertFalse(table.supportsFormStage(TableConfigurationRegistry.FormStage.ADD));
        assertFalse(table.supportsFormStage(TableConfigurationRegistry.FormStage.EDIT));
        assertTrue(table.regions().isEmpty());
        assertThrows(ServiceException.class,
                () -> TableConfigurationRegistry.requireFormField(
                        "system-user",
                        TableConfigurationRegistry.FormStage.EDIT,
                        "userName"));
    }

    @Test
    void registryDefinitionsAreDeeplyImmutable()
    {
        TableConfigurationRegistry.TableDefinition table =
                TableConfigurationRegistry.requireDefinition(
                        "plan-production-schedule-detail");
        TableConfigurationRegistry.FormFieldDefinition workArea =
                TableConfigurationRegistry.requireFormField(
                        "plan-production-schedule-detail",
                        TableConfigurationRegistry.FormStage.EDIT,
                        "workArea");

        assertThrows(UnsupportedOperationException.class,
                () -> table.listColumnKeys().add("unknown"));
        assertThrows(UnsupportedOperationException.class,
                () -> table.listColumns().clear());
        assertThrows(UnsupportedOperationException.class,
                () -> table.regions().clear());
        assertThrows(UnsupportedOperationException.class,
                () -> table.formFields()
                        .get(TableConfigurationRegistry.FormStage.EDIT).clear());
        assertThrows(UnsupportedOperationException.class,
                () -> workArea.allowedProperties()
                        .get(TableConfigurationRegistry.FormComponent.SELECT)
                        .add("requestUrl"));
    }

    @Test
    void registryDefinitionsRejectInconsistentKeysAndReadOnlyControls()
    {
        TableConfigurationRegistry.ColumnDefinition column =
                new TableConfigurationRegistry.ColumnDefinition(
                        "actualKey", "字段", 120, true, 1,
                        TableConfigurationRegistry.FixedPosition.NONE, true);

        assertThrows(IllegalArgumentException.class,
                () -> new TableConfigurationRegistry.TableDefinition(
                        "test-table",
                        "测试表格",
                        Set.of("actualKey"),
                        Map.of("wrongKey", column),
                        List.of(),
                        Map.of()));
        assertThrows(IllegalArgumentException.class,
                () -> new TableConfigurationRegistry.FormFieldDefinition(
                        "fieldKey",
                        "字段",
                        true,
                        1,
                        false,
                        false,
                        "region",
                        TableConfigurationRegistry.FormComponent.READ_ONLY,
                        Set.of(TableConfigurationRegistry.FormComponent.READ_ONLY),
                        Map.of()));
    }
    @Test
    void roleAuthUserAndDueSoonRegisterOnlyListFields()
    {
        assertEquals(Set.of("userName", "nickName", "phonenumber", "createTime", "status",
                "email", "telephoneExtension", "userType", "activeFlag"),
                TableConfigurationRegistry.getRegisteredColumnKeys("system-role-auth-user"));
        assertEquals(Set.of("formName", "businessNo", "jobNo", "projectName", "nodeName", "createBy", "notifyTime",
                "dueTime", "overdue", "flowName", "assigneeUserName", "assigneeRoleName", "readStatus", "readTime", "opinion"),
                TableConfigurationRegistry.getRegisteredColumnKeys("system-workflow-task-due-soon"));
        for (String name : List.of("system-role-auth-user", "system-workflow-task-due-soon"))
        {
            assertFalse(TableConfigurationRegistry.isRegisteredColumn(name, "action"));
            assertFalse(TableConfigurationRegistry.requireDefinition(name).supportsFormStage(TableConfigurationRegistry.FormStage.ADD));
            assertFalse(TableConfigurationRegistry.requireDefinition(name).supportsFormStage(TableConfigurationRegistry.FormStage.EDIT));
        }
    }

    /** 弹层仅开放显式业务列，完整默认元数据可用于个人配置与管理员设置。 */
    @Test
    void overlayTablesHaveCompleteListMetadataWithoutAuxiliaryColumnsOrForms()
    {
        assertEquals(Set.of("componentName", "planProcessValue", "sourcePointName", "sourcePointType", "serialNo", "witnessPointName", "nuclearPlanRevision", "basisFileNo", "recordNo", "remark"),
                TableConfigurationRegistry.getRegisteredColumnKeys("overlay-nuclear-witness-candidates"));
        assertEquals(Set.of("jobNo", "componentName", "planProcessValue", "sourcePointName", "sourcePointType", "serialNo", "witnessPointName", "matchedPlanSourceLabel", "matchedPlanBaseDate", "matchOffset", "plannedWitnessDate"),
                TableConfigurationRegistry.getRegisteredColumnKeys("overlay-nuclear-witness-preview"));
        assertEquals(Set.of("matchedPlanSourceLabel", "workAreaValue", "componentName", "witnessPointValue", "planProcessValue", "matchOffset", "planStartDate", "planFinishDate", "plannedWitnessDate"),
                TableConfigurationRegistry.getRegisteredColumnKeys("overlay-agreement-witness-candidates"));
        assertEquals(Set.of("revision", "planTitle", "createBy", "createTime"),
                TableConfigurationRegistry.getRegisteredColumnKeys("overlay-nuclear-quality-versions"));
        assertEquals(Set.of("rev", "date", "content", "reason", "person", "remark"),
                TableConfigurationRegistry.getRegisteredColumnKeys("overlay-nuclear-quality-cnnc-revisions"));
        assertEquals(Set.of("rev", "date", "section", "page", "scope"),
                TableConfigurationRegistry.getRegisteredColumnKeys("overlay-nuclear-quality-cgn-revisions"));
        assertEquals(Set.of("createTime", "nodeName", "operatorUserName"),
                TableConfigurationRegistry.getRegisteredColumnKeys("overlay-nuclear-quality-edits"));
        assertEquals(Set.of("label", "changed", "before", "after"),
                TableConfigurationRegistry.getRegisteredColumnKeys("overlay-nuclear-quality-diff"));
        assertEquals(Set.of("dictLabel", "dictSort", "status"),
                TableConfigurationRegistry.getRegisteredColumnKeys("overlay-agreement-dictionary"));
        assertEquals(Set.of("jobNo", "projectName", "componentName", "witnessPointCount", "planDateRange"),
                TableConfigurationRegistry.getRegisteredColumnKeys("overlay-archive-candidates"));
        assertEquals(Set.of("label", "left", "right"),
                TableConfigurationRegistry.getRegisteredColumnKeys("overlay-knowledge-diff"));
        assertEquals(Set.of("contactNo", "jobNo", "projectName", "subject", "currentNode", "currentAssigneeName", "workflowStatus"),
                TableConfigurationRegistry.getRegisteredColumnKeys("overlay-statistics-contacts"));
        assertEquals(Set.of("jobNo", "projectName", "componentName", "witnessPoint", "productClassLabel", "productType",
                "resultLabel", "executionDate", "subjectLabel", "capacityLabel"),
                TableConfigurationRegistry.getRegisteredColumnKeys("overlay-statistics-witness"));
        assertEquals(Set.of("jobNo", "dateIssue", "projectName", "componentName", "witnessPoint", "productClassLabel",
                "productType", "resultLabel", "executionDate", "subjectLabel", "capacityLabel"),
                TableConfigurationRegistry.getRegisteredColumnKeys("overlay-statistics-date-issues"));
        assertEquals(Set.of("jobNo", "projectName", "productClassLabel", "capacityLabel", "planStartDate",
                "planFinishDate"),
                TableConfigurationRegistry.getRegisteredColumnKeys("overlay-statistics-units"));
        assertEquals(Set.of("reportNo", "jobNo", "projectName", "componentName", "issueCategory", "compileDate",
                "compilerUserName", "currentNodeName", "currentAssigneeName"),
                TableConfigurationRegistry.getRegisteredColumnKeys("overlay-statistics-rca"));
        assertEquals(Set.of("isAb", "workAreaValue", "componentName", "witnessPointValue", "planProcessValue",
                "matchOffset", "planFinishDate", "witnessDate"),
                TableConfigurationRegistry.getRegisteredColumnKeys("overlay-dispatch-witness-candidates"));
        assertEquals(Set.of("witnessPointValue", "planProcessValue", "planFinishDate", "matchOffset", "witnessDate"),
                TableConfigurationRegistry.getRegisteredColumnKeys("overlay-dispatch-witness-preview"));
        assertEquals(Set.of("workAreaValue", "componentName", "witnessPointValue", "planProcessValue", "matchOffset",
                "resultLabel", "message"),
                TableConfigurationRegistry.getRegisteredColumnKeys("overlay-back-template-preview"));
        assertEquals(Set.of("jobNo", "projectName", "componentName", "planProcessName",
                "serialNo", "witnessPointName", "plannedWitnessDate", "ownerName"),
                TableConfigurationRegistry.getRegisteredColumnKeys("overlay-witness-notice-candidates"));
        assertEquals(Set.of("userName", "nickName", "phonenumber", "createTime", "status"),
                TableConfigurationRegistry.getRegisteredColumnKeys("overlay-role-user-selector"));
        assertEquals(Set.of("name", "size", "lastModified", "compatible", "issues"),
                TableConfigurationRegistry.getRegisteredColumnKeys("overlay-document-templates"));
        for (String name : TableConfigurationRegistry.getRegisteredTableNames())
        {
            if (!name.startsWith("overlay-")) continue;
            var table = TableConfigurationRegistry.requireDefinition(name);
            assertEquals(table.listColumnKeys(), table.listColumns().keySet());
            assertFalse(table.supportsFormStage(TableConfigurationRegistry.FormStage.ADD));
            assertFalse(table.supportsFormStage(TableConfigurationRegistry.FormStage.EDIT));
            for (String key : List.of("action", "select", "rowNo", "index", "source", "__sfj_table_filler__"))
            {
                assertFalse(table.listColumnKeys().contains(key));
            }
            int order = 1;
            for (var column : table.listColumns().values())
            {
                assertEquals(order++, column.defaultOrder());
                assertTrue(column.defaultWidth() >= 80 && column.defaultWidth() <= 2000);
                assertTrue(column.defaultVisible());
                assertTrue(column.userCustomizable());
                assertEquals(TableConfigurationRegistry.FixedPosition.NONE, column.defaultPosition());
            }
        }
    }
}
