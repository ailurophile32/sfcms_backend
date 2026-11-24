package com.liangyu.system.utils;

import static org.junit.jupiter.api.Assertions.*;

import com.alibaba.fastjson2.JSONObject;
import com.liangyu.system.service.impl.SfNuclearQualityPlanServiceImpl;
import java.io.ByteArrayOutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.apache.poi.hwpf.HWPFDocument;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/** 中核说明页格式兼容与正文边界回归；真实样本只读取，不连接业务数据库。 */
class CnncExplanationImportTest
{
    private static final String TITLE = "质量计划编制实施说明";
    private static final List<String> LABELS = List.of("编制目的", "编制依据", "适用范围", "管理部门", "实施要求", "见证要求", "版次说明");
    private static final List<String> KEYS = List.of("purpose", "basis", "scope", "management", "implementation", "witness", "revision");

    @AfterEach void cleanup() { RequestContextHolder.resetRequestAttributes(); }

    @ParameterizedTest
    @ValueSource(strings = {"%s", "1 %s", "1\t%s", "1.%s", "1、%s", "1．%s", "1)%s", "1）%s", "(1)%s", "（一）%s", "一、%s", "① %s", "Ⅰ.%s", "IV %s", "第1章 %s", "１　%s", "1.1 %s", "1: %s", "【1】%s", "• %s", "【%s】", "[%s]", "（%s）", "1.、%s", "1\n%s", "ⅰ.%s", "壹、%s", "A. %s", "第一部分 %s", "1-2 %s", "— %s", "「%s」", "“%s”"})
    void separatesAllSevenSectionsWithDifferentNumbering(String format) throws Exception
    {
        try (var doc = new XWPFDocument())
        {
            paragraph(doc, TITLE);
            for (int i = 0; i < LABELS.size(); i++)
            {
                paragraph(doc, format.formatted(LABELS.get(i)));
                paragraph(doc, "原文" + KEYS.get(i));
            }
            paragraph(doc, "升版记录");
            paragraph(doc, "后续内容不得进入说明");
            assertSeven(explanation(doc));
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"：", ": ", "\t", "  "})
    void acceptsInlineContentAndPreservesSubclauses(String separator) throws Exception
    {
        try (var doc = new XWPFDocument())
        {
            paragraph(doc, TITLE);
            for (int i = 0; i < LABELS.size(); i++)
                paragraph(doc, (i + 1) + " " + LABELS.get(i) + separator + "原文" + KEYS.get(i));
            paragraph(doc, "7.1 A1、A2、B版次原文");
            var found = explanation(doc);
            assertEquals("原文revision\n7.1 A1、A2、B版次原文", found.remove("revision"));
            for (int i = 0; i < 6; i++) assertEquals("原文" + KEYS.get(i), found.getString(KEYS.get(i)));
        }
    }

    @Test void acceptsSpacedAndWrappedTitlesWithoutRewritingBody() throws Exception
    {
        try (var doc = new XWPFDocument())
        {
            paragraph(doc, "质　量 计\n划 编 制 实 施 说 明：");
            for (int i = 0; i < LABELS.size(); i++)
            {
                paragraph(doc, "（" + (i + 1) + "）\u00a0" + String.join(" \u00a0\u200b", LABELS.get(i).split("")) + "：");
                paragraph(doc, "原文" + KEYS.get(i));
            }
            assertSeven(explanation(doc));
        }
    }

    @Test void ignoresContentsAndCoverBeforeTheExplanationTitle() throws Exception
    {
        try (var doc = new XWPFDocument())
        {
            paragraph(doc, TITLE + "\t…… 1");
            paragraph(doc, "编制依据");
            paragraph(doc, "封面目录中的旧依据");
            paragraph(doc, "版次说明\t- 3 -");
            paragraph(doc, TITLE);
            for (int i = 0; i < LABELS.size(); i++)
            {
                paragraph(doc, LABELS.get(i));
                paragraph(doc, "原文" + KEYS.get(i));
            }
            paragraph(doc, "升版记录");
            paragraph(doc, "编制依据");
            paragraph(doc, "后续表格里的同名内容");
            assertSeven(explanation(doc));
        }
    }

