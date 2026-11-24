package com.liangyu.system.utils;

import static org.junit.jupiter.api.Assertions.*;

import com.liangyu.common.exception.ServiceException;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.apache.poi.xwpf.usermodel.ParagraphAlignment;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockMultipartFile;

/** 封面内部编号的标签兼容、独立导入导出与历史字段缺省行为回归。 */
class NuclearQualityPlanCnncInternalNumberTest
{
    @Test @EnabledIfSystemProperty(named = "nuclear.cnnc.template", matches = ".+")
    void providedTemplateKeepsQualityAndInternalNumbersThroughWordAndPdf() throws Exception
    {
        Path path = Path.of(System.getProperty("nuclear.cnnc.template"));
        byte[] original = Files.readAllBytes(path);
        byte[] source = SupplierNuclearWordSource.clean(original);
        var file = new MockMultipartFile("file", "中核模板.docx", "application/octet-stream", source);
        var imported = new com.liangyu.system.service.impl.SfNuclearQualityPlanServiceImpl().importCnncProcessRows(file);
        var data = imported.getJSONObject("data");
        assertEquals("FYY31891Z07C01A04GN", data.getString("qualityPlanNo"));
        assertEquals("Q0.933.0526", data.getString("coverInternalNo"));
        assertEquals("Q0.933.0526", data.getString("tableInternalNo"));
        assertEquals("FYY31891Z07C01A04GN", data.getString("fileNo"));
        var form = NuclearQualityPlanDocumentWordTest.form(true);
        form.getJSONObject("data").putAll(data);
        var revisions = NuclearQualityPlanDocumentWordTest.revisions();
        var countersigners = revisions.getFirst().signatures().get(NuclearQualityPlanWorkflowSignatures.COUNTERSIGN);
        Path output = Files.createDirectories(Path.of("target/cnnc-number-mapping-evidence"));
        var converter = new com.liangyu.system.service.NuclearQualityPlanDocumentConverter();
        for (String mode : List.of("cover", "source", "manual"))
        {
            byte[] word = mode.equals("cover")
                    ? NuclearQualityPlanCoverWord.generate(source, true, form.getJSONObject("data"), revisions, countersigners)
                    : NuclearQualityPlanDocumentWord.generate(mode.equals("manual") ? NuclearQualityPlanDocumentWordTest.template(true) : source,
                            true, form, mode.equals("manual"), revisions, countersigners);
            try (var document = new XWPFDocument(new ByteArrayInputStream(word)))
            {
                assertTrue(document.getHeaderList().stream().allMatch(header -> header.getText().contains("FYY31891Z07C01A04GN")));
                assertTrue(document.getParagraphs().stream().anyMatch(p -> p.getText().equals("内部编号：Q0.933.0526")));
            }
            Files.write(output.resolve(mode + ".docx"), converter.convert(word, "word"));
            byte[] pdf = converter.convert(word, "pdf");
            assertEquals("%PDF-", new String(pdf, 0, 5, java.nio.charset.StandardCharsets.US_ASCII));
            Files.write(output.resolve(mode + ".pdf"), pdf);
        }
        assertArrayEquals(original, Files.readAllBytes(path));
    }

    @Test void legacyDocReadsIndependentCoverInternalNumber() throws Exception
    {
        byte[] source;
        try (var input = new org.springframework.core.io.ClassPathResource("templates/witness-notice-cnnc.doc").getInputStream();
                var document = new org.apache.poi.hwpf.HWPFDocument(input))
        {
            document.getRange().insertBefore("内部编号：Q0.933.0526\r");
            var output = new ByteArrayOutputStream(); document.write(output); source = output.toByteArray();
        }
        var file = new MockMultipartFile("file", "旧中核.doc", "application/msword", source);
        var data = NuclearQualityPlanCoverFields.read(file, true, List.of());
        assertEquals("Q0.933.0526", data.getString("coverInternalNo"));
        assertFalse(data.containsKey("fileNo"));
        assertFalse(data.containsKey("tableInternalNo"));
    }

