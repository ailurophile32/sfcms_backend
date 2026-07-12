package com.liangyu.system.service.impl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.lang.reflect.Field;
import java.util.Date;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import com.liangyu.system.domain.SfDictData;
import com.liangyu.system.domain.SfDispatchPlanDetail;
import com.liangyu.system.mapper.SfDispatchPlanMapper;
import com.liangyu.system.service.ISfDictDataService;

/**
 * 生产调度计划工区字典值回归测试。
 *
 * 功能职责：验证明细编辑兼容工区 label/value 输入并统一保存字典 value。
 * 输入：模拟生产调度明细和 work_area 字典。
 * 输出：Mapper 保存参数断言。
 * 约束：不连接数据库、不写本地文件。
 */
class SfDispatchPlanServiceImplTest
{
    private SfDispatchPlanServiceImpl service;

    private SfDispatchPlanMapper mapper;

    @BeforeEach
    void setUp() throws Exception
    {
        service = new SfDispatchPlanServiceImpl();
        mapper = mock(SfDispatchPlanMapper.class);
        ISfDictDataService dictService = mock(ISfDictDataService.class);
        setField("dispatchPlanMapper", mapper);
        setField("dictDataService", dictService);
        when(dictService.selectDictDataByDictType("work_area"))
            .thenReturn(List.of(dict("试装", "1"), dict("线圈", "2")));
    }

    @Test
    void updateDetailAcceptsLabelAndStoresValue()
    {
        SfDispatchPlanDetail oldDetail = detail("1");
        oldDetail.setDetailId(12L);
        oldDetail.setPlanId(7L);
        when(mapper.selectDispatchPlanDetailById(12L)).thenReturn(oldDetail);

        SfDispatchPlanDetail changed = detail("试装");
        changed.setDetailId(12L);
        service.updateDispatchPlanDetail(changed, "tester");

        ArgumentCaptor<SfDispatchPlanDetail> captor = ArgumentCaptor.forClass(SfDispatchPlanDetail.class);
        verify(mapper).updateDispatchPlanDetail(captor.capture());
        assertEquals("1", captor.getValue().getWorkArea());
    }

    @Test
    void updateDetailKeepsValueInputCanonical()
    {
        SfDispatchPlanDetail oldDetail = detail("2");
        oldDetail.setDetailId(13L);
        oldDetail.setPlanId(7L);
        when(mapper.selectDispatchPlanDetailById(13L)).thenReturn(oldDetail);

        SfDispatchPlanDetail changed = detail("2");
        changed.setDetailId(13L);
        service.updateDispatchPlanDetail(changed, "tester");

        ArgumentCaptor<SfDispatchPlanDetail> captor = ArgumentCaptor.forClass(SfDispatchPlanDetail.class);
        verify(mapper).updateDispatchPlanDetail(captor.capture());
        assertEquals("2", captor.getValue().getWorkArea());
    }

    private SfDispatchPlanDetail detail(String workArea)
    {
        SfDispatchPlanDetail detail = new SfDispatchPlanDetail();
        detail.setJobNo("PS-001");
        detail.setProcessName("装配");
        detail.setPlanStartDate(new Date());
        detail.setPlanFinishDate(new Date());
        detail.setIsSupervised("Y");
        detail.setWorkArea(workArea);
        return detail;
    }

    private SfDictData dict(String label, String value)
    {
        SfDictData dict = new SfDictData();
        dict.setDictLabel(label);
        dict.setDictValue(value);
        dict.setStatus("0");
        return dict;
    }

    private void setField(String name, Object value) throws Exception
    {
        Field field = SfDispatchPlanServiceImpl.class.getDeclaredField(name);
        field.setAccessible(true);
        field.set(service, value);
    }
}
