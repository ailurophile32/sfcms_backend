package com.liangyu.web.controller.knowledge;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.github.pagehelper.PageHelper;
import com.liangyu.system.domain.vo.SfDocumentArchiveCandidatePlan;
import com.liangyu.system.service.ISfDocumentArchiveService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/** 验证候选工号接口在关闭 PageHelper 自动计数后仍返回实际总数。 */
class SfDocumentArchiveControllerCandidateTest
{
    @AfterEach
    void tearDown()
    {
        PageHelper.clearPage();
        RequestContextHolder.resetRequestAttributes();
    }

    @Test
    void keepsManualTotalWhenPageHelperResetsPageTotal()
    {
        var request = new MockHttpServletRequest();
        request.setParameter("pageNum", "1");
        request.setParameter("pageSize", "1");
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
        ISfDocumentArchiveService service = mock(ISfDocumentArchiveService.class);
        when(service.countCandidatePlans("J-")).thenReturn(2L);
        when(service.selectCandidatePlans("J-", null, "asc")).thenAnswer(invocation -> {
            var page = PageHelper.<SfDocumentArchiveCandidatePlan>getLocalPage();
            assertEquals("", page.getOrderBy());
            page.setTotal(-1);
            page.add(new SfDocumentArchiveCandidatePlan());
            return page;
        });

        var response = new SfDocumentArchiveController(service).candidatePlans("J-");

        assertEquals(2L, response.getTotal());
        assertEquals(1, response.getRows().size());
        InOrder calls = inOrder(service);
        calls.verify(service).countCandidatePlans("J-");
        calls.verify(service).selectCandidatePlans("J-", null, "asc");
    }
}
