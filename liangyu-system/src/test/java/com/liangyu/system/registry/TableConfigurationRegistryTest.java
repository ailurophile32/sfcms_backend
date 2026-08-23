package com.liangyu.system.registry;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import com.liangyu.common.exception.ServiceException;

/**
 * 表格列配置显式注册中心回归测试。
 *
 * 功能职责：验证正式表格与业务字段白名单完整、稳定且不包含辅助列。
 * 输入：代码约定的表格标识和列标识。
 * 输出：只允许 23 张正式表格及各自已存在的业务字段通过校验。
 * 约束：不扫描 Controller、实体、数据库或前端路由推导注册项。
 */
class TableConfigurationRegistryTest
{
    @Test
    void registryContainsExactlyTwentyThreeExplicitTables()
    {
        List<String> expectedTableNames = List.of(
                "system-user",
                "system-table-column",
                "system-role",
                "system-dict",
                "system-business-dict",
                "system-form-code",
                "system-workflow-config",
                "basic-work-area-staff",
                "basic-witness-template",
                "basic-supervision-agreement",
                "plan-nuclear-quality-plan",
                "plan-witness-notice",
                "plan-internal-witness-plan",
                "plan-cnnc-quality-plan-change",
                "plan-component-plan",
                "plan-production-schedule",
                "plan-production-schedule-detail",
                "work-contact-internal-contact",
                "system-menu",
                "system-workflow-task-todo",
                "system-workflow-task-notice",
                "system-workflow-task-done",
                "system-workflow-log");

        assertEquals(expectedTableNames, TableConfigurationRegistry.getRegisteredTableNames());
        assertEquals(23, TableConfigurationRegistry.getRegisteredTableNames().size());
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
                "witnessPlanStatus",
                "workArea");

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
}
