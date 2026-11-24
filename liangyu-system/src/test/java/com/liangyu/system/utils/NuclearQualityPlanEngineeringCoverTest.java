package com.liangyu.system.utils;

import static org.junit.jupiter.api.Assertions.*;
import com.alibaba.fastjson2.JSONObject;
import com.liangyu.common.exception.ServiceException;
import java.io.ByteArrayInputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.junit.jupiter.api.Test;

class NuclearQualityPlanEngineeringCoverTest
{
    private byte[] template() throws Exception
    {
        try (var input = getClass().getResourceAsStream("/templates/cgn-quality-plan-cover.docx"))
        { return input.readAllBytes(); }
    }

    private JSONObject data()
    {
        JSONObject data = new JSONObject();
        data.put("projectName", "陆丰核电站工程5、6号机组LUFENG NUCLEAR POWER PLANT UNITS 5&6");
        data.put("planTitle", "测试转子加工质量计划"); data.put("internalFileNo", "Q0.933.9999");
        data.put("coverRev", "B"); data.put("engineeringFileCode", "LFZ31890011S40C04GN");
        return data;
    }

    @Test void engineeringCoverKeepsTwoRowsAndEveryCountersignerAndClearsSamples() throws Exception
    {
        var signer = new NuclearQualityPlanCoverWord.Signer("编制测试", "工艺部", "2026-11-18", null);
        var people = List.of(new NuclearQualityPlanCoverWord.Signer("质控会签甲", "一部", "2026-11-19", null),
                new NuclearQualityPlanCoverWord.Signer("质控会签乙", "二部", "2026-11-20", null),
                new NuclearQualityPlanCoverWord.Signer("质控会签丙", "三部", "2026-11-20", null));
        var version = new NuclearQualityPlanCoverWord.Revision("B", "CFC", "本版修改说明", Map.of(
                NuclearQualityPlanWorkflowSignatures.PREPARATION, List.of(signer),
                NuclearQualityPlanWorkflowSignatures.REVIEW, List.of(signer),
                NuclearQualityPlanWorkflowSignatures.APPROVAL, List.of(signer),
                NuclearQualityPlanWorkflowSignatures.COUNTERSIGN, people));
        byte[] bytes = NuclearQualityPlanCoverWord.generate(template(), false, data(), List.of(version), List.of());
        try (var document = new XWPFDocument(new ByteArrayInputStream(bytes)))
        {
            var table = document.getTables().get(0);
            assertEquals("B", table.getRow(0).getCell(0).getText());
            assertEquals("2026-11-18", table.getRow(0).getCell(1).getText());
            assertEquals("CFC", table.getRow(0).getCell(2).getText());
            assertTrue(table.getRow(1).getCell(5).getText().contains("质控会签丙"));
            var doc = table.getRows().stream().filter(r -> r.getCell(0).getText().equals("DOC.NO")).findFirst().orElseThrow();
            assertEquals("L", doc.getCell(1).getText()); assertEquals("F", doc.getCell(2).getText());
            assertTrue(table.getText().contains("Q0.933.9999"));
            assertTrue(table.getText().contains("Rev.B"));
            assertTrue(table.getRows().stream().flatMap(r -> r.getTableCells().stream()).flatMap(c -> c.getParagraphs().stream())
                    .anyMatch(p -> p.getText().contains("LUFENG") && p.getRuns().stream().anyMatch(r -> r.getCTR().sizeOfBrArray() > 0)));
            String xml = document.getDocument().xmlText();
            assertFalse(xml.contains("俞向杨")); assertFalse(xml.contains("2024-12-09")); assertFalse(xml.contains("（签名）"));
            assertFalse(xml.contains("w:highlight")); assertFalse(xml.contains("√"));
            assertFalse(document.getAllPictures().isEmpty(), "应保留原模板Logo");
        }
        Path output = Path.of("target/nuclear-cover-evidence"); Files.createDirectories(output);
        Files.write(output.resolve("engineering-cgn-multiple.docx"), bytes);
    }

    @Test void engineeringCodeNeverSilentlyTruncates() throws Exception
    {
        JSONObject data = data(); data.put("engineeringFileCode", "A".repeat(100));
        byte[] source = template();
        assertTrue(assertThrows(ServiceException.class, () -> NuclearQualityPlanCoverWord.generate(source, false, data, List.of(), List.of()))
                .getMessage().contains("不能截断"));
    }
}
