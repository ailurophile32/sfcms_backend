package com.liangyu.system.utils;

import com.alibaba.fastjson2.JSONObject;
import com.liangyu.common.exception.ServiceException;
import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Base64;
import java.util.List;
import javax.imageio.ImageIO;
import org.apache.poi.xwpf.usermodel.Document;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.apache.poi.xwpf.usermodel.XWPFParagraph;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockMultipartFile;

import static org.junit.jupiter.api.Assertions.*;

class NuclearQualityPlanFlowImportTest
{
    @TempDir Path directory;
    private static final String W = "http://schemas.openxmlformats.org/wordprocessingml/2006/main";
    private static final String R = "http://schemas.openxmlformats.org/officeDocument/2006/relationships";
    private static final String V = "urn:schemas-microsoft-com:vml";

    private byte[] png(Color color) throws Exception
    {
        var image = new BufferedImage(24, 12, BufferedImage.TYPE_INT_RGB);
        var graphics = image.createGraphics();
        try { graphics.setColor(color); graphics.fillRect(0, 0, 24, 12); }
        finally { graphics.dispose(); }
        var output = new ByteArrayOutputStream(); ImageIO.write(image, "png", output); return output.toByteArray();
    }

    private void picture(XWPFParagraph paragraph, byte[] bytes) throws Exception
    {
        paragraph.createRun().addPicture(new ByteArrayInputStream(bytes), Document.PICTURE_TYPE_PNG, "图.png", 200000, 100000);
    }

    private JSONObject parse(XWPFDocument document) throws Exception
    {
        var output = new ByteArrayOutputStream(); document.write(output);
        return NuclearQualityPlanFlowImport.enrich(new JSONObject(), new MockMultipartFile("file", "计划.docx", null, output.toByteArray()));
    }

    private BufferedImage bitmap(JSONObject result) throws Exception
    {
        assertFalse(result.containsKey("processFlowWarning"), result.toString());
        return ImageIO.read(new ByteArrayInputStream(Base64.getDecoder().decode(result.getJSONObject("processFlowImage").getString("base64"))));
    }

    @ParameterizedTest
    @ValueSource(strings = {"制造流程图", "工序流程图", "工艺流程图", "Process Flow Chart", "FLOW DIAGRAM"})
    void lastBodyReferenceWinsInsteadOfMediaOrderOrHeader(String heading) throws Exception
    {
        try (var document = new XWPFDocument())
        {
            picture(document.createParagraph(), png(Color.BLACK)); // 封面图不能被选中。
            var table = document.createTable(2, 2);
            table.getRow(0).getCell(0).setText("序号"); table.getRow(0).getCell(1).setText("工序描述 Procedure Description");
            document.createParagraph().createRun().setText(heading);
            byte[] last = png(Color.RED);
            // 提前注册最后一张的媒体，确保选择依据正文顺序，而非ZIP条目顺序。
            document.addPictureData(last, Document.PICTURE_TYPE_PNG);
            picture(document.createParagraph(), png(Color.BLUE));
            picture(document.createParagraph(), last);
            document.addPictureData(png(Color.GREEN), Document.PICTURE_TYPE_PNG); // 未引用媒体。
            picture(document.createHeader(org.apache.poi.wp.usermodel.HeaderFooterType.DEFAULT).createParagraph(), png(Color.YELLOW));
            assertEquals(Color.RED.getRGB(), bitmap(parse(document)).getRGB(0, 0));
        }
    }

    @Test void noHeadingUsesOnlyImagesAfterLastDetailTable() throws Exception
    {
        try (var document = new XWPFDocument())
        {
            var table = document.createTable(2, 2);
            table.getRow(0).getCell(0).setText("序号"); table.getRow(0).getCell(1).setText("工序名称");
            picture(table.getRow(1).getCell(0).getParagraphs().get(0), png(Color.BLACK));
            assertTrue(parse(document).isEmpty());
            picture(document.createParagraph(), png(Color.RED));
            assertEquals(Color.RED.getRGB(), bitmap(parse(document)).getRGB(0, 0));
        }
    }

    @Test void flowHeadingInTableAndFloatingPictureAreRecognized() throws Exception
    {
        try (var document = new XWPFDocument())
        {
            var cell = document.createTable(1, 1).getRow(0).getCell(0);
            cell.setText("工序流程图");
            var paragraph = cell.addParagraph(); picture(paragraph, png(Color.RED));
            var run = paragraph.getRuns().get(0);
            var drawing = run.getCTR().getDrawingArray(0).getDomNode();
            var inline = drawing.getFirstChild();
            var anchor = drawing.getOwnerDocument().createElementNS(inline.getNamespaceURI(), "wp:anchor");
            while (inline.hasChildNodes()) anchor.appendChild(inline.getFirstChild());
            drawing.replaceChild(anchor, inline);
            assertEquals(Color.RED.getRGB(), bitmap(parse(document)).getRGB(0, 0));
        }
    }

