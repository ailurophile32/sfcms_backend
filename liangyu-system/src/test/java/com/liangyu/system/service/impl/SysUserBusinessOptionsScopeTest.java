package com.liangyu.system.service.impl;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import com.liangyu.common.annotation.DataScope;
import com.liangyu.common.core.domain.DataScopeCondition;
import com.liangyu.common.core.domain.entity.SysUser;
import com.liangyu.system.mapper.SysUserMapper;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

class SysUserBusinessOptionsScopeTest
{
    @Test void workContactIncludesInactiveInternalAccounts()
    {
        var service = new SysUserServiceImpl();
        var users = mock(SysUserMapper.class);
        ReflectionTestUtils.setField(service, "userMapper", users);
        var query = new SysUser();
        query.getParams().put("workContactHeads", true);
        query.setActiveFlag("Y");
        service.selectBusinessUserOptions(query, "9", null, 1, 50);
        assertNull(query.getActiveFlag());
        assertEquals("0", query.getStatus());
        verify(users).selectUserOptionsByIds(query, List.of(9L));
    }

    @Test void businessSelectorUsesActiveDirectoryWithoutLeakingUserManagementScope() throws Exception
    {
        var service = new SysUserServiceImpl(); var users = mock(SysUserMapper.class);
        ReflectionTestUtils.setField(service, "userMapper", users);
        when(users.selectUserOptionMatches(any())).thenReturn(List.of());
        var query = new SysUser(); query.setStatus("1"); query.setActiveFlag("N");
        query.getParams().put("dataScope", DataScopeCondition.denied());
        service.selectBusinessUserOptions(query, null, null, 1, 50);
        verify(users).selectUserOptionMatches(argThat(user -> "0".equals(user.getStatus()) && "Y".equals(user.getActiveFlag())
                && !user.getParams().containsKey("dataScope")));
        assertNotNull(SysUserServiceImpl.class.getMethod("selectUserOptions", SysUser.class, String.class,
                String.class, Integer.class, Integer.class).getAnnotation(DataScope.class));
    }
}
