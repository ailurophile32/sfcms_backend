package com.liangyu.framework.aspectj;

import org.aspectj.lang.JoinPoint;
import org.aspectj.lang.annotation.Aspect;
import org.aspectj.lang.annotation.Before;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.common.exception.file.InvalidExtensionException;
import com.liangyu.common.utils.file.FileUploadUtils;
import com.liangyu.common.utils.file.MimeTypeUtils;

/**
 * 标准导入接口文件校验切面。
 *
 * 功能职责：在菜单页 importData 业务解析前统一校验 Excel 文件是否存在、非空且后缀合法。
 * 输入：Controller importData 方法参数中的 MultipartFile。
 * 输出：校验通过继续执行业务导入；校验失败抛出可展示的 ServiceException。
 * 约束：只做文件级入口校验，不解析 Excel 内容、不处理模板和业务行校验。
 */
@Aspect
@Component
public class ImportDataFileValidationAspect
{
    /**
     * Validate the uploaded Excel file before standard menu importData business code runs.
     *
     * @param point controller join point that may contain a MultipartFile argument
     */
    @Before("execution(* com.liangyu.web.controller..*.importData(..))")
    public void validateImportDataFile(JoinPoint point)
    {
        MultipartFile file = null;
        for (Object arg : point.getArgs())
        {
            if (arg instanceof MultipartFile multipartFile)
            {
                file = multipartFile;
                break;
            }
        }
        validateImportFile(file);
    }

    /**
     * 校验标准导入 Excel 文件。
     *
     * @param file 上传文件
     */
    void validateImportFile(MultipartFile file)
    {
        if (file == null || file.isEmpty())
        {
            throw new ServiceException("导入失败：请选择 Excel 文件");
        }
        try
        {
            FileUploadUtils.assertAllowed(file, MimeTypeUtils.EXCEL_EXTENSION);
        }
        catch (InvalidExtensionException e)
        {
            throw new ServiceException("导入失败：仅支持 .xls 或 .xlsx 文件");
        }
    }
}
