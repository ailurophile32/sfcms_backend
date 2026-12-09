package com.liangyu.system.registry;

import java.util.Collections;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import com.liangyu.common.exception.ServiceException;

/**
 * 表格与表单配置静态显式注册中心。
 *
 * 功能职责：集中声明允许配置的正式表格、列表业务列，以及生产调度试点的表单阶段、区域、控件和属性白名单。
 * 输入：稳定的 tableName、columnKey、表单阶段、区域、控件和附加属性标识。
 * 输出：不可变注册定义及写入前白名单校验结果。
 * 约束：仅维护显式代码清单，不扫描 Controller、实体、数据库或前端路由，不包含操作列等辅助列。
 */
public final class TableConfigurationRegistry
{
    private static final String SUPERVISION_AGREEMENT_TABLE = "basic-supervision-agreement";

    /** 返回已注册列允许的最小宽度；监造协议序号列可容纳三位数时收窄。 */
    public static int getColumnMinWidth(String tableName, String columnKey)
    {
        return SUPERVISION_AGREEMENT_TABLE.equals(tableName) && "tableLineNo".equals(columnKey) ? 56 : 80;
    }

    private static final Map<String, TableDefinition> REGISTERED_TABLES = createRegistry();

    private TableConfigurationRegistry()
    {
    }

    /** 表单配置阶段。 */
    public enum FormStage
    {
        ADD("新增"),
        EDIT("编辑");

        private final String label;

        FormStage(String label)
        {
            this.label = label;
        }

        /** 返回用于业务错误信息的阶段名称。 */
        public String getLabel()
        {
            return label;
        }
    }

    /** 受注册中心约束的表单控件类型。 */
    public enum FormComponent
    {
        INPUT("input"),
        TEXTAREA("textarea"),
        DATE_PICKER("date-picker"),
        SELECT("select"),
        READ_ONLY("read-only");

        private final String code;

        FormComponent(String code)
        {
            this.code = code;
        }

        /** 返回持久化和接口使用的稳定控件标识。 */
        public String getCode()
        {
            return code;
        }

        /** 按稳定标识解析控件类型，未知标识返回空。 */
        private static FormComponent fromCode(String componentCode)
        {
            String normalizedCode = normalize(componentCode).toLowerCase(Locale.ROOT);
            for (FormComponent component : values())
            {
                if (component.code.equals(normalizedCode))
                {
                    return component;
                }
            }
            return null;
        }
    }

    /** 列表代码默认固定位置。 */
    public enum FixedPosition
    {
        LEFT,
        NONE,
        RIGHT
    }

    /**
     * 完整列表列元数据。
     *
     * 约束：只描述页面代码已经存在的业务列，辅助列不允许创建该定义。
     */
    public record ColumnDefinition(
            String columnKey,
            String codeDisplayName,
            int defaultWidth,
            boolean defaultVisible,
            int defaultOrder,
            FixedPosition defaultPosition,
            boolean userCustomizable)
    {
        public ColumnDefinition
        {
            columnKey = requireNonBlank(columnKey, "列表字段标识");
            codeDisplayName = requireNonBlank(codeDisplayName, "列表字段显示名称");
            if (defaultWidth <= 0)
            {
                throw new IllegalArgumentException("列表字段默认宽度必须大于0：" + columnKey);
            }
            if (defaultOrder <= 0)
            {
                throw new IllegalArgumentException("列表字段默认顺序必须大于0：" + columnKey);
            }
            if (defaultPosition == null)
            {
                throw new IllegalArgumentException("列表字段默认固定位置不能为空：" + columnKey);
            }
        }
    }

    /**
     * 表单字段阶段定义。
     *
     * 约束：代码硬必填和只读属性只能由代码声明；允许控件及其附加属性均为显式白名单。
     */
    public record FormFieldDefinition(
            String columnKey,
            String displayName,
            boolean visible,
            int order,
            boolean codeRequired,
            boolean readOnly,
            String regionKey,
            FormComponent defaultComponent,
            Set<FormComponent> allowedComponents,
            Map<FormComponent, Set<String>> allowedProperties)
    {
        public FormFieldDefinition
        {
            columnKey = requireNonBlank(columnKey, "表单字段标识");
            displayName = requireNonBlank(displayName, "表单字段显示名称");
            regionKey = requireNonBlank(regionKey, "表单字段区域标识");
            if (order <= 0)
            {
                throw new IllegalArgumentException("表单字段顺序必须大于0：" + columnKey);
            }
            if (defaultComponent == null)
            {
                throw new IllegalArgumentException("表单字段默认控件不能为空：" + columnKey);
            }
            allowedComponents = immutableSet(allowedComponents);
            if (!allowedComponents.contains(defaultComponent))
            {
                throw new IllegalArgumentException("表单字段默认控件未加入允许清单：" + columnKey);
            }
            if (readOnly != (defaultComponent == FormComponent.READ_ONLY))
            {
                throw new IllegalArgumentException("只读标识必须与只读控件一致：" + columnKey);
            }
            allowedProperties = immutablePropertyMap(allowedProperties);
            if (!allowedComponents.containsAll(allowedProperties.keySet()))
            {
                throw new IllegalArgumentException("表单字段属性白名单包含未允许控件：" + columnKey);
            }
        }
    }

    /**
     * 表单区域定义。
     *
     * 约束：区域只能由代码注册，并明确允许使用的新增或编辑阶段。
     */
    public record FormRegionDefinition(
            String regionKey,
            String regionName,
            int order,
            Set<FormStage> supportedStages)
    {
        public FormRegionDefinition
        {
            regionKey = requireNonBlank(regionKey, "表单区域标识");
            regionName = requireNonBlank(regionName, "表单区域名称");
            if (order <= 0)
            {
                throw new IllegalArgumentException("表单区域顺序必须大于0：" + regionKey);
            }
            supportedStages = immutableSet(supportedStages);
            if (supportedStages.isEmpty())
            {
                throw new IllegalArgumentException("表单区域至少支持一个阶段：" + regionKey);
            }
        }

        /** 判断区域是否允许在指定表单阶段使用。 */
        public boolean supports(FormStage stage)
        {
            return stage != null && supportedStages.contains(stage);
        }
    }

    /**
     * 单张正式表格的不可变注册定义。
     *
     * 约束：全部表格至少提供列表字段白名单；只有完成试点登记的表格才提供完整列和表单元数据。
     */
    public record TableDefinition(
            String tableName,
            String menuName,
            Set<String> listColumnKeys,
            Map<String, ColumnDefinition> listColumns,
            List<FormRegionDefinition> regions,
            Map<FormStage, Map<String, FormFieldDefinition>> formFields)
    {
        public TableDefinition
        {
            tableName = requireNonBlank(tableName, "表格标识");
            menuName = requireNonBlank(menuName, "菜单名称");
            listColumnKeys = immutableSet(listColumnKeys);
            if (listColumnKeys.isEmpty())
            {
                throw new IllegalArgumentException("表格至少注册一个业务列：" + tableName);
            }
            listColumns = immutableMap(listColumns);
            if (!listColumnKeys.containsAll(listColumns.keySet()))
            {
                throw new IllegalArgumentException("完整列表元数据包含未注册字段：" + tableName);
            }
            validateListDefinitions(tableName, listColumns);
            regions = List.copyOf(regions == null ? List.of() : regions);
            formFields = immutableFormFields(formFields);
            validateFormDefinitions(tableName, regions, formFields);
        }

        /** 判断当前表格是否支持指定表单配置阶段。 */
        public boolean supportsFormStage(FormStage stage)
        {
            return stage != null && formFields.containsKey(stage);
        }
    }

