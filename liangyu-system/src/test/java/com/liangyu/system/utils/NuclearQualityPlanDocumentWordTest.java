package com.liangyu.system.utils;

import static org.junit.jupiter.api.Assertions.*;
import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.liangyu.system.utils.NuclearQualityPlanCoverWord.Revision;
import com.liangyu.system.utils.NuclearQualityPlanCoverWord.Signer;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.List;
import java.util.Map;
import javax.imageio.ImageIO;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

public class NuclearQualityPlanDocumentWordTest
{
    public static byte[] template(boolean cnnc) throws Exception
    {
        try (var input = new org.springframework.core.io.ClassPathResource("templates/" + (cnnc ? "cnnc" : "cgn") + "-quality-plan-full.docx").getInputStream())
        { return input.readAllBytes(); }
    }

    public static JSONObject form(boolean cnnc)
    {
        JSONObject form = JSON.parseObject("""
            {"data":{"fileNo":"CN-TEST-001","coverInternalNo":"COVER-INTERNAL-001","qualityPlanNo":"MQ-001","manufactureOrders":["00001","00002"],
              "drawingNo":"DG-001","applicableUnits":["1号"],"qaGrade":"QR1","equipmentName":"测试设备",
              "partName":"测试零件","planTitle":"完整测试质量计划","tablePlanTitle":"测试明细短标题",
              "rev":"B","state":"CFC","tableInternalNo":"INT-001","projectName":"测试核电站\\nTEST NUCLEAR POWER PLANT",
              "tableUnits":["1号"],"qapGradeTable":"Q2","componentName":"测试部件","componentMaterial":"测试材料",
              "specGrade":"NA","tableDrawingNo":"DG-002","supplier":"不得覆盖固定单位","preparationUnit":"不得覆盖固定单位",
              "engineeringFileCode":"LFZ31890011S40C04GN","coverRev":"B","internalFileNo":"CG-00001",
              "process":"测试制造工序","referenceDocumentCode":"REF000123","documentCategory":"B"},
             "qualityRows":[{"no":"17","procedure":"工序甲","docNo":"DOC-甲","pointA":"W"},
                            {"no":"17.1","procedure":"工序乙","pointB":"H"},{"no":"17.2","procedure":"工序丙"}],
             "processRows":[{"no":"17","desc":"工序甲","appDocNo":"DOC-甲","notificationPoint1":"W"},
                            {"no":"17.1","desc":"工序乙","notificationPoint2":"H"},{"no":"17.2","desc":"工序丙"}],
             "revisionRows":[{"rev":"B","content":"测试升版内容","reason":"测试更改原因"}],
             "modRows":[{"rev":"B","scope":"测试修改范围"}]}
            """);
        return form;
    }

    @ParameterizedTest @ValueSource(booleans={true,false})
    void cgnDocumentAllowsMissingCategoryAndLeavesAllCategoryMarksEmpty(boolean manual) throws Exception
    {
        JSONObject form = form(false);
        form.getJSONObject("data").remove("documentCategory");
        assertTrue(NuclearQualityPlanDocumentWord.missing(form,false,manual).isEmpty());
        form.getJSONObject("data").put("documentCategory", "");
        assertTrue(NuclearQualityPlanDocumentWord.missing(form,false,manual).isEmpty());
        byte[] result = NuclearQualityPlanDocumentWord.generate(template(false),false,form,manual,List.of(),List.of());
        try (var document = new XWPFDocument(new ByteArrayInputStream(result)))
        {
            var cover = document.getTables().get(0);
            int reference = NuclearQualityPlanCoverWord.rowIndex(cover,"参考文件编码");
            assertEquals("",cover.getRow(reference).getCell(24).getText());
            assertEquals("",cover.getRow(reference+1).getCell(4).getText());
            assertEquals("",cover.getRow(reference+2).getCell(4).getText());
        }
        form.getJSONObject("data").put("documentCategory", "D");
        assertTrue(NuclearQualityPlanDocumentWord.missing(form,false,manual).stream().anyMatch(error -> error.contains("文件种类")));
    }

