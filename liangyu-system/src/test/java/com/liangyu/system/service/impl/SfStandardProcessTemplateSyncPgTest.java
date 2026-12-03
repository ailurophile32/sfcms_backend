package com.liangyu.system.service.impl;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import java.util.List;
import java.util.UUID;
import org.apache.ibatis.datasource.unpooled.UnpooledDataSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.mybatis.spring.SqlSessionFactoryBean;
import org.mybatis.spring.SqlSessionTemplate;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.annotation.AnnotationTransactionAttributeSource;
import org.springframework.transaction.interceptor.TransactionInterceptor;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.system.domain.dto.SfStandardProcessTemplateSync.*;
import com.liangyu.system.mapper.SfStandardProcessTemplateSyncMapper;

/** 在开发库创建本测试独有schema后销毁；绝不改public的模板、字典或用户数据。 */
@EnabledIfEnvironmentVariable(named="SFJ_TEMPLATE_TEST_ENABLED", matches="1")
class SfStandardProcessTemplateSyncPgTest
{
    String schema;
    JdbcTemplate admin;
    JdbcTemplate jdbc;
    DataSourceTransactionManager manager;
    SfStandardProcessTemplateSyncMapper mapper;
    SfStandardProcessTemplateSyncService service;

    @BeforeEach void setup() throws Exception
    {
        String url=System.getenv("SFJ_TEMPLATE_TEST_URL"), user=System.getenv("SFJ_TEMPLATE_TEST_USER"), password=System.getenv("SFJ_TEMPLATE_TEST_PASSWORD");
        admin=new JdbcTemplate(new UnpooledDataSource("org.postgresql.Driver",url,user,password));
        assertEquals("sfjzcms_dev",admin.queryForObject("select current_database()",String.class));
        schema="sf_template_sync_test_"+UUID.randomUUID().toString().replace("-","");
        admin.execute("create schema "+schema);
        String isolated=url.contains("currentSchema=")?url.replaceAll("currentSchema=[^&]*","currentSchema="+schema):url+(url.contains("?")?"&":"?")+"currentSchema="+schema;
        var dataSource=new UnpooledDataSource("org.postgresql.Driver",isolated,user,password);
        jdbc=new JdbcTemplate(dataSource);assertEquals(schema,jdbc.queryForObject("select current_schema()",String.class));
        jdbc.execute("create table sf_standard_process_template(template_id bigint primary key,product_type varchar(100),component_name varchar(100),work_area varchar(100),process_name varchar(255),standard_cycle varchar,del_flag varchar(20) default '0')");
        jdbc.execute("create table sf_witness_point_template(template_id bigint primary key,product_type varchar(100),component_name varchar(100),is_nuclear varchar(1),work_area_value varchar(100),work_area_name varchar(100),plan_process_value varchar(100),plan_process_name varchar(255),witness_point_value varchar(100),witness_point_name varchar(255),match_offset integer,del_flag varchar(20) default '0',create_user_id bigint,create_by varchar(64),create_time timestamp default current_timestamp,update_user_id bigint,update_by varchar(64),update_time timestamp,remark varchar(500),unique(product_type,is_nuclear,work_area_value,component_name,witness_point_value,plan_process_value,del_flag))");
        jdbc.execute("create table sf_dict_type(dict_id bigint primary key,dict_type varchar(100),menu_id bigint,status varchar(1),del_flag varchar(20),update_user_id bigint,update_by varchar(64),update_time timestamp)");
        jdbc.execute("create table sf_dict_data(dict_code bigint primary key,dict_id bigint,dict_label varchar(100),dict_value varchar(100),status varchar(1),del_flag varchar(20),update_user_id bigint,update_by varchar(64),update_time timestamp,unique(dict_id,dict_value))");
        jdbc.execute("create table sf_dict_ref(dict_id bigint,menu_id bigint)");
        jdbc.execute("create table sys_menu(menu_id bigint,menu_name varchar(100))");
        jdbc.update("insert into sys_menu values(144,'见证点模板'),(300,'共用字典页面')");
        jdbc.update("insert into sf_dict_type(dict_id,dict_type,menu_id,status,del_flag) values(1,'work_area',144,'0','0'),(3,'plan_process',144,'0','0')");
        jdbc.update("insert into sf_dict_ref values(1,300)");
        jdbc.update("insert into sf_dict_data(dict_code,dict_id,dict_label,dict_value,status,del_flag) values(21,1,'旧工区','a','0','0'),(22,3,'旧工序','p','0','0')");
        jdbc.update("insert into sf_standard_process_template(template_id,product_type,component_name,work_area,process_name,standard_cycle) values(10,'产品','定子','工区','工序','0.123000')");
        for(int i=1;i<=2;i++)jdbc.update("insert into sf_witness_point_template(template_id,product_type,component_name,is_nuclear,work_area_value,work_area_name,plan_process_value,plan_process_name,witness_point_value,witness_point_name,match_offset,create_user_id,create_by,remark) values(?,'旧产品','旧部件','0','a','旧工区','p','旧工序',?,'见证点',2,9,'creator','保留备注')",i,"w"+i);
        manager=new DataSourceTransactionManager(dataSource);
        var factory=new SqlSessionFactoryBean();factory.setDataSource(dataSource);
        factory.setMapperLocations(new ClassPathResource("mapper/system/SfWitnessPointTemplateMapper.xml"),new ClassPathResource("mapper/system/SfStandardProcessTemplateMapper.xml"),new ClassPathResource("mapper/system/SfStandardProcessTemplateSyncMapper.xml"));
        mapper=new SqlSessionTemplate(factory.getObject()).getMapper(SfStandardProcessTemplateSyncMapper.class);
        service=proxy(mapper);
    }
    @AfterEach void cleanup()
    {
        if(schema!=null)
        {
            assertTrue(schema.matches("sf_template_sync_test_[a-f0-9]{32}"));
            admin.execute("drop schema if exists "+schema+" cascade");
            assertEquals(0,admin.queryForObject("select count(*) from pg_namespace where nspname=?",Integer.class,schema));
        }
    }
    SfStandardProcessTemplateSyncService proxy(SfStandardProcessTemplateSyncMapper target)
    {
        var proxy=new ProxyFactory(new SfStandardProcessTemplateSyncService(target));
        proxy.addAdvice(new TransactionInterceptor(manager,new AnnotationTransactionAttributeSource()));
        return (SfStandardProcessTemplateSyncService)proxy.getProxy();
    }
    Request request()
    {
        return new Request(service.preview().version(),List.of(new Mapping("productType","旧产品",10L),new Mapping("componentName","旧部件",10L),new Mapping("workArea","旧工区",10L),new Mapping("processName","旧工序",10L)));
    }
    Object allRows()
    {
        return List.of(jdbc.queryForList("select * from sf_witness_point_template order by template_id"),jdbc.queryForList("select * from sf_dict_data order by dict_code"),jdbc.queryForList("select * from sf_dict_type order by dict_id"));
    }
    @Test void realMapperUpdatesNamesAndAuditButNeverCodesOrStandardOrDeletedHistory()
    {
        jdbc.update("update sf_witness_point_template set work_area_name='a',plan_process_name='p' where template_id=2");
        jdbc.update("update sf_dict_data set status='1' where dict_code=22");
        jdbc.update("insert into sf_witness_point_template(template_id,product_type,component_name,is_nuclear,work_area_value,work_area_name,plan_process_value,plan_process_name,witness_point_value,witness_point_name,match_offset,del_flag) values(3,'已删产品','已删部件','0','a','旧工区','p','旧工序','w3','见证点',2,'3')");
        var deleted=jdbc.queryForMap("select * from sf_witness_point_template where template_id=3");
        var standard=jdbc.queryForList("select * from sf_standard_process_template");
        var original=allRows();var preview=service.preview();assertEquals(4,preview.fields().size());assertEquals(2,preview.fields().get(0).sources().get(0).templateCount());assertNull(preview.fields().get(0).sources().get(0).blockedReason());assertEquals("旧工序",preview.fields().get(3).sources().get(0).source());assertEquals(List.of("共用字典页面"),preview.sharedMenus());assertEquals(original,allRows());
        var request=request();assertTrue(service.check(request).conflicts().isEmpty());assertEquals(original,allRows());
        var result=service.synchronize(request,7L,"operator");assertEquals(2,result.updatedTemplates());assertEquals(2,result.renamedDictionaryItems());
        var row=jdbc.queryForMap("select * from sf_witness_point_template where template_id=1");
        assertEquals("产品",row.get("product_type"));assertEquals("定子",row.get("component_name"));assertEquals("工区",row.get("work_area_name"));assertEquals("工序",row.get("plan_process_name"));
        assertEquals("a",row.get("work_area_value"));assertEquals("p",row.get("plan_process_value"));assertEquals("w1",row.get("witness_point_value"));assertEquals("见证点",row.get("witness_point_name"));
        assertEquals(2,row.get("match_offset"));assertEquals("0",row.get("is_nuclear"));assertEquals("保留备注",row.get("remark"));assertEquals("creator",row.get("create_by"));assertEquals(7L,row.get("update_user_id"));assertEquals("operator",row.get("update_by"));
        assertEquals("a",jdbc.queryForObject("select dict_value from sf_dict_data where dict_code=21",String.class));assertEquals("工区",jdbc.queryForObject("select dict_label from sf_dict_data where dict_code=21",String.class));
        assertEquals("1",jdbc.queryForObject("select status from sf_dict_data where dict_code=22",String.class));
        assertEquals(2,jdbc.queryForObject("select count(*) from sf_dict_type where update_by='operator'",Integer.class));
        assertEquals(deleted,jdbc.queryForMap("select * from sf_witness_point_template where template_id=3"));assertEquals(standard,jdbc.queryForList("select * from sf_standard_process_template"));assertEquals(0,service.preview().affectedTemplates());
        assertThrows(ServiceException.class,()->service.synchronize(request,7L,"operator"));
    }
    @Test void postDictionaryFailureRollsBackStagedProductsLabelsAndAudits()
    {
        var wrapped=mock(SfStandardProcessTemplateSyncMapper.class,org.mockito.AdditionalAnswers.delegatesTo(mapper));
        doAnswer(invocation->{
            assertEquals("工区",jdbc.queryForObject("select dict_label from sf_dict_data where dict_code=21",String.class));
            assertTrue(jdbc.queryForObject("select product_type from sf_witness_point_template where template_id=1",String.class).startsWith("__sync_"));
            throw new IllegalStateException("故障注入：模板写入失败");
        }).when(wrapped).updateTemplates(anyList(),anyLong(),anyString());
        var before=allRows();var request=request();assertThrows(IllegalStateException.class,()->proxy(wrapped).synchronize(request,7L,"operator"));assertEquals(before,allRows());
    }
    @Test void finalDuplicateAndStaleRequestsAreRejectedWithoutPartialWrites()
    {
        jdbc.update("update sf_witness_point_template set product_type='另一产品',witness_point_value='w1' where template_id=2");
        var before=allRows();var request=new Request(service.preview().version(),List.of(new Mapping("productType","旧产品",10L),new Mapping("productType","另一产品",10L)));assertFalse(service.check(request).conflicts().isEmpty());assertThrows(ServiceException.class,()->service.synchronize(request,7L,"operator"));assertEquals(before,allRows());
        jdbc.update("update sf_dict_data set dict_label='后台修改' where dict_code=21");var changed=allRows();assertThrows(ServiceException.class,()->service.synchronize(request,7L,"operator"));assertEquals(changed,allRows());
    }
    @Test void legalProductNameSwapWorksWithNonDeferredUniqueIndex()
    {
        jdbc.update("update sf_witness_point_template set product_type=case template_id when 1 then '产品甲' else '产品乙' end,component_name='定子',witness_point_value='同一见证点'");
        jdbc.update("update sf_standard_process_template set product_type='产品甲' where template_id=10");
        jdbc.update("insert into sf_standard_process_template(template_id,product_type,component_name,work_area,process_name) values(11,'产品乙','定子','工区','工序')");
        var preview=service.preview();var request=new Request(preview.version(),List.of(new Mapping("productType","产品甲",11L),new Mapping("productType","产品乙",10L)));
        assertTrue(service.check(request).conflicts().isEmpty());assertEquals(2,service.synchronize(request,7L,"operator").updatedTemplates());
        assertEquals(List.of("产品乙","产品甲"),jdbc.queryForList("select product_type from sf_witness_point_template order by template_id",String.class));
    }
    @Test void onlyOneProductMappingCommitsWithoutTouchingUnselectedFieldsOrDictionaries()
    {
        jdbc.update("update sf_witness_point_template set work_area_name='a',plan_process_name='p' where template_id=2");
        var dictionaries=jdbc.queryForList("select * from sf_dict_data order by dict_code");
        var types=jdbc.queryForList("select * from sf_dict_type order by dict_id");
        var old=jdbc.queryForMap("select * from sf_witness_point_template where template_id=2");
        var request=new Request(service.preview().version(),List.of(new Mapping("productType","旧产品",10L)));
        assertTrue(service.check(request).conflicts().isEmpty());assertEquals(2,service.synchronize(request,7L,"operator").updatedTemplates());
        var now=jdbc.queryForMap("select * from sf_witness_point_template where template_id=2");
        for(String key:old.keySet())if(!List.of("product_type","update_by","update_user_id","update_time").contains(key))assertEquals(old.get(key),now.get(key),key);
        assertEquals("产品",now.get("product_type"));assertEquals(dictionaries,jdbc.queryForList("select * from sf_dict_data order by dict_code"));assertEquals(types,jdbc.queryForList("select * from sf_dict_type order by dict_id"));
        var preview=service.preview();assertTrue(preview.fields().get(0).sources().isEmpty());assertFalse(preview.fields().get(1).sources().isEmpty());
    }
    @Test void oneDictionaryMappingCommitsEvenWithIncompleteOtherNamesAndRefreshesOnlyItsSnapshots()
    {
        jdbc.update("update sf_witness_point_template set work_area_name='a',plan_process_name='p' where template_id=2");
        var old=jdbc.queryForMap("select * from sf_witness_point_template where template_id=2");
        var request=new Request(service.preview().version(),List.of(new Mapping("workArea","旧工区",10L)));
        var result=service.synchronize(request,7L,"operator");assertEquals(2,result.updatedTemplates());assertEquals(1,result.renamedDictionaryItems());
        var now=jdbc.queryForMap("select * from sf_witness_point_template where template_id=2");
        for(String key:old.keySet())if(!List.of("work_area_name","update_by","update_user_id","update_time").contains(key))assertEquals(old.get(key),now.get(key),key);
        assertEquals("工区",now.get("work_area_name"));assertEquals("a",now.get("work_area_value"));
        assertEquals("旧工序",jdbc.queryForObject("select dict_label from sf_dict_data where dict_code=22",String.class));
        assertTrue(service.preview().fields().get(2).sources().isEmpty());assertFalse(service.preview().fields().get(3).sources().isEmpty());
    }
}
