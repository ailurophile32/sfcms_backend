package com.liangyu.system.service.impl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import com.liangyu.common.core.domain.entity.SysUser;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.system.domain.SfDictData;
import com.liangyu.system.domain.SfInternalWitnessPlan;
import com.liangyu.system.domain.SfSupervisionAgreement;
import com.liangyu.system.domain.SfWitnessPointTemplate;
import com.liangyu.system.mapper.SfSupervisionAgreementMapper;
import com.liangyu.system.mapper.SfWitnessPointTemplateMapper;
import com.liangyu.system.mapper.SysUserMapper;
import com.liangyu.system.service.ISfDictDataService;

/**
 * 从监造协议加载厂内见证候选点的查询次数回归测试。
 *
 * 功能职责：验证候选加载不再按模板逐条回查字典、不再额外执行 count 查询、只读取协议精简字段，
 *           同时候选快照内容与优化前保持一致。
 * 输入：一条有效监造协议、同产品类型的多条见证点模板和三类字典。
 * 输出：候选见证点列表及各 Mapper/字典服务的调用次数。
 * 约束：不连接数据库，仅验证 Service 层的查询编排。
 */
class SfInternalWitnessAgreementPointOptionsTest
{
    private static final int TEMPLATE_COUNT = 50;

    private SfInternalWitnessPlanServiceImpl service;

    private SfSupervisionAgreementMapper agreementMapper;

    private SfWitnessPointTemplateMapper templateMapper;

    private ISfDictDataService dictDataService;

    @BeforeEach
    void setUp()
    {
        agreementMapper = mock(SfSupervisionAgreementMapper.class);
        templateMapper = mock(SfWitnessPointTemplateMapper.class);
        dictDataService = mock(ISfDictDataService.class);
        SysUserMapper userMapper = mock(SysUserMapper.class);
        service = new SfInternalWitnessPlanServiceImpl();
        ReflectionTestUtils.setField(service, "supervisionAgreementMapper", agreementMapper);
        ReflectionTestUtils.setField(service, "witnessPointTemplateMapper", templateMapper);
        ReflectionTestUtils.setField(service, "dictDataService", dictDataService);
        ReflectionTestUtils.setField(service, "sysUserMapper", userMapper);

        when(agreementMapper.selectAgreementCandidateSourceById(1L)).thenReturn(agreement(" 30万水冷 "));
        when(dictDataService.selectDictDataByDictType("plan_process")).thenReturn(List.of(dict("P01", "下线")));
        when(dictDataService.selectDictDataByDictType("witness_point")).thenReturn(List.of(dict("W01", "下线见证")));
        when(dictDataService.selectDictDataByDictType("work_area")).thenReturn(List.of(dict("1", "定子")));
        SysUser owner = new SysUser();
        owner.setUserId(7L);
        owner.setNickName("张三");
        when(userMapper.selectWorkflowAssignees(List.of(7L))).thenReturn(List.of(owner));
    }

    @Test
    void loadsEachDictTypeOnceRegardlessOfTemplateCount()
    {
        List<SfWitnessPointTemplate> templates = new ArrayList<>();
        for (long i = 1; i <= TEMPLATE_COUNT; i++)
        {
            templates.add(template(i, null, null, null));
        }
        when(templateMapper.selectTemplatesByProductType("30万水冷")).thenReturn(templates);

        List<SfInternalWitnessPlan> points = service.selectAgreementPointOptions(1L);

        assertEquals(TEMPLATE_COUNT, points.size());
        verify(dictDataService, times(1)).selectDictDataByDictType("plan_process");
        verify(dictDataService, times(1)).selectDictDataByDictType("witness_point");
        verify(dictDataService, times(1)).selectDictDataByDictType("work_area");
        verify(templateMapper, never()).countActiveTemplatesByProductType(anyString());
        verify(agreementMapper, never()).selectSupervisionAgreementById(anyLong());

        SfInternalWitnessPlan first = points.get(0);
        assertEquals("下线", first.getPlanProcessName());
        assertEquals("下线见证", first.getWitnessPointName());
        assertEquals("定子", first.getWorkAreaName());
        assertEquals("agreement:1:template:1", first.getSourceRowKey());
        assertEquals("J-001", first.getJobNo());
        assertEquals("项目A", first.getProjectName());
        assertEquals(0, first.getPlanBasis());
        assertEquals("张三", first.getOwnerDisplayName());
        assertEquals(date(2026, Calendar.JANUARY, 13), first.getPlannedWitnessDate());
    }

