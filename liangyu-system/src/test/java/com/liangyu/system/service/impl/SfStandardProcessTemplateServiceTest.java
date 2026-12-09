package com.liangyu.system.service.impl;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import java.io.ByteArrayOutputStream;
import java.util.List;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.system.domain.SfStandardProcessTemplate;
import com.liangyu.system.mapper.SfStandardProcessTemplateMapper;
import com.liangyu.system.registry.TableConfigurationRegistry;

class SfStandardProcessTemplateServiceTest
{
    @Test
    void incrementalImportOnlyInsertsAndCountsDatabaseConflicts() throws Exception
    {
        var mapper=mock(SfStandardProcessTemplateMapper.class);
        when(mapper.insertIncremental(anyList())).thenReturn(0);
        var service=new SfStandardProcessTemplateService(mapper);
        try(var workbook=new XSSFWorkbook())
        {
            var sheet=workbook.createSheet("标准周期"); sheet.createRow(0).createCell(0).setCellValue("产品类型");
            var row=sheet.createRow(1);
            row.createCell(0).setCellValue("产品"); row.createCell(1).setCellValue("工序");
            row.createCell(5).setCellValue("未登记字典的工区文本"); row.createCell(10).setCellValue(3.5);
            var bytes=new ByteArrayOutputStream(); workbook.write(bytes);
            var result=service.importData(new MockMultipartFile("file","模板.xlsx",null,bytes.toByteArray()),1L,"admin");
            assertEquals("success",result.get("status")); assertEquals(0,result.get("created"));
            assertEquals(1,result.get("existingCount"));
            assertEquals(0,result.get("fileDuplicateCount")); assertEquals(1,result.get("databaseExistingCount"));
            assertTrue(String.valueOf(result.get("message")).contains("文件内重复跳过 0 条，库内已有跳过 1 条"));
            verify(mapper).insertIncremental(argThat(rows->rows.get(0).getCreateUserId()==1L
                && rows.get(0).getWorkArea().equals("未登记字典的工区文本")));
            verifyNoMoreInteractions(mapper);
        }
    }

    @Test
    void validatesManualInputsAndSortWhitelist()
    {
        var record=new SfStandardProcessTemplate();
        record.setProductType(" 产品 "); record.setComponentName("定子"); record.setProcessName(" 工序 ");
        record.setWorkArea(" 文本区 "); record.setStandardCycle("0.25");
        SfStandardProcessTemplateService.normalizeAndValidate(record);
        assertEquals("产品",record.getProductType()); assertEquals("文本区",record.getWorkArea());
        record.setStandardCycle(null);
        SfStandardProcessTemplateService.normalizeAndValidate(record);
        assertNull(record.getStandardCycle());
        record.setStandardCycle("1.001");
        SfStandardProcessTemplateService.normalizeAndValidate(record);
        assertEquals("1.001",record.getStandardCycle());
        record.setStandardCycle(" 0001.123456789000 ");
        SfStandardProcessTemplateService.normalizeAndValidate(record);
        assertEquals("0001.123456789000",record.getStandardCycle());
        assertEquals("string",new SfStandardProcessTemplateService(mock(SfStandardProcessTemplateMapper.class)).meta().get("cycleType"));
        assertEquals("template_id asc",SfStandardProcessTemplateService.resolveOrderBy("work_area;drop table x","desc"));
        assertEquals("standard_cycle desc, template_id asc",SfStandardProcessTemplateService.resolveOrderBy("standardCycle","descend"));
    }

    @Test
    void rejectsDuplicateManualSaveAndMissingDetails()
    {
        var mapper=mock(SfStandardProcessTemplateMapper.class); var service=new SfStandardProcessTemplateService(mapper);
        var record=new SfStandardProcessTemplate();
        record.setProductType("产品"); record.setComponentName("定子"); record.setProcessName("工序");
        record.setWorkArea("区"); record.setStandardCycle("1");
        when(mapper.selectDuplicateId(record)).thenReturn(5L);
        assertThrows(ServiceException.class,()->service.save(record,false,1L,"admin"));
        verify(mapper,never()).insert(any());
        assertThrows(ServiceException.class,()->service.detail(99L));
    }

    @Test
    void registersExactlyFiveBusinessColumns()
    {
        assertEquals(List.of("productType","componentName","processName","workArea","standardCycle"),
            List.copyOf(TableConfigurationRegistry.getRegisteredColumnKeys("basic-standard-process-template")));
    }

