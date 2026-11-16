package com.liangyu.system.utils;

import static org.junit.jupiter.api.Assertions.*;
import com.alibaba.fastjson2.JSONObject;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class SupplierNuclearWordRowsTest
{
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