    /** 返回按代码声明顺序排列的正式表格标识副本。 */
    public static List<String> getRegisteredTableNames()
    {
        return List.copyOf(REGISTERED_TABLES.keySet());
    }

    /** 返回指定正式表格的不可变列表业务字段集合，未注册表格返回空集合。 */
    public static Set<String> getRegisteredColumnKeys(String tableName)
    {
        TableDefinition definition = REGISTERED_TABLES.get(normalize(tableName));
        return definition == null ? Collections.emptySet() : definition.listColumnKeys();
    }

    /** 判断表格是否属于静态显式注册清单。 */
    public static boolean isRegisteredTable(String tableName)
    {
        return REGISTERED_TABLES.containsKey(normalize(tableName));
    }

    /** 返回无覆盖时的滚动模式：已注册表格默认随所在页面或弹层内容滚动。 */
    public static int getCodeDefaultScrollMode(String tableName)
    {
        requireTable(tableName);
        return 1;
    }

    /** 判断列是否属于指定正式表格的列表业务字段清单。 */
    public static boolean isRegisteredColumn(String tableName, String columnKey)
    {
        return getRegisteredColumnKeys(tableName).contains(normalize(columnKey));
    }

    /** 校验并返回规范化后的正式表格标识。 */
    public static String requireTable(String tableName)
    {
        String normalizedTableName = normalize(tableName);
        if (!REGISTERED_TABLES.containsKey(normalizedTableName))
        {
            throw new ServiceException("表格未在代码注册中心登记：" + normalizedTableName);
        }
        return normalizedTableName;
    }

    /** 校验并返回指定正式表格的完整注册定义。 */
    public static TableDefinition requireDefinition(String tableName)
    {
        return REGISTERED_TABLES.get(requireTable(tableName));
    }

    /** 校验并返回属于指定正式表格的规范化列表字段标识。 */
    public static String requireColumn(String tableName, String columnKey)
    {
        String normalizedTableName = requireTable(tableName);
        String normalizedColumnKey = normalize(columnKey);
        if (!REGISTERED_TABLES.get(normalizedTableName).listColumnKeys()
                .contains(normalizedColumnKey))
        {
            throw new ServiceException("列未在表格代码注册中心登记："
                    + normalizedTableName + "." + normalizedColumnKey);
        }
        return normalizedColumnKey;
    }

    /** 校验并返回具有完整代码默认元数据的列表业务列。 */
    public static ColumnDefinition requireListColumn(String tableName, String columnKey)
    {
        TableDefinition table = requireDefinition(tableName);
        String normalizedColumnKey = requireColumn(table.tableName(), columnKey);
        ColumnDefinition column = table.listColumns().get(normalizedColumnKey);
        if (column == null)
        {
            throw new ServiceException("列表列尚未登记完整代码元数据："
                    + table.tableName() + "." + normalizedColumnKey);
        }
        return column;
    }

    /** 校验表格已开放指定表单配置阶段。 */
    public static TableDefinition requireFormStage(String tableName, FormStage stage)
    {
        TableDefinition table = requireDefinition(tableName);
        if (stage == null || !table.supportsFormStage(stage))
        {
            String stageLabel = stage == null ? "未知" : stage.getLabel();
            throw new ServiceException("表格未开放" + stageLabel + "表单配置：" + table.tableName());
        }
        return table;
    }

    /** 校验并返回指定阶段已经代码注册的表单字段。 */
    public static FormFieldDefinition requireFormField(
            String tableName, FormStage stage, String columnKey)
    {
        TableDefinition table = requireFormStage(tableName, stage);
        String normalizedColumnKey = normalize(columnKey);
        FormFieldDefinition field = table.formFields().get(stage).get(normalizedColumnKey);
        if (field == null)
        {
            throw new ServiceException("字段未在表格" + stage.getLabel() + "表单注册："
                    + table.tableName() + "." + normalizedColumnKey);
        }
        return field;
    }

    /** 校验并返回指定阶段允许使用的代码注册区域。 */
    public static FormRegionDefinition requireRegion(
            String tableName, FormStage stage, String regionKey)
    {
        TableDefinition table = requireFormStage(tableName, stage);
        String normalizedRegionKey = normalize(regionKey);
        for (FormRegionDefinition region : table.regions())
        {
            if (region.regionKey().equals(normalizedRegionKey) && region.supports(stage))
            {
                return region;
            }
        }
        throw new ServiceException("区域未在表格" + stage.getLabel() + "表单注册："
                + table.tableName() + "." + normalizedRegionKey);
    }

    /** 校验并返回指定表单字段允许使用的控件。 */
    public static FormComponent requireComponent(
            String tableName, FormStage stage, String columnKey, String componentCode)
    {
        FormFieldDefinition field = requireFormField(tableName, stage, columnKey);
        FormComponent component = FormComponent.fromCode(componentCode);
        if (component == null || !field.allowedComponents().contains(component))
        {
            throw new ServiceException("控件未在表格" + stage.getLabel() + "表单字段白名单登记："
                    + normalize(tableName) + "." + field.columnKey() + "."
                    + normalize(componentCode));
        }
        return component;
    }

    /** 校验并返回指定控件允许保存的附加属性标识。 */
    public static String requireProperty(
            String tableName, FormStage stage, String columnKey,
            String componentCode, String propertyKey)
    {
        FormFieldDefinition field = requireFormField(tableName, stage, columnKey);
        FormComponent component = requireComponent(
                tableName, stage, columnKey, componentCode);
        String normalizedPropertyKey = normalize(propertyKey);
        Set<String> allowedProperties = field.allowedProperties()
                .getOrDefault(component, Collections.emptySet());
        if (!allowedProperties.contains(normalizedPropertyKey))
        {
            throw new ServiceException("属性未在表格" + stage.getLabel() + "表单字段白名单登记："
                    + normalize(tableName) + "." + field.columnKey() + "."
                    + component.getCode() + "." + normalizedPropertyKey);
        }
        return normalizedPropertyKey;
    }

