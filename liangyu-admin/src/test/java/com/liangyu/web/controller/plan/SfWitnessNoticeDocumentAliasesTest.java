package com.liangyu.web.controller.plan;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;

import com.liangyu.common.utils.SecurityUtils;
import com.liangyu.framework.web.service.PermissionService;
import com.liangyu.system.domain.SfWitnessNotice;
import com.liangyu.system.service.ISfWitnessNoticeService;
import com.liangyu.system.service.SfWitnessNoticeGenerationService;
import com.liangyu.system.service.SfWitnessNoticeExportAliasService;
import com.liangyu.system.enums.WitnessNoticeTemplateType;
import com.liangyu.system.service.WitnessNoticeAliasFields;
import com.liangyu.system.domain.vo.SfWitnessNoticeAliasConfigPatch;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.MediaType;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.security.access.prepost.PreAuthorize;

/** 厂内、供方沿用原权限准备；全局别名由服务端取值，旧临时参数不能覆盖。 */
class SfWitnessNoticeDocumentAliasesTest
{
    @ParameterizedTest
    @ValueSource(strings = { "witnessNotice", "supplierWitnessNotice" })
    void dedicatedSaveOnlyUpdatesGlobalConfigAndPrepareReturnsIt(String entry) throws Exception
    {
        var controller = new SfWitnessNoticeController();
        var notices = mock(ISfWitnessNoticeService.class);
        var generation = mock(SfWitnessNoticeGenerationService.class);
        var aliases = mock(SfWitnessNoticeExportAliasService.class);
        ReflectionTestUtils.setField(controller, "witnessNoticeService", notices);
        ReflectionTestUtils.setField(controller, "witnessNoticeGenerationService", generation);
        ReflectionTestUtils.setField(controller, "witnessNoticeExportAliasService", aliases);
        ReflectionTestUtils.setField(controller, "permissionService", mock(PermissionService.class));
        var config = new SfWitnessNoticeExportAliasService.Config(1, WitnessNoticeAliasFields.fields(WitnessNoticeTemplateType.CGN),
                Map.of("notice_entry.serialNo", "全局序号"), 4);
        when(aliases.save(eq(1), any(), eq(7L))).thenReturn(config);
        when(aliases.configurations()).thenReturn(List.of(config));
        when(notices.prepareDocumentNotice(any(), eq("tester"), eq(7L), anyBoolean())).thenReturn(new SfWitnessNotice());
        when(generation.prepare(any())).thenReturn(new com.alibaba.fastjson2.JSONObject(Map.of("detectedTemplateType", 1)));
        try (var security = mockStatic(SecurityUtils.class))
        {
            var login = mock(com.liangyu.common.core.domain.model.LoginUser.class);
            when(login.getUsername()).thenReturn("tester");
            security.when(SecurityUtils::getLoginUser).thenReturn(login);
            security.when(SecurityUtils::getUserId).thenReturn(7L);
            security.when(SecurityUtils::getUsername).thenReturn("tester");
            var mvc = MockMvcBuilders.standaloneSetup(controller).build();
            String base = "/planManagement/" + entry + "/generate-document";
            mvc.perform(patch(base + "/alias-config/1").contentType(MediaType.APPLICATION_JSON)
                    .content("""
                            {"expectedVersion":3,"set":{"notice_entry.serialNo":"全局序号"},"remove":["notice_entry.witnessDate"]}
                            """))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.version").value(4));
            verifyNoInteractions(notices, generation);
            var input = org.mockito.ArgumentCaptor.forClass(SfWitnessNoticeAliasConfigPatch.class);
            verify(aliases).save(eq(1), input.capture(), eq(7L));
            assertEquals(3, input.getValue().expectedVersion());
            assertEquals(Map.of("notice_entry.serialNo", "全局序号"), input.getValue().set());
            assertEquals(List.of("notice_entry.witnessDate"), input.getValue().remove());
            mvc.perform(post(base + "/prepare").contentType(MediaType.APPLICATION_JSON).content("{\"noticeId\":42}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.aliasConfigurations[0].aliases['notice_entry.serialNo']").value("全局序号"));
            verify(aliases).configurations();
            verifyNoMoreInteractions(aliases);
        }
    }

    @Test
    void allThreeEndpointsUseTheSameExistingPrintPermission() throws Exception
    {
        String printPermission = SfWitnessNoticeController.class.getMethod("prepareGenerateDocument", SfWitnessNotice.class)
                .getAnnotation(PreAuthorize.class).value();
        assertTrue(printPermission.contains("planManagement:witnessNotice:print"));
        assertEquals(printPermission, SfWitnessNoticeController.class.getMethod("saveDocumentAliases", int.class,
                SfWitnessNoticeAliasConfigPatch.class).getAnnotation(PreAuthorize.class).value());
        assertEquals(printPermission, SfWitnessNoticeController.class.getMethod("generateDocument",
                com.liangyu.system.domain.vo.SfWitnessNoticeDocumentRequest.class, Integer.class,
                jakarta.servlet.http.HttpServletResponse.class).getAnnotation(PreAuthorize.class).value());
    }

    @ParameterizedTest
    @ValueSource(strings = { "witnessNotice", "supplierWitnessNotice" })
    void savedAliasesReachGenerationAndClientTemporaryAliasesCannotOverride(String entry) throws Exception
    {
        var controller = new SfWitnessNoticeController();
        var service = mock(ISfWitnessNoticeService.class);
        var generation = mock(SfWitnessNoticeGenerationService.class);
        var aliases = mock(SfWitnessNoticeExportAliasService.class);
        when(aliases.configuration(WitnessNoticeTemplateType.CGN, 3)).thenReturn(
                new SfWitnessNoticeExportAliasService.Config(1, WitnessNoticeAliasFields.fields(WitnessNoticeTemplateType.CGN),
                        Map.of("notice_entry.serialNo", "服务端序号"), 3));
        ReflectionTestUtils.setField(controller, "witnessNoticeExportAliasService", aliases);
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
                             "expectedAliasVersion":3,"documentAliases":{"notice_entry.serialNo":"导出序号","notice_entry.componentName":"导出部件"}}
                            """))
                .andExpect(status().isOk());
            var incoming = org.mockito.ArgumentCaptor.forClass(SfWitnessNotice.class);
            verify(service).prepareDocumentNotice(incoming.capture(), eq("tester"), eq(7L), anyBoolean());
            assertEquals("屏幕原工号", incoming.getValue().getJobNo());
            verify(generation).generate(same(prepared), eq(1), eq(Map.of(
                    "notice_entry.serialNo", "服务端序号")), any());
            assertEquals("服务端原工号", prepared.getJobNo());
            verify(aliases).configuration(WitnessNoticeTemplateType.CGN, 3);
            verifyNoMoreInteractions(aliases);
            verifyNoMoreInteractions(service);
        }
    }
}
