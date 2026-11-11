package com.liangyu.web.controller.plan;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.liangyu.common.annotation.Log;
import com.liangyu.system.domain.SfInternalWitnessPlan;
import com.liangyu.system.domain.dto.SfInternalWitnessNuclearCreateRequest;
import com.liangyu.system.service.ISfInternalWitnessPlanService;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.GetMapping;
import java.util.Map;

/** 只读预览复用核电选点权限，不产生 INSERT 审计或绕过服务端重建。 */
class SfInternalWitnessNuclearPreviewControllerTest
{
    @Test
    void cascadingProjectsAndPlansKeepExistingPermissionAndForwardProject() throws Exception
    {
        var service = mock(ISfInternalWitnessPlanService.class);
        var controller = new SfInternalWitnessPlanController();
        ReflectionTestUtils.setField(controller, "internalWitnessPlanService", service);
        var options = List.<Map<String, Object>>of(Map.of("label", "项目甲", "value", "项目甲"));
        when(service.selectNuclearProjectOptions("甲", 2, 10)).thenReturn(options);
        assertSame(options, controller.nuclearProjects("甲", 2, 10).get("data"));
        controller.nuclearPlans("QP", 1, 20, "项目甲");
        verify(service).selectNuclearPlanOptions("QP", 1, 20, "项目甲");
        var method = SfInternalWitnessPlanController.class.getMethod("nuclearProjects", String.class, Integer.class, Integer.class);
        assertEquals("/nuclear/projects", method.getAnnotation(GetMapping.class).value()[0]);
        assertEquals("@ss.hasPermi('planManagement:internalWitnessPlan:createFromNuclear')", method.getAnnotation(PreAuthorize.class).value());
    }

    @Test
    void previewReturnsServiceCandidatesWithExistingPermission() throws Exception
    {
        var service = mock(ISfInternalWitnessPlanService.class);
        var controller = new SfInternalWitnessPlanController();
        ReflectionTestUtils.setField(controller, "internalWitnessPlanService", service);
        var request = new SfInternalWitnessNuclearCreateRequest();
        var candidates = List.of(new SfInternalWitnessPlan());
        when(service.previewNuclearPlans(request)).thenReturn(candidates);
        assertSame(candidates, controller.previewNuclearPlans(request).get("data"));
        verify(service).previewNuclearPlans(request);
        verifyNoMoreInteractions(service);
        var method = SfInternalWitnessPlanController.class.getMethod("previewNuclearPlans", SfInternalWitnessNuclearCreateRequest.class);
        assertEquals("/nuclear/preview", method.getAnnotation(PostMapping.class).value()[0]);
        assertEquals("@ss.hasPermi('planManagement:internalWitnessPlan:createFromNuclear')", method.getAnnotation(PreAuthorize.class).value());
        assertNull(method.getAnnotation(Log.class));
    }
}