    /** 构造全部正式表格的静态显式注册定义。 */
    private static Map<String, TableDefinition> createRegistry()
    {
        Map<String, TableDefinition> tables = new LinkedHashMap<>();
        registerWhitelist(tables, "system-user", "用户管理",
                "userName", "nickName", "sex", "roleName",
                "phonenumber", "email", "userType", "companyName", "deptName",
                "activeFlag", "status", "telephoneExtension", "externalCompany",
                "externalDept", "createTime", "remark", "postName", "jobTitle");
        registerWhitelist(tables, "system-table-column", "表格默认设置",
                "menuName", "tableName", "menuStatusText", "columnCount",
                "configStatusText", "updateBy", "updateTime");
        registerWhitelist(tables, "system-table-column-view", "列表视图配置",
                "menuName", "tableName", "preferenceCount", "preferenceUpdateTime",
                "defaultUpdateTime", "status");
        registerWhitelist(tables, "system-role", "角色管理",
                "roleName", "userCount", "remark", "updateTime", "status", "roleSort", "createTime");
        registerWhitelist(tables, "system-role-auth-user", "角色管理（授权用户）",
                "userName", "nickName", "phonenumber", "createTime", "status",
                "email", "telephoneExtension", "userType", "activeFlag");
        registerWhitelist(tables, "system-dict", "数据字典",
                "dictId", "dictName", "dictType", "status", "remark", "createTime", "updateTime");
        registerWhitelist(tables, "system-dict-data", "字典数据",
                "dictCode", "dictLabel", "dictValue", "dictSort", "status",
                "remark", "createTime", "dictType", "isDefault", "updateTime", "cssClass", "listClass");
        registerWhitelist(tables, "system-business-dict", "业务数据字典",
                "dictName", "dictType", "refPages", "dataCountText", "status",
                "updateTime", "createTime", "remark");
        registerWhitelist(tables, "system-business-dict-items", "业务数据字典（字典项）",
                "dictLabel", "dictSort", "status", "isDefault");
        registerWhitelist(tables, "system-form-code", "表单编码",
                "ruleCode", "ruleName", "formType", "template", "nextCodePreview",
                "resetCycle", "status", "updateTime", "prefix", "seqLength", "startSeq",
                "currentSeq", "currentPeriod", "createTime", "remark");
        registerWhitelist(tables, "system-workflow-config", "流程配置",
                "flowCode", "flowName", "formType", "version", "nodeCount",
                "sectionCount", "status", "updateTime", "managerUserName", "createTime", "remark");
        registerWhitelist(tables, "basic-work-area-staff", "工区设置",
                "workArea", "staffNames", "qualityNames", "staffCount", "status", "updateTime",
                "sortOrder", "remark", "createTime", "createBy", "updateBy");
        registerWhitelist(tables, "basic-standard-process-template", "标准工序模板库",
                "productType", "componentName", "processName", "workArea", "standardCycle");
        registerWhitelist(tables, "basic-witness-template", "见证点模板",
                "productType", "isNuclear", "workAreaValue", "componentName",
                "witnessPointValue", "planProcessValue", "matchOffset", "updateTime",
                "createTime", "remark", "createBy", "updateBy");
        registerWhitelist(tables, "basic-supervision-agreement", "监造协议台账",
                "factoryJobNoCapacity", "scheduleP1", "productType", "maintenanceStatusLabel", "isNuclear", "projectName",
                "contractNo", "purchasePackageNo",
                "agreementStatus", "supervisorParty", "supervisors", "decomposeStatus",
                "ownerNames", "hasAbWitness", "focusContent", "internalWitnessCount",
                "supplierWitnessCount", "sourceFileName", "remindStatus", "createTime",
                "updateTime", "remark", "createBy", "updateBy");
        registerWhitelist(tables, "plan-nuclear-quality-plan", "核电质量计划",
                "template", "productType", "projectName", "planTitle", "planNo", "subject",
                "revision", "status", "updateTime", "hasChange", "relatedChangeNo",
                "currentNodeName", "currentAssigneeName", "stage",
                "createTime", "remark", "createBy", "updateBy");
        registerWhitelist(tables, "plan-supplier-nuclear-quality-plan", "供方核电质量计划",
                "template", "projectName", "planTitle", "planNo", "subject",
                "revision", "status", "updateTime",
                "createTime", "remark", "createBy", "updateBy");
        registerWhitelist(tables, "plan-witness-notice", "见证通知管理",
                "noticeNo", "productType", "componentName",
                "customerWitness", "witnessDate",
                "progress", "stage", "status", "jobNo", "projectName", "planBasis",
                "planProcess", "witnessPoint", "plannedWitnessDate", "noticeDays", "noticeDate",
                "workArea", "serialNo",
                "customerAttendDate", "witnessResult", "auditResult", "currentNodeName",
                "currentAssigneeName", "createTime", "remark",
                "createBy", "updateBy", "updateTime");
        registerWhitelist(tables, "plan-supplier-witness-notice", "供方见证通知单",
                "noticeNo", "productType", "componentName",
                "supplierName", "customerWitness", "witnessDate",
                "progress", "stage", "status", "jobNo", "projectName", "planBasis",
                "planProcess", "witnessPoint", "plannedWitnessDate", "noticeDays", "noticeDate",
                "workArea", "serialNo", "supplierContact", "supplierPhone",
                "customerAttendDate", "witnessResult", "auditResult", "currentNodeName",
                "currentAssigneeName", "createTime", "remark",
                "createBy", "updateBy", "updateTime");
        registerWhitelist(tables, "plan-internal-witness-plan", "厂内见证计划",
                "jobNo", "capacityMw", "projectName", "productType", "planBasis", "componentName", "isNuclear", "planProcessValue",
                "witnessPointValue", "witnessPointType", "sourcePointName",
                "plannedWitnessDate", "noticeDays", "noticeDate",
                "ownerName", "sourceType", "nuclearPlanRevision", "planStatus", "workAreaValue", "planFinishDate",
                "isAb", "serialNo", "witnessNoticeDate", "linkedNoticeNo", "linkedWorkOrderNo", "reason", "onlineFlowFlag", "remark",
                "createBy", "createTime", "updateBy", "updateTime");
        registerWhitelist(tables, "plan-supplier-witness-plan", "供方见证计划",
                "jobNo", "projectName", "planBasis", "componentName", "planProcess",
                "serialNo", "witnessPoint", "plannedWitnessDate", "noticeDays", "noticeDate",
                "ownerName", "supplierName", "planStatus", "witnessResult", "supplierContact",
                "supplierPhone", "supervisionUnit", "supervisionRepresentative", "supervisionPhone",
                "purchaseOwnerName", "productStorageDate", "mqcpFlag", "isNuclear",
                "currentNoticeNo", "actualWitnessDate", "exceptionNote", "remark",
                "createBy", "createTime", "updateBy", "updateTime");
        registerWhitelist(tables, "plan-cnnc-quality-plan-change", "中核质量计划变更单",
                "changeNo", "qualityPlanName", "qualityPlanNo", "version", "status",
                "updateTime", "supplierName", "qaGrade", "specGrade", "contractNo",
                "equipmentName", "partName", "reasonDesc", "categoryProcess", "categoryStandard",
                "categoryControlPoint", "stage", "currentNodeName", "currentAssigneeName",
                "createTime", "remark", "createBy", "updateBy");
        registerWhitelist(tables, "plan-component-plan", "部套件计划",
                "planMonth", "detailCount", "jobNoCount", "sourceFileName", "remark",
                "updateTime", "createTime", "createBy", "updateBy");
        registerWhitelist(tables, "plan-component-plan-detail", "部套件计划（工序明细）",
                "jobNo", "productType", "refDrawingNo", "componentName", "processName", "startDate",
                "finishDate", "workArea", "remark", "updateTime", "createTime");
        registerWhitelist(tables, "plan-rca", "意见整改单",
                "reportNo", "projectName", "issueCategory", "issueLevel", "stage",
                "progress", "compilerUserName", "compileDate", "componentName",
                "productType", "currentNodeName", "jobNo", "workContactNo",
                "problemDescription", "processName", "witnessPointName", "currentAssigneeName",
                "updateTime", "createTime", "remark", "createBy", "updateBy");
        registerWhitelist(tables, "plan-quality-monitor-release", "质量监装放行",
                "releaseNo", "projectName", "contractNo", "purchasePackageNo",
                "boxNo", "supplier", "releaseConclusion", "enableMonitor", "updateTime", "status",
                "manufacturer", "monitorStatus", "stage", "initiator",
                "currentAssigneeName", "createTime", "remark", "createBy", "updateBy");
        register(tables, createProductionScheduleDefinition());
        register(tables, createProductionScheduleDetailDefinition());
        registerWhitelist(tables, "work-contact-internal-contact", "工作联系单",
                "contactNo", "subject", "contactScope", "jobNo", "projectName",
                "problemCategory", "currentNode", "workflowStatus", "createBy",
                "createTime", "supervisionOpinion",
                "currentAssigneeName", "updateTime", "remark", "updateBy");
        registerWhitelist(tables, "work-contact-dqt-upload", "工作联系单（电气通上传）",
                "externalSupervisorName", "sourceProjectName", "problemDescription",
                "uploaderName", "createTime", "processStatus",
                "linkedContactNo", "ignoreReason", "remark", "updateTime");
        registerWhitelist(tables, "system-menu", "菜单管理",
                "menuName", "icon", "orderNum", "component", "perms", "status",
                "menuType", "visible", "createTime", "path", "query", "isFrame", "isCache", "parentName");
        registerWhitelist(tables, "system-workflow-task-todo", "我的待办",
                "formName", "businessNo", "jobNo", "projectName", "nodeName",
                "createBy", "notifyTime", "dueTime", "overdue", "flowName",
                "assigneeUserName", "assigneeRoleName", "readStatus", "readTime", "opinion");
        registerWhitelist(tables, "system-workflow-task-due-soon", "即将到期",
                "formName", "businessNo", "jobNo", "projectName", "nodeName",
                "createBy", "notifyTime", "dueTime", "overdue", "flowName",
                "assigneeUserName", "assigneeRoleName", "readStatus", "readTime", "opinion");
        registerWhitelist(tables, "system-workflow-task-notice", "系统通知",
                "formName", "noticeContent", "businessNo", "projectName", "notifyTime",
                "readStatus", "senderUserName", "readTime", "flowName", "jobNo");
        registerWhitelist(tables, "system-workflow-task-done", "我的已办",
                "formName", "businessNo", "jobNo", "projectName", "nodeName",
                "createBy", "operateTime", "taskStatus", "returnReason", "opinion",
                "flowName", "assigneeUserName", "assigneeRoleName");
        registerWhitelist(tables, "system-workflow-log", "工作流日志",
                "businessNo", "flowName", "nodeName", "operatorUserName",
                "operatorRoleName", "eventType", "resultType", "toNodeName",
                "processContent", "opinion", "operateTime", "flowVersion", "createTime");
        registerWhitelist(tables, "knowledge-base-document-archive", "资料归档管理",
                "jobNo", "projectType", "projectName", "witnessPointSummary",
                "fileCountText", "statusLabel", "completionRate", "missingItemCount",
                "lastUploadTime", "equipmentType", "componentName", "planDateRange",
                "witnessPointCount", "hPointCount", "wPointCount", "rPointCount",
                "expectedFileCount", "uploadedFileCount", "lastPackageTime", "lastExportTime",
                "deliveredTime", "deliveredByName", "remark", "createTime", "updateTime",
                "createBy", "updateBy");
        registerWhitelist(tables, "system-auth-audit", "日志管理",
                "nickName", "eventType", "loginMethod", "ipAddress", "clientInfo", "occurredAt",
                "status", "userName", "failureReason");
        registerWhitelist(tables, "system-mail-task", "邮件管理（投递记录）",
                "businessNo", "businessName", "mailType", "recipientName", "recipientEmail", "mailStatus",
                "attemptCount", "createTime", "updateTime", "statusReason", "subject");
        register(tables, createKnowledgeDocumentDefinition());
        for (String source : List.of("dispatch", "component"))
        {
            registerListTable(tables, "overlay-" + source + "-import-sync",
                "dispatch".equals(source) ? "生产调度（导入同步预览）" : "部套件（导入同步预览）",
                listColumn("actionLabel", "操作", 90, 1), listColumn("targetLabel", "关联对象", 150, 2),
                listColumn("targetId", "记录ID", 100, 3), listColumn("jobNo", "工号", 170, 4),
                listColumn("productType", "产品类型", 150, 5), listColumn("componentName", "部件名称", 150, 6),
                listColumn("processName", "工序", 190, 7), listColumn("workArea", "工区", 130, 8),
                listColumn("beforeValue", "修改前", 220, 9), listColumn("afterValue", "修改后", 240, 10),
                listColumn("executableLabel", "处理结果", 100, 11), listColumn("reason", "不可执行原因", 300, 12));
        }
        registerListTable(tables, "overlay-rca-analysis-participants", "意见整改单（参与分析人员）",
                listColumn("deptName", "部门/条线/事业部", 260, 1),
                listColumn("analystUserName", "分析人员", 180, 2),
                listColumn("professionalOpinion", "回复意见", 340, 3),
                listColumn("attachments", "附件", 240, 4),
                listColumn("fillDate", "填写日期", 160, 5));
        registerListTable(tables, "overlay-rca-measure-plan", "意见整改单（制定纠正方案）",
                listColumn("responsibleDeptName", "纠正部门", 260, 1),
                listColumn("executorUserName", "执行人", 180, 2),
                listColumn("content", "措施内容", 300, 3),
                listColumn("planCompleteDate", "计划完成", 160, 4));
        registerListTable(tables, "overlay-rca-duty-measures", "意见整改单（纠正措施）",
                listColumn("responsibleDeptName", "纠正部门", 260, 1),
                listColumn("executorUserName", "执行人", 180, 2),
                listColumn("content", "措施内容", 300, 3),
                listColumn("planCompleteDate", "计划完成", 160, 4),
                listColumn("completionEvidence", "完成依据", 300, 5),
                listColumn("status", "状态", 140, 6));
        registerListTable(tables, "overlay-nuclear-witness-candidates", "厂内见证计划（核电候选见证点）",
                listColumn("componentName", "部件名称", 170, 1),
                listColumn("planProcessValue", "工序名称", 230, 2),
                listColumn("sourcePointName", "客户来源", 130, 3),
                listColumn("sourcePointType", "见证类型", 120, 4),
                listColumn("serialNo", "序号", 100, 5),
                listColumn("witnessPointName", "见证点", 220, 6),
                listColumn("nuclearPlanRevision", "质量计划版本", 140, 7),
                listColumn("basisFileNo", "作业依据文件编号", 160, 8),
                listColumn("recordNo", "记录编号", 130, 9),
                listColumn("remark", "备注", 130, 10));
        registerListTable(tables, "overlay-nuclear-witness-preview", "厂内见证计划（核电创建预览）",
                listColumn("jobNo", "工号", 150, 1),
                listColumn("componentName", "部件名称", 170, 2),
                listColumn("planProcessValue", "工序名称", 230, 3),
                listColumn("sourcePointName", "客户来源", 130, 4),
                listColumn("sourcePointType", "见证类型", 120, 5),
                listColumn("serialNo", "序号", 100, 6),
                listColumn("witnessPointName", "见证点", 220, 7),
                listColumn("matchedPlanSourceLabel", "日期来源", 150, 8),
                listColumn("matchedPlanBaseDate", "来源计划日期", 140, 9),
                listColumn("matchOffset", "匹配修正天数", 130, 10),
                listColumn("plannedWitnessDate", "匹配计划见证日期", 160, 11));
        registerListTable(tables, "overlay-supplier-nuclear-witness-candidates", "供方见证计划（核电候选见证点）",
                listColumn("componentName", "部件名称", 170, 1),
                listColumn("serialNo", "序号", 100, 2),
                listColumn("procedure", "见证点", 230, 3),
                listColumn("sourcePointName", "来源方", 110, 4),
                listColumn("sourcePointType", "见证类型", 120, 5),
                listColumn("nuclearPlanRevision", "质量计划版本", 140, 6),
                listColumn("remark", "备注", 200, 7));
        registerListTable(tables, "overlay-supplier-nuclear-witness-preview", "供方见证计划（核电创建预览）",
                listColumn("jobNo", "工号", 150, 1),
                listColumn("componentName", "部件名称", 170, 2),
                listColumn("serialNo", "序号", 100, 3),
                listColumn("witnessPoint", "见证点", 220, 4));
        registerListTable(tables, "overlay-agreement-witness-candidates", "厂内见证计划（协议候选见证点）",
                listColumn("matchedPlanSourceLabel", "计划来源", 140, 1),
                listColumn("workAreaValue", "工区", 80, 2),
                listColumn("componentName", "部件名称", 130, 3),
                listColumn("witnessPointValue", "见证点", 200, 4),
                listColumn("planProcessValue", "工序名称", 160, 5),
                listColumn("matchOffset", "匹配修正天数", 120, 6),
                listColumn("planStartDate", "开工日期", 125, 7),
                listColumn("planFinishDate", "计划完工日期", 125, 8),
                listColumn("plannedWitnessDate", "见证日期（匹配计划）", 190, 9));
        registerListTable(tables, "overlay-witness-notice-versions", "见证通知（历史版本）",
                listColumn("revisionNo", "版本", 90, 1), listColumn("noticeNo", "通知单号", 220, 2),
                listColumn("statusLabel", "状态", 140, 3), listColumn("createByName", "创建人", 110, 4),
                listColumn("createTime", "创建时间", 180, 5));
        registerListTable(tables, "overlay-nuclear-quality-versions", "核电质量计划（历史版本）",
                listColumn("revision", "版本", 110, 1),
                listColumn("planTitle", "计划名称", 300, 2),
                listColumn("createBy", "创建人", 110, 3),
                listColumn("createTime", "创建时间", 180, 4));
        registerListTable(tables, "overlay-nuclear-quality-cnnc-revisions", "核电质量计划（中核升版记录）",
                listColumn("rev", "版次", 100, 1),
                listColumn("date", "更改时间", 150, 2),
                listColumn("content", "更改内容", 260, 3),
                listColumn("reason", "更改原因", 200, 4),
                listColumn("person", "更改人", 120, 5),
                listColumn("remark", "备注", 170, 6));
        registerListTable(tables, "overlay-nuclear-quality-cgn-revisions", "核电质量计划（中广核升版记录）",
                listColumn("rev", "版本", 100, 1),
                listColumn("date", "日期", 150, 2),
                listColumn("section", "章节", 130, 3),
                listColumn("page", "页码", 100, 4),
                listColumn("scope", "修改范围及依据", 420, 5));
        registerListTable(tables, "overlay-nuclear-quality-edits", "核电质量计划（修改记录）",
                listColumn("createTime", "修改时间", 190, 1),
                listColumn("nodeName", "节点", 250, 2),
                listColumn("operatorUserName", "修改人", 150, 3));
        registerListTable(tables, "overlay-nuclear-quality-diff", "核电质量计划（修改对比）",
                listColumn("label", "对比项", 260, 1),
                listColumn("changed", "变化", 80, 2),
                listColumn("before", "修改前", 380, 3),
                listColumn("after", "修改后", 380, 4));
        registerListTable(tables, "overlay-agreement-dictionary", "业务字典（快捷维护）",
                listColumn("dictLabel", "选项名称", 260, 1),
                listColumn("dictSort", "排序", 92, 2),
                listColumn("status", "状态", 82, 3));
        registerListTable(tables, "overlay-archive-candidates", "资料归档管理（选择工号）",
                listColumn("jobNo", "项目工号", 150, 1),
                listColumn("projectName", "项目名称", 230, 2),
                listColumn("componentName", "部件名称", 160, 3),
                listColumn("witnessPointCount", "见证点", 100, 4),
                listColumn("planDateRange", "计划日期", 220, 5));
        registerListTable(tables, "overlay-knowledge-diff", "知识库（修订差异）",
                listColumn("label", "字段", 120, 1),
                listColumn("left", "对比版本", 340, 2),
                listColumn("right", "目标版本", 340, 3));
        registerListTable(tables, "overlay-statistics-contacts", "统计分析（工作联系单明细）",
                listColumn("contactNo", "联系单编号", 160, 1),
                listColumn("jobNo", "项目工号", 110, 2),
                listColumn("projectName", "项目名称", 150, 3),
                listColumn("subject", "问题主题", 230, 4),
                listColumn("currentNode", "当前节点", 110, 5),
                listColumn("currentAssigneeName", "当前办理人", 110, 6),
                listColumn("workflowStatus", "流程状态", 110, 7));
        registerListTable(tables, "overlay-statistics-witness", "统计分析（见证明细）",
                listColumn("jobNo", "项目工号", 140, 1),
                listColumn("projectName", "项目名称", 170, 2),
                listColumn("componentName", "部件名称", 140, 3),
                listColumn("witnessPoint", "见证点", 130, 4),
                listColumn("resultLabel", "见证结果", 130, 5),
                listColumn("executionDate", "实际执行日期", 120, 6),
                listColumn("productClassLabel", "产品分类", 90, 7),
                listColumn("productType", "产品类型", 130, 8),
                listColumn("subjectLabel", "见证主体", 90, 9),
                listColumn("capacityLabel", "容量档", 110, 10));
        registerListTable(tables, "overlay-statistics-date-issues", "统计分析（日期异常明细）",
                listColumn("jobNo", "项目工号", 140, 1),
                listColumn("dateIssue", "日期说明", 230, 2),
                listColumn("projectName", "项目名称", 170, 3),
                listColumn("componentName", "部件名称", 140, 4),
                listColumn("witnessPoint", "见证点", 130, 5),
                listColumn("resultLabel", "见证结果", 130, 6),
                listColumn("executionDate", "实际执行日期", 120, 7),
                listColumn("productClassLabel", "产品分类", 90, 8),
                listColumn("productType", "产品类型", 130, 9),
                listColumn("subjectLabel", "见证主体", 90, 10),
                listColumn("capacityLabel", "容量档", 110, 11));
        registerListTable(tables, "overlay-statistics-rca", "统计分析（意见整改单明细）",
                listColumn("reportNo", "意见整改单编号", 150, 1),
                listColumn("jobNo", "项目工号", 110, 2),
                listColumn("projectName", "项目名称", 160, 3),
                listColumn("componentName", "部件名称", 130, 4),
                listColumn("issueCategory", "问题归类", 90, 5),
                listColumn("compileDate", "编制日期", 110, 6),
                listColumn("compilerUserName", "编制人", 100, 7),
                listColumn("currentNodeName", "当前节点", 130, 8),
                listColumn("currentAssigneeName", "当前办理人", 110, 9));
        registerListTable(tables, "overlay-statistics-units", "统计分析（在制机组明细）",
                listColumn("jobNo", "项目工号", 150, 1),
                listColumn("projectName", "项目名称", 200, 2),
                listColumn("productClassLabel", "产品分类", 90, 3),
                listColumn("capacityLabel", "容量档", 110, 4),
                listColumn("planStartDate", "计划开始", 120, 5),
                listColumn("planFinishDate", "计划完工日期", 120, 6));
        registerListTable(tables, "overlay-dispatch-witness-candidates", "厂内见证计划（调度候选见证点）",
                listColumn("isAb", "是否AB类", 90, 1),
                listColumn("workAreaValue", "工区", 80, 2),
                listColumn("componentName", "部件名称", 130, 3),
                listColumn("witnessPointValue", "见证点", 200, 4),
                listColumn("planProcessValue", "工序名称", 160, 5),
                listColumn("matchOffset", "匹配修正天数", 120, 6),
                listColumn("planFinishDate", "计划完工日期", 125, 7),
                listColumn("witnessDate", "见证日期（匹配计划）", 190, 8));
        registerListTable(tables, "overlay-dispatch-witness-preview", "厂内见证计划（调度创建预览）",
                listColumn("witnessPointValue", "见证点", 240, 1),
                listColumn("planProcessValue", "工序名称", 220, 2),
                listColumn("planFinishDate", "计划完工日期", 130, 3),
                listColumn("matchOffset", "匹配修正天数", 130, 4),
                listColumn("witnessDate", "见证日期（匹配计划）", 170, 5));
        registerListTable(tables, "overlay-back-template-preview", "厂内见证计划（反存模板预检）",
                listColumn("workAreaValue", "工区", 80, 1),
                listColumn("componentName", "部件名称", 90, 2),
                listColumn("witnessPointValue", "见证点", 170, 3),
                listColumn("planProcessValue", "工序名称", 120, 4),
                listColumn("matchOffset", "匹配修正天数", 120, 5),
                listColumn("resultLabel", "结果", 104, 6),
                listColumn("message", "说明", 120, 7));
        registerListTable(tables, "overlay-witness-notice-candidates", "见证通知单（选择见证计划见证点）",
                listColumn("jobNo", "项目工号", 140, 1),
                listColumn("projectName", "项目名称", 180, 2),
                listColumn("componentName", "部件名称", 180, 3),
                listColumn("planProcessName", "工序名称", 160, 4),
                listColumn("serialNo", "序号", 100, 5),
                listColumn("witnessPointName", "见证点", 160, 6),
                listColumn("plannedWitnessDate", "计划见证日期", 140, 7),
                listColumn("ownerName", "负责人", 120, 8));
        registerListTable(tables, "overlay-role-user-selector", "角色管理（选择用户）",
                listColumn("userName", "登录账号", 140, 1),
                listColumn("nickName", "用户姓名", 140, 2),
                listColumn("phonenumber", "联系电话", 140, 3),
                listColumn("createTime", "创建时间", 170, 4),
                listColumn("status", "账号状态", 110, 5));
        registerListTable(tables, "overlay-document-templates", "工作联系单（选择导出模板）",
                listColumn("name", "模板文件", 260, 1),
                listColumn("size", "大小", 100, 2),
                listColumn("lastModified", "修改时间", 180, 3),
                listColumn("compatible", "预检状态", 110, 4),
                listColumn("issues", "问题提示", 300, 5));
        return Collections.unmodifiableMap(tables);
    }