    private byte[] emf()
    {
        var data = ByteBuffer.allocate(152).order(ByteOrder.LITTLE_ENDIAN);
        data.putInt(1).putInt(108); // ENHMETAHEADER
        data.putInt(0).putInt(0).putInt(300).putInt(100);
        data.putInt(0).putInt(0).putInt(7620).putInt(2540);
        data.putInt(0x464D4520).putInt(0x10000).putInt(152).putInt(3);
        data.putShort((short) 1).putShort((short) 0).putInt(0).putInt(0).putInt(0);
        data.putInt(300).putInt(100).putInt(76).putInt(25);
        data.putInt(0).putInt(0).putInt(0).putInt(76000).putInt(25000);
        data.putInt(43).putInt(24).putInt(5).putInt(5).putInt(295).putInt(95); // EMR_RECTANGLE
        data.putInt(14).putInt(20).putInt(0).putInt(0).putInt(20);
        return data.array();
    }

    private void olePreview(XWPFDocument document, byte[] preview) throws Exception
    {
        String id = document.addPictureData(preview, Document.PICTURE_TYPE_EMF);
        var run = document.createParagraph().createRun().getCTR().getDomNode();
        var xml = run.getOwnerDocument();
        var object = xml.createElementNS(W, "w:object"); run.appendChild(object);
        var shape = xml.createElementNS(V, "v:shape"); object.appendChild(shape);
        var image = xml.createElementNS(V, "v:imagedata"); image.setAttributeNS(R, "r:id", id); shape.appendChild(image);
        var ole = xml.createElementNS("urn:schemas-microsoft-com:office:office", "o:OLEObject");
        ole.setAttribute("ProgID", "Visio.Drawing.11"); object.appendChild(ole);
    }

    @Test void visioUsesEmfStaticPreviewAndPreservesAspectRatio() throws Exception
    {
        try (var document = new XWPFDocument())
        {
            document.createParagraph().createRun().setText("制造流程图"); olePreview(document, emf());
            var result = parse(document);
            assertEquals("image/png", result.getJSONObject("processFlowImage").getString("contentType"));
            var image = bitmap(result);
            assertEquals(3, image.getWidth() / (double) image.getHeight(), 0.04);
            assertTrue(image.getWidth() > 100);
        }
    }

    @Test void brokenLastPreviewDoesNotFallBackToPreviousGoodImage() throws Exception
    {
        try (var document = new XWPFDocument())
        {
            document.createParagraph().createRun().setText("制造流程图"); picture(document.createParagraph(), png(Color.RED));
            olePreview(document, new byte[] {1, 2, 3, 4});
            var result = parse(document);
            assertFalse(result.containsKey("processFlowImage"));
            assertTrue(result.getString("processFlowWarning").contains("手工上传"));
        }
    }

    @Test void nativeDrawingWithoutPreviewWarnsInsteadOfSilentlyLosingFlow() throws Exception
    {
        try (var document = new XWPFDocument())
        {
            document.createParagraph().createRun().setText("制造流程图");
            document.createParagraph().createRun().getCTR().addNewDrawing();
            assertNotNull(parse(document).getString("processFlowWarning"));
        }
    }

    @Test void externalImageIsRejectedRatherThanDowngradedToWarning() throws Exception
    {
        try (var document = new XWPFDocument())
        {
            document.createParagraph().createRun().setText("工序流程图");
            document.getPackagePart().addExternalRelationship("https://example.invalid/image.png", R + "/image");
            assertThrows(ServiceException.class, () -> parse(document));
        }
    }

    @Test void oversizedRasterIsRejectedBeforeDecoding() throws Exception
    {
        try (var document = new XWPFDocument())
        {
            document.createParagraph().createRun().setText("工艺流程图");
            byte[] bytes = png(Color.RED);
            ByteBuffer.wrap(bytes).putInt(16, 40_000_001); // 修改IHDR尺寸，不能分配该尺寸的位图。
            picture(document.createParagraph(), bytes);
            var result = parse(document);
            assertNotNull(result.getString("processFlowWarning"));
            assertFalse(result.containsKey("processFlowImage"));
        }
    }

