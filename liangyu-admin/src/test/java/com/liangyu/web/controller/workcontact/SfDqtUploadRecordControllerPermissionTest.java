package com.liangyu.web.controller.workcontact;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Method;
import org.junit.jupiter.api.Test;
import org.springframework.security.access.prepost.PreAuthorize;
import com.liangyu.system.domain.SfDqtUploadRecord;

/**
 * 电气通上传记录控制器权限契约测试。
 *
 * 功能职责：验证页面上传人仅具备新增权限时仍可进入本人待处理记录的编辑接口。
 * 输入：控制器公开编辑方法。
 * 输出：入口权限表达式包含新增权限。
 * 约束：数据归属和待处理状态仍由服务层校验，不由入口权限替代。
 */
class SfDqtUploadRecordControllerPermissionTest
{
    @Test
    void editEndpointAllowsAddPermissionForOriginalUploader() throws Exception
    {
        Method edit = SfDqtUploadRecordController.class.getMethod("edit", SfDqtUploadRecord.class);
        PreAuthorize preAuthorize = edit.getAnnotation(PreAuthorize.class);

        assertTrue(preAuthorize.value().contains("workContact:dqtUpload:add"));
    }
}