    /** 构造问题知识库表格视图的代码默认列，操作列不进入个人配置。 */
    private static TableDefinition createKnowledgeDocumentDefinition()
    {
        Map<String, ColumnDefinition> columns = orderedColumns(
                listColumn("documentNo", "文档编号", 150, 1),
                listColumn("title", "标题", 240, 2),
                listColumn("documentTypeLabel", "文档类型", 120, 3),
                listColumn("productType", "产品类型", 130, 4),
                listColumn("businessVersion", "业务版本", 100, 5),
                listColumn("deptName", "所属部门", 150, 6),
                listColumn("publishDate", "发布日期", 120, 7),
                listColumn("tags", "标签", 200, 8),
                listColumn("viewCount", "浏览次数", 100, 9),
                listColumn("lastModifiedByName", "最近修改人", 120, 10),
                listColumn("updateTime", "最近修改时间", 180, 11),
                listColumn("jobNo", "项目工号", 150, 12),
                listColumn("witnessPoint", "见证点", 180, 13),
                listColumn("workArea", "工区", 130, 14),
                listColumn("componentName", "部件名称", 180, 15),
                listColumn("summary", "摘要", 260, 16),
                listColumn("authorName", "作者", 130, 17),
                listColumn("currentRevisionNo", "当前修订号", 120, 18),
                listColumn("rcaNo", "意见整改单编号", 160, 20),
                listColumn("rcaStatus", "意见整改单状态", 120, 21),
                listColumn("createTime", "创建时间", 170, 22),
                listColumn("createBy", "创建人", 130, 23),
                listColumn("updateBy", "更新人", 130, 24));
        return new TableDefinition(
                "knowledge-base-documents",
                "问题知识库",
                columns.keySet(),
                columns,
                List.of(),
                Collections.emptyMap());
    }

