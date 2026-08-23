package com.liangyu.system.registry;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import com.liangyu.common.exception.ServiceException;

/**
 * 表格列配置静态显式注册中心。
 *
 * 功能职责：集中声明允许管理员和用户配置的正式表格及其现有业务字段。
 * 输入：稳定的 tableName 与 columnKey。
 * 输出：不可变的注册清单、查询结果和写入前白名单校验结果。
 * 约束：仅维护显式代码清单，不扫描 Controller、实体、数据库或前端路由，不包含操作列等辅助列。
 */
public final class TableConfigurationRegistry
{
    private static final Map<String, Set<String>> REGISTERED_TABLES = createRegistry();

    private TableConfigurationRegistry()
    {
    }

    /** 返回按代码声明顺序排列的正式表格标识副本。 */
    public static List<String> getRegisteredTableNames()
    {
        return List.copyOf(REGISTERED_TABLES.keySet());
    }

    /** 返回指定正式表格的不可变字段集合，未注册表格返回空集合。 */
    public static Set<String> getRegisteredColumnKeys(String tableName)
    {
        Set<String> columnKeys = REGISTERED_TABLES.get(normalize(tableName));
        return columnKeys == null ? Collections.emptySet() : columnKeys;
    }

    /** 判断表格是否属于静态显式注册清单。 */
    public static boolean isRegisteredTable(String tableName)
    {
        return REGISTERED_TABLES.containsKey(normalize(tableName));
    }

    /** 判断列是否属于指定正式表格的业务字段清单。 */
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

    /** 校验并返回属于指定正式表格的规范化字段标识。 */
    public static String requireColumn(String tableName, String columnKey)
    {
        String normalizedTableName = requireTable(tableName);
        String normalizedColumnKey = normalize(columnKey);
        if (!REGISTERED_TABLES.get(normalizedTableName).contains(normalizedColumnKey))
        {
            throw new ServiceException("列未在表格代码注册中心登记："
                    + normalizedTableName + "." + normalizedColumnKey);
        }
        return normalizedColumnKey;
    }

    /** 构造全部正式表格的静态白名单。 */
    private static Map<String, Set<String>> createRegistry()
    {
        Map<String, Set<String>> tables = new LinkedHashMap<>();
        register(tables, "system-user",
                "tableLineNo", "userName", "nickName", "sex", "roleName",
                "phonenumber", "email", "userType", "companyName", "deptName",
                "activeFlag");
        register(tables, "system-table-column",
                "menuName", "tableName", "menuStatusText", "columnCount",
                "configStatusText", "updateBy", "updateTime");
        register(tables, "system-role",
                "roleName", "userCount", "remark", "updateTime", "status");
        register(tables, "system-dict",
                "dictId", "dictName", "dictType", "status", "remark", "createTime");
        register(tables, "system-business-dict",
                "dictName", "dictType", "refPages", "dataCountText", "status",
                "updateTime");
        register(tables, "system-form-code",
                "ruleCode", "ruleName", "formType", "template", "nextCodePreview",
                "resetCycle", "status", "updateTime");
        register(tables, "system-workflow-config",
                "flowCode", "flowName", "formType", "version", "nodeCount",
                "sectionCount", "status", "updateTime");
        register(tables, "basic-work-area-staff",
                "workArea", "staffNames", "staffCount", "status", "updateTime");
        register(tables, "basic-witness-template",
                "productType", "isNuclear", "workArea", "componentName",
                "witnessPoint", "planProcess", "matchOffset", "updateTime");
        register(tables, "basic-supervision-agreement",
                "tableLineNo", "factoryJobNoCapacity", "scheduleP1", "projectName",
                "agreementStatus", "supervisorParty", "supervisors", "decomposeStatus",
                "ownerNames", "hasAbWitness", "focusContent", "internalWitnessCount",
                "supplierWitnessCount");
        register(tables, "plan-nuclear-quality-plan",
                "template", "projectName", "planTitle", "planNo", "subject",
                "revision", "status", "updateTime");
        register(tables, "plan-witness-notice",
                "noticeNo", "categoryType", "productType", "componentName",
                "supplierName", "customerWitness", "isNuclear", "witnessDate",
                "progress", "stage");
        register(tables, "plan-internal-witness-plan",
                "jobNo", "projectName", "planBasis", "componentName", "planProcess",
                "witnessPoint", "plannedWitnessDate", "noticeWorkDays", "noticeDate",
                "ownerName", "sourceType", "planStatus");
        register(tables, "plan-cnnc-quality-plan-change",
                "changeNo", "qualityPlanName", "qualityPlanNo", "version", "status",
                "updateTime");
        register(tables, "plan-component-plan",
                "planMonth", "detailCount", "jobNoCount", "sourceFileName", "remark",
                "updateTime");
        register(tables, "plan-production-schedule",
                "planCycle", "meetingTitle", "sourceFileName", "manufacturingPlanCount",
                "createTime");
        register(tables, "plan-production-schedule-detail",
                "jobNo", "productType", "productionLine", "processName", "planStartDate",
                "planFinishDate", "witnessPlanStatus", "workArea");
        register(tables, "work-contact-internal-contact",
                "contactNo", "subject", "contactScope", "jobNo", "projectName",
                "problemCategory", "currentNode", "workflowStatus", "createBy",
                "createTime");
        register(tables, "system-menu",
                "menuName", "icon", "orderNum", "component", "perms", "status");
        register(tables, "system-workflow-task-todo",
                "formName", "businessNo", "jobNo", "projectName", "nodeName",
                "createBy", "notifyTime");
        register(tables, "system-workflow-task-notice",
                "formName", "noticeContent", "businessNo", "projectName", "notifyTime",
                "readStatus");
        register(tables, "system-workflow-task-done",
                "formName", "businessNo", "jobNo", "projectName", "nodeName",
                "createBy", "operateTime");
        register(tables, "system-workflow-log",
                "businessNo", "flowName", "nodeName", "operatorUserName",
                "operatorRoleName", "eventType", "resultType", "toNodeName",
                "processContent", "opinion", "operateTime");
        return Collections.unmodifiableMap(tables);
    }

    /** 向注册中心加入一张表并在启动时拒绝重复表格或重复字段。 */
    private static void register(Map<String, Set<String>> tables, String tableName,
            String... columnKeys)
    {
        LinkedHashSet<String> columns = new LinkedHashSet<>(List.of(columnKeys));
        if (columns.size() != columnKeys.length)
        {
            throw new IllegalStateException("表格注册字段重复：" + tableName);
        }
        if (tables.putIfAbsent(tableName, Collections.unmodifiableSet(columns)) != null)
        {
            throw new IllegalStateException("表格重复注册：" + tableName);
        }
    }

    /** 统一去除注册查询输入两端空白。 */
    private static String normalize(String value)
    {
        return value == null ? "" : value.trim();
    }
}
