package com.liangyu.system.utils;

import static org.junit.jupiter.api.Assertions.*;
import com.alibaba.fastjson2.JSONObject;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.apache.poi.xwpf.usermodel.XWPFParagraph;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** 六项说明在两种导出来源中的字段映射、模板格式及广核隔离回归。 */
class NuclearQualityPlanCnncExplanationExportTest
{
    private static final String[] KEYS = {"purpose", "basis", "scope", "management", "implementation", "witness"};
    private static final String[] LABELS = {"编制目的", "编制依据", "适用范围", "管理部门", "实施要求", "见证要求", "版次说明"};

    @ParameterizedTest @ValueSource(booleans = {true, false})
    void replacesSixSectionsWithSavedFieldsAndKeepsTemplateFormatting(boolean manual) throws Exception
    {
        var form = NuclearQualityPlanDocumentWordTest.form(true);
        var explanation = new JSONObject();
        List<List<String>> content = List.of(
                List.of("系统编制目的第一段，保证产品质量。", "系统编制目的第二段。"),
                List.of("系统合同依据。", "系统图纸依据。", "系统工艺文件依据。", "新增的材料技术规范依据。"),
                List.of("系统适用范围。"), List.of("质量计划由系统指定部门管理，审核 A&B <项目>。", "新增管理要求。"),
                List.of("系统实施要求，合并原有两段。"), List.of("系统记录审查要求。", "系统停工待检要求。"));
        for (int i = 0; i < KEYS.length; i++) explanation.put(KEYS[i], String.join("\r\n", content.get(i)));
        explanation.put("revision", "不在本次六项替换范围");
        form.put("ddpExplanation", explanation);
        byte[] source = NuclearQualityPlanDocumentWordTest.template(true);
        byte[] result = generate(source, true, form, manual);
        try (var original = open(source); var exported = open(result))
        {
            var paragraphIds = new java.util.HashSet<String>();
            for (int i = 0; i < KEYS.length; i++)
            {
                var before = section(original, i);
                var after = section(exported, i);
                assertEquals(content.get(i), after.stream().map(XWPFParagraph::getText).toList(), KEYS[i]);
                assertEquals(heading(original, LABELS[i]).getCTP().xmlText(), heading(exported, LABELS[i]).getCTP().xmlText());
                for (int j = 0; j < after.size(); j++)
                {
                    String id = ((org.w3c.dom.Element) after.get(j).getCTP().getDomNode()).getAttributeNS(
                            "http://schemas.microsoft.com/office/word/2010/wordml", "paraId");
                    assertFalse(id.isEmpty(), "WPS段落标识缺失");
                    assertTrue(paragraphIds.add(id), "WPS段落标识重复");
                    var prototype = before.get(Math.min(j, before.size() - 1));
                    assertEquals(prototype.getCTP().getPPr().xmlText(), after.get(j).getCTP().getPPr().xmlText(), KEYS[i]);
                    assertEquals(prototype.getRuns().get(0).getCTR().getRPr().xmlText(),
                            after.get(j).getRuns().get(0).getCTR().getRPr().xmlText(), KEYS[i]);
                }
                for (var old : before) assertFalse(exported.getDocument().xmlText().contains(old.getText()), "残留模板正文：" + KEYS[i]);
            }
            assertEquals(heading(original, "版次说明").getCTP().xmlText(), heading(exported, "版次说明").getCTP().xmlText());
            assertTrue(exported.getDocument().xmlText().contains("审查阶段的质量计划版本始终为A版"));
            assertFalse(exported.getDocument().xmlText().contains("不在本次六项替换范围"));
        }
        Path evidence = Files.createDirectories(Path.of("target/cnnc-explanation-export"));
        Files.write(evidence.resolve(manual ? "manual.docx" : "source.docx"), result);
    }

    @Test void emptyAndMissingFieldsClearTemplateSamples() throws Exception
    {
        for (JSONObject explanation : new JSONObject[] {null, new JSONObject(), JSONObject.of("purpose", "", "basis", "  ")})
        {
            var form = NuclearQualityPlanDocumentWordTest.form(true);
            if (explanation != null) form.put("ddpExplanation", explanation);
            try (var exported = open(generate(NuclearQualityPlanDocumentWordTest.template(true), true, form, true)))
            {
                for (int i = 0; i < KEYS.length; i++) assertTrue(section(exported, i).stream().allMatch(p -> p.getText().isBlank()));
                assertTrue(exported.getDocument().xmlText().contains("审查阶段的质量计划版本始终为A版"));
            }
        }
    }

