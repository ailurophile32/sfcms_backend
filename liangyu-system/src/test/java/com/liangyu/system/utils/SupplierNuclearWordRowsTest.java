package com.liangyu.system.utils;

import static org.junit.jupiter.api.Assertions.*;
import com.alibaba.fastjson2.JSONObject;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class SupplierNuclearWordRowsTest
{
    @Test void cgnOwnSignatureDatesSurviveExportedTwoLineCoverImport()
    {
        JSONObject data=SupplierNuclearWordRows.read(List.of(List.of(
                List.of("C","2026-11-20","CFC","2026-11-17","2026-11-18","2026-11-18\n2026-11-19","2026-11-20","首次出版"),
                List.of("","","","编写甲","校核乙","会签甲\n会签乙","批准丙",""),
                List.of("版本Rev","日期Date","状态Status","编写Drafted by","校核Checked by","审核Reviewed by","批准Approved by","修改说明Modification"))),false).getJSONObject("data");
        var facts=data.getJSONObject(NuclearQualityPlanWorkflowSignatures.RECORDS);
        assertEquals("2026-11-17",facts.getJSONArray(NuclearQualityPlanWorkflowSignatures.PREPARATION).getJSONObject(0).getString("handledDate"));
        assertEquals("2026-11-18",facts.getJSONArray(NuclearQualityPlanWorkflowSignatures.COUNTERSIGN).getJSONObject(0).getString("handledDate"));
        assertEquals("2026-11-19",facts.getJSONArray(NuclearQualityPlanWorkflowSignatures.COUNTERSIGN).getJSONObject(1).getString("handledDate"));
    }
    @Test void newCgnCoverReadsNamesFromSecondLineAndJoinsDocNumberCells()
    {
        JSONObject data = SupplierNuclearWordRows.read(List.of(List.of(
                List.of("C", "2026-11-20", "CFC", "（签名）", "（签名）", "（签名）", "（签名）", "首次出版"),
                List.of("", "", "", "编写人", "校核人", "会签人", "批准人", ""),
                List.of("版本Rev", "日期Date", "状态Status", "编写Drafted by", "校核Checked by", "审核Reviewed by", "批准Approved by", "修改说明Modification"),
                List.of("工程名称"), List.of("DOC.NO", "A", "B", "C", ""))), false).getJSONObject("data");
        assertEquals("C", data.getString("coverRev")); assertEquals("ABC", data.getString("engineeringFileCode"));
        assertEquals("会签人", data.getJSONObject("workflowSignatures").getJSONArray(NuclearQualityPlanWorkflowSignatures.COUNTERSIGN).getJSONObject(0).getString("userName"));
        assertEquals("2026-11-20", data.getString("coverDate"));
    }

    @Test void cnncCountersignersKeepSeparateDepartmentsNamesAndDates()
    {
        JSONObject data = SupplierNuclearWordRows.read(List.of(List.of(
                List.of("部门Department", "签字Sign", "日期Date", "部门Department", "签字Sign", "日期Date"),
                List.of("一部", "甲", "2026/11/19", "二部", "乙", "2026/11/20"),
                List.of("*流水号：说明"))), true).getJSONObject("data");
        var rows = data.getJSONObject("workflowSignatures").getJSONArray(NuclearQualityPlanWorkflowSignatures.COUNTERSIGN);
        assertEquals(2, rows.size()); assertEquals("二部", rows.getJSONObject(1).getString("deptName"));
        assertEquals("2026-11-20", rows.getJSONObject(1).getString("handledDate"));
    }

    @Test void cgnImportedRevisionRowsKeepNewestFirstAndPreserveOlderSignatureFacts()
    {
        JSONObject data = SupplierNuclearWordRows.read(List.of(List.of(
                List.of("B", "2026-11-20", "CFC", "签名", "签名", "签名", "签名", "本版说明"),
                List.of("", "", "", "编写乙", "校核乙", "会签甲\n会签乙", "批准乙", ""),
                List.of("A", "2026-10-20", "PRE", "签名", "签名", "签名", "签名", "旧版说明"),
                List.of("", "", "", "编写甲", "校核甲", "会签甲", "批准甲", ""),
                List.of("版本Rev", "日期Date", "状态Status", "编写Drafted by", "校核Checked by", "审核Reviewed by", "批准Approved by", "修改说明Modification"))), false).getJSONObject("data");
        assertEquals("B", data.getString("coverRev"));
        assertEquals("本版说明", data.getString("modificationObservation"));
        assertEquals(2, data.getJSONArray("externalSignatureRows").size());
        assertEquals(2, data.getJSONObject("workflowSignatures").getJSONArray(NuclearQualityPlanWorkflowSignatures.COUNTERSIGN).size());
        assertEquals("批准甲", data.getJSONArray("externalSignatureRows").getJSONObject(1).getJSONObject("workflowSignatures")
                .getJSONArray(NuclearQualityPlanWorkflowSignatures.APPROVAL).getJSONObject(0).getString("userName"));
    }
    @Test void rejectsActiveFieldsAndBinaryMacros() throws Exception
    {
        assertThrows(com.liangyu.common.exception.ServiceException.class, () -> SupplierNuclearWordSource.validateFields("DDEAUTO external"));
        assertThrows(com.liangyu.common.exception.ServiceException.class, () -> SupplierNuclearWordSource.validateFields("HYPERLINK https://example.com"));
        assertDoesNotThrow(() -> SupplierNuclearWordSource.validateFields("PAGE"));
        try (var filesystem = new org.apache.poi.poifs.filesystem.POIFSFileSystem(); var output = new java.io.ByteArrayOutputStream())
        {
            filesystem.getRoot().createDirectory("Macros"); filesystem.writeFilesystem(output);
            assertThrows(com.liangyu.common.exception.ServiceException.class, () -> SupplierNuclearWordSource.validateLegacy(output.toByteArray()));
        }
    }

    @Test void ignoresSectionsAndPreservesRepeatedNumbersAndRejectsTruncatedRows()
    {
        List<String> row = List.of("1", "检查", "DOC", "A", "", "W", "W", "W", "", "", "", "记录", "备注");
        JSONObject parsed = SupplierNuclearWordRows.read(List.of(List.of(List.of("序号", "工序描述"), List.of("一、准备"), row, List.of("二、生产"), row)), false);
        assertEquals(2, parsed.getIntValue("total"));
        assertEquals("1", parsed.getJSONArray("processRows").getJSONObject(1).getString("no"));
        assertThrows(com.liangyu.common.exception.ServiceException.class, () -> SupplierNuclearWordRows.read(List.of(List.of(List.of("序号", "工序描述"), List.of("1", "检查"))), false));
    }
    @Test void lastPartyNameStopsAtItsOwnCellInsteadOfIncludingTheFollowingPlanBody()
    {
        JSONObject data = SupplierNuclearWordRows.read(List.of(List.of(
                List.of("符号说明 A:供方 B:监造 C:总包 D:业主", "质保等级:QR3"),
                List.of("零部件名称", "冷却器"))), true).getJSONObject("data");
        assertEquals("业主", data.getString("participantD"));
    }

    @Test void supplierCoverReadsTenColumnSignaturesByLabelsAndKeepsDatesOutOfNames()
    {
        JSONObject data = SupplierNuclearWordRows.read(List.of(List.of(
                List.of("质量计划编号 Quality Plan No.", "Q0.934.2071"),
                List.of("冷却器制造质量控制计划（阳江备件）"),
                List.of("A", "编写人", "2026/11/03", "审核人", "2026/11/03", "批准人", "2026/11/03", "", "", "新编"),
                List.of("版本 Rev", "编写 Drafted by", "日期 Date", "审核 Review by", "日期 Date", "批准 Approved by", "日期 Date", "上发会签", "日期 Date", "修改说明 Modification"),
                List.of("注 释： “ 1 ”－供方公司 “ 2 ”－监造单位 “ 3 ”－业主"))), false).getJSONObject("data");
        assertEquals("编写人", data.getString("draftedBy"));
        assertEquals("审核人", data.getString("reviewedBy"));
        assertEquals("2026-11-03", data.getString("coverDate"));
        assertEquals("2026-11-03", data.getString("draftedDate"));
        assertEquals("2026-11-03", data.getString("approvedDate"));
        assertEquals("新编", data.getString("modificationObservation"));
        assertEquals("Q0.934.2071", data.getString("internalFileNo"));
        assertEquals("冷却器制造质量控制计划（阳江备件）", data.getString("planTitle"));
        assertEquals("监造单位", data.getString("participant2"));
    }

    @Test void cgnFourPartiesKeepOperatorWitnessesRecordAndRemarkInTheirOwnColumns()
    {
        List<List<String>> table = List.of(List.of("序号", "工序描述"),
                List.of("1", "开工检查", "DOC", "B", "操作人", "R", "W", "H", "",
                        "签字1", "签字2", "签字3", "签字4", "REPORT", "备注"));
        JSONObject result = SupplierNuclearWordRows.read(List.of(table), false);
        JSONObject row = result.getJSONArray("processRows").getJSONObject(0);
        assertEquals("4", result.getJSONObject("data").getString("participantCount"));
        assertEquals("操作人", row.getString("operator"));
        assertEquals("W", row.getString("notificationPoint2"));
        assertEquals("签字4", row.getString("witnessIV"));
        assertEquals("REPORT", row.getString("recordNo"));
        assertEquals("备注", row.getString("annotation"));
    }

    @Test void cnncDPartyDoesNotShiftOperatorOrRecordNumber()
    {
        List<List<String>> table = List.of(List.of("序号", "工序名称"),
                List.of("1", "压力试验", "DOC", "A", "R", "W", "H", "R", "操作人",
                        "签字A", "签字B", "签字C", "签字D", "REPORT", "备注"));
        JSONObject row = SupplierNuclearWordRows.read(List.of(table), true).getJSONArray("qualityRows").getJSONObject(0);
        assertEquals("R", row.getString("pointD"));
        assertEquals("操作人", row.getString("operator"));
        assertEquals("签字D", row.getString("implD"));
        assertEquals("REPORT", row.getString("recordNo"));
    }

    @Test void rejectsInconsistentPartyCountsInsteadOfDroppingColumns()
    {
        List<List<String>> table = new ArrayList<>();
        table.add(List.of("序号", "工序描述"));
        table.add(List.of("1", "检查", "DOC", "A", "", "W", "W", "W", "", "", "", "记录", "备注"));
        table.add(List.of("2", "检查", "DOC", "A", "", "W", "W", "W", "W", "", "", "", "", "记录", "备注"));
        assertThrows(com.liangyu.common.exception.ServiceException.class,
                () -> SupplierNuclearWordRows.read(List.of(table), false));
    }
}
