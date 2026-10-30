package com.liangyu.system.utils;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.function.BiFunction;

import org.junit.jupiter.api.Test;

/** 验证业务主列表全部注册列均能解析为固定安全排序片段。 */
class SfBusinessListOrderByTest
{
    @Test
    void shouldResolveAllBasicAndLedgerColumns()
    {
        assertMapped(SfBusinessListOrderBy::resolveRole, List.of(
                "roleId", "roleName", "roleKey", "roleSort", "dataScope", "userCount", "status",
                "remark", "createTime", "updateTime"));
        assertMapped(SfBusinessListOrderBy::resolveBusinessDict, List.of(
                "dictId", "menuId", "menuName", "dictName", "dictType", "refPages", "dataCount",
                "enabledDataCount", "dataCountText", "status", "remark", "createBy", "updateBy",
                "createTime", "updateTime"));
        assertMapped(SfBusinessListOrderBy::resolveSupervisionAgreement, List.of(
                "factoryJobNoCapacity", "scheduleP1", "productType", "isNuclear", "projectName",
                "agreementStatus", "supervisorParty", "supervisors", "decomposeStatus", "ownerNames",
                "hasAbWitness", "focusContent", "internalWitnessCount", "supplierWitnessCount",
                "sourceFileName", "remindStatus", "createTime", "updateTime", "remark", "createBy", "updateBy"));
        assertMapped(SfBusinessListOrderBy::resolveWitnessPointTemplate, List.of(
                "productType", "isNuclear", "workAreaValue", "componentName", "witnessPointValue",
                "planProcessValue", "matchOffset", "updateTime", "createTime", "remark", "createBy", "updateBy"));
        assertMapped(SfBusinessListOrderBy::resolveWorkAreaStaff, List.of(
                "workArea", "staffNames", "staffCount", "status", "updateTime", "sortOrder", "remark",
                "createTime", "createBy", "updateBy"));
        assertMapped(SfBusinessListOrderBy::resolveDispatchPlan, List.of(
                "planCycle", "meetingTitle", "sourceFileName", "manufacturingPlanCount", "createTime",
                "meetingDate", "remark", "updateTime", "createBy", "updateBy"));
        assertMapped(SfBusinessListOrderBy::resolveComponentPlan, List.of(
                "planMonth", "detailCount", "jobNoCount", "sourceFileName", "remark", "updateTime",
                "createTime", "createBy", "updateBy"));
        assertMapped(SfBusinessListOrderBy::resolveDqtUpload, List.of(
                "externalSupervisorName", "sourceProjectName", "problemDescription", "uploaderName",
                "createTime", "processStatus", "linkedContactNo", "ignoreReason", "remark", "updateTime"));
    }

    @Test
    void shouldRejectUnknownColumnAndNormalizeDirection()
    {
        assertTrue(SfBusinessListOrderBy.resolveComponentPlan("unknownColumn", "ascending").isEmpty());
        assertTrue(SfBusinessListOrderBy.resolveComponentPlan(null, "descending").isEmpty());
        assertTrue(SfBusinessListOrderBy.resolveComponentPlan("planMonth", "ascending").endsWith(" asc NULLS FIRST"));
        assertTrue(SfBusinessListOrderBy.resolveComponentPlan("planMonth", "descending").endsWith(" desc NULLS LAST"));
    }

    @Test
    void shouldWhitelistSystemSortsAndPreserveUnderscoreParameters()
    {
        assertEquals("r.role_name asc NULLS FIRST", SfBusinessListOrderBy.resolveRole("role_name", "ascending"));
        assertEquals("d.dict_type desc NULLS LAST", SfBusinessListOrderBy.resolveBusinessDict("dict_type", "descending"));
        assertTrue(SfBusinessListOrderBy.resolveRole("roleName; select pg_sleep(5)", "asc").isEmpty());
        assertTrue(SfBusinessListOrderBy.resolveBusinessDict(null, "desc").isEmpty());
        assertEquals("data_count desc NULLS LAST, enabled_data_count desc NULLS LAST",
                SfBusinessListOrderBy.resolveBusinessDict("dataCountText", "descending"));
        assertEquals("r.role_name asc NULLS FIRST",
                SfBusinessListOrderBy.resolveRole("roleName", "desc; select pg_sleep(5)"));
    }

    private void assertMapped(BiFunction<String, String, String> resolver, List<String> keys)
    {
        keys.forEach(key -> {
            String orderBy = resolver.apply(key, "ascending");
            assertFalse(orderBy.isEmpty(), () -> "未映射排序字段: " + key);
            assertTrue(orderBy.endsWith(" asc NULLS FIRST"), () -> "排序方向未规范化: " + key);
        });
    }
}
