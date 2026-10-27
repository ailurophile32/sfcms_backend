package com.liangyu.system.mapper;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.apache.ibatis.builder.xml.XMLMapperBuilder;
import org.apache.ibatis.datasource.unpooled.UnpooledDataSource;
import org.apache.ibatis.mapping.Environment;
import org.apache.ibatis.session.Configuration;
import org.apache.ibatis.session.SqlSession;
import org.apache.ibatis.session.SqlSessionFactoryBuilder;
import org.apache.ibatis.transaction.jdbc.JdbcTransactionFactory;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

/**
 * 资料归档计数回归：同一见证点允许附件数超过预期数，缺失项仍按零统计。
 */
class SfDocumentArchiveRecalculateMapperTest
{
    @Test
    @EnabledIfEnvironmentVariable(named = "SFJ_PG_TEST_URL", matches = ".+")
    void multipleAttachmentsAtOnePointDoNotCreateNegativeMissingCount() throws Exception
    {
        var dataSource = new UnpooledDataSource("org.postgresql.Driver",
                System.getenv("SFJ_PG_TEST_URL"),
                System.getenv("SFJ_PG_USERNAME"),
                System.getenv("SFJ_PG_PASSWORD"));
        var configuration = new Configuration(new Environment("test", new JdbcTransactionFactory(), dataSource));
        String resource = "mapper/system/SfDocumentArchiveMapper.xml";
        try (var input = getClass().getClassLoader().getResourceAsStream(resource))
        {
            new XMLMapperBuilder(input, configuration, resource, configuration.getSqlFragments()).parse();
        }
        try (SqlSession session = new SqlSessionFactoryBuilder().build(configuration).openSession(true))
        {
            // 真实 PG 仅使用演练库和会话级临时表，避免测试写入业务表。
            assertEquals("sfjzcms_test", session.getConnection().getCatalog());
            assertEquals("PostgreSQL", session.getConnection().getMetaData().getDatabaseProductName());
            try (var setup = session.getConnection().createStatement())
            {
                setup.execute("""
                        create temporary table sf_document_archive_package (
                          package_id bigint primary key, witness_point_count int,
                          expected_file_count int, uploaded_file_count int,
                          completion_rate decimal(5,2), missing_item_count int,
                          status int, last_upload_time timestamp,
                          update_time timestamp, del_flag varchar(20))
                        """);
                setup.execute("""
                        create temporary table sf_document_archive_point (
                          point_id bigint primary key, package_id bigint,
                          expected_file_count int, uploaded_file_count int,
                          missing_item_note varchar(500), status int, update_time timestamp,
                          del_flag varchar(20))
                        """);
                setup.execute("""
                        create temporary table sf_document_archive_attachment (
                          attachment_id bigint primary key, package_id bigint, point_id bigint,
                          attachment_category int, upload_status int, uploaded_time timestamp,
                          del_flag varchar(20))
                        """);
                setup.execute("insert into sf_document_archive_package (package_id, del_flag) values (1, '0')");
                setup.execute("""
                        insert into sf_document_archive_point
                          (point_id, package_id, expected_file_count, uploaded_file_count, del_flag)
                        values (10, 1, 1, 0, '0')
                        """);
                setup.execute("""
                        insert into sf_document_archive_attachment
                          (attachment_id, package_id, point_id, attachment_category, upload_status, uploaded_time, del_flag)
                        values (100, 1, 10, 0, 1, current_timestamp, '0'),
                               (101, 1, 10, 0, 1, current_timestamp, '0')
                        """);
            }

            var mapper = session.getMapper(SfDocumentArchiveMapper.class);
            assertEquals(1, mapper.recalculatePoint(10L));
            assertEquals(1, mapper.recalculatePackage(1L));
            try (var result = session.getConnection().createStatement().executeQuery("""
                    select expected_file_count, uploaded_file_count, missing_item_count, completion_rate, status
                    from sf_document_archive_package where package_id = 1
                    """))
            {
                result.next();
                assertEquals(1, result.getInt("expected_file_count"));
                assertEquals(2, result.getInt("uploaded_file_count"));
                assertEquals(0, result.getInt("missing_item_count"));
                assertEquals(100, result.getInt("completion_rate"));
                assertEquals(1, result.getInt("status"));
            }

            try (var setup = session.getConnection().createStatement())
            {
                setup.execute("""
                        insert into sf_document_archive_point
                          (point_id, package_id, expected_file_count, uploaded_file_count, del_flag)
                        values (11, 1, 2, 0, '0')
                        """);
                setup.execute("""
                        insert into sf_document_archive_attachment
                          (attachment_id, package_id, point_id, attachment_category, upload_status, uploaded_time, del_flag)
                        values (102, 1, 11, 0, 1, current_timestamp, '0')
                        """);
            }
            assertEquals(1, mapper.recalculatePoint(11L));
            assertEquals(1, mapper.recalculatePackage(1L));
            try (var result = session.getConnection().createStatement().executeQuery("""
                    select expected_file_count, uploaded_file_count, missing_item_count, status
                    from sf_document_archive_package where package_id = 1
                    """))
            {
                result.next();
                assertEquals(3, result.getInt("expected_file_count"));
                assertEquals(3, result.getInt("uploaded_file_count"));
                assertEquals(1, result.getInt("missing_item_count"));
                assertEquals(0, result.getInt("status"));
            }
        }
    }
}
