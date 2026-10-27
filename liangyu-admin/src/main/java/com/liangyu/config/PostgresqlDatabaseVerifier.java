package com.liangyu.config;

import java.sql.Connection;
import java.sql.SQLException;
import javax.sql.DataSource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

/**
 * pssql 分支的启动门禁：确认真实数据库、已核验的数据快照及关键生成列。
 * 在主数据源交付业务 Bean 前拒绝错误库名和半迁移结构，避免启动维护 SQL 先写错库。
 */
@Component
public class PostgresqlDatabaseVerifier implements BeanPostProcessor
{
    private static final Logger LOG = LoggerFactory.getLogger(PostgresqlDatabaseVerifier.class);
    private final Environment environment;

    /** 仅依赖环境，避免后置处理器提前创建数据源而错过自身验证。 */
    public PostgresqlDatabaseVerifier(Environment environment)
    {
        this.environment = environment;
    }

    /** 在 Druid 主路由完成初始化后、字典和调度 Bean 使用它之前执行门禁。 */
    @Override
    public Object postProcessAfterInitialization(Object bean, String beanName)
    {
        if ("dynamicDataSource".equals(beanName) && bean instanceof DataSource dataSource)
        {
            verify(dataSource);
        }
        return bean;
    }

    /** 校验实际连接与关键结构；应用账号仅可读取迁移标记。 */
    private void verify(DataSource dataSource)
    {
        String expectedDatabase = environment.getProperty("sfjz.database.expected-name", "sfjzcms");
        try (Connection connection = dataSource.getConnection())
        {
            if (!"PostgreSQL".equals(connection.getMetaData().getDatabaseProductName())
                    || connection.getMetaData().getDatabaseMajorVersion() < 18
                    || !expectedDatabase.equals(connection.getCatalog()))
            {
                throw new IllegalStateException("数据库配置不匹配：pssql 分支要求指定的 PostgreSQL 18 及以上数据库");
            }
            try (var statement = connection.prepareStatement(
                    "select schema_version, source_database, data_verified from sfjz_migration.state where id = 1");
                    var result = statement.executeQuery())
            {
                if (!result.next() || result.getInt(1) != 1
                        || !"sfjzcms_dev".equals(result.getString(2)) || !result.getBoolean(3))
                {
                    throw new IllegalStateException("数据库迁移未完成：必须先校验开发库全量快照");
                }
            }
            try (var statement = connection.prepareStatement("""
                    select count(*) from information_schema.columns
                    where table_catalog = current_database() and table_schema = 'public'
                      and is_generated = 'ALWAYS'
                      and ((table_name = 'sf_work_contact_dqt_source' and column_name = 'active_upload_id')
                        or (table_name = 'sys_workflow_task' and column_name = 'notice_kind'))
                    """); var result = statement.executeQuery())
            {
                if (!result.next() || result.getInt(1) != 2)
                {
                    throw new IllegalStateException("数据库结构不完整：缺少已确认的生成列");
                }
            }
            // 最新 master 的业务字段和软删容量也是运行契约，不能只验证数据库产品。
            try (var statement = connection.prepareStatement("""
                    select count(*) from information_schema.columns
                    where table_catalog=current_database() and table_schema='public' and (
                      (table_name='sf_internal_witness_plan' and column_name='capacity_mw') or
                      (table_name='sf_witness_notice' and column_name='source_product_type') or
                      (table_name='sf_kb_document' and column_name='plan_process') or
                      (table_name='sys_workflow_task' and column_name in ('due_soon_time','deadline_remind_stage')) or
                      (table_name in ('sf_work_contact_attachment_receipt','sys_workflow_config_snapshot')
                        and column_name='del_flag' and character_maximum_length>=20))
                    """); var result = statement.executeQuery())
            {
                if (!result.next() || result.getInt(1) != 7)
                {
                    throw new IllegalStateException("数据库结构不完整：业务新字段或主键软删长度不匹配");
                }
            }
            try (var statement = connection.prepareStatement("""
                    select count(*) from pg_catalog.pg_indexes
                    where schemaname='public' and tablename='sys_workflow_task' and indexname in
                      ('idx_workflow_task_user_deadline','idx_workflow_task_refresh_due_soon','idx_workflow_task_refresh_due')
                    """); var result = statement.executeQuery())
            {
                if (!result.next() || result.getInt(1) != 3)
                {
                    throw new IllegalStateException("数据库结构不完整：待办时限索引缺失");
                }
            }
            LOG.info("PostgreSQL migration data verified: database={}, source=sfjzcms_dev", expectedDatabase);
        }
        catch (SQLException exception)
        {
            throw new IllegalStateException("PostgreSQL 数据库尚未就绪，请检查迁移和环境配置", exception);
        }
    }
}
