package com.liangyu.framework.web.exception;

import static org.junit.jupiter.api.Assertions.*;
import java.io.IOException;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import com.liangyu.common.exception.ExcelImportException;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.common.utils.ExceptionMessages;

class GlobalExceptionHandlerSecurityTest
{
    @Test void technicalDetailsAreHiddenWhileBusinessValidationRemainsUseful()
    {
        var handler = new GlobalExceptionHandler();
        var request = new MockHttpServletRequest();
        String internal = "jdbc:postgresql://internal/admin password=secret C:/server/private/file SQL SELECT";
        assertEquals(ExceptionMessages.SYSTEM_ERROR,
                handler.handleRuntimeException(new IllegalStateException(internal), request).get("msg"));
        assertEquals(ExceptionMessages.SYSTEM_ERROR,
                handler.handleException(new IOException(internal), request).get("msg"));
        assertEquals("没有权限访问用户数据", handler.handleServiceException(
                new ServiceException("没有权限访问用户数据", 403), request).get("msg"));
        assertEquals("第3行：部门不存在", handler.handleExcelImportException(
                new ExcelImportException("第3行：部门不存在")).get("msg"));
    }
}
