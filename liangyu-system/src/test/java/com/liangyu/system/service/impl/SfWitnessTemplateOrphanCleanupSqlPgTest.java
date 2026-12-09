package com.liangyu.system.service.impl;

import static org.junit.jupiter.api.Assertions.*;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.apache.ibatis.datasource.unpooled.UnpooledDataSource;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

/** 原始跨环境SQL仅替换public限定到本测试独有schema，验证后销毁，不触碰public业务表。 */
@EnabledIfEnvironmentVariable(named="SFJ_TEMPLATE_TEST_ENABLED", matches="1")
class SfWitnessTemplateOrphanCleanupSqlPgTest
{
    private static String read(String name) throws Exception
    {
        Path root=Files.isDirectory(Path.of("sql"))?Path.of("sql"):Path.of("..","sql");
        return Files.readString(root.resolve(name));
    }
    private static List<String> rows(Connection db) throws Exception
    {
        var rows=new ArrayList<String>();
        try(var q=db.createStatement();var r=q.executeQuery("select to_jsonb(w)::varchar from sf_witness_point_template w order by template_id"))
        { while(r.next())rows.add(r.getString(1)); }
        return rows;
    }
    private static String execute(Connection db,String sql) throws Exception
    {
        String batch=null;
        try(Statement statement=db.createStatement())
        {
            boolean result=statement.execute(sql);
            while(true)
            {
                if(result)
                {
                    try(ResultSet r=statement.getResultSet())
                    {
                        if(r.getMetaData().getColumnLabel(1).equals("cleanup_batch") && r.next() && r.getLong(2)>0)batch=r.getString(1);
                    }
                }
                else if(statement.getUpdateCount()==-1)break;
                result=statement.getMoreResults();
            }
        }
        return batch;
    }
    @Test void portableScriptsBackupOnlyOrphansPreserveDisabledReferencesAndRestoreExactly() throws Exception
    {
        var ds=new UnpooledDataSource("org.postgresql.Driver",System.getenv("SFJ_TEMPLATE_TEST_URL"),System.getenv("SFJ_TEMPLATE_TEST_USER"),System.getenv("SFJ_TEMPLATE_TEST_PASSWORD"));
        String schema="sf_cleanup_script_test_"+UUID.randomUUID().toString().replace("-","");
        assertTrue(schema.matches("sf_cleanup_script_test_[a-f0-9]{32}"));
        try(Connection db=ds.getConnection();Statement q=db.createStatement())
        {
            try(var target=q.executeQuery("select current_database()")){assertTrue(target.next());assertEquals("sfjzcms_dev",target.getString(1));}
            q.execute("create schema "+schema);
            try
            {
                q.execute("set search_path to "+schema);
                q.execute("create table sf_dict_type(dict_id bigint,dict_type varchar,dict_name varchar,status varchar,del_flag varchar)");
                q.execute("create table sf_dict_data(dict_code bigint,dict_id bigint,dict_value varchar,dict_label varchar,status varchar,del_flag varchar)");
                q.execute("create table sf_witness_point_template(template_id bigint primary key,product_type varchar,component_name varchar,work_area_name varchar,plan_process_value varchar,plan_process_name varchar,witness_point_name varchar,del_flag varchar default '0',update_by varchar(64),update_user_id bigint,update_time timestamp,unique(product_type,plan_process_value,del_flag))");
                q.execute("insert into sf_dict_type values(3,'plan_process','工序','0','0')");
                q.execute("insert into sf_dict_data values(1,3,'valid','有效','0','0'),(2,3,'disabled','停用仍存在','1','0')");
                q.execute("insert into sf_witness_point_template values(1,'产品','定子','工区','valid','有效','点','0','old',9,'2026-01-01'),(2,'产品','定子','工区','missing1','原工序甲','点','0','old',9,'2026-01-02'),(3,'产品','定子','工区','missing2','原工序乙','点','0',null,null,null),(4,'产品','定子','工区','disabled','停用仍存在','点','0','old',9,'2026-01-03'),(5,'产品','定子','工区','missing3','已删','点','5','old',9,'2026-01-04')");
                var before=rows(db);
                String verify=read("sfjz_witness_template_orphan_process_verify_portable_pg.sql").replace("public.",schema+".");
                String cleanup=read("sfjz_witness_template_orphan_process_cleanup_portable_pg.sql").replace("public.",schema+".");
                execute(db,verify);String batch=execute(db,cleanup);assertNotNull(batch);
                try(var r=q.executeQuery("select count(*) from sf_witness_template_orphan_process_backup")){r.next();assertEquals(2,r.getInt(1));}
                try(var r=q.executeQuery("select del_flag from sf_witness_point_template where template_id=4")){r.next();assertEquals("0",r.getString(1));}
                assertNull(execute(db,cleanup),"第二次无新异常时不重复备份或删除");
                String restore=read("sfjz_witness_template_orphan_process_rollback_portable_pg.sql").replace("public.",schema+".")
                    .replace("SELECT '替换为清理脚本输出的批次号'::varchar AS batch;","SELECT '"+batch+"'::varchar AS batch;");
                q.execute("update sf_witness_point_template set update_by='later-change' where template_id=2");
                var changed=rows(db);assertThrows(Exception.class,()->execute(db,restore));q.execute("rollback");assertEquals(changed,rows(db));
                q.execute("update sf_witness_point_template w set update_by=b.audit_marker from sf_witness_template_orphan_process_backup b where w.template_id=2 and b.template_id=w.template_id");
                q.execute("insert into sf_witness_point_template(template_id,product_type,plan_process_value,del_flag) values(22,'产品','missing1','0')");
                var withConflict=rows(db);assertThrows(Exception.class,()->execute(db,restore));q.execute("rollback");assertEquals(withConflict,rows(db));
                q.execute("delete from sf_witness_point_template where template_id=22");
                execute(db,restore);assertEquals(before,rows(db));execute(db,restore);assertEquals(before,rows(db));
                q.execute("truncate sf_dict_data");var prior=rows(db);
                assertThrows(Exception.class,()->execute(db,cleanup));q.execute("rollback");assertEquals(prior,rows(db),"字典为空时禁止清理全部模板");
            }
            finally { q.execute("rollback");q.execute("set search_path to public");q.execute("drop schema "+schema+" cascade"); }
        }
    }
}
