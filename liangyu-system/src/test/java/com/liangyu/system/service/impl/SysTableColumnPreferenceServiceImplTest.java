package com.liangyu.system.service.impl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.system.domain.SysTableColumnOverride;
import com.liangyu.system.domain.dto.SysTableColumnPreferenceRequest;
import com.liangyu.system.domain.dto.SysTableColumnWidthItem;
import com.liangyu.system.domain.vo.SysTableColumnPreferenceVo;
import com.liangyu.system.mapper.SysTableColumnPreferenceMapper;

/**
 * 表格列偏好应用服务回归测试。
 *
 * 功能职责：验证系统默认与当前用户个人偏好通过公开服务接口逐字段合并和安全保存。
 * 输入：同一表格的系统默认覆盖、个人覆盖、列宽保存请求和重置请求。
 * 输出：个人字段优先，非法输入被拒绝，写入与重置严格限制在当前用户作用域。
 * 约束：不连接数据库，不测试 Mapper SQL 实现细节。
 */
class SysTableColumnPreferenceServiceImplTest
{
    @Test
    void userWidthOverridesDefaultWithoutDiscardingOtherDefaultFields()
    {
        SysTableColumnPreferenceMapper mapper = mock(SysTableColumnPreferenceMapper.class);
        SysTableColumnOverride systemDefault = override("userName", 120, "1", "left", 0);
        SysTableColumnOverride userPreference = override("userName", 180, null, null, null);
        when(mapper.selectDefaultOverrides("system-user")).thenReturn(List.of(systemDefault));
        when(mapper.selectUserOverrides(7L, "system-user")).thenReturn(List.of(userPreference));
        SysTableColumnPreferenceServiceImpl service = new SysTableColumnPreferenceServiceImpl(mapper);

        List<SysTableColumnPreferenceVo> result = service.selectEffectivePreference("system-user", 7L);

        assertEquals(1, result.size());
        assertEquals("userName", result.get(0).getColumnKey());
        assertEquals(180, result.get(0).getColumnWidth());
        assertEquals("1", result.get(0).getColumnVisible());
        assertEquals("left", result.get(0).getColumnPosition());
        assertEquals(0, result.get(0).getColumnOrder());
    }

    @Test
    void widthSaveOnlyWritesWidthAndCurrentUserScope()
    {
        SysTableColumnPreferenceMapper mapper = mock(SysTableColumnPreferenceMapper.class);
        when(mapper.upsertUserWidths(anyList())).thenReturn(1);
        SysTableColumnPreferenceServiceImpl service = new SysTableColumnPreferenceServiceImpl(mapper);

        service.savePreference("system-user", 7L, "tester", widthRequest("userName", 188));

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<SysTableColumnOverride>> captor = ArgumentCaptor.forClass(List.class);
        verify(mapper).upsertUserWidths(captor.capture());
        SysTableColumnOverride saved = captor.getValue().get(0);
        assertEquals(7L, saved.getUserId());
        assertEquals("system-user", saved.getTableName());
        assertEquals("userName", saved.getColumnKey());
        assertEquals(188, saved.getColumnWidth());
        assertEquals(null, saved.getColumnVisible());
        assertEquals(null, saved.getColumnPosition());
        assertEquals(null, saved.getColumnOrder());
        assertEquals("tester", saved.getCreateBy());
        assertEquals("tester", saved.getUpdateBy());
    }

    @Test
    void rejectsWidthOutsideSupportedRange()
    {
        SysTableColumnPreferenceServiceImpl service = serviceWithMockMapper();

        ServiceException error = assertThrows(ServiceException.class,
                () -> service.savePreference("system-user", 7L, "tester",
                        widthRequest("userName", 79)));

        assertEquals("列宽必须在80到2000之间", error.getMessage());
    }

    @Test
    void rejectsDuplicateColumnKeys()
    {
        SysTableColumnPreferenceServiceImpl service = serviceWithMockMapper();
        SysTableColumnPreferenceRequest request = new SysTableColumnPreferenceRequest();
        request.setMode("WIDTH");
        request.setColumns(List.of(widthItem("userName", 120), widthItem("userName", 180)));

        ServiceException error = assertThrows(ServiceException.class,
                () -> service.savePreference("system-user", 7L, "tester", request));

        assertEquals("同一请求中的列标识不能重复", error.getMessage());
    }

    @Test
    void rejectsMoreThanTwoHundredColumns()
    {
        SysTableColumnPreferenceServiceImpl service = serviceWithMockMapper();
        SysTableColumnPreferenceRequest request = new SysTableColumnPreferenceRequest();
        request.setMode("WIDTH");
        List<SysTableColumnWidthItem> columns = new ArrayList<>();
        for (int index = 0; index < 201; index++)
        {
            columns.add(widthItem("column-" + index, 120));
        }
        request.setColumns(columns);

        ServiceException error = assertThrows(ServiceException.class,
                () -> service.savePreference("system-user", 7L, "tester", request));

        assertEquals("单次最多保存200列", error.getMessage());
    }

    @Test
    void rejectsUnsupportedSaveMode()
    {
        SysTableColumnPreferenceServiceImpl service = serviceWithMockMapper();
        SysTableColumnPreferenceRequest request = widthRequest("userName", 120);
        request.setMode("SETTINGS");

        ServiceException error = assertThrows(ServiceException.class,
                () -> service.savePreference("system-user", 7L, "tester", request));

        assertEquals("当前仅支持WIDTH保存模式", error.getMessage());
    }

    @Test
    void resetDeletesOnlyCurrentUserCurrentTablePreferences()
    {
        SysTableColumnPreferenceMapper mapper = mock(SysTableColumnPreferenceMapper.class);
        when(mapper.deleteUserOverrides(7L, "system-user")).thenReturn(2);
        SysTableColumnPreferenceServiceImpl service = new SysTableColumnPreferenceServiceImpl(mapper);

        int deleted = service.resetPreference("system-user", 7L);

        assertEquals(2, deleted);
        verify(mapper).deleteUserOverrides(7L, "system-user");
    }

    /**
     * 构造只依赖模拟 Mapper 的服务。
     */
    private SysTableColumnPreferenceServiceImpl serviceWithMockMapper()
    {
        return new SysTableColumnPreferenceServiceImpl(mock(SysTableColumnPreferenceMapper.class));
    }

    /**
     * 构造单列 WIDTH 保存请求。
     */
    private SysTableColumnPreferenceRequest widthRequest(String columnKey, Integer width)
    {
        SysTableColumnPreferenceRequest request = new SysTableColumnPreferenceRequest();
        request.setMode("WIDTH");
        request.setColumns(List.of(widthItem(columnKey, width)));
        return request;
    }

    /**
     * 构造列宽保存项。
     */
    private SysTableColumnWidthItem widthItem(String columnKey, Integer width)
    {
        SysTableColumnWidthItem item = new SysTableColumnWidthItem();
        item.setColumnKey(columnKey);
        item.setColumnWidth(width);
        return item;
    }

    /**
     * 构造单层稀疏覆盖，未提供的字段保持为空以验证逐字段继承。
     */
    private SysTableColumnOverride override(String columnKey, Integer width, String visible,
            String position, Integer order)
    {
        SysTableColumnOverride override = new SysTableColumnOverride();
        override.setTableName("system-user");
        override.setColumnKey(columnKey);
        override.setColumnWidth(width);
        override.setColumnVisible(visible);
        override.setColumnPosition(position);
        override.setColumnOrder(order);
        return override;
    }
}
