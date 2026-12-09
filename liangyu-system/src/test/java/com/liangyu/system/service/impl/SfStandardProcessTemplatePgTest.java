package com.liangyu.system.service.impl;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import java.io.ByteArrayOutputStream;
import java.util.UUID;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import org.apache.ibatis.datasource.unpooled.UnpooledDataSource;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.mybatis.spring.SqlSessionFactoryBean;
import org.mybatis.spring.SqlSessionTemplate;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.transaction.annotation.AnnotationTransactionAttributeSource;
import org.springframework.transaction.interceptor.TransactionInterceptor;
import org.springframework.transaction.support.TransactionTemplate;
import com.liangyu.system.domain.SfStandardProcessTemplate;
import com.liangyu.system.mapper.SfStandardProcessTemplateMapper;

/** 显式启用才连接开发库，使用真实 Mapper 与事务；所有 UUID 专属测试数据回滚或清理。 */
@EnabledIfEnvironmentVariable(named="SFJ_TEMPLATE_TEST_ENABLED", matches="1")
class SfStandardProcessTemplatePgTest
{
    private SfStandardProcessTemplateMapper mapper;
    private DataSourceTransactionManager manager;
    private JdbcTemplate jdbc;

    @BeforeEach
    void connect() throws Exception
    {
        var source=new UnpooledDataSource("org.postgresql.Driver",System.getenv("SFJ_TEMPLATE_TEST_URL"),
            System.getenv("SFJ_TEMPLATE_TEST_USER"),System.getenv("SFJ_TEMPLATE_TEST_PASSWORD"));
        jdbc=new JdbcTemplate(source);
        assertEquals("sfjzcms_dev",jdbc.queryForObject("select current_database()",String.class));
        manager=new DataSourceTransactionManager(source);
        var factory=new SqlSessionFactoryBean(); factory.setDataSource(source);
        factory.setMapperLocations(new ClassPathResource("mapper/system/SfStandardProcessTemplateMapper.xml"));
        mapper=new SqlSessionTemplate(factory.getObject()).getMapper(SfStandardProcessTemplateMapper.class);
    }

    private SfStandardProcessTemplateService service(SfStandardProcessTemplateMapper target)
    {
        var proxy=new ProxyFactory(new SfStandardProcessTemplateService(target));
        proxy.addAdvice(new TransactionInterceptor(manager,new AnnotationTransactionAttributeSource()));
        return (SfStandardProcessTemplateService)proxy.getProxy();
    }

    private MockMultipartFile file(String product,int count,double days) throws Exception
    {
        try(var workbook=new XSSFWorkbook())
        {
            var sheet=workbook.createSheet("标准周期"); sheet.createRow(0).createCell(0).setCellValue("产品类型");
            for(int i=0;i<count;i++)
            {
                var row=sheet.createRow(i+1); row.createCell(0).setCellValue(product);
                row.createCell(1).setCellValue("工序"+i); row.createCell(5).setCellValue("自由文本工区"); row.createCell(10).setCellValue(days);
            }
            var bytes=new ByteArrayOutputStream(); workbook.write(bytes);
            return new MockMultipartFile("file","增量测试.xlsx",null,bytes.toByteArray());
        }
    }

    @Test
    void punctuationVariantsPersistWithTheirOwnCyclesAndReimportPreservesAudit() throws Exception
    {
        String product = "template-symbol-" + UUID.randomUUID() + "（Ａ）";
        try (var workbook = new XSSFWorkbook())
        {
            var sheet = workbook.createSheet("标准周期");
            sheet.createRow(0).createCell(0).setCellValue("产品类型");
            for (int i = 0; i < 2; i++)
            {
                var row = sheet.createRow(i + 1);
                row.createCell(0).setCellValue(" " + product + " ");
                row.createCell(45).setCellValue(i == 0 ? " 励磁机去毛，清理 " : " 励磁机去毛、清理 ");
                row.createCell(49).setCellValue(" 金 工（甲） ");
                row.createCell(54).setCellValue(i == 0 ? 1 : 0.5);
            }
            var bytes = new ByteArrayOutputStream();
            workbook.write(bytes);
            var input = new MockMultipartFile("file", "符号回归.xlsx", null, bytes.toByteArray());
            var service = service(mapper);
            new TransactionTemplate(manager).execute(status -> {
                try
                {
                    var imported = service.importData(input, 1L, "template-symbol-test");
                    assertEquals(2, imported.get("created"));
                    assertEquals(0, imported.get("databaseExistingCount"));
                    var before = jdbc.queryForList("select * from sf_standard_process_template where product_type=? order by template_id", product);
                    assertEquals(java.util.List.of("励磁机去毛，清理", "励磁机去毛、清理"),
                        before.stream().map(r -> r.get("process_name")).toList());
                    assertEquals(java.util.List.of("1", "0.5"),
                        before.stream().map(r -> r.get("standard_cycle")).toList());
                    assertTrue(before.stream().allMatch(r -> "金 工（甲）".equals(r.get("work_area"))));
                    var repeated = service.importData(input, 1L, "template-symbol-repeat");
                    assertEquals(0, repeated.get("created"));
                    assertEquals(2, repeated.get("databaseExistingCount"));
                    assertEquals(before, jdbc.queryForList("select * from sf_standard_process_template where product_type=? order by template_id", product));
                }
                catch (Exception e) { throw new RuntimeException(e); }
                finally { status.setRollbackOnly(); }
                return null;
            });
        }
    }

