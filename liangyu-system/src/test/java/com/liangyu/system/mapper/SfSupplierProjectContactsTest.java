package com.liangyu.system.mapper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.apache.ibatis.builder.xml.XMLMapperBuilder;
import org.apache.ibatis.datasource.unpooled.UnpooledDataSource;
import org.apache.ibatis.mapping.Environment;
import org.apache.ibatis.session.Configuration;
import org.apache.ibatis.session.SqlSessionFactoryBuilder;
import org.apache.ibatis.transaction.jdbc.JdbcTransactionFactory;
import org.junit.jupiter.api.Test;

class SfSupplierProjectContactsTest
{
    @Test
    void badgeAndDetailShareOnlyActiveSupplierContactsOfTheSameProject() throws Exception
    {
        var db = new UnpooledDataSource("org.h2.Driver", "jdbc:h2:mem:supplier_project;MODE=PostgreSQL", "sa", "");
        var config = new Configuration(new Environment("test", new JdbcTransactionFactory(), db));
        String resource = "mapper/system/SfSupplierWitnessPlanMapper.xml";
        try (var xml = getClass().getClassLoader().getResourceAsStream(resource))
        {
            new XMLMapperBuilder(xml, config, resource, config.getSqlFragments()).parse();
        }
        try (var session = new SqlSessionFactoryBuilder().build(config).openSession();
                var sql = session.getConnection().createStatement())
        {
            sql.execute("create table sf_supplier_witness_plan(plan_id bigint, job_no varchar, project_name varchar, "
                    + "del_flag varchar, notice_work_days int, current_notice_id bigint, plan_status int)");
            sql.execute("create table sf_witness_notice(notice_id bigint, del_flag varchar, status int, previous_notice_id bigint)");
            sql.execute("create table sf_work_contact(contact_id bigint, contact_no varchar, job_no varchar, "
                    + "project_name varchar, del_flag varchar, contact_scope int)");
            sql.execute("""
                    insert into sf_supplier_witness_plan(plan_id,job_no,project_name,del_flag) values
                    (1,'J','A','0'),(2,'J','A','0'),(3,'J','B','0'),(4,'K','A','0'),(5,'','','0')
                    """);
            sql.execute("""
                    insert into sf_work_contact values
                    (10,'C10','J','A','0',0),(11,'C11','J','A','0',0),(12,'C12','J','B','1',0),
                    (13,'C13','K','A','0',1),(14,'C14','','','0',0)
                    """);
            var mapper = session.getMapper(SfSupplierWitnessPlanMapper.class);
            for (long id : List.of(1L, 2L, 3L, 4L, 5L))
            {
                var plan = mapper.selectSupplierWitnessPlanById(id);
                var contacts = mapper.selectLinkedWorkContacts(id);
                assertEquals(id <= 2, plan.getHasLinkedWorkContact());
                if (id <= 2)
                    assertEquals(List.of("C11", "C10"), contacts.stream().map(row -> row.get("contactNo")).toList());
                else
                    assertTrue(contacts.isEmpty());
            }
        }
    }
}
