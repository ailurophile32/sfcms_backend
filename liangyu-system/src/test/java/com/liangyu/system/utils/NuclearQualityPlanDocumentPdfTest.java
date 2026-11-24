package com.liangyu.system.utils;

import static org.junit.jupiter.api.Assertions.*;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.system.service.NuclearQualityPlanDocumentConverter;
import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import javax.imageio.ImageIO;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.graphics.image.PDImageXObject;
import org.apache.pdfbox.text.PDFTextStripper;
import org.apache.poi.util.Units;
import org.apache.poi.xwpf.usermodel.Document;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** 实际 PDFBox 排版回归；两种模板、原件内容、签名、分页和字体均不依赖 Office 或业务库。 */
class NuclearQualityPlanDocumentPdfTest
{
    @ParameterizedTest @CsvSource({"true,true", "true,false", "false,true", "false,false"})
    void bothTemplatesAndSourceModesExportCompleteSearchableDocuments(boolean cnnc, boolean manual) throws Exception
    {
        byte[] original=NuclearQualityPlanDocumentWordTest.template(cnnc);
        if (!manual)
        {
            try (var document=new XWPFDocument(new ByteArrayInputStream(original)))
            {
                var details=document.getTables().get(cnnc ? 2 : 3);
                NuclearQualityPlanCoverWord.setCell(details.getRow(cnnc ? 7 : 5).getCell(1),"原件专属工序必须保留");
                var output=new ByteArrayOutputStream(); document.write(output); original=output.toByteArray();
            }
        }
        var form=NuclearQualityPlanDocumentWordTest.form(cnnc);
        var revisions=NuclearQualityPlanDocumentWordTest.revisions();
        byte[] word=NuclearQualityPlanDocumentWord.generate(original,cnnc,form,manual,revisions,
                revisions.get(0).signatures().get(NuclearQualityPlanWorkflowSignatures.COUNTERSIGN));
        var converter=new NuclearQualityPlanDocumentConverter();
        assertArrayEquals(word,converter.convert(word,"word"));
        byte[] bytes=converter.convert(word,"pdf");
        evidence((cnnc ? "cnnc" : "cgn")+"-"+(manual ? "manual" : "original"),word,bytes);
        try (var pdf=PDDocument.load(bytes))
        {
            String text=compact(new PDFTextStripper().getText(pdf));
            assertTrue(text.contains("上海电气电站设备有限公司"),text);
            assertTrue(text.contains(cnnc ? "测试升版内容" : "测试修改范围"),text);
            assertTrue(text.contains("工艺流程图"));
            assertEquals(cnnc,text.contains("质量计划目录"),"PDF只保留Word模板原有目录");
            assertTrue(text.contains(cnnc ? "质量计划表格" : "ProcedureDescription"));
            // 中核原模板的签名槽只放电子签名图片，广核另有姓名文字；不凭空给 PDF 增补姓名。
            if (!cnnc) { assertTrue(text.contains("编制甲")); assertTrue(text.contains("校核乙")); }
            assertTrue(text.contains("2026-11-17")); assertTrue(text.contains("2026-11-18"));
            assertTrue(text.contains(manual ? "工序甲" : "原件专属工序必须保留"),text);
            if (cnnc) { assertTrue(text.contains("核安全等级：NC")); assertTrue(text.contains("CN-TEST-001")); }
            else { assertTrue(text.contains("Instruction")); assertTrue(text.contains("ReportPoint")); }
            boolean embedded=false, image=false, landscape=false;
            for (var page : pdf.getPages())
            {
                for (var name : page.getResources().getFontNames()) embedded|=page.getResources().getFont(name).isEmbedded();
                for (var name : page.getResources().getXObjectNames()) image|=page.getResources().getXObject(name) instanceof PDImageXObject;
                landscape|=page.getMediaBox().getWidth()>page.getMediaBox().getHeight();
            }
            assertTrue(embedded); assertTrue(image); assertTrue(landscape);
            // 真实模板沿用自己的页脚，不能再强行叠加独立排版的中文总页数。
            assertFalse(text.contains("第"+pdf.getNumberOfPages()+"/"+pdf.getNumberOfPages()+"页"));
        }
    }

