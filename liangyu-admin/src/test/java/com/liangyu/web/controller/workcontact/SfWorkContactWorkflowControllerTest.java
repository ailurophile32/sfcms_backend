package com.liangyu.web.controller.workcontact;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import com.liangyu.common.utils.SecurityUtils;
import com.liangyu.framework.web.service.PermissionService;
import com.liangyu.system.domain.SysWorkflowInstance;
import com.liangyu.system.domain.vo.WorkContactDeptHeadPreview;
import com.liangyu.system.service.ISfWorkContactService;

/** 验证发起选人的逗号参数绑定，以及预览不再消费事业部分派参数。 */
class SfWorkContactWorkflowControllerTest
{
    @Test
    void bindsSelectedUsersAndKeepsDraftPreviewReadOnlyContract() throws Exception
    {
        var service = mock(ISfWorkContactService.class);
        var permissions = mock(PermissionService.class);
        var controller = new SfWorkContactController();
        ReflectionTestUtils.setField(controller, "workContactService", service);
        ReflectionTestUtils.setField(controller, "permissionService", permissions);
        when(permissions.hasAnyPermi("workContact:internalContact:add,workContact:internalContact:edit")).thenReturn(true);
        when(service.startWorkflow(8L, 3, "tester", 10L, true, false, List.of(20L, 30L)))
                .thenReturn(new SysWorkflowInstance());
        var login = mock(com.liangyu.common.core.domain.model.LoginUser.class);
        when(login.getUsername()).thenReturn("tester");
        when(service.startWorkflow(8L, 3, "tester", 10L, true, false, null))
                .thenReturn(new SysWorkflowInstance());
        var mvc = MockMvcBuilders.standaloneSetup(controller).build();
        try (var security = mockStatic(SecurityUtils.class))
        {
            security.when(SecurityUtils::getUserId).thenReturn(10L);
            security.when(SecurityUtils::getLoginUser).thenReturn(login);
            mvc.perform(post("/workContact/internalContact/8/start").param("expectedRevision", "3")
                    .param("additionalTargetAssigneeIds", "20,30")).andExpect(status().isOk());
            verify(service).startWorkflow(8L, 3, "tester", 10L, true, false, List.of(20L, 30L));
            mvc.perform(post("/workContact/internalContact/8/start").param("expectedRevision", "3"))
                    .andExpect(status().isOk());
            verify(service).startWorkflow(8L, 3, "tester", 10L, true, false, null);
            mvc.perform(get("/workContact/internalContact/8/submitPreview")
                    .param("involvedDeptIds", "12,34")).andExpect(status().isOk());
            verify(service).previewWorkContactSubmit(8L, "tester", 10L, true, false);
            when(service.previewDeptHeadNotification(201L)).thenReturn(new WorkContactDeptHeadPreview());
            mvc.perform(get("/workContact/internalContact/deptHeadPreview")
                    .param("deptId", "201")).andExpect(status().isOk());
            verify(service).previewDeptHeadNotification(201L);
        }
    }
}
