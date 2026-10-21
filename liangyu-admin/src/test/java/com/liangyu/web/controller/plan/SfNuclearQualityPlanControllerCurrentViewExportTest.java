package com.liangyu.web.controller.plan;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import jakarta.servlet.http.HttpServletResponse;
import java.lang.reflect.Field;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import com.liangyu.common.constant.HttpStatus;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.common.utils.SecurityUtils;
import com.liangyu.system.domain.SfNuclearQualityPlan;
import com.liangyu.system.domain.vo.SfNuclearQualityPlanCurrentViewExportRequest;
import com.liangyu.system.service.ISfNuclearQualityPlanService;

/**
 * 核电质量计划当前视图导出 Controller 契约测试。
 *
 * 功能职责：锁定原 /export 路径的严格 JSON 请求、空请求和整次失败错误响应。
 * 输入：当前视图导出 JSON。
 * 输出：文件响应委托或明确 HTTP 错误。
 * 约束：继续复用 planManagement:nuclearQualityPlan:export，不修改三个导入接口。
 */
class SfNuclearQualityPlanControllerCurrentViewExportTest
{
    private MockMvc mockMvc;

    private ISfNuclearQualityPlanService service;

    @BeforeEach
    void setUp() throws Exception
    {
        SfNuclearQualityPlanController controller = new SfNuclearQualityPlanController()
        {
            @Override
            public String getUsername()
            {
                return "tester";
            }
        };
        service = mock(ISfNuclearQualityPlanService.class);
        Field field = SfNuclearQualityPlanController.class.getDeclaredField("planService");
        field.setAccessible(true);
        field.set(controller, service);
        mockMvc = MockMvcBuilders.standaloneSetup(controller).build();
    }

