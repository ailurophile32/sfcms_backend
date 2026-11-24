package com.liangyu.system.service;

import com.liangyu.common.exception.ServiceException;
import com.liangyu.system.utils.NuclearQualityPlanDocumentPdf;
import org.apache.poi.poifs.filesystem.FileMagic;
import org.springframework.stereotype.Service;

/** 完整文档只在 JVM 内生成：Word 原样交付，PDF 独立排版，不启动 Office 或外部进程。 */
@Service
public class NuclearQualityPlanDocumentConverter
{
    /** 两种输出使用同一份完整内容；Word 保留打开时更新目录域设置，PDF 自行分页。 */
    public byte[] convert(byte[] word, String format)
    {
        if (!"word".equals(format) && !"pdf".equals(format)) throw new ServiceException("导出格式仅支持Word或PDF");
        try
        {
            if (word == null || word.length == 0 || FileMagic.valueOf(word) != FileMagic.OOXML)
                throw new ServiceException("完整质量计划内容不是有效Word，请检查模板");
            return "word".equals(format) ? word : NuclearQualityPlanDocumentPdf.generate(word);
        }
        catch (Exception error)
        {
            org.slf4j.LoggerFactory.getLogger(getClass()).error("完整文档生成失败：format={}，engine=Java POI/PDFBox",format,error);
            if (error instanceof ServiceException business) throw business;
            ServiceException wrapped = new ServiceException("完整质量计划PDF生成失败，请检查文档内容或字体资源");
            wrapped.initCause(error); throw wrapped;
        }
    }
}