    @Test void blankLineDoesNotDisableNumberingOnNewFollowingParagraphs() throws Exception
    {
        var form = NuclearQualityPlanDocumentWordTest.form(true);
        form.put("ddpExplanation", JSONObject.of("basis", "第一条\n\n第三条\n第四条"));
        try (var exported = open(generate(NuclearQualityPlanDocumentWordTest.template(true), true, form, true)))
        {
            var paragraphs = section(exported, 1);
            assertEquals(List.of("第一条", "", "第三条", "第四条"), paragraphs.stream().map(XWPFParagraph::getText).toList());
            assertEquals(java.math.BigInteger.ZERO, paragraphs.get(1).getNumID());
            assertEquals(paragraphs.get(0).getNumID(), paragraphs.get(2).getNumID());
            assertEquals(paragraphs.get(0).getNumID(), paragraphs.get(3).getNumID());
        }
    }

    @Test void recognizesExplicitHeadingNumbersAndAvoidsDuplicateBodyNumbers() throws Exception
    {
        byte[] source;
        try (var original = open(NuclearQualityPlanDocumentWordTest.template(true)))
        {
            for (int i = 0; i < LABELS.length; i++) NuclearQualityPlanCoverWord.setParagraph(heading(original, LABELS[i]),
                    (i + 1) + "  " + LABELS[i].replace("制", " 制 "));
            var output = new ByteArrayOutputStream(); original.write(output); source = output.toByteArray();
        }
        var form = NuclearQualityPlanDocumentWordTest.form(true);
        form.put("ddpExplanation", JSONObject.of("basis", "2.1 合同依据\n2.2 图纸依据"));
        try (var exported = open(generate(source, true, form, false)))
        {
            var body = exported.getParagraphs().stream().filter(p -> p.getText().contains("依据") && !p.getText().contains("编"))
                    .map(XWPFParagraph::getText).toList();
            assertEquals(List.of("合同依据", "图纸依据"), body);
        }
    }

    @ParameterizedTest @ValueSource(booleans = {true, false})
    void cgnIgnoresExplanationChanges(boolean manual) throws Exception
    {
        byte[] source = NuclearQualityPlanDocumentWordTest.template(false);
        var form = NuclearQualityPlanDocumentWordTest.form(false);
        byte[] baseline = generate(source, false, form, manual);
        form.put("ddpExplanation", JSONObject.of("purpose", "绝不写入广核", "basis", "绝不替换广核"));
        try (var expected = open(baseline); var actual = open(generate(source, false, form, manual)))
        { assertEquals(expected.getDocument().xmlText(), actual.getDocument().xmlText()); }
    }

    @Test void longTextKeepsFollowingSectionsAndTemplatePageSetup() throws Exception
    {
        byte[] source = NuclearQualityPlanDocumentWordTest.template(true);
        var form = NuclearQualityPlanDocumentWordTest.form(true);
        String longText = "系统技术依据：按合同、图纸、工艺文件和材料采购技术规范执行，保证产品制造质量。".repeat(40);
        form.put("ddpExplanation", JSONObject.of("purpose", "系统编制目的。", "basis", longText,
                "scope", "跨页后适用范围。", "management", "系统管理部门。", "implementation", "系统实施要求。", "witness", "系统见证要求。"));
        byte[] result = generate(source, true, form, true);
        try (var original = open(source); var exported = open(result))
        {
            assertEquals(longText, section(exported, 1).get(0).getText());
            assertEquals("跨页后适用范围。", section(exported, 2).get(0).getText());
            assertEquals(original.getDocument().getBody().getSectPr().xmlText(), exported.getDocument().getBody().getSectPr().xmlText());
        }
        Path evidence = Files.createDirectories(Path.of("target/cnnc-explanation-export"));
        Files.write(evidence.resolve("long.docx"), result);
    }

    @Test void missingSectionReportsTemplatePositionInsteadOfSilentlyKeepingSamples() throws Exception
    {
        byte[] source;
        try (var original = open(NuclearQualityPlanDocumentWordTest.template(true)))
        {
            NuclearQualityPlanCoverWord.setParagraph(heading(original, "管理部门"), "缺失的标题");
            var output = new ByteArrayOutputStream(); original.write(output); source = output.toByteArray();
        }
        var error = assertThrows(com.liangyu.common.exception.ServiceException.class,
                () -> generate(source, true, NuclearQualityPlanDocumentWordTest.form(true), false));
        assertEquals("中核模板缺少说明位置：管理部门", error.getMessage());
    }

    private static XWPFDocument open(byte[] bytes) throws Exception { return new XWPFDocument(new ByteArrayInputStream(bytes)); }
    private static byte[] generate(byte[] source, boolean cnnc, JSONObject form, boolean manual)
    { return NuclearQualityPlanDocumentWord.generate(source, cnnc, form, manual, List.of(), List.of()); }
    private static XWPFParagraph heading(XWPFDocument document, String label)
    { return document.getParagraphs().stream().filter(p -> p.getText().equals(label)).findFirst().orElseThrow(); }
    private static List<XWPFParagraph> section(XWPFDocument document, int index)
    {
        var paragraphs = document.getParagraphs();
        return paragraphs.subList(paragraphs.indexOf(heading(document, LABELS[index])) + 1,
                paragraphs.indexOf(heading(document, LABELS[index + 1])));
    }
}