    @Test
    void actualImportCrudAndReimportNeverChangeExistingCycleOrAudit() throws Exception
    {
        String product="template-test-"+UUID.randomUUID();
        var first=file(product,2,1.25); var repeat=file(product,3,99);
        var service=service(mapper);
        new TransactionTemplate(manager).execute(status->{
            try
            {
                assertEquals(2,service.importData(first,1L,"template-test").get("created"));
                var before=jdbc.queryForList("select * from sf_standard_process_template where product_type=? order by template_id",product);
                var second=service.importData(repeat,1L,"template-test");
                assertEquals(1,second.get("created")); assertEquals(2,second.get("existingCount"));
                var after=jdbc.queryForList("select * from sf_standard_process_template where product_type=? and process_name<>'工序2' order by template_id",product);
                assertEquals(before,after,"重复导入不能改变周期、ID或任一审计字段");
                long oldId=((Number)before.get(0).get("template_id")).longValue();
                var edit=service.detail(oldId); edit.setStandardCycle("2.50");
                assertEquals(1,service.save(edit,true,1L,"template-editor"));
                assertEquals("2.50",service.detail(oldId).getStandardCycle());
                assertEquals(1L,service.detail(oldId).getUpdateUserId());
                var query=new SfStandardProcessTemplate(); query.setProductType(product); query.setFilter("自由文本工区");
                assertEquals(3,service.list(query,"standardCycle","desc").size());
                service.delete(new Long[]{oldId},1L,"template-test");
                assertEquals(String.valueOf(oldId),jdbc.queryForObject("select del_flag from sf_standard_process_template where template_id=?",String.class,oldId));
                assertEquals(1,service.importData(first,1L,"template-test").get("created"));
                assertEquals(3L,jdbc.queryForObject("select count(*) from sf_standard_process_template where product_type=? and del_flag='0'",Long.class,product));
            }
            catch(Exception e) { throw new RuntimeException(e); }
            finally { status.setRollbackOnly(); }
            return null;
        });
        assertEquals(0L,jdbc.queryForObject("select count(*) from sf_standard_process_template where product_type=?",Long.class,product));
    }

    @Test
    void optionalCycleCanBeSavedClearedAndImportedWhileExistingRowsRemainUnchanged() throws Exception
    {
        String product="template-optional-"+UUID.randomUUID();
        var service=service(mapper);
        var original=file(product,1,3);
        MockMultipartFile withoutCycle;
        try(var workbook=new XSSFWorkbook(new java.io.ByteArrayInputStream(original.getBytes())))
        {
            var row=workbook.getSheet("标准周期").getRow(1); row.removeCell(row.getCell(10));
            var output=new ByteArrayOutputStream(); workbook.write(output);
            withoutCycle=new MockMultipartFile("file","周期为空.xlsx",null,output.toByteArray());
        }
        var repeated=file(product,1,99);
        new TransactionTemplate(manager).execute(status->{
            try
            {
                var manual=new SfStandardProcessTemplate(); manual.setProductType(product); manual.setComponentName("定子");
                manual.setProcessName("手工工序"); manual.setWorkArea("文本工区");
                assertEquals(1,service.save(manual,false,1L,"optional-test"));
                assertNull(service.detail(manual.getTemplateId()).getStandardCycle());
                manual.setStandardCycle("4.5"); service.save(manual,true,1L,"optional-test");
                manual.setStandardCycle(null); service.save(manual,true,1L,"optional-test");
                assertNull(service.detail(manual.getTemplateId()).getStandardCycle());
                assertEquals(1,service.importData(withoutCycle,1L,"optional-test").get("created"));
                assertEquals(0,service.importData(repeated,1L,"optional-test").get("created"));
                var query=new SfStandardProcessTemplate(); query.setProductType(product);
                var rows=service.list(query,null,null);
                assertEquals(2,rows.size()); assertTrue(rows.stream().allMatch(r->r.getStandardCycle()==null));
                manual.setStandardCycle("0"); service.save(manual,true,1L,"optional-test");
                assertEquals("0",service.detail(manual.getTemplateId()).getStandardCycle());
            }
            catch(Exception e) { throw new RuntimeException(e); }
            finally { status.setRollbackOnly(); }
            return null;
        });
        assertEquals(0L,jdbc.queryForObject("select count(*) from sf_standard_process_template where product_type=?",Long.class,product));
    }

