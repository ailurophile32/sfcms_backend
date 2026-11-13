package com.liangyu.common.exception;

/** 可向用户展示的导入校验提示，不携带解析器或文件系统的技术异常文本。 */
public class ExcelImportException extends UtilException
{
    private static final long serialVersionUID = 1L;

    public ExcelImportException(String message)
    {
        super(message);
    }

    public ExcelImportException(String message, Throwable cause)
    {
        super(message, cause);
    }
}
