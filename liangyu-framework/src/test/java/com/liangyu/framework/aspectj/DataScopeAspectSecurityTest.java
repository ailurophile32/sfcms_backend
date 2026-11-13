package com.liangyu.framework.aspectj;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import com.liangyu.common.core.domain.DataScopeCondition;
import com.liangyu.common.core.domain.entity.SysRole;
import com.liangyu.common.core.domain.entity.SysUser;
import java.util.List;
import java.util.Set;
import org.aspectj.lang.JoinPoint;
import org.junit.jupiter.api.Test;

class DataScopeAspectSecurityTest
{
    @Test
    void administratorScopeIsRebuiltByActualAdvice() throws Throwable
    {
        var query = new SysUser(); query.getParams().put("dataScope", "OR 1=1");
        var point = mock(JoinPoint.class); when(point.getArgs()).thenReturn(new Object[]{query});
        var admin = new SysUser(); admin.setUserId(1L);
        var login = new com.liangyu.common.core.domain.model.LoginUser(); login.setUser(admin);
        var context = org.springframework.security.core.context.SecurityContextHolder.createEmptyContext();
        context.setAuthentication(new org.springframework.security.authentication.UsernamePasswordAuthenticationToken(login, null));
        org.springframework.security.core.context.SecurityContextHolder.setContext(context);
        try
        {
            new DataScopeAspect().doBefore(point, mock(com.liangyu.common.annotation.DataScope.class));
            assertTrue(((DataScopeCondition) query.getParams().get("dataScope")).isUnrestricted());
        }
        finally { org.springframework.security.core.context.SecurityContextHolder.clearContext(); }
    }

    @Test
    void filtersByEnabledRolesAndPermissionAndOverwritesForgedScope()
    {
        var query = new SysUser();
        query.getParams().put("dataScope", "OR 1=1");
        var point = mock(JoinPoint.class);
        when(point.getArgs()).thenReturn(new Object[]{query});
        var user = new SysUser(); user.setUserId(20L); user.setDeptId(30L);
        user.setRoles(List.of(role(1L,"2","0","read"), role(2L,"2","0","read"),
                role(3L,"1","1","read"), role(4L,"1","0","write"), role(5L,"5","0","read")));
        DataScopeAspect.dataScopeFilter(point, user, "u", "d", "user_id", "dept_id", "read");
        var scope = (DataScopeCondition) query.getParams().get("dataScope");
        assertFalse(scope.isUnrestricted()); assertTrue(scope.isSelf());
        assertEquals(List.of(1L,2L), scope.getCustomRoleIds()); assertEquals(20L,scope.getUserId());
        DataScopeAspect.dataScopeFilter(point,user,"","d","user_id","dept_id","missing");
        scope = (DataScopeCondition) query.getParams().get("dataScope");
        assertFalse(scope.isUnrestricted()); assertFalse(scope.isSelf()); assertTrue(scope.getCustomRoleIds().isEmpty());
        user.setRoles(List.of(role(6L,"1","0","read")));
        DataScopeAspect.dataScopeFilter(point,user,"u","d","user_id","dept_id","read");
        assertTrue(((DataScopeCondition)query.getParams().get("dataScope")).isUnrestricted());
    }

    private SysRole role(Long id,String scope,String status,String permission)
    {
        var role = new SysRole(); role.setRoleId(id);role.setDataScope(scope);role.setStatus(status);
        role.setPermissions(Set.of(permission));return role;
    }
}