    @Test void longRowsSplitWithoutDroppingTailAndHeadersRepeatOnContinuationPages() throws Exception
    {
        byte[] word;
        try (var document=new XWPFDocument())
        {
            var table=document.createTable(1,2);
            table.getRow(0).getCell(0).setText("重复表头"); table.getRow(0).getCell(1).setText("详细内容");
            table.getRow(0).setRepeatHeader(true);
            var longRow=table.createRow(); longRow.getCell(0).setText("超长行");
            longRow.getCell(1).setText("超长正文完整保留".repeat(1400)+"超长行末尾标记");
            for (int i=0;i<100;i++)
            { var row=table.createRow(); row.getCell(0).setText("工序编号"+i); row.getCell(1).setText("每行说明"+i); }
            var output=new ByteArrayOutputStream(); document.write(output); word=output.toByteArray();
        }
        byte[] bytes=NuclearQualityPlanDocumentPdf.generate(word);
        try (var pdf=PDDocument.load(bytes))
        {
            assertTrue(pdf.getNumberOfPages()>6);
            var stripper=new PDFTextStripper();
            String text=compact(stripper.getText(pdf));
            assertTrue(text.contains("超长行末尾标记"));
            for (int i=0;i<100;i++) assertTrue(text.contains("工序编号"+i));
            for (int i=1;i<=pdf.getNumberOfPages();i++)
            {
                stripper.setStartPage(i); stripper.setEndPage(i);
                assertTrue(compact(stripper.getText(pdf)).contains("重复表头"),"第"+i+"页缺少续表表头");
            }
            // 页脚、续表表头会出现在跨页句子中间，移除这些已单独验证的固定元素再核对正文总量。
            String body=text.replaceAll("第\\d+/\\d+页","").replace("重复表头","").replace("详细内容","");
            assertEquals(1400,(body.length()-body.replace("超长正文完整保留","").length())/"超长正文完整保留".length());
        }
        evidence("long-table",word,bytes);
    }

    @Test void uploadedFlowImageAndUnnumberedSourceParagraphRemainInPdf() throws Exception
    {
        byte[] word;
        try (var document=new XWPFDocument())
        {
            document.createParagraph().createRun().setText("原件中的补充文字不得遗漏");
            document.createParagraph().createRun().setText("工艺流程图");
            BufferedImage image=new BufferedImage(300,900,BufferedImage.TYPE_INT_RGB);
            var graphics=image.createGraphics(); graphics.setColor(Color.BLUE); graphics.fillRect(0,0,300,900); graphics.dispose();
            var bitmap=new ByteArrayOutputStream(); ImageIO.write(image,"png",bitmap);
            document.createParagraph().createRun().addPicture(new ByteArrayInputStream(bitmap.toByteArray()),Document.PICTURE_TYPE_PNG,"流程图.png",Units.toEMU(300),Units.toEMU(900));
            var output=new ByteArrayOutputStream(); document.write(output); word=output.toByteArray();
        }
        byte[] bytes=NuclearQualityPlanDocumentPdf.generate(word);
        try (var pdf=PDDocument.load(bytes))
        {
            assertTrue(compact(new PDFTextStripper().getText(pdf)).contains("原件中的补充文字不得遗漏"));
            assertTrue(pdf.getPages().getCount()>0);
            long images=0;
            for (var page : pdf.getPages()) for (var name : page.getResources().getXObjectNames())
                if (page.getResources().getXObject(name) instanceof PDImageXObject) images++;
            assertEquals(1,images);
        }
        evidence("flow-image",word,bytes);
    }

    @Test void unsupportedGlyphIsReportedRatherThanSilentlyDroppingBusinessText() throws Exception
    {
        byte[] word;
        try (var document=new XWPFDocument())
        {
            document.createParagraph().createRun().setText("不支持的字符"+new String(Character.toChars(0x10FFFF)));
            var output=new ByteArrayOutputStream(); document.write(output); word=output.toByteArray();
        }
        ServiceException error=assertThrows(ServiceException.class,()->NuclearQualityPlanDocumentPdf.generate(word));
        assertTrue(error.getMessage().contains("U+10FFFF"));
    }