    @Test void preservesOrderAcrossBodyAndTableCellsAndStopsBeforeDetailTable() throws Exception
    {
        try (var doc = new XWPFDocument())
        {
            paragraph(doc, TITLE);
            paragraph(doc, LABELS.get(0));
            paragraph(doc, "原文purpose");
            var table = doc.createTable(5, 2);
            for (int i = 1; i < 6; i++)
            {
                table.getRow(i - 1).getCell(0).setText(i + " " + LABELS.get(i));
                table.getRow(i - 1).getCell(1).setText("原文" + KEYS.get(i));
            }
            paragraph(doc, LABELS.get(6));
            paragraph(doc, "原文revision");
            var detail = doc.createTable(2, 3);
            detail.getRow(0).getCell(0).setText("序号");
            detail.getRow(0).getCell(1).setText("工序名称");
            detail.getRow(1).getCell(1).setText("不得混入说明的工序");
            assertSeven(explanation(doc));
        }
    }

    @Test void readsExplanationAndItsTitleInsideTableCells() throws Exception
    {
        try (var doc = new XWPFDocument())
        {
            paragraph(doc, "编制依据");
            paragraph(doc, "外部旧说明不参与解析");
            var cell = doc.createTable(1, 1).getRow(0).getCell(0);
            cell.setText(TITLE);
            for (int i = 0; i < LABELS.size(); i++)
            {
                cell.addParagraph().createRun().setText(LABELS.get(i));
                cell.addParagraph().createRun().setText("原文" + KEYS.get(i));
            }
            cell.addParagraph().createRun().setText("质量计划表格");
            cell.addParagraph().createRun().setText("禁止混入");
            assertSeven(explanation(doc));
        }
    }

    @Test void repeatedPageHeadingKeepsEarlierParagraphsAndMissingItemsStayMissing() throws Exception
    {
        try (var doc = new XWPFDocument())
        {
            paragraph(doc, TITLE);
            paragraph(doc, "编制依据");
            paragraph(doc, "2.1 第一段原文");
            paragraph(doc, TITLE);
            paragraph(doc, "编制依据");
            paragraph(doc, "2.2 第二段原文");
            paragraph(doc, "适用范围：");
            paragraph(doc, "见证要求应按合同执行，不是新章节标题。");
            paragraph(doc, "制造流程图");
            paragraph(doc, "禁止混入");
            var found = explanation(doc);
            assertEquals("2.1 第一段原文\n2.2 第二段原文", found.getString("basis"));
            assertEquals("见证要求应按合同执行，不是新章节标题。", found.getString("scope"));
            assertEquals(2, found.size());
        }
    }

    @Test void stopsAtDetailHeaderInTheSameTableAndKeepsNestedExplanation() throws Exception
    {
        try (var doc = new XWPFDocument())
        {
            var table = doc.createTable(10, 2);
            table.getRow(0).getCell(0).setText(TITLE);
            for (int i = 0; i < LABELS.size(); i++)
            {
                table.getRow(i + 1).getCell(0).setText(LABELS.get(i));
                var cell = table.getRow(i + 1).getCell(1);
                var nested = cell.getCTTc().addNewTbl();
                nested.addNewTr().addNewTc().addNewP().addNewR().addNewT().setStringValue("原文" + KEYS.get(i));
            }
            table.getRow(8).getCell(0).setText("序号");
            table.getRow(8).getCell(1).setText("工序名称");
            table.getRow(9).getCell(1).setText("禁止混入");
            assertSeven(explanation(doc));
        }
    }