    @Test
    void skipsDictLookupWhenTemplateAlreadyStoresNames()
    {
        when(templateMapper.selectTemplatesByProductType("30万水冷"))
                .thenReturn(List.of(template(1L, "模板工序名", "模板见证点名", "模板工区名")));

        SfInternalWitnessPlan point = service.selectAgreementPointOptions(1L).get(0);

        assertEquals("模板工序名", point.getPlanProcessName());
        assertEquals("模板见证点名", point.getWitnessPointName());
        assertEquals("模板工区名", point.getWorkAreaName());
        verify(dictDataService, never()).selectDictDataByDictType(anyString());
    }

    @Test
    void fallsBackToValueWhenDictHasNoMatch()
    {
        SfWitnessPointTemplate unknown = template(1L, null, null, null);
        unknown.setPlanProcessValue("P99");
        when(templateMapper.selectTemplatesByProductType("30万水冷")).thenReturn(List.of(unknown));

        assertEquals("P99", service.selectAgreementPointOptions(1L).get(0).getPlanProcessName());
    }

    @Test
    void rejectsBlankProductTypeAndMissingTemplatesWithOriginalMessages()
    {
        when(agreementMapper.selectAgreementCandidateSourceById(2L)).thenReturn(agreement(" "));
        ServiceException blank = assertThrows(ServiceException.class, () -> service.selectAgreementPointOptions(2L));
        assertEquals("监造协议未维护产品类型，请先补选", blank.getMessage());

        when(templateMapper.selectTemplatesByProductType("30万水冷")).thenReturn(List.of());
        ServiceException empty = assertThrows(ServiceException.class, () -> service.selectAgreementPointOptions(1L));
        assertEquals("监造协议产品类型[30万水冷]已无有效见证点模板", empty.getMessage());

        ServiceException missing = assertThrows(ServiceException.class, () -> service.selectAgreementPointOptions(3L));
        assertEquals("监造协议不存在或已删除", missing.getMessage());
        verify(templateMapper, never()).countActiveTemplatesByProductType(anyString());
    }

    private static SfSupervisionAgreement agreement(String productType)
    {
        SfSupervisionAgreement agreement = new SfSupervisionAgreement();
        agreement.setAgreementId(1L);
        agreement.setFactoryJobNoCapacity("J-001");
        agreement.setProjectName("项目A");
        agreement.setProductType(productType);
        agreement.setAgreementStatus(0);
        agreement.setOwnerNames("7");
        agreement.setScheduleP1(date(2026, Calendar.JANUARY, 10));
        return agreement;
    }

    private static SfWitnessPointTemplate template(Long id, String processName, String pointName, String areaName)
    {
        SfWitnessPointTemplate template = new SfWitnessPointTemplate();
        template.setTemplateId(id);
        template.setProductType("30万水冷");
        template.setComponentName("定子" + id);
        template.setPlanProcessValue("P01");
        template.setPlanProcessName(processName);
        template.setWitnessPointValue("W01");
        template.setWitnessPointName(pointName);
        template.setWorkAreaValue("1");
        template.setWorkAreaName(areaName);
        template.setMatchOffset(3);
        return template;
    }

    private static SfDictData dict(String value, String label)
    {
        SfDictData data = new SfDictData();
        data.setDictValue(value);
        data.setDictLabel(label);
        data.setStatus("0");
        return data;
    }

    private static Date date(int year, int month, int day)
    {
        Calendar calendar = Calendar.getInstance();
        calendar.clear();
        calendar.set(year, month, day);
        return calendar.getTime();
    }
}
