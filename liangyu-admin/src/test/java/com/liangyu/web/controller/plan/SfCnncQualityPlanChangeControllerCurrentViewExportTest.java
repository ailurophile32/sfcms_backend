package com.liangyu.web.controller.plan;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.liangyu.common.constant.HttpStatus;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.system.domain.vo.SfCnncQualityPlanChangeCurrentViewExportRequest;
import com.liangyu.system.service.ISfCnncQualityPlanChangeService;
import jakarta.servlet.http.HttpServletResponse;
import java.lang.reflect.Field;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

/**
 * 中核质量计划变更单当前视图导出 Controller 契约测试。
 *
 * 功能职责：锁定原 /export 路径的严格 JSON 请求、空请求和整次失败错误响应。
 * 输入：当前视图导出 JSON。
 * 输出：文件响应委托或明确 HTTP 错误。
 * 约束：继续复用 planManagement:cnncQualityPlanChange:export，不增加过渡接口或权限。
 */
class SfCnncQualityPlanChangeControllerCurrentViewExportTest
{
    private MockMvc mockMvc;

    private ISfCnncQualityPlanChangeService service;

    @BeforeEach
    void setUp() throws Exception
    {
        SfCnncQualityPlanChangeController controller = new SfCnncQualityPlanChangeController();
        service = mock(ISfCnncQualityPlanChangeService.class);
        Field field = SfCnncQualityPlanChangeController.class.getDeclaredField("changeService");
        field.setAccessible(true);
        field.set(controller, service);
        mockMvc = MockMvcBuilders.standaloneSetup(controller).build();
    }

    @Test
    void strictJsonRequestDelegatesToCurrentViewService() throws Exception
    {
        mockMvc.perform(post("/planManagement/cnncQualityPlanChange/export")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"scope":"ALL","status":2,"view":{"tableName":"plan-cnnc-quality-plan-change","columns":[{"columnKey":"changeNo","width":260}]}}
                    """))
            .andExpect(status().isOk());

        verify(service).exportCurrentView(any(HttpServletResponse.class),
            any(SfCnncQualityPlanChangeCurrentViewExportRequest.class));
    }

    @Test
    void unknownFieldAndEmptyBodyReturnBadRequest() throws Exception
    {
        mockMvc.perform(post("/planManagement/cnncQualityPlanChange/export")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"scope":"ALL","unexpected":true,"view":{"tableName":"plan-cnnc-quality-plan-change","columns":[{"columnKey":"changeNo","width":260}]}}
                    """))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.msg").value("存在不支持的请求字段：unexpected"));

        mockMvc.perform(post("/planManagement/cnncQualityPlanChange/export")
                .contentType(MediaType.APPLICATION_JSON))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.msg").value("导出参数不能为空"));

        verify(service, never()).exportCurrentView(any(HttpServletResponse.class),
            any(SfCnncQualityPlanChangeCurrentViewExportRequest.class));
    }

    @Test
    void missingSignatureReturnsBusinessMessageInsteadOfServerError() throws Exception
    {
        String message = "CNNC-009：核电T3缺少个人签名，请补充个人签名后重试";
        doThrow(new ServiceException(message, HttpStatus.BAD_REQUEST))
            .when(service).exportCurrentView(any(HttpServletResponse.class),
                any(SfCnncQualityPlanChangeCurrentViewExportRequest.class));

        mockMvc.perform(post("/planManagement/cnncQualityPlanChange/export")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"scope":"SELECTED","changeIds":[9],"view":{"tableName":"plan-cnnc-quality-plan-change","columns":[{"columnKey":"changeNo"}]}}
                    """))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.code").value(HttpStatus.BAD_REQUEST))
            .andExpect(jsonPath("$.msg").value(message));
    }

    @Test
    void serviceFailureResetsPartialFileAndReturnsWholeExportError() throws Exception
    {
        doThrow(new ServiceException("中核质量计划变更单ID 9 不存在或不可导出", HttpStatus.BAD_REQUEST))
            .when(service).exportCurrentView(any(HttpServletResponse.class),
                any(SfCnncQualityPlanChangeCurrentViewExportRequest.class));

        mockMvc.perform(post("/planManagement/cnncQualityPlanChange/export")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"scope":"SELECTED","changeIds":[9],"view":{"tableName":"plan-cnnc-quality-plan-change","columns":[{"columnKey":"changeNo","width":260}]}}
                    """))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.msg").value("中核质量计划变更单ID 9 不存在或不可导出"));
    }
}