    @ParameterizedTest @ValueSource(strings = {"xlsx", "xls", "csv"})
    void nonWordImportsAreNotParsedAsFlowImages(String extension)
    {
        var rows = JSONObject.of("total", 2);
        assertSame(rows, NuclearQualityPlanFlowImport.enrich(rows, new MockMultipartFile("file", "广核计划." + extension, null, new byte[] {1})));
        assertEquals(JSONObject.of("total", 2), rows);
    }

    @Test void legacyDocWithoutFlowKeepsAttachmentAbsent() throws Exception
    {
        try (var input = new org.springframework.core.io.ClassPathResource("templates/witness-notice-cnnc.doc").getInputStream();
             var document = new org.apache.poi.hwpf.HWPFDocument(input))
        {
            var bytes = new ByteArrayOutputStream(); document.write(bytes);
            var result = NuclearQualityPlanFlowImport.enrich(new JSONObject(), new MockMultipartFile("file", "无图.doc", null, bytes.toByteArray()));
            assertTrue(result.isEmpty());
        }
    }

    @ParameterizedTest @ValueSource(booleans = {true, false})
    void bothTemplateDetailEndpointsIncludeImageButSupplierListPreviewDoesNot(boolean cnnc) throws Exception
    {
        byte[] generated = NuclearQualityPlanDocumentWord.generate(NuclearQualityPlanDocumentWordTest.template(cnnc), cnnc,
                NuclearQualityPlanDocumentWordTest.form(cnnc), true, List.of(), List.of());
        try (var document = new XWPFDocument(new ByteArrayInputStream(generated)))
        {
            picture(document.createParagraph(), png(Color.RED));
            var output = new ByteArrayOutputStream(); document.write(output);
            var file = new MockMultipartFile("file", "质量计划.docx", null, output.toByteArray());
            var service = new com.liangyu.system.service.impl.SfNuclearQualityPlanServiceImpl();
            try
            {
                for (boolean supplier : List.of(false, true))
                {
                    var request = new org.springframework.mock.web.MockHttpServletRequest();
                    request.setServletPath("/planManagement/" + (supplier ? "supplierNuclearQualityPlan" : "nuclearQualityPlan") + "/import/" + (cnnc ? "cnnc" : "cgn"));
                    org.springframework.web.context.request.RequestContextHolder.setRequestAttributes(new org.springframework.web.context.request.ServletRequestAttributes(request));
                    JSONObject result = cnnc ? service.importCnncProcessRows(file) : service.importCgnProcessRows(file);
                    assertTrue(result.getIntValue("total") > 0);
                    assertEquals(Color.RED.getRGB(), bitmap(result).getRGB(0, 0));
                    if (supplier) assertFalse(service.previewSupplierWord(file).containsKey("processFlowImage"));
                }
            }
            finally { org.springframework.web.context.request.RequestContextHolder.resetRequestAttributes(); }
        }
    }

    @ParameterizedTest @ValueSource(booleans = {true, false})
    void extractedAttachmentCanBeReadAndExportedToWordAndPdf(boolean cnnc) throws Exception
    {
        JSONObject parsed;
        try (var document = new XWPFDocument())
        {
            document.createParagraph().createRun().setText("制造流程图"); picture(document.createParagraph(), png(Color.RED));
            parsed = parse(document);
        }
        byte[] bytes = Base64.getDecoder().decode(parsed.getJSONObject("processFlowImage").getString("base64"));
        String previous = com.liangyu.common.config.LiangYuConfig.getProfile();
        try
        {
            new com.liangyu.common.config.LiangYuConfig().setProfile(directory.toString());
            Files.createDirectories(directory.resolve("upload")); Files.write(directory.resolve("upload/flow.png"), bytes);
            var form = NuclearQualityPlanDocumentWordTest.form(cnnc);
            form.put("ddpProcessFlowImage", JSONObject.of("uid", "flow", "name", "工序流程图.png", "fileName", "/profile/upload/flow.png", "size", bytes.length));
            assertArrayEquals(bytes, NuclearQualityPlanFlowImage.read(form).bytes());
            byte[] word = NuclearQualityPlanDocumentWord.generate(NuclearQualityPlanDocumentWordTest.template(cnnc), cnnc, form, true, List.of(), List.of());
            try (var document = new XWPFDocument(new ByteArrayInputStream(word)))
            {
                var images = document.getAllPictures();
                assertTrue(images.stream().anyMatch(image -> java.util.Arrays.equals(bytes, image.getData())));
            }
            byte[] pdfBytes = NuclearQualityPlanDocumentPdf.generate(word);
            try (var pdf = org.apache.pdfbox.pdmodel.PDDocument.load(pdfBytes))
            {
                var resources = pdf.getPage(pdf.getNumberOfPages() - 1).getResources();
                boolean found = false;
                for (var name : resources.getXObjectNames())
                    if (resources.getXObject(name) instanceof org.apache.pdfbox.pdmodel.graphics.image.PDImageXObject image
                            && image.getWidth() == 24 && image.getHeight() == 12) found = true;
                assertTrue(found, "PDF末页必须包含导入的流程图");
            }
        }
        finally { new com.liangyu.common.config.LiangYuConfig().setProfile(previous); }
    }

