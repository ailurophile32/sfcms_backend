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
import com.liangyu.system.domain.vo.SfWitnessNoticeCurrentViewExportRequest;
import com.liangyu.system.service.ISfWitnessNoticeService;
import jakarta.servlet.http.HttpServletResponse;
import java.lang.reflect.Field;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

/**
 * 见证通知管理当前视图导出 Controller 契约测试。
 *
 * 功能职责：锁定原 /export 路径的严格 JSON 请求、空请求和整次失败错误响应。
 * 输入：当前视图导出 JSON。
 * 输出：文件响应委托或明确 HTTP 错误。
 * 约束：继续复用 planManagement:witnessNotice:export，不新增过渡接口或权限。
 */
class SfWitnessNoticeControllerCurrentViewExportTest
{
    private MockMvc mockMvc;

    private ISfWitnessNoticeService service;

    @BeforeEach
    void setUp() throws Exception
    {
        SfWitnessNoticeController controller = new SfWitnessNoticeController();
        service = mock(ISfWitnessNoticeService.class);
        Field field = SfWitnessNoticeController.class.getDeclaredField("witnessNoticeService");
        field.setAccessible(true);
        field.set(controller, service);
        mockMvc = MockMvcBuilders.standaloneSetup(controller).build();
    }

    @Test
    void strictJsonRequestDelegatesToCurrentViewService() throws Exception
    {
        mockMvc.perform(post("/planManagement/witnessNotice/export")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"scope":"ALL","status":1,"productType":1,"view":{"tableName":"plan-witness-notice","columns":[{"columnKey":"noticeNo","width":190}]}}
                    """))
            .andExpect(status().isOk());

        var captured = org.mockito.ArgumentCaptor.forClass(SfWitnessNoticeCurrentViewExportRequest.class);
        verify(service).exportCurrentView(any(HttpServletResponse.class), captured.capture());
        org.junit.jupiter.api.Assertions.assertEquals(1, captured.getValue().getProductType());
    }

    @Test
    void unknownFieldAndEmptyBodyReturnBadRequest() throws Exception
    {
        mockMvc.perform(post("/planManagement/witnessNotice/export")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"scope":"ALL","unexpected":true,"view":{"tableName":"plan-witness-notice","columns":[{"columnKey":"noticeNo","width":190}]}}
                    """))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.msg").value("存在不支持的请求字段：unexpected"));

        mockMvc.perform(post("/planManagement/witnessNotice/export")
                .contentType(MediaType.APPLICATION_JSON))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.msg").value("导出参数不能为空"));

        verify(service, never()).exportCurrentView(any(HttpServletResponse.class),
            any(SfWitnessNoticeCurrentViewExportRequest.class));
    }

    @Test
    void serviceFailureResetsPartialFileAndReturnsWholeExportError() throws Exception
    {
        doThrow(new ServiceException("见证通知ID 9 不存在或不可导出", HttpStatus.BAD_REQUEST))
            .when(service).exportCurrentView(any(HttpServletResponse.class),
                any(SfWitnessNoticeCurrentViewExportRequest.class));

        mockMvc.perform(post("/planManagement/witnessNotice/export")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"scope":"SELECTED","noticeIds":[9],"view":{"tableName":"plan-witness-notice","columns":[{"columnKey":"noticeNo","width":190}]}}
                    """))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.msg").value("见证通知ID 9 不存在或不可导出"));
    }
}
