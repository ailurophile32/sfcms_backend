package com.liangyu.system.service.impl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

import java.lang.reflect.Field;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import com.liangyu.common.constant.UserConstants;
import com.liangyu.common.core.domain.entity.SysUser;
import com.liangyu.common.utils.SecurityUtils;
import com.liangyu.system.domain.SfDictData;
import com.liangyu.system.domain.SfWorkAreaStaff;
import com.liangyu.system.mapper.SfWorkAreaStaffMapper;
import com.liangyu.system.service.ISfDictDataService;
import com.liangyu.system.service.ISysUserService;

/**
 * 工区人员配置创建人用户ID回归测试。
 *
 * 功能职责：验证新建工区配置时写入当前登录用户ID。
 * 输入：有效工区字典、关联人员和模拟登录用户。
 * 输出：持久化前的工区配置对象。
 * 约束：不连接数据库，仅验证 Service 到 Mapper 的调用数据。
 */
class SfWorkAreaStaffServiceImplTest
{
    private SfWorkAreaStaffServiceImpl service;

    private MockedStatic<SecurityUtils> securityUtils;

    @BeforeEach
    void setUp() throws Exception
    {
        service = new SfWorkAreaStaffServiceImpl();
        SfWorkAreaStaffMapper mapper = mock(SfWorkAreaStaffMapper.class);
        ISfDictDataService dictDataService = mock(ISfDictDataService.class);
        ISysUserService userService = mock(ISysUserService.class);
        securityUtils = mockStatic(SecurityUtils.class);
        securityUtils.when(SecurityUtils::getUserId).thenReturn(101L);

        SfDictData workArea = new SfDictData();
        workArea.setDictLabel("试装");
        workArea.setDictValue("1");
        when(dictDataService.selectDictDataByDictType("work_area")).thenReturn(List.of(workArea));
        when(mapper.selectWorkAreaStaffByWorkArea("1")).thenReturn(null);
        when(mapper.insertWorkAreaStaff(any(SfWorkAreaStaff.class))).thenAnswer(invocation -> {
            invocation.<SfWorkAreaStaff>getArgument(0).setConfigId(1L);
            return 1;
        });

        SysUser user = new SysUser();
        user.setUserId(9L);
        user.setUserName("tester");
        user.setStatus(UserConstants.NORMAL);
        user.setActiveFlag(UserConstants.YES);
        user.setDelFlag(UserConstants.NORMAL);
        when(userService.selectUserById(9L)).thenReturn(user);

        setField("workAreaStaffMapper", mapper);
        setField("dictDataService", dictDataService);
        setField("userService", userService);
    }

    @AfterEach
    void tearDown()
    {
        securityUtils.close();
    }

    @Test
    void insertWorkAreaStaffStoresCurrentUserId()
    {
        SfWorkAreaStaff workAreaStaff = new SfWorkAreaStaff();
        workAreaStaff.setWorkArea("试装");
        workAreaStaff.setStaffUserIds(List.of(9L));

        service.insertWorkAreaStaff(workAreaStaff);

        assertEquals(101L, workAreaStaff.getCreateUserId());
    }

    @Test
    void qualityUsersAreIndependentOptionalAndDeduplicated()
    {
        var workArea = new SfWorkAreaStaff(); workArea.setWorkArea("试装");
        workArea.setStaffUserIds(List.of(9L)); workArea.setQualityUserIds(List.of(9L, 9L));
        service.insertWorkAreaStaff(workArea);
        assertEquals(List.of(9L), workArea.getQualityUserIds());
        var mapper = (SfWorkAreaStaffMapper) org.springframework.test.util.ReflectionTestUtils.getField(service, "workAreaStaffMapper");
        org.mockito.Mockito.verify(mapper).insertQualityUsers(1L, List.of(9L));
        workArea.setConfigId(null); workArea.setQualityUserIds(List.of());
        service.insertWorkAreaStaff(workArea);
        assertEquals(List.of(), workArea.getQualityUserIds());
    }

    @Test
    void invalidQualityAccountRejectsSave()
    {
        var workArea = new SfWorkAreaStaff(); workArea.setWorkArea("试装");
        workArea.setStaffUserIds(List.of(9L)); workArea.setQualityUserIds(List.of(999L));
        var error = org.junit.jupiter.api.Assertions.assertThrows(com.liangyu.common.exception.ServiceException.class,
                () -> service.insertWorkAreaStaff(workArea));
        org.junit.jupiter.api.Assertions.assertTrue(error.getMessage().contains("质控人员[999]"));
    }

    private void setField(String name, Object value) throws Exception
    {
        Field field = SfWorkAreaStaffServiceImpl.class.getDeclaredField(name);
        field.setAccessible(true);
        field.set(service, value);
    }
}