    @Test
    void incompleteGroupsWarnWhileCompleteGroupsWithEmptyCyclesImportIncrementally() throws Exception
    {
        String product="template-hints-"+UUID.randomUUID();
        var service=service(mapper);
        MockMultipartFile mixed, incompleteOnly;
        try(var workbook=new XSSFWorkbook(new java.io.ByteArrayInputStream(file(product,2,1).getBytes())))
        {
            var sheet=workbook.getSheet("标准周期");
            sheet.getRow(1).removeCell(sheet.getRow(1).getCell(10));
            sheet.getRow(2).removeCell(sheet.getRow(2).getCell(5));
            var output=new ByteArrayOutputStream(); workbook.write(output);
            mixed=new MockMultipartFile("file","含空数据.xlsx",null,output.toByteArray());
            sheet.removeRow(sheet.getRow(1));
            output=new ByteArrayOutputStream(); workbook.write(output);
            incompleteOnly=new MockMultipartFile("file","只有空数据.xlsx",null,output.toByteArray());
        }
        new TransactionTemplate(manager).execute(status->{
            try
            {
                var imported=service.importData(mixed,1L,"hints-test");
                assertEquals("partial",imported.get("status")); assertEquals(1,imported.get("created"));
                assertEquals(1,imported.get("warningCount")); assertEquals(0,imported.get("errorCount"));
                assertEquals(1,imported.get("success")); assertEquals(1,imported.get("skipped"));
                assertEquals(0,imported.get("failedCount")); assertEquals(false,imported.get("failed"));
                var before=jdbc.queryForList("select * from sf_standard_process_template where product_type=?",product);
                assertEquals(1,before.size()); assertNull(before.get(0).get("standard_cycle"));
                var repeated=service.importData(mixed,1L,"hints-repeat");
                assertEquals(0,repeated.get("created")); assertEquals(1,repeated.get("existingCount"));
                var skipped=service.importData(incompleteOnly,1L,"hints-test");
                assertEquals("partial",skipped.get("status")); assertEquals(0,skipped.get("created"));
                assertEquals(1,skipped.get("skipped")); assertEquals(0,skipped.get("failedCount"));
                assertEquals(0,skipped.get("errorCount")); assertEquals(1,skipped.get("warningCount"));
                assertEquals(before,jdbc.queryForList("select * from sf_standard_process_template where product_type=?",product));
            }
            catch(Exception e) { throw new RuntimeException(e); }
            finally { status.setRollbackOnly(); }
            return null;
        });
        assertEquals(0L,jdbc.queryForObject("select count(*) from sf_standard_process_template where product_type=?",Long.class,product));
    }

    @Test
    void validationErrorAfterFiveHundredValidRowsPreventsEveryWrite() throws Exception
    {
        String product="template-atomic-"+UUID.randomUUID();
        var valid=file(product,502,1);
        MockMultipartFile invalid;
        try(var workbook=new XSSFWorkbook(new java.io.ByteArrayInputStream(valid.getBytes())))
        {
            workbook.getSheet("标准周期").getRow(502).getCell(10).setCellErrorValue(org.apache.poi.ss.usermodel.FormulaError.VALUE.getCode());
            var output=new ByteArrayOutputStream(); workbook.write(output);
            invalid=new MockMultipartFile("file","含错误的整批.xlsx",null,output.toByteArray());
        }
        var service=service(mapper);
        new TransactionTemplate(manager).execute(status->{
            try
            {
                var seed=new SfStandardProcessTemplate(); seed.setProductType(product); seed.setComponentName("定子");
                seed.setProcessName("工序0"); seed.setWorkArea("自由文本工区"); seed.setStandardCycle("9.5");
                seed.setCreateUserId(1L); seed.setCreateBy("atomic-existing"); mapper.insert(seed);
                var before=jdbc.queryForList("select * from sf_standard_process_template where product_type=?",product);
                var result=service.importData(invalid,1L,"template-test");
                assertEquals("failed",result.get("status")); assertEquals(true,result.get("failed"));
                assertEquals(502,result.get("failedCount")); assertEquals(0,result.get("created"));
                assertEquals(0,result.get("success")); assertEquals(0,result.get("skipped"));
                assertEquals(before,jdbc.queryForList("select * from sf_standard_process_template where product_type=?",product),
                    "后续行校验失败时，前501行不能新增，也不能改变已有记录");
            }
            catch(Exception e) { throw new RuntimeException(e); }
            finally { status.setRollbackOnly(); }
            return null;
        });
        assertEquals(0L,jdbc.queryForObject("select count(*) from sf_standard_process_template where product_type=?",Long.class,product));
    }

