package com.liangyu.system.service.impl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.ByteArrayOutputStream;
import java.lang.reflect.Field;
import java.util.Date;
import java.util.List;
import java.util.Map;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.mock.web.MockMultipartFile;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.system.domain.SfComponentPlan;
import com.liangyu.system.domain.SfComponentPlanDetail;
import com.liangyu.system.domain.SfDictData;
import com.liangyu.system.mapper.SfComponentPlanMapper;
import com.liangyu.system.service.ISfDictDataService;

/**
 * 部套件计划软删除恢复和工区字典值回归测试。
 *
 * 功能职责：验证导入恢复原计划/明细ID，并确保 label/value 输入统一保存字典 value。
 * 输入：内存 Excel、模拟 Mapper 和 work_area 字典。
 * 输出：恢复调用、保存字段和导入统计断言。
 * 约束：不连接数据库、不写本地文件。
 */
class SfComponentPlanServiceImplTest
{
    private SfComponentPlanServiceImpl service;

    private SfComponentPlanMapper mapper;

    @BeforeEach
    void setUp() throws Exception
    {
        service = new SfComponentPlanServiceImpl();
        mapper = mock(SfComponentPlanMapper.class);
        ISfDictDataService dictService = mock(ISfDictDataService.class);
        setField("componentPlanMapper", mapper);
        setField("dictDataService", dictService);
        when(dictService.selectDictDataByDictType("work_area"))
            .thenReturn(List.of(dict("试装", "1"), dict("线圈", "2")));
    }

    @Test
    void importRestoresDeletedPlanAndDetailWithOriginalIds() throws Exception
    {
        SfComponentPlan plan = new SfComponentPlan();
        plan.setPlanId(7L);
        plan.setPlanMonth("2026-08");
        plan.setDelFlag("2");
        when(mapper.selectComponentPlanByMonthForRestore("2026-08")).thenReturn(plan);

        SfComponentPlanDetail existed = new SfComponentPlanDetail();
        existed.setDetailId(11L);
        existed.setDelFlag("2");
        when(mapper.selectComponentPlanDetailByUniqueKeyForRestore(any())).thenReturn(existed);

        Map<String, Object> result = service.importComponentPlan(excel(), "2026-08", false, "tester");

        assertEquals(1, result.get("success"));
        verify(mapper).restoreComponentPlan(7L, "component.xlsx", "tester");
        ArgumentCaptor<SfComponentPlanDetail> captor = ArgumentCaptor.forClass(SfComponentPlanDetail.class);
        verify(mapper).restoreComponentPlanDetail(captor.capture());
        assertEquals(11L, captor.getValue().getDetailId());
        assertEquals("1", captor.getValue().getWorkArea());
        verify(mapper, never()).insertComponentPlanDetail(any());
    }

    @Test
    void updateDetailAcceptsLabelAndStoresValue()
    {
        SfComponentPlanDetail oldDetail = detail();
        oldDetail.setDetailId(12L);
        oldDetail.setPlanId(7L);
        when(mapper.selectComponentPlanDetailById(12L)).thenReturn(oldDetail);
        when(mapper.selectComponentPlanDetailByUniqueKeyForRestore(any())).thenReturn(null);

        SfComponentPlanDetail changed = detail();
        changed.setDetailId(12L);
        changed.setWorkArea("试装");
        service.updateComponentPlanDetail(changed, "tester");

        ArgumentCaptor<SfComponentPlanDetail> captor = ArgumentCaptor.forClass(SfComponentPlanDetail.class);
        verify(mapper).updateComponentPlanDetail(captor.capture());
        assertEquals("1", captor.getValue().getWorkArea());
    }

    @Test
    void importRejectsInvalidPlanMonthFormat() throws Exception
    {
        assertThrows(
            ServiceException.class,
            () -> service.importComponentPlan(excel(), "2026/08", false, "tester"));

        verify(mapper, never()).insertComponentPlanDetail(any());
    }

    private SfComponentPlanDetail detail()
    {
        SfComponentPlanDetail detail = new SfComponentPlanDetail();
        detail.setJobNo("GJ-001");
        detail.setComponentName("部套A");
        detail.setProcessName("下料");
        detail.setStartDate(new Date());
        detail.setFinishDate(new Date());
        detail.setWorkArea("1");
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

    private MockMultipartFile excel() throws Exception
    {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        try (Workbook workbook = new XSSFWorkbook())
        {
            Sheet sheet = workbook.createSheet("部套件计划");
            Row header = sheet.createRow(0);
            String[] headers = {"工号", "名称", "工序简述", "开工日期", "完工日期", "工区"};
            for (int i = 0; i < headers.length; i++)
            {
                header.createCell(i).setCellValue(headers[i]);
            }
            Row row = sheet.createRow(1);
            row.createCell(0).setCellValue("GJ-001");
            row.createCell(1).setCellValue("部套A");
            row.createCell(2).setCellValue("下料");
            org.apache.poi.ss.usermodel.CellStyle dateStyle = workbook.createCellStyle();
            dateStyle.setDataFormat(workbook.getCreationHelper().createDataFormat().getFormat("yyyy-MM-dd"));
            row.createCell(3).setCellValue(java.sql.Date.valueOf("2026-08-01"));
            row.getCell(3).setCellStyle(dateStyle);
            row.createCell(4).setCellValue(java.sql.Date.valueOf("2026-08-05"));
            row.getCell(4).setCellStyle(dateStyle);
            row.createCell(5).setCellValue("试装");
            workbook.write(output);
        }
        return new MockMultipartFile("file", "component.xlsx",
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", output.toByteArray());
    }

    private void setField(String name, Object value) throws Exception
    {
        Field field = SfComponentPlanServiceImpl.class.getDeclaredField(name);
        field.setAccessible(true);
        field.set(service, value);
    }
}