    /** 构造生产调度主列表及新增、编辑表单的完整代码元数据。 */
    private static TableDefinition createProductionScheduleDefinition()
    {
        Map<String, ColumnDefinition> columns = orderedColumns(
                listColumn("planCycle", "调度日期", 140, 1),
                listColumn("meetingTitle", "纪要标题", 300, 2),
                listColumn("sourceFileName", "来源文件", 240, 3),
                listColumn("manufacturingPlanCount", "计划条目", 110, 4),
                listColumn("createTime", "导入时间", 180, 5),
                listColumn("meetingDate", "会议日期", 140, 6),
                listColumn("remark", "备注", 240, 7),
                listColumn("updateTime", "更新时间", 180, 8),
                listColumn("createBy", "创建人", 130, 9),
                listColumn("updateBy", "更新人", 130, 10));

        FormRegionDefinition basicRegion = region(
                "plan-basic-info", "计划基本信息", 1,
                FormStage.ADD, FormStage.EDIT);
        Map<String, FormFieldDefinition> addFields = orderedFormFields(
                formField("planCycle", "调度日期", 1, true, false,
                        basicRegion.regionKey(), FormComponent.INPUT),
                formField("meetingTitle", "纪要标题", 2, true, false,
                        basicRegion.regionKey(), FormComponent.INPUT),
                formField("meetingDate", "会议日期", 3, true, false,
                        basicRegion.regionKey(), FormComponent.DATE_PICKER),
                formField("sourceFileName", "来源文件", 4, false, false,
                        basicRegion.regionKey(), FormComponent.INPUT),
                formField("remark", "备注", 5, false, false,
                        basicRegion.regionKey(), FormComponent.TEXTAREA));
        Map<String, FormFieldDefinition> editFields = orderedFormFields(
                formField("planCycle", "调度日期", 1, true, false,
                        basicRegion.regionKey(), FormComponent.INPUT),
                formField("meetingDate", "会议日期", 2, true, false,
                        basicRegion.regionKey(), FormComponent.DATE_PICKER),
                formField("sourceFileName", "来源文件", 3, false, false,
                        basicRegion.regionKey(), FormComponent.INPUT),
                formField("createTime", "导入时间", 4, false, true,
                        basicRegion.regionKey(), FormComponent.READ_ONLY));

        Map<FormStage, Map<String, FormFieldDefinition>> formFields =
                new EnumMap<>(FormStage.class);
        formFields.put(FormStage.ADD, addFields);
        formFields.put(FormStage.EDIT, editFields);
        return new TableDefinition(
                "plan-production-schedule",
                "生产调度计划",
                columns.keySet(),
                columns,
                List.of(basicRegion),
                formFields);
    }

