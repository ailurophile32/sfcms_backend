package com.liangyu.system.utils;

import static org.junit.jupiter.api.Assertions.*;
import com.alibaba.fastjson2.JSONObject;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.system.service.impl.SfNuclearQualityPlanServiceImpl;
import java.io.ByteArrayOutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

class NuclearQualityPlanWordContentTest
{
    @AfterEach void cleanup() { RequestContextHolder.resetRequestAttributes(); }

    @Test void paragraphsAndBlankFieldsRemainFaithfulToOriginal() throws Exception
    {
        try (var doc = new XWPFDocument(); var output = new ByteArrayOutputStream())
        {
            for (String text : List.of("编制目的", "保证产品质量", "编制依据", "第一段依据", "第二段依据", "适用范围", "升版记录", "质量计划表格", "不得混进说明"))
                doc.createParagraph().createRun().setText(text);
            doc.write(output);
            var result = new JSONObject();
            NuclearQualityPlanWordContent.enrich(result, new MockMultipartFile("file", "中核.docx", null, output.toByteArray()), true,
                    List.of(List.of(List.of("版次", "更改时间", "更改内容", "更改原因", "更改人", "备注"), List.of("A1", "2025.08.08", "新编", "新编", "汤宇", "初版"), List.of("", "", "", "", "", ""))));
            var explanation = result.getJSONObject("ddpExplanation");
            assertEquals("第一段依据\n第二段依据", explanation.getString("basis"));
            assertEquals("保证产品质量", explanation.getString("purpose"));
            assertFalse(explanation.containsKey("scope"));
            assertEquals(1, result.getJSONArray("revisionRows").size());
            assertEquals("2025-08-08", result.getJSONArray("revisionRows").getJSONObject(0).getString("date"));
        }
    }

    @Test void rejectsOtherTypeAndMixedTypes()
    {
        var cnnc = List.of(List.of("序号", "工序名称"));
        var cgn = List.of(List.of("序号SL.No", "工序描述Procedure Description"));
        assertThrows(ServiceException.class, () -> NuclearQualityPlanWordContent.validateType(List.of(cnnc), false));
        assertThrows(ServiceException.class, () -> NuclearQualityPlanWordContent.validateType(List.of(cgn), true));
        assertThrows(ServiceException.class, () -> NuclearQualityPlanWordContent.validateType(List.of(cnnc, cgn), true));
        assertDoesNotThrow(() -> NuclearQualityPlanWordContent.validateType(List.of(cnnc), true));
    }

    @Test void cgnInstructionCellKeepsMissingItemsEmptyAndDoesNotReadNextTable() throws Exception
    {
        try (var doc = new XWPFDocument(); var output = new ByteArrayOutputStream())
        {
            var cell = doc.createTable(1, 1).getRow(0).getCell(0);
            for (String text : List.of("说明 Instruction", "1、编制说明", "原文编制说明", "2、执行说明", "按原文执行", "3、通知点类型的说明", "通知点总述", "“R”：报告确认", "“W”：现场见证", "“H”：停工待检", "4、注释", "参与方原文", "5、适用文件"))
                cell.addParagraph().createRun().setText(text);
            doc.createTable(1, 1).getRow(0).getCell(0).setText("后续工序明细不属于适用文件");
            doc.write(output);
            var result = new JSONObject();
            NuclearQualityPlanWordContent.enrich(result, new MockMultipartFile("file", "广核.doc", null, output.toByteArray()), false, List.of());
            var explanation = result.getJSONObject("ddpExplanation");
            assertEquals(3, explanation.getJSONArray("inspectionPoints").size());
            assertEquals("按原文执行", explanation.getJSONArray("executionNotes").getJSONObject(0).getString("description"));
            assertTrue(explanation.getString("supplement").contains("参与方原文"));
            assertFalse(explanation.containsKey("references"));
            assertFalse(explanation.containsKey("processCards"));
        }
    }

    @Test void actualTemplatesFillFactoryAndSupplierImports() throws Exception
    {
        String folder = System.getProperty("nuclear.import.templates");
        Assumptions.assumeTrue(folder != null, "真实模板目录由 nuclear.import.templates 指定");
        var service = new SfNuclearQualityPlanServiceImpl();
        for (boolean supplier : List.of(false, true)) for (boolean cnnc : List.of(false, true))
        {
            var request = new MockHttpServletRequest();
            request.setServletPath("/planManagement/" + (supplier ? "supplierNuclearQualityPlan" : "nuclearQualityPlan") + "/import/" + (cnnc ? "cnnc" : "cgn"));
            RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
            String name = cnnc ? "中核导入模板.docx" : "广核导入模板.doc";
            var file = new MockMultipartFile("file", name, null, Files.readAllBytes(Path.of(folder, name)));
            JSONObject result = cnnc ? service.importCnncProcessRows(file) : service.importCgnProcessRows(file);
            assertTrue(result.getIntValue("total") > 0);
            var explanation = result.getJSONObject("ddpExplanation");
            assertNotNull(explanation);
            if (cnnc)
            {
                assertEquals(7, explanation.size());
                assertTrue(explanation.getString("purpose").contains("为保证漳州核电厂"));
                assertTrue(explanation.getString("basis").contains("CNPFZB22WX2N1578/00"));
                assertEquals(2, result.getJSONArray("revisionRows").size());
            }
            else
            {
                assertEquals(3, explanation.getJSONArray("inspectionPoints").size());
                assertTrue(explanation.getJSONArray("executionNotes").getJSONObject(0).getString("description").contains("实际执行"));
                assertTrue(explanation.getString("supplement").contains("中广核工程有限公司"));
                assertFalse(explanation.containsKey("processCards"));
                assertFalse(explanation.containsKey("references"));
                assertEquals("首次出版", result.getJSONArray("modRows").getJSONObject(0).getString("scope"));
            }
            assertThrows(ServiceException.class, () -> { if (cnnc) service.importCgnProcessRows(file); else service.importCnncProcessRows(file); });
            if (supplier) assertNotNull(service.previewSupplierWord(file).getJSONObject("ddpExplanation"));
        }
    }
}
