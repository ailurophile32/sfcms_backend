package com.liangyu.system.service.impl;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import java.io.ByteArrayInputStream;
import java.util.List;
import java.util.Map;
import org.apache.poi.ss.usermodel.*;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.util.ReflectionTestUtils;
import com.liangyu.common.core.domain.entity.SysRole;
import com.liangyu.common.core.domain.entity.SysUser;
import com.liangyu.common.utils.poi.ExcelUtil;
import com.liangyu.system.domain.SfDictData;
import com.liangyu.system.domain.SfSupervisionAgreement;
import com.liangyu.system.domain.vo.*;
import com.liangyu.system.service.ISfDictDataService;

/** 模板保持原业务列，动态参考与说明只追加在业务页之后。 */
class SfImportTemplateServiceTest
{
    @Test void sixAnnotationTemplatesPreserveColumnsAndRemainEmptyOnReimport() throws Exception
    {
        Map<String, Class<?>> templates = Map.of("agreement", SfSupervisionAgreement.class,
            "contact", SfWorkContactImportVo.class, "rca", SfRcaReportExportVo.class,
            "release", SfQualityMonitorReleaseExportVo.class, "role", SysRole.class, "user", SysUser.class);
        SfImportTemplateService service = service();
        for (Map.Entry<String, Class<?>> template : templates.entrySet())
        {
            ExcelUtil<?> util = util(template.getValue(), template.getKey());
            MockHttpServletResponse original = new MockHttpServletResponse();
            util.importTemplateExcel(original, "业务数据");
            MockHttpServletResponse enhanced = new MockHttpServletResponse();
            util(template.getValue(), template.getKey()).importTemplateExcel(enhanced, "业务数据",
                workbook -> service.decorate(workbook, template.getKey()));
            assertEquals(original.getHeader("Content-Disposition"), enhanced.getHeader("Content-Disposition"));
            try (Workbook before = WorkbookFactory.create(new ByteArrayInputStream(original.getContentAsByteArray()));
                Workbook after = WorkbookFactory.create(new ByteArrayInputStream(enhanced.getContentAsByteArray())))
            {
                assertEquals("业务数据", after.getSheetName(0));
                Row header = after.getSheetAt(0).getRow(0);
                assertEquals(before.getSheetAt(0).getRow(0).getLastCellNum(), header.getLastCellNum());
                for (Cell cell : header)
                {
                    assertEquals(before.getSheetAt(0).getRow(0).getCell(cell.getColumnIndex()).getStringCellValue(), cell.getStringCellValue());
                    assertNotNull(cell.getCellComment(), template.getKey() + ":" + cell.getStringCellValue());
                }
                assertNotNull(after.getSheet("填写说明"));
                assertNotNull(after.getSheet("字典参考"));
            }
            assertTrue(util(template.getValue(), template.getKey())
                .importExcel(new ByteArrayInputStream(enhanced.getContentAsByteArray())).isEmpty());
        }
    }

    @Test void manualTemplatesKeepBusinessSheetsAndRefreshActiveDictionaryOptions() throws Exception
    {
        ISfDictDataService dictionaries = mock(ISfDictDataService.class);
        SfImportTemplateService templates = new SfImportTemplateService();
        org.springframework.test.util.ReflectionTestUtils.setField(templates, "menuMapper", mock(com.liangyu.system.mapper.SysMenuMapper.class));
        ReflectionTestUtils.setField(templates, "dictDataService", dictionaries);
        when(dictionaries.selectDictDataByType(144L, "witness_point"))
            .thenReturn(List.of(dict("现有见证", "0"), dict("已停用", "1")))
            .thenReturn(List.of(dict("更新后的见证", "0")));
        SfWitnessPointTemplateServiceImpl witness = new SfWitnessPointTemplateServiceImpl();
        SfComponentPlanServiceImpl component = new SfComponentPlanServiceImpl();
        SfDispatchPlanServiceImpl dispatch = new SfDispatchPlanServiceImpl();
        for (Object target : List.of(witness, component, dispatch)) ReflectionTestUtils.setField(target, "importTemplateService", templates);
        MockHttpServletResponse response = new MockHttpServletResponse();
        witness.writeImportTemplate(response);
        try (Workbook workbook = WorkbookFactory.create(new ByteArrayInputStream(response.getContentAsByteArray())))
        {
            assertEquals("见证点模板明细", workbook.getSheetName(0));
            String references = workbook.getSheet("字典参考").getRow(3).getCell(1).getStringCellValue();
            assertEquals("现有见证", references);
            assertEquals(3, workbook.getSheetAt(0).getDataValidations().size());
            assertTrue(workbook.getSheetAt(0).getDataValidations().stream()
                .filter(validation -> validation.getRegions().getCellRangeAddresses()[0].getFirstColumn() == 4)
                .noneMatch(DataValidation::getShowErrorBox));
        }
        response = new MockHttpServletResponse();
        witness.writeImportTemplate(response);
        try (Workbook workbook = WorkbookFactory.create(new ByteArrayInputStream(response.getContentAsByteArray())))
        {
            assertEquals("更新后的见证", workbook.getSheet("字典参考").getRow(3).getCell(1).getStringCellValue());
        }
        response = new MockHttpServletResponse();
        component.writeImportTemplate(response);
        try (Workbook workbook = WorkbookFactory.create(new ByteArrayInputStream(response.getContentAsByteArray())))
        {
            assertEquals("部套件计划", workbook.getSheetName(0));
            assertEquals(7, workbook.getSheetAt(0).getRow(0).getLastCellNum());
        }
        response = new MockHttpServletResponse();
        dispatch.writeImportTemplate(response);
        try (Workbook workbook = WorkbookFactory.create(new ByteArrayInputStream(response.getContentAsByteArray())))
        {
            assertEquals(2, workbook.getNumberOfSheets());
            assertEquals(List.of("制造作业计划", "填写说明"),
                java.util.stream.IntStream.range(0, 2).mapToObj(workbook::getSheetName).toList());
            assertNull(workbook.getSheet("字典参考"));
            assertNull(workbook.getSheet("行动项跟踪"));
        }
    }

