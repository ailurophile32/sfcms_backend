package com.liangyu.system.service.impl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.lang.reflect.Field;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.system.domain.SfDictType;
import com.liangyu.system.mapper.SfDictTypeMapper;

/**
 * 业务字典类型唯一性回归测试。
 *
 * 功能职责：验证字典启用前会校验稳定 dictType 的全局唯一性。
 * 输入：模拟字典类型、重复类型和状态更新请求。
 * 输出：重复类型被拒绝，唯一类型正常启用。
 * 约束：不连接数据库，仅验证 Service 层保护逻辑。
 */
class SfDictTypeServiceImplTest
{
    private SfDictTypeServiceImpl service;

    private SfDictTypeMapper mapper;

    /**
     * 初始化待测服务及 Mapper 模拟对象。
     *
     * @throws Exception 反射注入失败
     */
    @BeforeEach
    void setUp() throws Exception
    {
        service = new SfDictTypeServiceImpl();
        mapper = mock(SfDictTypeMapper.class);
        Field field = SfDictTypeServiceImpl.class.getDeclaredField("dictTypeMapper");
        field.setAccessible(true);
        field.set(service, mapper);
    }

    /**
     * 同一 dictType 已存在其他记录时禁止重新启用。
     */
    @Test
    void duplicateTypeCannotBeEnabled()
    {
        SfDictType candidate = dictType(2L, "agreement_status");
        when(mapper.selectDictTypeById(2L)).thenReturn(candidate);
        when(mapper.checkDictTypeUnique(candidate)).thenReturn(dictType(1L, "agreement_status"));

        assertThrows(ServiceException.class,
            () -> service.updateDictTypeStatus(new Long[] {2L}, "0", "tester"));

        verify(mapper, never()).updateDictTypeStatus(any(Long[].class), eq("0"), eq("tester"));
    }

    /**
     * dictType 唯一时允许启用并返回更新行数。
     */
    @Test
    void uniqueTypeCanBeEnabled()
    {
        SfDictType candidate = dictType(2L, "agreement_status");
        Long[] dictIds = {2L};
        when(mapper.selectDictTypeById(2L)).thenReturn(candidate);
        when(mapper.checkDictTypeUnique(candidate)).thenReturn(null);
        when(mapper.updateDictTypeStatus(dictIds, "0", "tester")).thenReturn(1);

        assertEquals(1, service.updateDictTypeStatus(dictIds, "0", "tester"));
    }

    /**
     * 构造测试所需的最小字典类型对象。
     *
     * @param dictId 字典主键
     * @param dictType 稳定字典类型编码
     * @return 字典类型对象
     */
    private SfDictType dictType(Long dictId, String dictType)
    {
        SfDictType type = new SfDictType();
        type.setDictId(dictId);
        type.setDictType(dictType);
        return type;
    }
}