    @ParameterizedTest @ValueSource(booleans = {true, false})
    void legacyDocReadsInlineAndOlePreview(boolean ole) throws Exception
    {
        try (var input = new org.springframework.core.io.ClassPathResource("templates/witness-notice-cnnc.doc").getInputStream();
             var document = new org.apache.poi.hwpf.HWPFDocument(input))
        {
            // 构造最小PICF静态预览夹具，不依赖本机真实业务文件或Office生成DOC。
            var shape = new org.apache.poi.ddf.EscherContainerRecord();
            shape.setRecordId(org.apache.poi.ddf.EscherContainerRecord.SP_CONTAINER); shape.setOptions((short) 15);
            var blip = new org.apache.poi.ddf.EscherBitmapBlip();
            blip.setRecordId(org.apache.poi.ddf.EscherRecordTypes.BLIP_PNG.typeID); blip.setOptions((short) 0x6E00);
            blip.setUID(new byte[16]); blip.setMarker((byte) 0xFF); blip.setPictureData(png(Color.RED));
            var picf = new org.apache.poi.hwpf.model.PICF();
            picf.setLcb(org.apache.poi.hwpf.model.PICF.getSize() + shape.getRecordSize() + blip.getRecordSize());
            picf.setCbHeader((short) org.apache.poi.hwpf.model.PICF.getSize()); picf.setMm((short) 100);
            picf.setDxaGoal((short) 480); picf.setDyaGoal((short) 240);
            byte[] header = new byte[org.apache.poi.hwpf.model.PICF.getSize()]; picf.serialize(header, 0);
            var data = new ByteArrayOutputStream(); data.write(header); data.write(shape.serialize()); data.write(blip.serialize());
            org.springframework.test.util.ReflectionTestUtils.setField(document, "_dataStream", data.toByteArray());
            int end = document.getRange().getEndOffset() - 1;
            var tail = new org.apache.poi.hwpf.usermodel.Range(end, end, document);
            var inserted = tail.insertBefore("\r制造流程图\r\u0001\r");
            inserted.setSpecialCharacter(true); inserted.setObj(ole); inserted.setOle2(ole); inserted.setPicOffset(0);
            var bytes = new ByteArrayOutputStream(); document.write(bytes);
            var result = NuclearQualityPlanFlowImport.enrich(new JSONObject(), new MockMultipartFile("file", "广核流程图.doc", null, bytes.toByteArray()));
            assertEquals(Color.RED.getRGB(), bitmap(result).getRGB(0, 0));
        }
    }

    @Test void realCnncVisioAndCgnLegacyDocuments() throws Exception
    {
        String folder = System.getProperty("nuclear.flow.samples");
        Assumptions.assumeTrue(folder != null, "真实模板目录由nuclear.flow.samples指定");
        for (String name : new String[] {"Q0.933.0413徐大堡3号机组发电机转子加工质量计划(1).docx", "广核_Q0.933.0489发电机总装配和出厂试验质量计划-C版.doc"})
        {
            var result = NuclearQualityPlanFlowImport.enrich(new JSONObject(), new MockMultipartFile("file", name, null, Files.readAllBytes(Path.of(folder, name))));
            if (name.endsWith(".doc"))
            {
                // 实际广核样本止于明细表，无尾部流程图；徽标不能被误提取。
                assertTrue(result.isEmpty(), result.toString());
                continue;
            }
            assertNotNull(result.getJSONObject("processFlowImage"), name + ": " + result);
            var image = bitmap(result);
            assertTrue(image.getWidth() > 100 && image.getHeight() > 50, name);
            String output = System.getProperty("nuclear.flow.output");
            if (output != null) ImageIO.write(image, "png", Path.of(output, name.endsWith(".docx") ? "cnnc-flow.png" : "cgn-flow.png").toFile());
        }
    }
}
