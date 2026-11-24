package com.liangyu.web.controller.plan;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.liangyu.common.utils.SecurityUtils;
import com.liangyu.framework.web.service.PermissionService;
import com.liangyu.system.domain.SfWitnessNotice;
import com.liangyu.system.service.ISfWitnessNoticeService;
import com.liangyu.system.service.SfWitnessNoticeGenerationService;
import java.util.Map;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.MediaType;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

/** 厂内、供方生成请求均先走原权限准备，再单独传递展示别名；不调用保存接口。 */
class SfWitnessNoticeDocumentAliasesTest
{
    @ParameterizedTest
    @ValueSource(strings = { "witnessNotice", "supplierWitnessNotice" })
    void aliasesReachGenerationAfterPreparingAuthorizedNotice(String entry) throws Exception
    {
        var controller = new SfWitnessNoticeController();
        var service = mock(ISfWitnessNoticeService.class);
        var generation = mock(SfWitnessNoticeGenerationService.class);
        ReflectionTestUtils.setField(controller, "witnessNoticeService", service);
        ReflectionTestUtils.setField(controller, "witnessNoticeGenerationService", generation);
        ReflectionTestUtils.setField(controller, "permissionService", mock(PermissionService.class));
        var prepared = new SfWitnessNotice();
        prepared.setNoticeId(42L);
        prepared.setJobNo("服务端原工号");
        when(service.prepareDocumentNotice(any(), eq("tester"), eq(7L), anyBoolean())).thenReturn(prepared);
        try (var security = mockStatic(SecurityUtils.class))
        {
            var login = mock(com.liangyu.common.core.domain.model.LoginUser.class);
            when(login.getUsername()).thenReturn("tester");
            security.when(SecurityUtils::getLoginUser).thenReturn(login);
            security.when(SecurityUtils::getUserId).thenReturn(7L);
            security.when(SecurityUtils::getUsername).thenReturn("tester");
            var mvc = MockMvcBuilders.standaloneSetup(controller).build();
            mvc.perform(post("/planManagement/" + entry + "/generate-document?templateType=1")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("""
                            {"noticeId":42,"jobNo":"屏幕原工号","witnessDate":"2026-11-23",
                             "documentAliases":{"notice_entry.serialNo":"导出序号","notice_entry.componentName":"导出部件"}}
                            """))
                .andExpect(status().isOk());
            var incoming = org.mockito.ArgumentCaptor.forClass(SfWitnessNotice.class);
            verify(service).prepareDocumentNotice(incoming.capture(), eq("tester"), eq(7L), anyBoolean());
            assertEquals("屏幕原工号", incoming.getValue().getJobNo());
            verify(generation).generate(same(prepared), eq(1), eq(Map.of(
                    "notice_entry.serialNo", "导出序号", "notice_entry.componentName", "导出部件")), any());
            assertEquals("服务端原工号", prepared.getJobNo());
            verifyNoMoreInteractions(service);
        }
    }
}