    /** 构造制造作业计划明细列表及新增、编辑表单的完整代码元数据。 */
    private static TableDefinition createProductionScheduleDetailDefinition()
    {
        Map<String, ColumnDefinition> columns = orderedColumns(
                listColumn("jobNo", "项目工号", 150, 1),
                listColumn("productType", "产品类型", 140, 2),
                listColumn("productionLine", "部件名称", 120, 3),
                listColumn("processName", "工序名称", 240, 4),
                listColumn("planStartDate", "计划开始日期", 140, 5),
                listColumn("planFinishDate", "计划完工日期", 240, 6),
                listColumn("planStartText", "计划开始原文", 140, 7),
                listColumn("planFinishText", "计划完工原文", 140, 8),
                listColumn("witnessPlanStatus", "见证状态", 120, 9),
                listColumn("workArea", "工区", 140, 10),
                listColumn("remark", "备注", 240, 11),
                listColumn("updateTime", "更新时间", 180, 12),
                listColumn("createTime", "创建时间", 180, 13));

        FormRegionDefinition detailRegion = region(
                "manufacturing-plan-detail", "制造作业计划明细", 1,
                FormStage.ADD, FormStage.EDIT);
        Map<String, FormFieldDefinition> fields = orderedFormFields(
                formField("jobNo", "项目工号", 1, true, false,
                        detailRegion.regionKey(), FormComponent.INPUT),
                formField("productType", "产品类型", 2, false, false,
                        detailRegion.regionKey(), FormComponent.INPUT),
                formField("productionLine", "部件名称", 3, false, false,
                        detailRegion.regionKey(), FormComponent.INPUT),
                formField("processName", "工序名称", 4, false, false,
                        detailRegion.regionKey(), FormComponent.INPUT),
                formField("planStartDate", "计划开始日期", 5, false, false,
                        detailRegion.regionKey(), FormComponent.DATE_PICKER),
                formField("planFinishDate", "计划完工日期", 6, false, false,
                        detailRegion.regionKey(), FormComponent.DATE_PICKER),
                formField("planStartText", "计划开始原文", 7, false, false,
                        detailRegion.regionKey(), FormComponent.INPUT),
                formField("planFinishText", "计划完工原文", 8, false, false,
                        detailRegion.regionKey(), FormComponent.INPUT),
                formField("witnessPlanStatus", "见证状态", 9, false, false,
                        detailRegion.regionKey(), FormComponent.SELECT),
                formField("workArea", "工区", 10, false, false,
                        detailRegion.regionKey(), FormComponent.SELECT));

        Map<FormStage, Map<String, FormFieldDefinition>> formFields =
                new EnumMap<>(FormStage.class);
        formFields.put(FormStage.ADD, fields);
        formFields.put(FormStage.EDIT, fields);
        return new TableDefinition(
                "plan-production-schedule-detail",
                "生产调度计划（制造作业计划明细）",
                columns.keySet(),
                columns,
                List.of(detailRegion),
                formFields);
    }