    @Test
    void strictJsonRequestDelegatesToCurrentViewService() throws Exception
    {
        mockMvc.perform(post("/planManagement/nuclearQualityPlan/export")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"scope":"ALL","planTitle":"主泵质量计划","view":{"tableName":"plan-nuclear-quality-plan","columns":[{"columnKey":"planTitle","width":260}]}}
                    """))
            .andExpect(status().isOk());

        verify(service).exportCurrentView(any(HttpServletResponse.class),
            any(SfNuclearQualityPlanCurrentViewExportRequest.class), any());
    }

    @Test
    void unknownFieldAndEmptyBodyReturnBadRequest() throws Exception
    {
        mockMvc.perform(post("/planManagement/nuclearQualityPlan/export")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"scope":"ALL","unexpected":true,"view":{"tableName":"plan-nuclear-quality-plan","columns":[{"columnKey":"planTitle","width":260}]}}
                    """))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.msg").value("存在不支持的请求字段：unexpected"));

        mockMvc.perform(post("/planManagement/nuclearQualityPlan/export")
                .contentType(MediaType.APPLICATION_JSON))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.msg").value("导出参数不能为空"));

        verify(service, never()).exportCurrentView(any(HttpServletResponse.class),
            any(SfNuclearQualityPlanCurrentViewExportRequest.class), any());
    }

    @Test
    void serviceFailureResetsPartialFileAndReturnsWholeExportError() throws Exception
    {
        doThrow(new ServiceException("核电质量计划ID 9 不存在或不可导出", HttpStatus.BAD_REQUEST))
            .when(service).exportCurrentView(any(HttpServletResponse.class),
                any(SfNuclearQualityPlanCurrentViewExportRequest.class), any());

        mockMvc.perform(post("/planManagement/nuclearQualityPlan/export")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"scope":"SELECTED","planIds":[9],"view":{"tableName":"plan-nuclear-quality-plan","columns":[{"columnKey":"planTitle","width":260}]}}
                    """))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.msg").value("核电质量计划ID 9 不存在或不可导出"));
    }

    @Test
    void missingProductTypeDraftPassesHttpBeanValidationForAddAndEdit() throws Exception
    {
        var controller = new SfNuclearQualityPlanController();
        org.springframework.test.util.ReflectionTestUtils.setField(controller, "planService", service);
        var permissions = mock(com.liangyu.framework.web.service.PermissionService.class);
        org.mockito.Mockito.when(permissions.hasPermi("planManagement:nuclearQualityPlan:edit")).thenReturn(true);
        org.springframework.test.util.ReflectionTestUtils.setField(controller, "permissionService", permissions);
        MockMvc draftMvc = MockMvcBuilders.standaloneSetup(controller).build();
        org.mockito.Mockito.when(service.updateNuclearQualityPlan(any(), any(), any())).thenReturn(1);
        try (var security = org.mockito.Mockito.mockStatic(SecurityUtils.class))
        {
            var login = mock(com.liangyu.common.core.domain.model.LoginUser.class);
            org.mockito.Mockito.when(login.getUsername()).thenReturn("tester");
            security.when(SecurityUtils::getLoginUser).thenReturn(login);
            security.when(SecurityUtils::getUserId).thenReturn(1L);
            draftMvc.perform(post("/planManagement/nuclearQualityPlan")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"templateType\":0,\"planTitle\":\"仅填标题\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200));
            draftMvc.perform(put("/planManagement/nuclearQualityPlan")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"planId\":7,\"templateType\":1,\"formJson\":\"{\\\"qualityRows\\\":[{\\\"procedure\\\":\\\"半填\\\"}]}\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200));
        }
        verify(service).insertNuclearQualityPlan(any(SfNuclearQualityPlan.class),
                org.mockito.ArgumentMatchers.eq("tester"), org.mockito.ArgumentMatchers.eq(1L));
        verify(service).updateNuclearQualityPlan(any(SfNuclearQualityPlan.class),
                org.mockito.ArgumentMatchers.eq("tester"), org.mockito.ArgumentMatchers.eq(1L));
    }

    @Test
    void overlongProductTypeStillFailsHttpBeanValidation() throws Exception
    {
        mockMvc.perform(post("/planManagement/nuclearQualityPlan")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"planTitle\":\"标题\",\"productType\":\"" + "长".repeat(101) + "\"}"))
            .andExpect(status().isBadRequest());
        verify(service, never()).insertNuclearQualityPlan(any(), any(), any());
        mockMvc.perform(put("/planManagement/nuclearQualityPlan")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"planId\":7,\"productType\":\"" + "长".repeat(101) + "\"}"))
            .andExpect(status().isBadRequest());
        verify(service, never()).updateNuclearQualityPlan(any(), any(), any());
    }

    @Test
    void invalidFilledProductTypeIsRejectedByRealServiceAfterHttpBinding() throws Exception
    {
        var actual = new com.liangyu.system.service.impl.SfNuclearQualityPlanServiceImpl();
        var templates = mock(com.liangyu.system.mapper.SfWitnessPointTemplateMapper.class);
        var plans = mock(com.liangyu.system.mapper.SfNuclearQualityPlanMapper.class);
        org.springframework.test.util.ReflectionTestUtils.setField(actual, "witnessPointTemplateMapper", templates);
        org.springframework.test.util.ReflectionTestUtils.setField(actual, "planMapper", plans);
        var controller = new SfNuclearQualityPlanController();
        org.springframework.test.util.ReflectionTestUtils.setField(controller, "planService", actual);
        MockMvc draftMvc = MockMvcBuilders.standaloneSetup(controller).build();
        try (var security = org.mockito.Mockito.mockStatic(SecurityUtils.class))
        {
            var login = mock(com.liangyu.common.core.domain.model.LoginUser.class);
            org.mockito.Mockito.when(login.getUsername()).thenReturn("tester");
            security.when(SecurityUtils::getLoginUser).thenReturn(login);
            security.when(SecurityUtils::getUserId).thenReturn(1L);
            // 此独立边界测试不加载全局异常处理器，直接核对 HTTP 绑定后的真实服务异常及零写入。
            var failure = org.junit.jupiter.api.Assertions.assertThrows(jakarta.servlet.ServletException.class,
                    () -> draftMvc.perform(post("/planManagement/nuclearQualityPlan")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"planTitle\":\"仅填标题\",\"productType\":\"无效产品\"}")));
            org.junit.jupiter.api.Assertions.assertInstanceOf(ServiceException.class, failure.getCause());
            org.junit.jupiter.api.Assertions.assertEquals("产品类型[无效产品]在当前有效见证点模板中不存在",
                    failure.getCause().getMessage());
        }
        verify(plans, never()).insertNuclearQualityPlan(any());
    }
}
