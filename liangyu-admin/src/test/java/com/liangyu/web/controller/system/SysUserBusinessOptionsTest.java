package com.liangyu.web.controller.system;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.liangyu.common.core.domain.entity.SysUser;
import com.liangyu.common.utils.SecurityUtils;
import com.liangyu.framework.web.service.PermissionService;
import com.liangyu.system.service.ISysUserService;
import com.liangyu.system.service.IWorkflowDynamicPermissionService;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.expression.spel.standard.SpelExpressionParser;
import org.springframework.expression.spel.support.StandardEvaluationContext;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.test.util.ReflectionTestUtils;

class SysUserBusinessOptionsTest
{
    @Test void onlyBusinessOperatorsOrExistingUserManagersCanSearch() throws Exception
    {
        var permission = mock(PermissionService.class);
        var workflow = mock(IWorkflowDynamicPermissionService.class);
        var context = new StandardEvaluationContext();
        context.setBeanResolver((ctx, name) -> name.equals("ss") ? permission : workflow);
        var method = SysUserController.class.getMethod("options", String.class, String.class, Long.class,
                String.class, String.class, String.class, String.class, String.class, String.class, Integer.class, Integer.class, String.class);
        var expression = new SpelExpressionParser().parseExpression(method.getAnnotation(PreAuthorize.class).value());
        context.setVariable("businessScope", "workContact");
        assertEquals(false, expression.getValue(context, Boolean.class));
        when(workflow.hasWorkflowActionPermission(1)).thenReturn(true);
        assertEquals(true, expression.getValue(context, Boolean.class));
        context.setVariable("businessScope", "witnessNotice");
        assertEquals(false, expression.getValue(context, Boolean.class));
        when(workflow.hasWorkflowActionPermission(4)).thenReturn(true);
        assertEquals(true, expression.getValue(context, Boolean.class));
        when(workflow.hasWorkflowActionPermission(4)).thenReturn(false);
        when(permission.hasAnyPermi(anyString())).thenReturn(true);
        assertEquals(true, expression.getValue(context, Boolean.class));
        context.setVariable("businessScope", "unsupported");
        assertEquals(false, expression.getValue(context, Boolean.class));
        context.setVariable("businessScope", null);
        assertEquals(false, expression.getValue(context, Boolean.class));
        when(permission.hasPermi("system:user:list")).thenReturn(true);
        assertEquals(true, expression.getValue(context, Boolean.class));
        assertEquals("@ss.hasPermi('system:user:list')", SysUserController.class.getMethod("list", SysUser.class)
                .getAnnotation(PreAuthorize.class).value());
    }

    @Test void businessOptionsForceActiveAccountsAndDoNotExposeUserManagementData()
    {
        var controller = new SysUserController(); var users = mock(ISysUserService.class);
        ReflectionTestUtils.setField(controller, "userService", users);
        var source = new SysUser(); source.setUserId(9L); source.setUserName("HDT3"); source.setNickName("核电T3");
        source.setDeptName("测试部门"); source.setRoleName("测试角色"); source.setPassword("private");
        source.setEmail("private@example.test"); source.setRemark("private");
        when(users.selectBusinessUserOptions(any(), any(), any(), any(), any())).thenReturn(List.of(source));
        try (var security = mockStatic(SecurityUtils.class))
        {
            security.when(() -> SecurityUtils.hasPermi("system:user:list")).thenReturn(false);
            var response = controller.options("HDT", null, null, null, null, null, null, "1", "N", 1, 50, "witnessNotice");
            var result = (SysUser) ((List<?>) response.get("data")).get(0);
            assertEquals(9L, result.getUserId()); assertEquals("核电T3", result.getNickName());
            assertEquals("测试部门", result.getDeptName()); assertEquals("测试角色", result.getRoleName());
            assertNull(result.getPassword()); assertNull(result.getEmail()); assertNull(result.getRemark());
            verify(users).selectBusinessUserOptions(any(SysUser.class),
                    isNull(), isNull(), eq(1), eq(50));
        }
    }

    @Test void userManagerRetainsExistingQueryAndResponse()
    {
        var controller = new SysUserController(); var users = mock(ISysUserService.class);
        ReflectionTestUtils.setField(controller, "userService", users);
        var source = new SysUser(); source.setEmail("admin@example.test");
        when(users.selectUserOptions(any(), any(), any(), any(), any())).thenReturn(List.of(source));
        try (var security = mockStatic(SecurityUtils.class))
        {
            security.when(() -> SecurityUtils.hasPermi("system:user:list")).thenReturn(true);
            var response = controller.options(null, null, null, null, null, null, null, "1", "N", 1, 50, null);
            assertSame(source, ((List<?>) response.get("data")).get(0));
            verify(users).selectUserOptions(argThat(query -> "1".equals(query.getStatus()) && "N".equals(query.getActiveFlag())),
                    isNull(), isNull(), eq(1), eq(50));
        }
    }
}
