"""在明确指定的一次性本机 PostgreSQL18 集群验证业务重置汇总脚本；拒绝共享库。"""
import argparse
import hashlib
import json
import re
from pathlib import Path

import psycopg
import sqlparse
from psycopg.conninfo import conninfo_to_dict


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--dsn', required=True)
    parser.add_argument('--expected-data-directory', required=True)
    parser.add_argument('--report', required=True)
    args = parser.parse_args()
    target = conninfo_to_dict(args.dsn)
    expected_directory = Path(args.expected_data_directory).resolve()
    if target.get('host') != '127.0.0.1' or target.get('dbname') != 'sfjzcms':
        raise SystemExit('Only an explicitly isolated loopback sfjzcms fixture is allowed')
    if not expected_directory.parent.name.startswith('sfjzcms-reset-rollup-'):
        raise SystemExit('Expected a task-owned disposable cluster')
    source = Path(__file__).resolve().parents[1] / 'sfjz_business_reset_pg18_20261106.sql'
    sql = source.read_text(encoding='utf-8')
    manifest = json.loads(re.search(r'\$reset_manifest\$(.*?)\$reset_manifest\$', sql, re.S)[1])
    assert len(re.findall(r'^BEGIN;$', sql, re.M)) == 1
    assert len(re.findall(r'^COMMIT;$', sql, re.M)) == 1
    assert sql.index('-- BEGIN followup_schema_20261109') < sql.index('CREATE FUNCTION pg_temp.reset_restore_acl')
    assert sql.index('$verify_followups$;') < sql.index('COMMIT;')
    # 逐条比对来源正向 SQL，防止只并入字段、漏掉约束/触发器/注释；事务包装只保留外层一次。
    followup = sql.split('-- BEGIN followup_schema_20261109', 1)[1].split('-- END followup_schema_20261109', 1)[0]

    def normalized_statements(text):
        statements = sqlparse.split(sqlparse.format(text, strip_comments=True))
        return [re.sub(r'\s+', '', item).casefold() for item in statements if item.strip().upper() not in ('BEGIN;', 'COMMIT;')]

    merged_statements = normalized_statements(followup)
    for filename in ['sfjz_witness_notice_reissue_pg_20261109.sql', 'sfjz_work_contact_task_attachment_upgrade.sql']:
        original = (source.parent / filename).read_text(encoding='utf-8')
        for name in ['sf_witness_notice', 'sf_internal_witness_plan', 'sf_supplier_witness_plan', 'sf_witness_notice_init_revision']:
            original = re.sub(r'(?<![.\w])' + name + r'\b', 'public.' + name, original)
        for statement in normalized_statements(original):
            assert statement in merged_statements, (filename, 'Missing source statement', statement[:100])
    results = ['all_followup_statements_match_sources_and_one_outer_transaction']

    with psycopg.connect(args.dsn, autocommit=True) as conn:
        actual_directory = Path(conn.execute('show data_directory').fetchone()[0]).resolve()
        assert actual_directory == expected_directory
        assert int(conn.execute('show server_version_num').fetchone()[0]) >= 180000

        def protected_data():
            snapshot = {}
            for table in manifest['protected']:
                # RCA 名称变更属于基线已有行为；其余菜单属性、业务权限、用户数据完整保留。
                row = "to_jsonb(t)-'menu_name'" if table == 'sys_menu' else 'to_jsonb(t)'
                query = psycopg.sql.SQL("select md5(coalesce(string_agg(v,'' order by v collate \"C\"),'')) from (select ({row})::text v from public.{table} t) d").format(
                    row=psycopg.sql.SQL(row), table=psycopg.sql.Identifier(table))
                snapshot[table] = conn.execute(query).fetchone()[0]
            return snapshot

        def apply(text):
            conn.execute(text)
            while conn.pgconn.get_result() is not None:
                pass

        def check_schema():
            wanted = {
                ('sf_witness_notice', 'revision_root_id'): ('bigint', 'NO'),
                ('sf_witness_notice', 'previous_notice_id'): ('bigint', 'YES'),
                ('sf_witness_notice', 'revision_no'): ('integer', 'NO'),
                ('sf_document_archive_attachment', 'source_storage_name'): ('character varying', 'YES'),
                ('sys_workflow_task', 'attachment_json'): ('text', 'YES'),
            }
            for (table, column), definition in wanted.items():
                row = conn.execute("select data_type,is_nullable from information_schema.columns where table_schema='public' and table_name=%s and column_name=%s", (table, column)).fetchone()
                assert row == definition, (table, column, row)
            assert conn.execute("select to_regprocedure('pg_catalog.sf_witness_notice_init_revision()')").fetchone()[0] is None
            counts = {table: conn.execute(psycopg.sql.SQL('select count(*) from public.{}').format(psycopg.sql.Identifier(table))).fetchone()[0] for table in manifest['reset']}
            assert all(counts[table] == manifest['seed_counts'].get(table, 0) for table in counts)
            assert protected_data() == before

        before = protected_data()
        apply(sql)
        check_schema()
        results.append('whole_file_first_reset_and_protected_data')

        with conn.transaction(force_rollback=True):
            first = conn.execute("insert into public.sf_witness_notice(notice_no) values('ROLLUP-TRIGGER') returning notice_id,revision_root_id,revision_no").fetchone()
            assert first[0] == first[1] and first[2] == 1
            try:
                with conn.transaction():
                    conn.execute("insert into public.sf_witness_notice(notice_no,revision_root_id,revision_no) values('ROLLUP-DUPLICATE',%s,1)", (first[0],))
            except psycopg.errors.UniqueViolation:
                pass
            else:
                raise AssertionError('Revision-chain uniqueness was not enforced')
            try:
                with conn.transaction():
                    conn.execute("insert into public.sf_witness_notice(notice_no,revision_no) values('ROLLUP-ZERO',0)")
            except psycopg.errors.CheckViolation:
                pass
            else:
                raise AssertionError('Positive revision check was not enforced')
        results.append('revision_trigger_default_unique_and_positive_check')

        conn.execute("insert into public.sf_witness_notice(notice_no) values('ROLLUP-RESET-SENTINEL')")
        apply(sql)
        check_schema()
        results.append('repeat_reset_clears_business_data_and_keeps_followups')

        conn.execute("insert into public.sf_witness_notice(notice_no) values('ROLLUP-ROLLBACK-SENTINEL')")
        oid_before = conn.execute("select 'public.sf_witness_notice'::regclass::oid").fetchone()[0]
        for name, injection in [
            ('failure_after_upgrade_rolls_back_whole_reset', "DO $failure$ BEGIN RAISE EXCEPTION 'injected failure'; END $failure$;"),
            ('missing_new_column_aborts_commit', 'ALTER TABLE public.sys_workflow_task DROP COLUMN attachment_json;'),
            ('missing_new_index_aborts_commit', 'DROP INDEX public.uk_sf_daa_point_source_active;'),
        ]:
            injected = sql.replace('-- END followup_schema_20261109', injection + '\n-- END followup_schema_20261109', 1)
            try:
                apply(injected)
            except psycopg.errors.RaiseException:
                conn.execute('ROLLBACK')
            else:
                raise AssertionError('Fault injection did not abort: ' + name)
            assert conn.execute("select 'public.sf_witness_notice'::regclass::oid").fetchone()[0] == oid_before
            assert conn.execute("select count(*) from public.sf_witness_notice where notice_no='ROLLUP-ROLLBACK-SENTINEL'").fetchone()[0] == 1
            assert protected_data() == before
            results.append(name)

    report = {'sql': source.name, 'sql_sha256': hashlib.sha256(sql.encode('utf-8')).hexdigest(), 'passed': results, 'shared_database_writes': False}
    Path(args.report).write_text(json.dumps(report, ensure_ascii=False, indent=2) + '\n', encoding='utf-8')
    print(json.dumps(report, ensure_ascii=True))


if __name__ == '__main__':
    main()
