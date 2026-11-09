package com.liangyu.web.controller.plan;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.liangyu.framework.web.service.PermissionService;
import com.liangyu.system.enums.BusinessFormKey;
import jakarta.servlet.http.HttpServletResponse;
import org.junit.jupiter.api.Test;
import org.springframework.expression.spel.standard.SpelExpressionParser;
import org.springframework.expression.spel.support.StandardEvaluationContext;
import org.springframework.security.access.prepost.PreAuthorize;

/** 实际入口权限表达式的真值表：导出与查看必须同时满足，支持既有流程动态查看。 */
class SfQualityMonitorReleaseDocumentPermissionTest
{
    public static class DynamicPermission
    {
        private final boolean allowed;
        DynamicPermission(boolean allowed) { this.allowed = allowed; }
        public boolean hasWorkflowViewPermission(Integer formKey)
        {
            assertEquals(BusinessFormKey.QUALITY_RELEASE.code(), formKey);
            return allowed;
        }
    }

    @Test
    void requiresExportAndEitherStaticOrDynamicView() throws Exception
    {
        String rule = SfQualityMonitorReleaseController.class.getMethod("exportDocument", Long.class, HttpServletResponse.class)
                .getAnnotation(PreAuthorize.class).value();
        for (boolean export : new boolean[] { false, true })
            for (boolean query : new boolean[] { false, true })
                for (boolean dynamic : new boolean[] { false, true })
                {
                    PermissionService permissions = mock(PermissionService.class);
                    when(permissions.hasPermi("planManagement:qualityMonitorRelease:export")).thenReturn(export);
                    when(permissions.hasPermi("planManagement:qualityMonitorRelease:query")).thenReturn(query);
                    var context = new StandardEvaluationContext();
                    context.setBeanResolver((evaluation, name) -> "ss".equals(name) ? permissions : new DynamicPermission(dynamic));
                    assertEquals(export && (query || dynamic), new SpelExpressionParser().parseExpression(rule).getValue(context, Boolean.class));
                }
    }
}
