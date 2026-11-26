package com.liangyu.system.service.impl;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONObject;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.system.domain.SfNuclearQualityPlan;
import org.junit.jupiter.api.*;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

class SupplierNuclearPlanImportServiceTest
{
    private final SfNuclearQualityPlanServiceImpl plans = mock(SfNuclearQualityPlanServiceImpl.class);
    private final PlatformTransactionManager manager = mock(PlatformTransactionManager.class);
    private SupplierNuclearPlanImportService service;
    private final MockMultipartFile file = new MockMultipartFile("file", "计划.docx", "application/octet-stream", new byte[] {1, 2});
    private static final String METADATA = "{\"projectName\":\"漳州\",\"planTitle\":\"质量计划\",\"planNo\":\"CN01\",\"revision\":\"B\"}";

    @BeforeEach void setup()
    {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setServletPath("/planManagement/supplierNuclearQualityPlan/import/preview");
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
        when(manager.getTransaction(any())).thenAnswer(call -> new SimpleTransactionStatus());
        when(plans.previewSupplierWord(any())).thenAnswer(call -> JSON.parseObject("{\"templateType\":1,\"total\":1,\"data\":{\"projectName\":\"漳州\",\"partName\":\"冷却器\",\"qualityPlanNo\":\"CN01\"},\"qualityRows\":[{\"no\":\"1\",\"procedure\":\"检查\"}],\"ddpExplanation\":{\"purpose\":\"原文目的\"},\"revisionRows\":[{\"rev\":\"A\"},{\"rev\":\"B\"}]}"));
        service = spy(new SupplierNuclearPlanImportService(plans, manager));
        doReturn("/profile/upload/own/计划.docx").when(service).store(any());
        doNothing().when(service).removeStored(anyString());
        when(plans.insertNuclearQualityPlan(any(), anyString(), anyLong())).thenAnswer(call -> {
            SfNuclearQualityPlan plan = call.getArgument(0); plan.setPlanId(12L); return plan;
        });
    }
    @AfterEach void cleanup() { RequestContextHolder.resetRequestAttributes(); }

    @Test void previewDoesNotWriteAndConfirmationIsIdempotent()
    {
        JSONObject preview = service.preview(file, 1L);
        assertEquals("B", preview.getJSONObject("fields").getString("revision"));
        assertFalse(preview.getJSONObject("fields").containsKey("productType"));
        verify(plans, never()).insertNuclearQualityPlan(any(), anyString(), anyLong());
        String token = preview.getString("previewToken");
        JSONObject result = service.confirm(file, token, METADATA, 1L, "operator");
        assertEquals(12L, result.getLong("planId"));
        assertSame(result, service.confirm(file, token, METADATA, 1L, "operator"));
        verify(plans).insertNuclearQualityPlan(argThat(plan -> plan.getWorkflowInstanceId() == null && plan.getProductType() == null
            && JSON.parseObject(plan.getFormJson()).getJSONArray("qualityRows").size() == 1
            && "原文目的".equals(JSON.parseObject(plan.getFormJson()).getJSONObject("ddpExplanation").getString("purpose"))
            && plan.getAttachmentJson().contains("计划.docx")), eq("operator"), eq(1L));
        assertThrows(ServiceException.class, () -> service.confirm(file, token, METADATA.replace("漳州", "陆丰"), 1L, "operator"));
    }

    @Test void bindsUserFileAndScopeAndRejectsMissingFieldsBeforeUpload()
    {
        String token = service.preview(file, 1L).getString("previewToken");
        assertThrows(ServiceException.class, () -> service.confirm(file, token, METADATA, 2L, "other"));
        MockMultipartFile changed = new MockMultipartFile("file", "计划.docx", "", new byte[] {3});
        assertThrows(ServiceException.class, () -> service.confirm(changed, token, METADATA, 1L, "operator"));
        assertThrows(ServiceException.class, () -> service.confirm(file, token, METADATA.replace("漳州", ""), 1L, "operator"));
        verify(service, never()).store(any());
        RequestContextHolder.resetRequestAttributes();
        assertThrows(ServiceException.class, () -> service.preview(file, 1L));
    }

    @Test void duplicateRollsBackOnlyOwnFileAndNextFileCanSucceed()
    {
        String token = service.preview(file, 1L).getString("previewToken");
        doThrow(new ServiceException("质量计划编号已存在")).when(plans).insertNuclearQualityPlan(any(), anyString(), anyLong());
        assertThrows(ServiceException.class, () -> service.confirm(file, token, METADATA, 1L, "operator"));
        verify(manager).rollback(any());
        verify(service).removeStored("/profile/upload/own/计划.docx");
        assertThrows(ServiceException.class, () -> service.confirm(file, token, METADATA, 1L, "operator"));
        verify(service).store(any());
        doAnswer(call -> { SfNuclearQualityPlan plan = call.getArgument(0); plan.setPlanId(13L); return plan; }).when(plans).insertNuclearQualityPlan(any(), anyString(), anyLong());
        String next = service.preview(file, 1L).getString("previewToken");
        assertEquals(13L, service.confirm(file, next, METADATA, 1L, "operator").getLong("planId"));
        verify(manager).commit(any());
    }

    @Test void uncertainCommitDoesNotDeletePotentiallyReferencedAttachment()
    {
        String token = service.preview(file, 1L).getString("previewToken");
        doThrow(new org.springframework.transaction.TransactionSystemException("commit connection lost")).when(manager).commit(any());
        ServiceException error = assertThrows(ServiceException.class, () -> service.confirm(file, token, METADATA, 1L, "operator"));
        assertTrue(error.getMessage().contains("结果暂未确认"));
        verify(service, never()).removeStored(anyString());
        assertThrows(ServiceException.class, () -> service.confirm(file, token, METADATA, 1L, "operator"));
        verify(plans).insertNuclearQualityPlan(any(), anyString(), anyLong());
    }

    @Test void expiredPreviewAndUnknownFieldsCannotWrite()
    {
        String token = service.preview(file, 1L).getString("previewToken");
        assertThrows(ServiceException.class, () -> service.confirm(file, token, METADATA.replace("\"B\"", "\"B\",\"status\":3"), 1L, "operator"));
        java.util.Map<?, ?> pending = (java.util.Map<?, ?>) org.springframework.test.util.ReflectionTestUtils.getField(service, "pending");
        org.springframework.test.util.ReflectionTestUtils.setField(pending.get(token), "expires", 1L);
        assertThrows(ServiceException.class, () -> service.confirm(file, token, METADATA, 1L, "operator"));
        verify(service, never()).store(any());
    }

    @Test void simultaneousConfirmationOnlyWritesOnce() throws Exception
    {
        String token = service.preview(file, 1L).getString("previewToken");
        var attributes = RequestContextHolder.getRequestAttributes();
        var executor = java.util.concurrent.Executors.newFixedThreadPool(2);
        try
        {
            java.util.concurrent.Callable<JSONObject> action = () -> {
                RequestContextHolder.setRequestAttributes(attributes);
                try { return service.confirm(file, token, METADATA, 1L, "operator"); }
                finally { RequestContextHolder.resetRequestAttributes(); }
            };
            var first = executor.submit(action);
            var second = executor.submit(action);
            assertEquals(first.get(5, java.util.concurrent.TimeUnit.SECONDS), second.get(5, java.util.concurrent.TimeUnit.SECONDS));
            verify(plans).insertNuclearQualityPlan(any(), anyString(), anyLong());
        }
        finally { executor.shutdownNow(); }
    }
}