    @Test void templateMarginsFontSizeTableWidthAndVerticalMergeArePreserved() throws Exception
    {
        byte[] word;
        try (var document=new XWPFDocument())
        {
            var section=(org.w3c.dom.Element)document.getDocument().getBody().addNewSectPr().getDomNode();
            xml(section,"pgSz","w","12000","h","18000");
            xml(section,"pgMar","left","1800","right","1200","top","1600","bottom","1300");
            var table=document.createTable(2,2);
            table.setWidth(6400);
            var tableXml=(org.w3c.dom.Element)table.getCTTbl().getDomNode();
            var grid=xml(tableXml,"tblGrid"); xml(grid,"gridCol","w","3200"); xml(grid,"gridCol","w","3200");
            for (var row : table.getRows()) row.setHeight(600);
            for (int row=0;row<2;row++)
            {
                var cell=table.getRow(row).getCell(0);
                var props=(org.w3c.dom.Element)(cell.getCTTc().isSetTcPr() ? cell.getCTTc().getTcPr() : cell.getCTTc().addNewTcPr()).getDomNode();
                xml(props,"vMerge","val",row==0 ? "restart" : "continue"); xml(props,"vAlign","val","center");
            }
            var paragraph=table.getRow(0).getCell(0).getParagraphs().get(0);
            paragraph.setAlignment(org.apache.poi.xwpf.usermodel.ParagraphAlignment.CENTER);
            var run=paragraph.createRun(); run.setText("合并单元格"); run.setFontSize(14); run.setBold(true);
            table.getRow(0).getCell(1).setText("右上"); table.getRow(1).getCell(1).setText("右下");
            var output=new ByteArrayOutputStream(); document.write(output); word=output.toByteArray();
        }
        byte[] bytes=NuclearQualityPlanDocumentPdf.generate(word);
        try (var pdf=PDDocument.load(bytes))
        {
            assertEquals(600,pdf.getPage(0).getMediaBox().getWidth(),.01);
            assertEquals(900,pdf.getPage(0).getMediaBox().getHeight(),.01);
            String text=compact(new PDFTextStripper().getText(pdf));
            assertTrue(text.contains("合并单元格")); assertTrue(text.contains("右下"));
            var parser=new org.apache.pdfbox.pdfparser.PDFStreamParser(pdf.getPage(0)); parser.parse();
            List<Object> tokens=parser.getTokens(); boolean mergedEdge=false, exactWidth=false;
            float x=0,y=0;
            for (int i=2;i<tokens.size();i++) if (tokens.get(i) instanceof org.apache.pdfbox.contentstream.operator.Operator operator)
            {
                if (operator.getName().equals("m"))
                { x=((org.apache.pdfbox.cos.COSNumber)tokens.get(i-2)).floatValue(); y=((org.apache.pdfbox.cos.COSNumber)tokens.get(i-1)).floatValue(); }
                if (operator.getName().equals("l"))
                {
                    float endX=((org.apache.pdfbox.cos.COSNumber)tokens.get(i-2)).floatValue();
                    float endY=((org.apache.pdfbox.cos.COSNumber)tokens.get(i-1)).floatValue();
                    mergedEdge|=Math.abs(x-90)<.1 && Math.abs(endX-90)<.1 && Math.abs(Math.abs(y-endY)-60)<.1;
                    exactWidth|=Math.abs(Math.max(x,endX)-410)<.1;
                }
            }
            assertTrue(mergedEdge,"纵向合并单元格必须保持60pt整段边框");
            assertTrue(exactWidth,"表格应从90pt处开始并保持320pt宽度");
            final boolean[] font14={false};
            var stripper=new PDFTextStripper()
            {
                @Override protected void processTextPosition(org.apache.pdfbox.text.TextPosition position)
                { if (position.getUnicode().equals("合")) font14[0]=Math.abs(position.getFontSizeInPt()-14)<.1; super.processTextPosition(position); }
            };
            stripper.getText(pdf); assertTrue(font14[0],"不能把模板14pt字体改为统一9pt");
        }
        evidence("template-geometry",word,bytes);
    }