    /** 构造一项完整列表代码默认定义；列表字段默认全部显示。 */
    private static ColumnDefinition listColumn(
            String columnKey, String displayName, int width, int order)
    {
        return new ColumnDefinition(
                columnKey, displayName, width, true, order,
                FixedPosition.NONE, true);
    }

    /** 构造一项表单字段代码定义及其严格控件属性白名单。 */
    private static FormFieldDefinition formField(
            String columnKey, String displayName, int order, boolean codeRequired,
            boolean readOnly, String regionKey, FormComponent component)
    {
        return new FormFieldDefinition(
                columnKey,
                displayName,
                true,
                order,
                codeRequired,
                readOnly,
                regionKey,
                component,
                Set.of(component),
                propertiesFor(component));
    }

    /** 返回指定控件允许配置的附加属性白名单。 */
    private static Map<FormComponent, Set<String>> propertiesFor(FormComponent component)
    {
        return switch (component)
        {
            case INPUT -> Map.of(FormComponent.INPUT, Set.of("placeholder", "maxLength"));
            case TEXTAREA -> Map.of(FormComponent.TEXTAREA,
                    Set.of("placeholder", "maxLength", "rows", "showCount"));
            case DATE_PICKER -> Map.of(FormComponent.DATE_PICKER, Set.of("allowClear"));
            case SELECT -> Map.of(FormComponent.SELECT, Set.of("allowClear", "showSearch"));
            case READ_ONLY -> Collections.emptyMap();
        };
    }

    /** 构造一个代码注册表单区域。 */
    private static FormRegionDefinition region(
            String regionKey, String regionName, int order, FormStage... stages)
    {
        return new FormRegionDefinition(regionKey, regionName, order, Set.of(stages));
    }

