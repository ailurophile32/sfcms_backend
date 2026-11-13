package com.liangyu.common.utils;

import java.util.stream.Collectors;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.ConstraintViolationException;
import com.liangyu.common.exception.ExcelImportException;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.common.exception.file.FileNameLengthLimitExceededException;
import com.liangyu.common.exception.file.FileSizeLimitExceededException;
import com.liangyu.common.exception.file.InvalidExtensionException;

/** 只允许明确的业务校验消息进入响应或导入错误工作簿。 */
public final class ExceptionMessages
{
    public static final String SYSTEM_ERROR = "系统处理异常，请联系管理员";
    public static final String IMPORT_ERROR = "导入文件处理失败，请检查文件格式或联系管理员";

    private ExceptionMessages() { }

    public static String importMessage(Throwable exception)
    {
        if (exception instanceof ConstraintViolationException validation)
            return validation.getConstraintViolations().stream().map(ConstraintViolation::getMessage)
                    .distinct().sorted().collect(Collectors.joining("；"));
        return exception instanceof ServiceException || exception instanceof ExcelImportException
                ? exception.getMessage() : IMPORT_ERROR;
    }

    public static String uploadMessage(Throwable exception)
    {
        // 上传工具会包装 IOException，只穿透已知校验类型，不能展示任意 cause 的消息。
        Throwable cause = exception;
        for (int i = 0; cause != null && i < 8; i++, cause = cause.getCause())
        {
            if (cause instanceof ServiceException || cause instanceof FileNameLengthLimitExceededException
                    || cause instanceof FileSizeLimitExceededException || cause instanceof InvalidExtensionException)
                return cause.getMessage();
        }
        return "文件上传失败，请检查文件或联系管理员";
    }
}
