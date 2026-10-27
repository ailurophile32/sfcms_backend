package com.liangyu.system.utils;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.function.BiFunction;

import org.junit.jupiter.api.Test;

/** 验证计划管理和资料归档主列表的全部注册业务列均有安全排序映射。 */
class SfPlanListOrderByCoverageTest
{
    @Test
    void shouldResolveEveryRegisteredBusinessColumn()
    {
        assertMapped(SfNuclearQualityPlanOrderBy::resolveListOrderBy, List.of(
                "template", "projectName", "planTitle", "planNo", "productType", "subject", "revision",
                "status", "updateTime", "hasChange", "relatedChangeNo", "currentNodeName",
                "currentAssigneeName", "stage", "createBy", "createTime", "remark", "updateBy"));
        assertMapped(SfWitnessNoticeOrderBy::resolveListOrderBy, List.of(
                "noticeNo", "categoryType", "productType", "componentName", "supplierName", "customerWitness",
                "isNuclear", "witnessDate", "progress", "stage", "status", "jobNo", "projectName",
                "planBasis", "planProcess", "witnessPoint", "plannedWitnessDate", "noticeDays", "noticeDate",
                "workArea", "serialNo", "supplierWitness", "supplierContact", "supplierPhone",
                "customerAttendDate", "witnessResult", "auditResult", "currentNodeName",
                "currentAssigneeName", "createBy", "createTime", "remark", "updateBy", "updateTime"));
        assertMapped(SfInternalWitnessPlanOrderBy::resolveListOrderBy, List.of(
                "jobNo", "capacityMw", "projectName", "productType", "planBasis", "componentName", "isNuclear",
                "planProcessValue", "witnessPointValue", "witnessPointType", "sourcePointName",
                "plannedWitnessDate", "noticeDays", "noticeDate", "ownerName", "sourceType", "planStatus",
                "workAreaValue", "planFinishDate", "witnessResult", "isOverPoint", "isAb", "serialNo",
                "witnessNoticeDate", "ncrNo", "linkedNoticeNo", "linkedWorkOrderNo", "reason", "onlineFlowFlag",
                "remark", "createBy", "createTime", "updateBy", "updateTime"));
        assertMapped(SfSupplierWitnessPlanOrderBy::resolve, List.of(
                "jobNo", "projectName", "planBasis", "componentName", "planProcess", "witnessPoint",
                "plannedWitnessDate", "noticeDays", "noticeDate", "ownerName", "supplierName", "planStatus",
                "witnessResult", "supplierContact", "supplierPhone", "supervisionUnit", "supervisionRepresentative",
                "supervisionPhone", "purchaseOwnerName", "productStorageDate", "mqcpFlag", "isNuclear",
                "currentNoticeNo", "actualWitnessDate", "exceptionNote", "remark", "createBy", "createTime",
                "updateBy", "updateTime"));
        assertMapped(SfCnncQualityPlanChangeOrderBy::resolveListOrderBy, List.of(
                "changeNo", "qualityPlanName", "qualityPlanNo", "version", "status", "updateTime",
                "supplierName", "qaGrade", "specGrade", "contractNo", "equipmentName", "partName", "reasonDesc",
                "categoryProcess", "categoryStandard", "categoryControlPoint", "stage", "currentNodeName",
                "currentAssigneeName", "createTime", "remark", "createBy", "updateBy"));
        assertMapped(SfRcaReportOrderBy::resolve, List.of(
                "reportNo", "projectName", "issueCategory", "issueLevel", "stage", "progress",
                "compilerUserName", "compileDate", "status", "componentName", "productType", "currentNodeName",
                "jobNo", "hasNcr", "ncrNo", "workContactNo", "problemDescription", "processName",
                "witnessPointName", "currentAssigneeName", "updateTime", "createTime", "remark", "createBy",
                "updateBy"));
        assertMapped(SfQualityMonitorReleaseOrderBy::resolveListOrderBy, List.of(
                "releaseNo", "projectName", "contractNo", "purchasePackageNo", "boxNo", "supplier",
                "releaseConclusion", "enableMonitor", "updateTime", "status", "manufacturer", "monitorStatus",
                "stage", "initiator", "currentAssigneeName", "createTime", "remark", "createBy", "updateBy"));
        assertMapped(SfDocumentArchiveOrderBy::resolveListOrderBy, List.of(
                "jobNo", "projectType", "projectName", "witnessPointSummary", "fileCountText", "statusLabel",
                "completionRate", "missingItemCount", "lastUploadTime", "equipmentType", "componentName",
                "planDateRange", "witnessPointCount", "hPointCount", "wPointCount", "rPointCount",
                "expectedFileCount", "uploadedFileCount", "lastPackageTime", "lastExportTime", "deliveredTime",
                "deliveredByName", "remark", "createTime", "updateTime", "createBy", "updateBy"));
    }

    private void assertMapped(BiFunction<String, String, String> resolver, List<String> keys)
    {
        keys.forEach(key -> assertTrue(resolver.apply(key, "ascending").contains(" asc NULLS FIRST"),
                () -> "未映射升序字段: " + key));
    }
}