    @Test
    void varcharCyclesRoundTripWithoutLosingTextPrecisionAndCanBeFiltered() throws Exception
    {
        String product="template-varchar-"+UUID.randomUUID();
        var service=service(mapper);
        new TransactionTemplate(manager).execute(status->{
            try
            {
                assertEquals("character varying",jdbc.queryForObject("select data_type from information_schema.columns where table_schema='public' and table_name='sf_standard_process_template' and column_name='standard_cycle'",String.class));
                var record=new SfStandardProcessTemplate(); record.setProductType(product); record.setComponentName("定子");
                record.setProcessName("字符串小数"); record.setWorkArea("工区"); record.setStandardCycle("0001.123456789012345678900");
                service.save(record,false,1L,"varchar-test");
                assertEquals("0001.123456789012345678900",service.detail(record.getTemplateId()).getStandardCycle());
                var query=new SfStandardProcessTemplate(); query.setProductType(product); query.setStandardCycle(record.getStandardCycle());
                assertEquals(1,service.list(query,null,null).size());
                record.setStandardCycle("2.5000001"); service.save(record,true,1L,"varchar-test");
                assertEquals("2.5000001",service.detail(record.getTemplateId()).getStandardCycle());
                try(var workbook=new XSSFWorkbook(new java.io.ByteArrayInputStream(file(product,1,1).getBytes())))
                {
                    workbook.getSheet("标准周期").getRow(1).getCell(10).setCellValue("0.123456789012345678900");
                    var output=new ByteArrayOutputStream(); workbook.write(output);
                    var upload=new MockMultipartFile("file","字符串.xlsx",null,output.toByteArray());
                    assertEquals(1,service.importData(upload,1L,"varchar-test").get("created"));
                    assertEquals(0,service.importData(upload,1L,"varchar-repeat").get("created"));
                }
                query.setStandardCycle("0.123456789012345678900");
                assertEquals(1,service.list(query,null,null).size());
            }
            catch(Exception e) { throw new RuntimeException(e); }
            finally { status.setRollbackOnly(); }
            return null;
        });
        assertEquals(0L,jdbc.queryForObject("select count(*) from sf_standard_process_template where product_type=?",Long.class,product));
    }

    @Test
    void secondChunkFailureRollsBackFirstFiveHundredRows() throws Exception
    {
        String product="template-rollback-"+UUID.randomUUID();
        var wrapped=mock(SfStandardProcessTemplateMapper.class);
        var calls=new AtomicInteger(); var inserted=new AtomicInteger();
        when(wrapped.insertIncremental(anyList())).thenAnswer(invocation->{
            if(calls.incrementAndGet()==2) throw new IllegalStateException("故障注入：第二批写入失败");
            int count=mapper.insertIncremental(invocation.getArgument(0)); inserted.addAndGet(count); return count;
        });
        var upload=file(product,501,1);
        assertThrows(IllegalStateException.class,()->service(wrapped).importData(upload,1L,"template-test"));
        assertEquals(500,inserted.get());
        assertEquals(0L,jdbc.queryForObject("select count(*) from sf_standard_process_template where product_type=?",Long.class,product));
    }

    @Test
    void concurrentImportsInsertOnlyOnce() throws Exception
    {
        String product="template-concurrent-"+UUID.randomUUID();
        var upload=file(product,1,1);
        var start=new CountDownLatch(1);
        try(var executor=Executors.newFixedThreadPool(2))
        {
            Callable<Integer> importTask=()->{ start.await(); return (int)service(mapper).importData(upload,1L,"template-test").get("created"); };
            var first=executor.submit(importTask); var second=executor.submit(importTask); start.countDown();
            assertEquals(1,first.get(30,TimeUnit.SECONDS)+second.get(30,TimeUnit.SECONDS));
            assertEquals(1L,jdbc.queryForObject("select count(*) from sf_standard_process_template where product_type=?",Long.class,product));
        }
        finally
        {
            // 仅清理本测试唯一 UUID 产品类型，不接触用户数据。
            jdbc.update("delete from sf_standard_process_template where product_type=?",product);
        }
        assertEquals(0L,jdbc.queryForObject("select count(*) from sf_standard_process_template where product_type=?",Long.class,product));
    }
}