    /** 页面补充DDP字段不参与原模板校验和文档生成，包含保留原件及手工生成两条路径。 */
    @ParameterizedTest @ValueSource(booleans={true,false})
    void ddpBasicFieldsDoNotChangeDocumentOrExportValidation(boolean cnnc) throws Exception
    {
        JSONObject original = form(cnnc);
        JSONObject extended = JSON.parseObject(original.toJSONString());
        List<String> keys = List.of("ddpState", "ddpBasis", "ddpPurpose", "ddpScope", "ddpManagement",
                "ddpImplementation", "ddpWitness", "ddpRevision", "ddpPartNo");
        keys.forEach(key -> extended.getJSONObject("data").put(key, "DDP_ONLY_" + key));
        byte[] source = template(cnnc);
        for (boolean manual : new boolean[] {true, false})
        {
            assertEquals(NuclearQualityPlanDocumentWord.missing(original, cnnc, manual),
                    NuclearQualityPlanDocumentWord.missing(extended, cnnc, manual));
            byte[] before = NuclearQualityPlanDocumentWord.generate(source, cnnc, original, manual, List.of(), List.of());
            byte[] after = NuclearQualityPlanDocumentWord.generate(source, cnnc, extended, manual, List.of(), List.of());
            try (var left = new XWPFDocument(new ByteArrayInputStream(before));
                 var right = new XWPFDocument(new ByteArrayInputStream(after)))
            {
                assertEquals(left.getDocument().xmlText(), right.getDocument().xmlText());
                assertFalse(right.getDocument().xmlText().contains("DDP_ONLY_"));
            }
        }
        keys.forEach(key -> extended.getJSONObject("data").put(key, ""));
        assertEquals("CFC", extended.getJSONObject("data").getString("state"));
        assertEquals(NuclearQualityPlanDocumentWord.missing(original, cnnc, true),
                NuclearQualityPlanDocumentWord.missing(extended, cnnc, true));
    }

