"""业务重置 SQL 的目标库、账号及事务静态门禁；不连接或修改数据库。"""
import hashlib
import re
import unittest
from pathlib import Path


class BusinessResetRoleDefaultsTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        source = Path(__file__).resolve().parents[1] / 'sfjz_business_reset_pg18_20261106.sql'
        cls.sql = source.read_text(encoding='utf-8')
        cls.documentation = source.with_suffix('.md').read_text(encoding='utf-8')

    def test_no_fixed_or_created_database_role(self):
        self.assertNotIn('sfjzcms_app', self.sql)
        self.assertNotRegex(self.sql, r'(?im)^\s*(CREATE|ALTER|DROP)\s+(ROLE|USER)\b')

    def test_database_is_selected_by_execution_connection(self):
        self.assertNotRegex(self.sql, r'(?i)current_database\(\)\s*(?:<>|!=|=|\bNOT\s+IN\b|\bIN\b)')
        self.assertNotRegex(self.sql, r'(?im)^\s*(?:CREATE\s+DATABASE|ALTER\s+DATABASE|USE\b|\\(?:connect|c)\b)')
        self.assertIn('SELECT current_database() AS target_database,', self.sql)

    def test_existing_acl_is_restored_and_new_objects_keep_defaults(self):
        restore = self.sql.split('DO $restore$', 1)[1].split('$restore$;', 1)[0]
        for kind in ('TABLE', 'SEQUENCE'):
            # 已有对象恢复捕获的授权；缺失对象不进入额外授权或改所有者分支。
            self.assertRegex(restore, re.escape(
                f"IF FOUND THEN\n            PERFORM pg_temp.reset_restore_acl(existing,'{kind}',old.owner_name,old.acl);\n        END IF;"))
        self.assertNotRegex(restore, r'\b(GRANT|REVOKE|OWNER\s+TO)\b')

    def test_transaction_and_preflight_guards_remain(self):
        self.assertEqual(len(re.findall(r'^BEGIN;$', self.sql, re.M)), 1)
        self.assertEqual(len(re.findall(r'^COMMIT;$', self.sql, re.M)), 1)
        guard = self.sql.split('DO $guard$', 1)[1].split('$guard$;', 1)[0]
        for required in ('rolsuper', 'data_verified', 'pg_try_advisory_xact_lock', 'server_version_num', 'server_encoding', "m->'functions'", "m->'protected'"):
            self.assertIn(required, guard)
        self.assertLess(self.sql.index('$guard$;'), self.sql.index('DO $drop_business$'))
        self.assertLess(self.sql.index('$verify_followups$;'), self.sql.index('COMMIT;'))

    def test_documented_checksum_matches_delivered_sql(self):
        current = self.documentation.split('## 20261110 连接账号及目标库修订与验证', 1)[1]
        self.assertIn(hashlib.sha256(self.sql.encode('utf-8')).hexdigest(), current)


if __name__ == '__main__':
    unittest.main()