    @Test void doesNotInventContentForBlankSectionsOrPlaceholderLines() throws Exception
    {
        try (var doc = new XWPFDocument())
        {
            paragraph(doc, TITLE);
            paragraph(doc, "1 编制依据：\u00a0\u200b");
            paragraph(doc, "２ 编制目的");
            paragraph(doc, "—__　\u00a0");
            paragraph(doc, "制造流程图");
            assertNull(explanation(doc));
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"\r", "\u000b", "\f", "\u2028", "\u2029"})
    void legacyBinaryDocUsesTheSameHeadingRules(String lineBreak) throws Exception
    {
        try (var input = getClass().getResourceAsStream("/templates/witness-notice-cnnc.doc");
             var doc = new HWPFDocument(input); var output = new ByteArrayOutputStream())
        {
            var text = new StringBuilder(TITLE + lineBreak);
            for (int i = 0; i < LABELS.size(); i++)
                text.append(i + 1).append(" ").append(LABELS.get(i)).append("：原文").append(KEYS.get(i)).append(lineBreak);
            text.append("升版记录").append(lineBreak);
            doc.getRange().insertBefore(text.toString());
            doc.write(output);
            var result = new JSONObject();
            NuclearQualityPlanWordContent.enrich(result,
                    new MockMultipartFile("file", "旧格式.doc", null, output.toByteArray()), true, List.of());
            assertSeven(result.getJSONObject("ddpExplanation"));
        }
    }

    @Test void originalSamplesPopulateSevenFieldsThroughFactoryAndSupplierService() throws Exception
    {
        String folder = System.getProperty("nuclear.import.samples");
        Assumptions.assumeTrue(folder != null, "原始文档目录通过 nuclear.import.samples 指定");
        var service = new SfNuclearQualityPlanServiceImpl();
        for (boolean supplier : List.of(false, true))
        {
            var request = new MockHttpServletRequest();
            request.setServletPath("/planManagement/" + (supplier ? "supplierNuclearQualityPlan" : "nuclearQualityPlan") + "/import/cnnc");
            RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
            for (String name : List.of("中核模板.docx", "Q0.933.0413徐大堡3号机组发电机转子加工质量计划.docx"))
            {
                var file = new MockMultipartFile("file", name, null, Files.readAllBytes(Path.of(folder, name)));
                JSONObject imported = service.importCnncProcessRows(file);
                var found = imported.getJSONObject("ddpExplanation");
                assertNotNull(found, name);
                assertEquals(7, found.size(), name);
                assertTrue(imported.getIntValue("total") > 0, name);
                assertFalse(found.getString("purpose").contains("编制依据"), name);
                assertTrue(found.getString("basis").contains(name.startsWith("中核") ? "CNPFZB22WX2N1578/00" : "CNPXDB20WX2N0850/00"), name);
                assertTrue(found.getString("scope").contains("制造过程质量控制"), name);
                assertTrue(found.getString("management").contains("CNPE"), name);
                assertTrue(found.getString("implementation").contains("通知CNPE"), name);
                assertTrue(found.getString("witness").contains("记录审查点"), name);
                assertTrue(found.getString("revision").contains("PRE"), name);
                assertFalse(found.getString("revision").contains("升版记录"), name);
                if (supplier) assertEquals(found, service.previewSupplierWord(file).getJSONObject("ddpExplanation"));
            }
        }
    }

    private static void paragraph(XWPFDocument doc, String text)
    {
        String[] lines = text.split("\n", -1);
        var run = doc.createParagraph().createRun();
        for (int i = 0; i < lines.length; i++)
        {
            if (i > 0) run.addBreak();
            run.setText(lines[i]);
        }
    }

    private static JSONObject explanation(XWPFDocument doc) throws Exception
    {
        try (var output = new ByteArrayOutputStream())
        {
            doc.write(output);
            var result = new JSONObject();
            NuclearQualityPlanWordContent.enrich(result,
                    new MockMultipartFile("file", "格式回归.docx", null, output.toByteArray()), true, List.of());
            return result.getJSONObject("ddpExplanation");
        }
    }

    private static void assertSeven(JSONObject found)
    {
        assertNotNull(found);
        assertEquals(7, found.size(), () -> "未完整拆分七个章节：" + found);
        for (String key : KEYS) assertEquals("原文" + key, found.getString(key), key);
    }
}