    @Test @org.junit.jupiter.api.condition.EnabledIfSystemProperty(named="nuclear.document.referenceWord",matches=".+")
    void compareUserSuppliedWordWithoutChangingItsContent() throws Exception
    {
        Path source=Path.of(System.getProperty("nuclear.document.referenceWord")); byte[] word=Files.readAllBytes(source);
        byte[] bytes=NuclearQualityPlanDocumentPdf.generate(word);
        Files.write(source.resolveSibling("after.pdf"),bytes);
        assertArrayEquals(word,Files.readAllBytes(source));
        try (var pdf=PDDocument.load(bytes))
        {
            String text=compact(new PDFTextStripper().getText(pdf));
            assertTrue(text.contains("QA-CN-20261120-195258"));
            assertTrue(text.contains("定子嵌线")); assertTrue(text.contains("工艺流程图"));
            assertTrue(text.contains("2.1依据本次"),"说明页自动编号不能丢失");
            assertTrue(text.contains("☐3号"),"Wingdings机组方框必须保留");
            var index=new PDFTextStripper(); index.setStartPage(2); index.setEndPage(2);
            assertTrue(compact(index.getText(pdf)).contains("工艺流程图"),"目录缓存旧标题时仍需通过书签更新条目");
            assertTrue(compact(index.getText(pdf)).contains("1编制目的"),"更新目录标题时保留既有章节编号");
        }
    }

    @Test void automaticNumberingAndWingdingsCheckboxesAreNotLost() throws Exception
    {
        byte[] word;
        try (var document=new XWPFDocument())
        {
            var numbering=document.createNumbering();
            var definitions=org.openxmlformats.schemas.wordprocessingml.x2006.main.NumberingDocument.Factory.parse("""
                <w:numbering xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">
                <w:abstractNum xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main" w:abstractNumId="0">
                  <w:lvl w:ilvl="0"><w:start w:val="1"/><w:numFmt w:val="decimal"/><w:lvlText w:val="%1"/></w:lvl>
                  <w:lvl w:ilvl="1"><w:start w:val="1"/><w:numFmt w:val="decimal"/><w:lvlText w:val="%1.%2"/></w:lvl>
                </w:abstractNum>
                </w:numbering>
                """);
            var definition=definitions.getNumbering().getAbstractNumArray(0);
            var id=numbering.addNum(numbering.addAbstractNum(new org.apache.poi.xwpf.usermodel.XWPFAbstractNum(definition)));
            for (int i=0;i<3;i++)
            {
                var paragraph=document.createParagraph(); paragraph.setNumID(id);
                paragraph.getCTP().getPPr().getNumPr().addNewIlvl().setVal(java.math.BigInteger.valueOf(i==0 ? 0 : 1));
                paragraph.createRun().setText(i==0 ? "章标题" : "子条款"+i);
            }
            var paragraph=document.createParagraph(); var run=paragraph.createRun();
            xml((org.w3c.dom.Element)run.getCTR().getDomNode(),"sym","font","Wingdings","char","00A3");
            xml((org.w3c.dom.Element)run.getCTR().getDomNode(),"sym","font","Wingdings","char","00FE");
            paragraph.createRun().setText("价格£10");
            var output=new ByteArrayOutputStream(); document.write(output); word=output.toByteArray();
        }
        try (var pdf=PDDocument.load(NuclearQualityPlanDocumentPdf.generate(word)))
        {
            String text=compact(new PDFTextStripper().getText(pdf));
            assertTrue(text.contains("1章标题")); assertTrue(text.contains("1.1子条款1")); assertTrue(text.contains("1.2子条款2"));
            assertTrue(text.contains("☐☑价格£10"));
        }
    }

    private static org.w3c.dom.Element xml(org.w3c.dom.Element parent, String name, String... attributes)
    {
        String namespace="http://schemas.openxmlformats.org/wordprocessingml/2006/main";
        var element=parent.getOwnerDocument().createElementNS(namespace,"w:"+name);
        for (int i=0;i<attributes.length;i+=2) element.setAttributeNS(namespace,"w:"+attributes[i],attributes[i+1]);
        parent.appendChild(element); return element;
    }

    private static String compact(String text) { return text.replaceAll("\\s",""); }

    private static void evidence(String name, byte[] word, byte[] pdf) throws Exception
    {
        String directory=System.getProperty("nuclear.document.outputDir","");
        if (directory.isBlank()) return;
        Path output=Files.createDirectories(Path.of(directory));
        Files.write(output.resolve(name+".docx"),word); Files.write(output.resolve(name+".pdf"),pdf);
    }
}
