package com.liangyu.system.service;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.system.utils.NuclearQualityPlanDocumentPdf;
import com.liangyu.system.utils.NuclearQualityPlanDocumentWordTest;
import org.junit.jupiter.api.Test;

/** 原 Office 进程诊断测试改为无 Office 生成契约：Word 直出、PDF 独立生成、失败不返回半个文件。 */
class NuclearQualityPlanDocumentConverterTest
{
    private final NuclearQualityPlanDocumentConverter converter = new NuclearQualityPlanDocumentConverter();

    @Test void wordReturnsUnchangedBytesWithoutPdfRendererOrExternalProcess() throws Exception
    {
        byte[] source=NuclearQualityPlanDocumentWordTest.template(true);
        try (var processes=mockConstruction(ProcessBuilder.class); var renderer=mockStatic(NuclearQualityPlanDocumentPdf.class))
        {
            assertArrayEquals(source,converter.convert(source,"word"));
            renderer.verifyNoInteractions(); assertTrue(processes.constructed().isEmpty());
        }
    }

    @Test void rejectsUnsupportedFormatAndInvalidInput()
    {
        assertThrows(ServiceException.class,()->converter.convert(new byte[]{1},"excel"));
        for (String format : new String[]{"word","pdf"})
        {
            assertThrows(ServiceException.class,()->converter.convert(null,format));
            assertThrows(ServiceException.class,()->converter.convert(new byte[]{1,2,3},format));
        }
    }

    @Test void pdfFailurePreservesCauseAndWordStillDownloads() throws Exception
    {
        byte[] source=NuclearQualityPlanDocumentWordTest.template(false);
        var failure=new java.io.IOException("font resource unavailable");
        try (var renderer=mockStatic(NuclearQualityPlanDocumentPdf.class))
        {
            renderer.when(()->NuclearQualityPlanDocumentPdf.generate(source)).thenThrow(failure);
            ServiceException error=assertThrows(ServiceException.class,()->converter.convert(source,"pdf"));
            assertSame(failure,error.getCause()); assertTrue(error.getMessage().contains("PDF生成失败"));
            assertArrayEquals(source,converter.convert(source,"word"));
        }
    }
}
