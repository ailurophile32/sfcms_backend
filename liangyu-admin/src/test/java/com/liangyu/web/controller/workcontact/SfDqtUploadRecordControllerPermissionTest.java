package com.liangyu.web.controller.workcontact;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Method;
import org.junit.jupiter.api.Test;
import org.springframework.security.access.prepost.PreAuthorize;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.system.domain.SfDqtUploadRecord;
import com.liangyu.system.domain.SfWorkContact;
import com.liangyu.system.domain.vo.SfDqtUploadIgnoreRequest;
import com.liangyu.system.domain.vo.SfDqtUploadLinkRequest;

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

    @Test
    void createDraftEndpointOnlyRequiresDqtHandlePermission() throws Exception
    {
        Method create = SfDqtUploadRecordController.class.getMethod(
                "createInternalDraft", Long.class, Integer.class, SfWorkContact.class);
        PreAuthorize preAuthorize = create.getAnnotation(PreAuthorize.class);

        assertTrue(preAuthorize.value().contains("workContact:dqtUpload:handle"));
        assertTrue(!preAuthorize.value().contains("workContact:internalContact:add"));
    }

    @Test
    void draftMetadataAndProjectOptionsAllowDqtHandler() throws Exception
    {
        Method meta = SfWorkContactController.class.getMethod("meta");
        Method options = SfWorkContactController.class.getMethod("internalProjectOptions", String.class,
                String.class, Integer.class, Integer.class, String.class, Integer.class);

        assertTrue(meta.getAnnotation(PreAuthorize.class).value().contains("workContact:dqtUpload:handle"));
        assertTrue(options.getAnnotation(PreAuthorize.class).value().contains("workContact:dqtUpload:handle"));
    }

    @Test
    void linkAndIgnoreEndpointsRequireDqtHandlePermission() throws Exception
    {
        Method candidates = SfDqtUploadRecordController.class.getMethod(
                "contactCandidates", Integer.class, String.class, String.class, Integer.class, Integer.class,
                String.class);
        Method link = SfDqtUploadRecordController.class.getMethod(
                "linkExisting", Long.class, Integer.class, SfDqtUploadLinkRequest.class);
        Method ignore = SfDqtUploadRecordController.class.getMethod(
                "ignore", Long.class, Integer.class, SfDqtUploadIgnoreRequest.class);

        assertTrue(candidates.getAnnotation(PreAuthorize.class).value()
                .contains("workContact:dqtUpload:handle"));
        assertTrue(link.getAnnotation(PreAuthorize.class).value()
                .contains("workContact:dqtUpload:handle"));
        assertTrue(ignore.getAnnotation(PreAuthorize.class).value()
                .contains("workContact:dqtUpload:handle"));
    }

    @Test
    void rejectsSupplierScopeForCandidateAndExistingLinkRequests()
    {
        SfDqtUploadRecordController controller = new SfDqtUploadRecordController();
        ServiceException candidateError = assertThrows(ServiceException.class,
                () -> controller.contactCandidates(0, "J-001", null, null, null, null));
        assertEquals("当前仅支持厂内联系单范围", candidateError.getMessage());

        SfDqtUploadLinkRequest request = new SfDqtUploadLinkRequest();
        request.setContactScope(0);
        ServiceException linkError = assertThrows(ServiceException.class,
                () -> controller.linkExisting(10L, 2, request));
        assertEquals("当前仅支持厂内联系单范围", linkError.getMessage());
    }
}