    @Test void workContactServiceActuallyDecoratesDownloadedTemplate() throws Exception
    {
        SfWorkContactServiceImpl contact = new SfWorkContactServiceImpl();
        ReflectionTestUtils.setField(contact, "importTemplateService", service());
        MockHttpServletResponse response = new MockHttpServletResponse();
        contact.writeImportTemplate(response);
        try (Workbook workbook = WorkbookFactory.create(new ByteArrayInputStream(response.getContentAsByteArray())))
        {
            assertNotNull(workbook.getSheet("填写说明"));
            assertNotNull(workbook.getSheet("字典参考"));
            assertEquals(9, workbook.getSheetAt(0).getRow(0).getLastCellNum());
        }
    }

    @Test void businessReferencesUseResolvedMenuScopeWithoutGlobalFallback() throws Exception
    {
        SfImportTemplateService templates = service();
        ISfDictDataService dictionaries = mock(ISfDictDataService.class);
        com.liangyu.system.mapper.SysMenuMapper menus = mock(com.liangyu.system.mapper.SysMenuMapper.class);
        com.liangyu.common.core.domain.entity.SysMenu agreement = new com.liangyu.common.core.domain.entity.SysMenu();
        agreement.setMenuId(987L);
        agreement.setMenuType("C");
        agreement.setPerms("basicSettings:supervisionAgreement:list");
        when(menus.selectMenuList(any())).thenReturn(List.of(agreement));
        ReflectionTestUtils.setField(templates, "dictDataService", dictionaries);
        ReflectionTestUtils.setField(templates, "menuMapper", menus);
        try (Workbook workbook = new org.apache.poi.xssf.usermodel.XSSFWorkbook())
        {
            workbook.createSheet("业务").createRow(0).createCell(0).setCellValue("监理方");
            templates.decorate(workbook, "agreement");
        }
        verify(dictionaries).selectDictDataByType(987L, "supervisor_party");
        verify(dictionaries, never()).selectDictDataByDictType(any());
        clearInvocations(dictionaries);
        when(menus.selectMenuList(any())).thenReturn(List.of());
        try (Workbook workbook = new org.apache.poi.xssf.usermodel.XSSFWorkbook())
        {
            workbook.createSheet("业务");
            templates.decorate(workbook, "agreement");
        }
        verifyNoInteractions(dictionaries);
    }

    private SfImportTemplateService service()
    {
        SfImportTemplateService service = new SfImportTemplateService();
        ReflectionTestUtils.setField(service, "menuMapper", mock(com.liangyu.system.mapper.SysMenuMapper.class));
        ReflectionTestUtils.setField(service, "dictDataService", mock(ISfDictDataService.class));
        return service;
    }

    private ExcelUtil<?> util(Class<?> type, String menu)
    {
        ExcelUtil<?> util = new ExcelUtil<>(type);
        if ("role".equals(menu)) util.showColumn("roleName", "remark", "status");
        if ("user".equals(menu)) util.showColumn("userName", "nickName", "sex", "roleName", "phonenumber", "email", "userType", "companyName", "deptName", "activeFlag");
        return util;
    }

    private SfDictData dict(String label, String status)
    {
        SfDictData data = new SfDictData(); data.setDictLabel(label); data.setStatus(status); return data;
    }
}