    public static List<Revision> revisions() throws Exception
    {
        ByteArrayOutputStream image = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(120,40,BufferedImage.TYPE_INT_RGB),"png",image);
        return List.of(new Revision("B","CFC","测试修改说明",Map.of(
            NuclearQualityPlanWorkflowSignatures.PREPARATION,List.of(new Signer("编制甲","工艺部","2026-11-17",image.toByteArray())),
            NuclearQualityPlanWorkflowSignatures.REVIEW,List.of(new Signer("校核乙","工艺部","2026-11-18",image.toByteArray())),
            NuclearQualityPlanWorkflowSignatures.APPROVAL,List.of(new Signer("批准丙","工艺部","2026-11-20",image.toByteArray())),
            NuclearQualityPlanWorkflowSignatures.COUNTERSIGN,List.of(new Signer("会签甲","质控一部","2026-11-18",image.toByteArray()),
                new Signer("会签乙","质控二部","2026-11-19",image.toByteArray()),new Signer("会签丙","质控三部","2026-11-20",image.toByteArray())))));
    }

    @ParameterizedTest @ValueSource(booleans={true,false})
    void manualDocumentContainsFullBodyRowsSignaturesAndCgnFixedInstructions(boolean cnnc) throws Exception
    {
        JSONObject form = form(cnnc);
        if (cnnc) form.getJSONObject("data").put("fileNo","CN-TEST-001-20261120-195258");
        assertTrue(NuclearQualityPlanDocumentWord.missing(form,cnnc,true).isEmpty());
        var revisions = revisions();
        byte[] result = NuclearQualityPlanDocumentWord.generate(template(cnnc),cnnc,form,true,revisions,
                revisions.get(0).signatures().get(NuclearQualityPlanWorkflowSignatures.COUNTERSIGN));
        java.nio.file.Path evidence = java.nio.file.Path.of("target/nuclear-flow-image-evidence");
        java.nio.file.Files.createDirectories(evidence);
        java.nio.file.Files.write(evidence.resolve((cnnc ? "cnnc" : "cgn") + "-empty.docx"), result);
        try (var doc = new XWPFDocument(new ByteArrayInputStream(result)))
        {
            String text = doc.getDocument().xmlText();
            assertTrue(text.contains("工序甲")); assertTrue(text.contains("工序乙")); assertTrue(text.contains("17.2"));
            assertTrue(text.contains(cnnc ? "测试升版内容" : "测试修改范围"));
            assertTrue(text.contains("上海电气电站设备有限公司发电机厂"));
            long pictureCount = doc.getTables().get(0).getRows().stream().flatMap(row -> row.getTableCells().stream())
                    .flatMap(cell -> cell.getParagraphs().stream()).flatMap(p -> p.getRuns().stream())
                    .mapToInt(run -> run.getEmbeddedPictures().size()).sum();
            assertTrue(pictureCount >= 6);
            if (cnnc)
            {
                assertTrue(text.contains("质量计划编制实施说明")); assertFalse(text.contains("质量计划由"));
                assertTrue(text.contains("符号说明")); assertTrue(text.contains("核安全等级：NC"));
                assertTrue(text.contains("测试明细短标题")); assertFalse(text.contains("不得覆盖固定单位"));
                assertEquals(3,doc.getTables().size());
                assertTrue(doc.getParagraphs().stream().anyMatch(p -> p.getText().equals("工艺流程图")));
                assertTrue(doc.getParagraphs().get(doc.getParagraphs().size()-1).getRuns().isEmpty());
                assertTrue(doc.getHeaderList().stream().anyMatch(h -> h.getText().contains("CN-TEST-001")));
                assertTrue(doc.getHeaderList().stream().flatMap(h->h.getParagraphs().stream()).anyMatch(p->p.getText().contains("CN-TEST-001")
                        && p.getCTP().getPPr().isSetTabs()
                        && p.getCTP().getPPr().getTabs().getTabList().stream().anyMatch(t->t.getVal()==org.openxmlformats.schemas.wordprocessingml.x2006.main.STTabJc.RIGHT)));
            }
            else
            {
                assertTrue(text.contains("说明 Instruction")); assertTrue(text.contains("Report Point"));
                assertTrue(text.contains("CG-00001"));
                assertTrue(text.contains("会签甲")); assertTrue(text.contains("会签乙")); assertTrue(text.contains("会签丙"));
                assertTrue(text.contains("2026-11-17")); assertTrue(text.contains("2026-11-18")); assertTrue(text.contains("2026-11-19"));
                var cover = doc.getTables().get(0);
                int reference = NuclearQualityPlanCoverWord.rowIndex(cover,"参考文件编码");
                assertEquals("REF000123",String.join("",cover.getRow(reference).getTableCells().subList(1,22).stream().map(cell -> cell.getText()).toList()));
                assertEquals("√",cover.getRow(reference+1).getCell(4).getText());
                assertEquals("",cover.getRow(reference+2).getCell(4).getText());
                assertEquals(4,doc.getTables().size());
            }
        }
    }

    @ParameterizedTest @ValueSource(booleans={true,false})
    void sourceRoutePreservesOriginalDetailsWhileUpdatingCoverRecordsAndFlow(boolean cnnc) throws Exception
    {
        byte[] source;
        try (var doc = new XWPFDocument(new ByteArrayInputStream(template(cnnc))))
        {
            var table=doc.getTables().get(cnnc ? 2 : 3);
            NuclearQualityPlanCoverWord.setCell(table.getRow(cnnc ? 7 : 5).getCell(1),"原件明细必须保留");
            ByteArrayOutputStream output=new ByteArrayOutputStream();doc.write(output);source=output.toByteArray();
        }
        var revisions=revisions();
        byte[] result=NuclearQualityPlanDocumentWord.generate(source,cnnc,form(cnnc),false,revisions,
                revisions.get(0).signatures().get(NuclearQualityPlanWorkflowSignatures.COUNTERSIGN));
        try(var doc=new XWPFDocument(new ByteArrayInputStream(result)))
        {
            assertTrue(doc.getDocument().xmlText().contains("原件明细必须保留"));
            assertTrue(doc.getDocument().xmlText().contains(cnnc ? "测试升版内容" : "测试修改范围"));
            assertTrue(doc.getParagraphs().stream().anyMatch(p -> p.getText().equals("工艺流程图")));
            assertTrue(doc.getParagraphs().get(doc.getParagraphs().size()-1).getRuns().isEmpty());
        }
    }

    @Test void requiredCompilationFieldsAreReportedButExecutionAndOptionalFieldsMayBeEmpty()
    {
        JSONObject form=form(true);
        assertTrue(NuclearQualityPlanDocumentWord.missing(form,true,true).isEmpty());
        form.getJSONObject("data").put("qaGrade","");form.getJSONObject("data").put("qapGradeTable","");
        List<String> errors=NuclearQualityPlanDocumentWord.missing(form,true,true);
        assertTrue(errors.stream().anyMatch(e->e.contains("封面质保等级")));
        assertTrue(errors.stream().anyMatch(e->e.contains("明细质保等级")));
        assertFalse(errors.stream().anyMatch(e->e.contains("备注") || e.contains("操作者") || e.contains("记录号")));
    }

    @ParameterizedTest @org.junit.jupiter.params.provider.CsvSource({"true,true","true,false","false,true","false,false"})
    void revisionTablesKeepTemplateRowsAndStylesAndExpandOnlyWhenFull(boolean cnnc, boolean manual) throws Exception
    {
        byte[] source;
        int originalRows;
        int headerRows=cnnc ? 1 : 2;
        List<String> originalProperties;
        try(var document=new XWPFDocument(new ByteArrayInputStream(template(cnnc))))
        {
            var record=document.getTables().get(1);
            originalRows=record.getNumberOfRows();
            originalProperties=record.getRows().stream().map(row->row.getCtRow().getTrPr().xmlText()).toList();
            // 模拟含旧业务值的原件，剩余预留行应清空旧值且保留原行，而非沿用示例。
            for(int i=headerRows;i<originalRows;i++)
                for(var cell:record.getRow(i).getTableCells()) NuclearQualityPlanCoverWord.setCell(cell,"待清除的原件内容");
            var output=new ByteArrayOutputStream();document.write(output);source=output.toByteArray();
        }
        for(int records:new int[]{0,1,originalRows-headerRows+2})
        {
            JSONObject form=form(cnnc);
            JSONArray changes=new JSONArray();
            for(int i=0;i<records;i++) changes.add(JSONObject.of("rev","V"+i,cnnc ? "content" : "scope","修改内容"+i));
            form.put(cnnc ? "revisionRows" : "modRows",changes);
            byte[] result=NuclearQualityPlanDocumentWord.generate(source,cnnc,form,manual,List.of(),List.of());
            try(var document=new XWPFDocument(new ByteArrayInputStream(result)))
            {
                var record=document.getTables().get(1);
                assertEquals(Math.max(originalRows,headerRows+records),record.getNumberOfRows());
                for(int i=0;i<originalRows;i++) assertEquals(originalProperties.get(i),record.getRow(i).getCtRow().getTrPr().xmlText());
                for(int i=0;i<records;i++)
                {
                    assertEquals("V"+i,record.getRow(headerRows+i).getCell(0).getText());
                    assertEquals("修改内容"+i,record.getRow(headerRows+i).getCell(cnnc ? 2 : 4).getText());
                }
                for(int i=headerRows+records;i<record.getNumberOfRows();i++)
                    assertTrue(record.getRow(i).getTableCells().stream().allMatch(cell->cell.getText().isEmpty()));
                assertFalse(record.getText().contains("待清除的原件内容"));
            }
        }
    }

    @Test void importSlotsKeepCoverAndDetailGradesSeparateAndReadNewCgnCover() throws Exception
    {
        try(var doc=new XWPFDocument(new ByteArrayInputStream(template(true))))
        {
            NuclearQualityPlanCoverWord.setCell(doc.getTables().get(0).getRow(2).getCell(3),"QR1");
            NuclearQualityPlanCoverWord.setCell(doc.getTables().get(2).getRow(1).getCell(2),"质保等级：Q2");
            NuclearQualityPlanCoverWord.setCell(doc.getTables().get(2).getRow(1).getCell(0),"独立明细标题");
            JSONObject data=NuclearQualityPlanDocumentFields.read(tables(doc),true);
            assertEquals("Q2",data.getString("qapGradeTable"));assertEquals("独立明细标题",data.getString("tablePlanTitle"));
        }
        try(var doc=new XWPFDocument(new ByteArrayInputStream(template(false))))
        {
            var cover=doc.getTables().get(0);
            NuclearQualityPlanCoverWord.setCell(cover.getRow(4).getCell(0),"C");
            NuclearQualityPlanCoverWord.setCell(cover.getRow(4).getCell(2),"CFC");
            NuclearQualityPlanCoverWord.setCell(cover.getRow(12).getCell(4),"√");
            JSONObject data=NuclearQualityPlanDocumentFields.read(tables(doc),false);
            assertEquals("C",data.getString("coverRev"));assertEquals("CFC",data.getString("state"));
            assertEquals("C",data.getString("documentCategory"));assertEquals("",data.getString("referenceDocumentCode"));
        }
    }

    @ParameterizedTest @ValueSource(booleans={true,false})
    void importsIncompleteCompilationSlotsWithoutShiftingBusinessColumns(boolean cnnc) throws Exception
    {
        byte[] bytes;
        try(var doc=new XWPFDocument(new ByteArrayInputStream(template(cnnc))))
        {
            var detail=doc.getTables().get(cnnc ? 2 : 3);
            int first=cnnc ? 7 : 5;
            while(detail.getNumberOfRows()>first+1) detail.removeRow(first+1);
            for(var cell:detail.getRow(first).getTableCells()) NuclearQualityPlanCoverWord.setCell(cell,"");
            NuclearQualityPlanCoverWord.setCell(detail.getRow(first).getCell(2),"保留原列位的文件号");
            ByteArrayOutputStream output=new ByteArrayOutputStream();doc.write(output);bytes=output.toByteArray();
        }
        var importer=new com.liangyu.system.service.impl.SfNuclearQualityPlanServiceImpl();
        var file=new org.springframework.mock.web.MockMultipartFile("file","待补充.docx","application/octet-stream",bytes);
        JSONObject result=cnnc ? importer.importCnncProcessRows(file) : importer.importCgnProcessRows(file);
        JSONObject row=result.getJSONArray(cnnc ? "qualityRows" : "processRows").getJSONObject(0);
        assertEquals("",row.getString("no"));assertEquals("",row.getString(cnnc ? "procedure" : "desc"));
        assertEquals("保留原列位的文件号",row.getString(cnnc ? "docNo" : "appDocNo"));
        assertTrue(NuclearQualityPlanDocumentWord.missing(result,cnnc,true).stream().anyMatch(e->e.contains("序号")));
    }

    private static List<List<List<String>>> tables(XWPFDocument doc)
    { return doc.getTables().stream().map(t->t.getRows().stream().map(r->r.getTableCells().stream().map(c->c.getText()).toList()).toList()).toList(); }
}