    @ParameterizedTest @ValueSource(booleans = {false, true})
    void missingNewFieldKeepsHistoricalExportAndExplicitEmptyStaysEmpty(boolean explicitEmpty) throws Exception
    {
        var form = NuclearQualityPlanDocumentWordTest.form(true);
        var data = form.getJSONObject("data");
        data.remove("coverInternalNo");
        data.put("tableInternalNo", "LEGACY-INTERNAL");
        if (explicitEmpty) data.put("coverInternalNo", "");
        var revisions = NuclearQualityPlanDocumentWordTest.revisions();
        byte[] word = NuclearQualityPlanCoverWord.generate(NuclearQualityPlanDocumentWordTest.template(true), true,
                data, revisions, revisions.getFirst().signatures().get(NuclearQualityPlanWorkflowSignatures.COUNTERSIGN));
        try (var document = new XWPFDocument(new ByteArrayInputStream(word)))
        {
            assertTrue(document.getParagraphs().stream().anyMatch(p -> p.getText().equals(
                    "内部编号：" + (explicitEmpty ? "" : "LEGACY-INTERNAL"))));
            assertTrue(document.getHeaderList().stream().allMatch(header -> header.getText().contains("CN-TEST-001")));
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"内部编号", "内部编号：", "内部编号: ", "内部编码", "内部编码：", "  内部编码 : "})
    void importAndBothExportsRecognizeHistoricalLabels(String label) throws Exception
    {
        byte[] source;
        try (var document = new XWPFDocument(new ByteArrayInputStream(NuclearQualityPlanDocumentWordTest.template(true))))
        {
            var paragraph = document.getParagraphs().stream().filter(p -> p.getText().startsWith("内部编号")).findFirst().orElseThrow();
            while (!paragraph.getRuns().isEmpty()) paragraph.removeRun(0);
            // 标签、冒号和值分属不同run，模拟真实Word编辑后的结构。
            paragraph.createRun().setText(label.substring(0, 2));
            paragraph.createRun().setText(label.substring(2));
            paragraph.createRun().setText("Q0.933.0413");
            var output = new ByteArrayOutputStream(); document.write(output); source = output.toByteArray();
        }
        assertImportAndExports(source, label.contains("编码") ? "内部编码" : "内部编号");
    }

    private void assertImportAndExports(byte[] source, String label) throws Exception
    {
        assertDoesNotThrow(() -> NuclearQualityPlanCoverWord.validate(source, true));
        var file = new MockMultipartFile("file", "中核原件.docx", "application/octet-stream", source);
        try (var document = new XWPFDocument(new ByteArrayInputStream(source)))
        {
            var tables = document.getTables().stream().map(table -> table.getRows().stream()
                    .map(row -> row.getTableCells().stream().map(cell -> cell.getText()).toList()).toList()).toList();
            var data = NuclearQualityPlanCoverFields.read(file, true, tables);
            assertEquals("Q0.933.0413", data.getString("coverInternalNo"));
            assertFalse(data.containsKey("fileNo"));
            assertFalse(data.containsKey("tableInternalNo"));
        }
        var form = NuclearQualityPlanDocumentWordTest.form(true);
        form.getJSONObject("data").put("coverInternalNo", "CURRENT-20261124-001");
        form.getJSONObject("data").put("tableInternalNo", "DETAIL-INTERNAL-002");
        var revisions = NuclearQualityPlanDocumentWordTest.revisions();
        var countersigners = revisions.get(0).signatures().get(NuclearQualityPlanWorkflowSignatures.COUNTERSIGN);
        for (boolean complete : List.of(false, true))
        {
            byte[] result = complete
                    ? NuclearQualityPlanDocumentWord.generate(source, true, form, false, revisions, countersigners)
                    : NuclearQualityPlanCoverWord.generate(source, true, form.getJSONObject("data"), revisions, countersigners);
            try (var document = new XWPFDocument(new ByteArrayInputStream(result)))
            {
                var paragraph = document.getParagraphs().stream().filter(p -> p.getText().startsWith(label)).findFirst().orElseThrow();
                assertEquals(label + "：CURRENT-20261124-001", paragraph.getText());
                assertTrue(document.getHeaderList().stream().allMatch(header -> header.getText().contains("CN-TEST-001")));
                assertTrue(document.getHeaderList().stream().noneMatch(header -> header.getText().contains("CURRENT-20261124-001")));
                assertEquals(ParagraphAlignment.RIGHT, paragraph.getAlignment());
                assertFalse(paragraph.getCTP().getPPr().isSetInd());
                assertEquals(complete, document.getParagraphs().stream()
                        .anyMatch(p -> p.getText().contains("质量计划编制实施说明")));
                assertEquals(complete, document.getTables().size() > 1);
            }
        }
    }

    @Test void missingCoverAnchorStillRejectsEvenIfDetailTableContainsAnInternalNumber() throws Exception
    {
        try (var document = new XWPFDocument(new ByteArrayInputStream(NuclearQualityPlanDocumentWordTest.template(true))))
        {
            var paragraph = document.getParagraphs().stream().filter(p -> p.getText().startsWith("内部编号")).findFirst().orElseThrow();
            document.removeBodyElement(document.getBodyElements().indexOf(paragraph));
            document.createParagraph().createRun().setText("内部编码：正文中的编号不能作为封面边界");
            var output = new ByteArrayOutputStream(); document.write(output);
            assertTrue(assertThrows(ServiceException.class, () -> NuclearQualityPlanCoverWord.validate(output.toByteArray(), true))
                    .getMessage().contains("不能确定封面边界"));
        }
    }

    @Test @EnabledIfSystemProperty(named = "nuclear.cnnc.source", matches = ".+")
    void xudabaoOriginalImportsAndExportsWithoutChangingSource() throws Exception
    {
        Path path = Path.of(System.getProperty("nuclear.cnnc.source"));
        byte[] source = Files.readAllBytes(path);
        assertImportAndExports(SupplierNuclearWordSource.clean(source), "内部编码");
        assertArrayEquals(source, Files.readAllBytes(path));
    }
}