    /** 注册弹层独立列表的完整默认列；不开放新增或编辑表单配置。 */
    private static void registerListTable(
            Map<String, TableDefinition> tables, String tableName, String menuName,
            ColumnDefinition... definitions)
    {
        Map<String, ColumnDefinition> columns = orderedColumns(definitions);
        register(tables, new TableDefinition(tableName, menuName, columns.keySet(),
                columns, List.of(), Collections.emptyMap()));
    }

    /** 注册仅具备列表字段白名单、尚未开放表单配置的正式表格。 */
    private static void registerWhitelist(
            Map<String, TableDefinition> tables, String tableName, String menuName,
            String... columnKeys)
    {
        LinkedHashSet<String> columns = new LinkedHashSet<>(List.of(columnKeys));
        if (columns.size() != columnKeys.length)
        {
            throw new IllegalStateException("表格注册字段重复：" + tableName);
        }
        register(tables, new TableDefinition(
                tableName,
                menuName,
                columns,
                Collections.emptyMap(),
                List.of(),
                Collections.emptyMap()));
    }

    /** 向注册中心加入一张表并在启动时拒绝重复表格。 */
    private static void register(
            Map<String, TableDefinition> tables, TableDefinition definition)
    {
        if (definition.listColumnKeys().contains("__table_preference__"))
        {
            throw new IllegalStateException("表格级偏好保留键不能作为业务列注册");
        }
        if (tables.putIfAbsent(definition.tableName(), definition) != null)
        {
            throw new IllegalStateException("表格重复注册：" + definition.tableName());
        }
    }

    /** 将按声明顺序提供的列表列定义转换为不可变键值表。 */
    private static Map<String, ColumnDefinition> orderedColumns(
            ColumnDefinition... definitions)
    {
        Map<String, ColumnDefinition> result = new LinkedHashMap<>();
        for (ColumnDefinition definition : definitions)
        {
            if (result.putIfAbsent(definition.columnKey(), definition) != null)
            {
                throw new IllegalStateException("列表注册字段重复：" + definition.columnKey());
            }
        }
        return Collections.unmodifiableMap(result);
    }

    /** 将按声明顺序提供的表单字段定义转换为不可变键值表。 */
    private static Map<String, FormFieldDefinition> orderedFormFields(
            FormFieldDefinition... definitions)
    {
        Map<String, FormFieldDefinition> result = new LinkedHashMap<>();
        for (FormFieldDefinition definition : definitions)
        {
            if (result.putIfAbsent(definition.columnKey(), definition) != null)
            {
                throw new IllegalStateException("表单注册字段重复：" + definition.columnKey());
            }
        }
        return Collections.unmodifiableMap(result);
    }

    /** 验证完整列表元数据的键和顺序均无冲突。 */
    private static void validateListDefinitions(
            String tableName, Map<String, ColumnDefinition> listColumns)
    {
        Set<Integer> orders = new LinkedHashSet<>();
        for (Map.Entry<String, ColumnDefinition> entry : listColumns.entrySet())
        {
            if (!entry.getKey().equals(entry.getValue().columnKey()))
            {
                throw new IllegalArgumentException("列表元数据键与字段标识不一致："
                        + tableName + "." + entry.getKey());
            }
            if (!orders.add(entry.getValue().defaultOrder()))
            {
                throw new IllegalArgumentException("列表字段默认顺序重复：" + tableName);
            }
        }
    }

    /** 验证表单字段引用的区域和阶段均已显式注册。 */
    private static void validateFormDefinitions(
            String tableName,
            List<FormRegionDefinition> regions,
            Map<FormStage, Map<String, FormFieldDefinition>> formFields)
    {
        Set<String> regionKeys = new LinkedHashSet<>();
        for (FormRegionDefinition region : regions)
        {
            if (!regionKeys.add(region.regionKey()))
            {
                throw new IllegalArgumentException("表单区域重复注册："
                        + tableName + "." + region.regionKey());
            }
        }
        for (Map.Entry<FormStage, Map<String, FormFieldDefinition>> stageEntry
                : formFields.entrySet())
        {
            FormStage stage = stageEntry.getKey();
            Set<Integer> orders = new LinkedHashSet<>();
            for (Map.Entry<String, FormFieldDefinition> fieldEntry
                    : stageEntry.getValue().entrySet())
            {
                FormFieldDefinition field = fieldEntry.getValue();
                if (!fieldEntry.getKey().equals(field.columnKey()))
                {
                    throw new IllegalArgumentException("表单元数据键与字段标识不一致："
                            + tableName + "." + stage + "." + fieldEntry.getKey());
                }
                if (!orders.add(field.order()))
                {
                    throw new IllegalArgumentException("表单字段阶段顺序重复："
                            + tableName + "." + stage);
                }
                boolean registeredRegion = regions.stream().anyMatch(region ->
                        region.regionKey().equals(field.regionKey()) && region.supports(stage));
                if (!registeredRegion)
                {
                    throw new IllegalArgumentException("表单字段引用未注册区域："
                            + tableName + "." + field.columnKey() + "." + field.regionKey());
                }
            }
        }
    }

    /** 创建不可变且保持声明顺序的集合。 */
    private static <T> Set<T> immutableSet(Set<T> values)
    {
        return Collections.unmodifiableSet(new LinkedHashSet<>(
                values == null ? Collections.emptySet() : values));
    }

    /** 创建不可变且保持声明顺序的键值表。 */
    private static <K, V> Map<K, V> immutableMap(Map<K, V> values)
    {
        return Collections.unmodifiableMap(new LinkedHashMap<>(
                values == null ? Collections.emptyMap() : values));
    }

    /** 创建控件附加属性的深不可变白名单。 */
    private static Map<FormComponent, Set<String>> immutablePropertyMap(
            Map<FormComponent, Set<String>> values)
    {
        Map<FormComponent, Set<String>> result = new EnumMap<>(FormComponent.class);
        if (values != null)
        {
            values.forEach((component, properties) ->
                    result.put(component, immutableSet(properties)));
        }
        return Collections.unmodifiableMap(result);
    }

    /** 创建表单阶段字段定义的深不可变副本。 */
    private static Map<FormStage, Map<String, FormFieldDefinition>> immutableFormFields(
            Map<FormStage, Map<String, FormFieldDefinition>> values)
    {
        Map<FormStage, Map<String, FormFieldDefinition>> result =
                new EnumMap<>(FormStage.class);
        if (values != null)
        {
            values.forEach((stage, fields) -> result.put(stage, immutableMap(fields)));
        }
        return Collections.unmodifiableMap(result);
    }

    /** 校验并返回非空白注册值。 */
    private static String requireNonBlank(String value, String fieldName)
    {
        String normalizedValue = normalize(value);
        if (normalizedValue.isEmpty())
        {
            throw new IllegalArgumentException(fieldName + "不能为空");
        }
        return normalizedValue;
    }

    /** 统一去除注册查询输入两端空白。 */
    private static String normalize(String value)
    {
        return value == null ? "" : value.trim();
    }
}