    @Test
    void incompleteGroupOnlyWarnsAndItsWorkbookCanBeCompletedAndReimported(@org.junit.jupiter.api.io.TempDir java.nio.file.Path profile) throws Exception
    {
        String oldProfile=com.liangyu.common.config.LiangYuConfig.getProfile();
        Object oldBeans=org.springframework.test.util.ReflectionTestUtils.getField(com.liangyu.common.utils.spring.SpringUtils.class,"beanFactory");
        String[] properties={"security.integrity.active-key-id","security.integrity.plan-key-id","security.integrity.key-ring"};
        String[] previous=java.util.Arrays.stream(properties).map(System::getProperty).toArray(String[]::new);
        var key=new byte[32]; new java.security.SecureRandom().nextBytes(key);
        System.setProperty(properties[0],"test"); System.setProperty(properties[1],"test");
        System.setProperty(properties[2],"test="+java.util.Base64.getEncoder().encodeToString(key));
        new com.liangyu.common.config.LiangYuConfig().setProfile(profile.toString());
        org.springframework.test.util.ReflectionTestUtils.setField(com.liangyu.common.utils.spring.SpringUtils.class,"beanFactory",null);
        try(var workbook=new XSSFWorkbook())
        {
            var mapper=mock(SfStandardProcessTemplateMapper.class); when(mapper.insertIncremental(anyList())).thenReturn(1);
            var service=new SfStandardProcessTemplateService(mapper);
            var sheet=workbook.createSheet("标准周期"); sheet.createRow(0).createCell(0).setCellValue("原始标题");
            var row=sheet.createRow(1); row.createCell(0).setCellValue("产品"); row.createCell(1).setCellValue("缺工区的工序"); row.createCell(10).setCellValue(2);
            row.getCell(1).setCellFormula("\"不应在服务器重算的工序\""); row.getCell(1).setCellValue("缺工区的工序");
            row.createCell(2).setCellFormula("1+1");
            row.getCell(10).setCellFormula("99"); row.getCell(10).setCellValue(2);
            row.createCell(12).setCellValue("有效转子工序"); row.createCell(16).setCellValue("文本工区"); row.createCell(21).setCellValue(3);
            var output=new ByteArrayOutputStream(); workbook.write(output);
            var result=service.importData(new MockMultipartFile("file","原始文件.xlsx",null,output.toByteArray()),1L,"admin");
            assertEquals("partial",result.get("status")); assertEquals(1,result.get("created")); assertEquals(0,result.get("invalidGroupCount"));
            assertEquals(1,result.get("incompleteGroupCount")); assertEquals(1,result.get("warningCount"));
            assertEquals(1,result.get("success")); assertEquals(0,result.get("skipped"));
            assertEquals(0,result.get("failedCount")); assertEquals(false,result.get("failed")); assertEquals(0,result.get("errorCount"));
            assertTrue(String.valueOf(result.get("message")).contains("不完整数据已跳过 1 组"));
            verify(mapper).insertIncremental(argThat(rows->rows.size()==1 && rows.get(0).getComponentName().equals("转子")));
            assertNull(result.get("errorFileName"));
            assertNotNull(result.get("warningFileName"),String.valueOf(result.get("message")));
            var saved=profile.resolve("download").resolve(String.valueOf(result.get("warningFileName")));
            try(var original=org.apache.poi.ss.usermodel.WorkbookFactory.create(saved.toFile()))
            {
                var business=original.getSheet("标准周期");
                assertEquals("原始标题",business.getRow(0).getCell(0).getStringCellValue());
                assertEquals("有效转子工序",business.getRow(1).getCell(12).getStringCellValue());
                assertEquals("导入结果提示",business.getRow(0).getCell(business.getRow(0).getLastCellNum()-1).getStringCellValue());
                assertTrue(business.getRow(1).getCell(business.getRow(0).getLastCellNum()-1).getStringCellValue().contains("工区未填写"));
                assertEquals(org.apache.poi.ss.usermodel.FillPatternType.SOLID_FOREGROUND,business.getRow(1).getCell(5).getCellStyle().getFillPattern());
                assertNotNull(original.getSheet("导入错误标注"));
                business.getRow(1).getCell(5).setCellValue("修复工区");
                var corrected=new ByteArrayOutputStream(); original.write(corrected);
                var parsed=com.liangyu.system.utils.StandardProcessTemplateExcel.parse(corrected.toByteArray(),"修复.xlsx");
                assertEquals(2,parsed.rows().size()); assertTrue(parsed.errors().isEmpty());
                assertEquals("缺工区的工序",parsed.rows().get(0).getProcessName());
                assertEquals("2",parsed.rows().get(0).getStandardCycle());
                var retried=service.importData(new MockMultipartFile("file","修复.xlsx",null,corrected.toByteArray()),1L,"admin");
                assertEquals("success",retried.get("status"));
                verify(mapper).insertIncremental(argThat(rows->rows.size()==2));
                // 兼容用户之前下载的“额外提示”列，重导后升级标题且不叠加标注列。
                business.getRow(0).getCell(business.getRow(0).getLastCellNum()-1).setCellValue("额外提示");
                business.getRow(1).getCell(5).setBlank();
                var stillIncomplete=new ByteArrayOutputStream(); original.write(stillIncomplete);
                var again=service.importData(new MockMultipartFile("file","仍有空数据.xlsx",null,stillIncomplete.toByteArray()),1L,"admin");
                assertEquals("partial",again.get("status"));
                assertNotNull(again.get("warningFileName"),String.valueOf(again.get("message")));
                try(var remarked=org.apache.poi.ss.usermodel.WorkbookFactory.create(profile.resolve("download").resolve(String.valueOf(again.get("warningFileName"))).toFile()))
                {
                    assertEquals(business.getRow(0).getLastCellNum(),remarked.getSheet("标准周期").getRow(0).getLastCellNum());
                    assertEquals("导入结果提示",remarked.getSheet("标准周期").getRow(0).getCell(business.getRow(0).getLastCellNum()-1).getStringCellValue());
                }
            }
            try(var repeated=new XSSFWorkbook())
            {
                var repeatedSheet=repeated.createSheet("标准周期"); repeatedSheet.createRow(0).createCell(0).setCellValue("产品类型");
                for(int i=1;i<=103;i++)
                {
                    var current=repeatedSheet.createRow(i); current.createCell(0).setCellValue("重复测试产品");
                    current.createCell(1).setCellValue(i<=68?"重复工序":"缺工区工序"+i);
                    if(i<=68) current.createCell(5).setCellValue("测试工区");
                    current.createCell(10).setCellValue(i==1?"0.123000":"99.999");
                }
                var repeatedBytes=new ByteArrayOutputStream(); repeated.write(repeatedBytes);
                var repeatedResult=service.importData(new MockMultipartFile("file","67条重复.xlsx",null,repeatedBytes.toByteArray()),1L,"admin");
                assertEquals("partial",repeatedResult.get("status")); assertEquals(1,repeatedResult.get("created"));
                assertEquals(67,repeatedResult.get("fileDuplicateCount")); assertEquals(0,repeatedResult.get("databaseExistingCount"));
                assertEquals(35,repeatedResult.get("incompleteGroupCount")); assertEquals(102,repeatedResult.get("warningCount"));
                assertEquals(0,repeatedResult.get("errorCount")); assertEquals(0,repeatedResult.get("failedCount"));
                assertTrue(String.valueOf(repeatedResult.get("message")).contains("文件内重复跳过 67 条，库内已有跳过 0 条"));
                assertTrue(String.valueOf(repeatedResult.get("message")).contains("不完整数据已跳过 35 组"));
                try(var report=org.apache.poi.ss.usermodel.WorkbookFactory.create(profile.resolve("download").resolve(String.valueOf(repeatedResult.get("warningFileName"))).toFile()))
                {
                    var details=report.getSheet("导入错误标注");
                    assertEquals(102,details.getLastRowNum(),"文件需保留全部67条重复和35组缺项，不能受API前100项截断影响");
                    assertEquals("导入结果提示",details.getRow(0).getCell(3).getStringCellValue());
                    for(int i=1;i<=67;i++)
                    {
                        assertEquals(i+2,details.getRow(i).getCell(1).getNumericCellValue());
                        assertEquals("定子·工序（B列）",details.getRow(i).getCell(2).getStringCellValue());
                        assertTrue(details.getRow(i).getCell(3).getStringCellValue().contains("文件内重复"));
                        assertTrue(details.getRow(i).getCell(3).getStringCellValue().contains("第 2 行"));
                        assertTrue(details.getRow(i).getCell(3).getStringCellValue().contains(
                            "第 " + (i+2) + " 行（B" + (i+2) + "，定子）与第 2 行（B2，定子）重复"));
                    }
                    var marked=report.getSheet("标准周期");
                    assertEquals("导入结果提示",marked.getRow(0).getCell(marked.getRow(0).getLastCellNum()-1).getStringCellValue());
                    assertEquals("0.123000",marked.getRow(1).getCell(10).getStringCellValue());
                    var reimport=new ByteArrayOutputStream(); report.write(reimport);
                    var reparsed=com.liangyu.system.utils.StandardProcessTemplateExcel.parse(reimport.toByteArray(),"再次导入.xlsx");
                    assertEquals(67,reparsed.duplicateGroups()); assertEquals(35,reparsed.incompleteGroups());
                    assertTrue(reparsed.errors().isEmpty()); assertEquals("0.123000",reparsed.rows().get(0).getStandardCycle());
                }
            }
        }
        finally
        {
            new com.liangyu.common.config.LiangYuConfig().setProfile(oldProfile);
            org.springframework.test.util.ReflectionTestUtils.setField(com.liangyu.common.utils.spring.SpringUtils.class,"beanFactory",oldBeans);
            for(int i=0;i<properties.length;i++)
                if(previous[i]==null) System.clearProperty(properties[i]); else System.setProperty(properties[i],previous[i]);
        }
    }
}
