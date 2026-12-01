package com.liangyu.system.utils;

import static org.junit.jupiter.api.Assertions.*;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.List;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.apache.pdfbox.text.TextPosition;
import org.apache.poi.xwpf.usermodel.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** 页码的位置、字体及分节选择必须随 Word 页脚，不能统一居中或复用正文的字体。 */
class NuclearQualityPlanDocumentFooterTest
{
    @ParameterizedTest @ValueSource(booleans={true,false})
    void cgnManualAndImportedDocumentsUseRightAlignedSansFooters(boolean manual) throws Exception
    {
        byte[] original=NuclearQualityPlanDocumentWordTest.template(false);
        // 模拟仍带制表符定位的旧导入模板；生成副本应与新版系统模板保持一致。
        try (var document=new XWPFDocument(new ByteArrayInputStream(original)))
        {
            for (var footer : document.getFooterList()) for (var paragraph : footer.getParagraphs())
            {
                paragraph.setAlignment(ParagraphAlignment.LEFT);
                paragraph.insertNewRun(0).addTab();
            }
            original=bytes(document);
        }
        byte[] unchanged=original.clone();
        var revisions=NuclearQualityPlanDocumentWordTest.revisions();
        byte[] word=NuclearQualityPlanDocumentWord.generate(original,false,NuclearQualityPlanDocumentWordTest.form(false),
                manual,revisions,revisions.get(0).signatures().get(NuclearQualityPlanWorkflowSignatures.COUNTERSIGN));
        assertArrayEquals(unchanged,original);
        try (var document=new XWPFDocument(new ByteArrayInputStream(word)))
        {
            for (var footer : document.getFooterList()) for (var paragraph : footer.getParagraphs())
            {
                assertEquals(ParagraphAlignment.RIGHT,paragraph.getAlignment());
                assertFalse(paragraph.getText().contains("\t"));
            }
        }
        try (var pdf=PDDocument.load(NuclearQualityPlanDocumentPdf.generate(word)))
        {
            var footers=footers(pdf);
            assertEquals(pdf.getNumberOfPages(),footers.size());
            assertTrue(pdf.getPages().getCount()>1);
            boolean landscape=false;
            for (var footer : footers)
            {
                var box=pdf.getPage(footer.page-1).getMediaBox();
                assertEquals("Page "+footer.page+" of "+pdf.getNumberOfPages(),footer.text);
                assertEquals(12,footer.first().getFontSizeInPt(),.01);
                assertTrue(footer.first().getFont().getName().contains("SFJZDocumentSans"));
                assertTrue(footer.right()>box.getWidth()*.8,"不能把页码画在页面中央");
                if (footer.page==1) assertEquals(box.getWidth()-36,footer.right(),.2);
                if (box.getWidth()>box.getHeight())
                {
                    landscape=true;
                    assertEquals(box.getWidth()-42.55,footer.right(),.2);
                }
            }
            assertTrue(landscape);
        }
    }

    @Test void firstFooterAndDefaultFooterUseTheirOwnStyleAndSectionGeometry() throws Exception
    {
        byte[] word;
        try (var document=new XWPFDocument())
        {
            var section=document.getDocument().getBody().addNewSectPr();
            var margins=section.addNewPgMar();
            margins.setLeft(java.math.BigInteger.valueOf(1800)); margins.setRight(java.math.BigInteger.valueOf(900));
            margins.setTop(java.math.BigInteger.valueOf(1200)); margins.setBottom(java.math.BigInteger.valueOf(1200));
            margins.setFooter(java.math.BigInteger.valueOf(800));
            section.addNewTitlePg();
            var first=document.createFooter(org.apache.poi.wp.usermodel.HeaderFooterType.FIRST);
            var firstParagraph=first.createParagraph();
            firstParagraph.setAlignment(ParagraphAlignment.RIGHT);
            firstParagraph.setSpacingAfter(120);
            var firstRun=firstParagraph.createRun(); firstRun.setFontFamily("Arial"); firstRun.setFontSize(14);
            firstRun.setText("Page "); firstParagraph.getCTP().addNewFldSimple().setInstr(" PAGE ");
            var regular=document.createFooter(org.apache.poi.wp.usermodel.HeaderFooterType.DEFAULT);
            var regularParagraph=regular.createParagraph();
            regularParagraph.setAlignment(ParagraphAlignment.LEFT);
            regularParagraph.setIndentationLeft(200);
            var regularRun=regularParagraph.createRun(); regularRun.setFontFamily("Times New Roman"); regularRun.setFontSize(10);
            regularRun.setText("Page "); regularParagraph.getCTP().addNewFldSimple().setInstr(" PAGE ");
            document.createParagraph().createRun().setText("首页正文");
            var next=document.createParagraph(); next.setPageBreak(true); next.createRun().setText("第二页正文");
            word=bytes(document);
        }
        try (var pdf=PDDocument.load(NuclearQualityPlanDocumentPdf.generate(word)))
        {
            var footers=footers(pdf); assertEquals(2,footers.size());
            var first=footers.get(0); var regular=footers.get(1);
            assertEquals(pdf.getPage(0).getMediaBox().getWidth()-45,first.right(),.2);
            assertEquals(14,first.first().getFontSizeInPt(),.01);
            assertTrue(first.first().getFont().getName().contains("SFJZDocumentSans"));
            assertEquals(100,regular.first().getXDirAdj(),.2);
            assertEquals(10,regular.first().getFontSizeInPt(),.01);
            assertTrue(regular.first().getFont().getName().contains("Tinos"));
            float firstBaseline=pdf.getPage(0).getMediaBox().getHeight()-first.first().getYDirAdj();
            float regularBaseline=pdf.getPage(1).getMediaBox().getHeight()-regular.first().getYDirAdj();
            assertEquals(46-first.first().getFont().getFontDescriptor().getDescent()*.014f,firstBaseline,.2);
            assertEquals(40-regular.first().getFont().getFontDescriptor().getDescent()*.010f,regularBaseline,.2);
        }
    }

    private static byte[] bytes(XWPFDocument document) throws Exception
    {
        var output=new ByteArrayOutputStream(); document.write(output); return output.toByteArray();
    }

    private record Footer(int page,String text,List<TextPosition> positions)
    {
        TextPosition first() { return positions.get(0); }
        float right() { var last=positions.get(positions.size()-1); return last.getXDirAdj()+last.getWidthDirAdj(); }
    }

    private static List<Footer> footers(PDDocument pdf) throws Exception
    {
        var result=new ArrayList<Footer>();
        var stripper=new PDFTextStripper()
        {
            @Override protected void writeString(String text,List<TextPosition> positions)
            {
                if (text.strip().matches("Page \\d+ of \\d+")) result.add(new Footer(getCurrentPageNo(),text.strip(),List.copyOf(positions)));
            }
        };
        stripper.setSortByPosition(true); stripper.getText(pdf); return result;
    }
}
