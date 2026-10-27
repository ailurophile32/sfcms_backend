"""Export current PG rows for a verified, isolated MySQL rollback of schema version 1."""

from contextlib import closing
import copy
import datetime as dt
import hashlib
import re
import sqlite3

from psycopg import sql

import migrate
from inventory import require_current_inventory
from schema import column_type


def mysql_contract(metadata):
    """Retain the target-only lookup field and widened soft-delete flags on rollback."""
    result = copy.deepcopy(metadata)
    widened = {"sf_work_contact_attachment_receipt", "sys_workflow_config_snapshot"}
    for column in result["columns"]:
        if column["TABLE_NAME"] in widened and column["COLUMN_NAME"] == "del_flag":
            column.update(DATA_TYPE="varchar", COLUMN_TYPE="varchar(20)",
                          CHARACTER_MAXIMUM_LENGTH=20, CHARACTER_OCTET_LENGTH=80)
    add_lookup = not any(c["TABLE_NAME"] == "sf_kb_document" and c["COLUMN_NAME"] == "plan_process"
                         for c in result["columns"])
    if add_lookup:
        source = next(c for c in result["columns"]
                      if c["TABLE_NAME"] == "sf_kb_document" and c["COLUMN_NAME"] == "product_type")
        extra = copy.deepcopy(source)
        extra.update(COLUMN_NAME="plan_process", COLUMN_KEY="", COLUMN_DEFAULT=None,
                     ORDINAL_POSITION=1 + max(c["ORDINAL_POSITION"] for c in result["columns"]
                                              if c["TABLE_NAME"] == "sf_kb_document"),
                     COLUMN_COMMENT="见证工序名称或字典值")
        result["columns"].append(extra)
        original = next(i for i in result["indexes"] if i["TABLE_NAME"] == "sf_kb_document")
        for position, field in enumerate(["del_flag", "plan_process", "witness_point", "product_type"], 1):
            part = copy.deepcopy(original)
            part.update(INDEX_NAME="idx_kb_witness_lookup", NON_UNIQUE=1, SEQ_IN_INDEX=position,
                        COLUMN_NAME=field, SUB_PART=None, CARDINALITY=0)
            result["indexes"].append(part)
    for item in result["mysql_ddl"]:
        if item["type"] != "BASE TABLE":
            continue
        if item["name"] in widened:
            item["ddl"], count = re.subn(r"(`del_flag` )char\(1\)", r"\1varchar(20)", item["ddl"])
            if count != 1:
                raise RuntimeError("Unrecognized source soft-delete DDL")
        if item["name"] == "sf_kb_document" and add_lookup:
            if "\n  PRIMARY KEY" not in item["ddl"] or "\n) ENGINE" not in item["ddl"]:
                raise RuntimeError("Unrecognized knowledge-document DDL")
            item["ddl"] = item["ddl"].replace("\n  PRIMARY KEY", "\n  `plan_process` varchar(100) COLLATE utf8mb4_0900_ai_ci DEFAULT NULL COMMENT '见证工序名称或字典值',\n  PRIMARY KEY", 1)
            item["ddl"] = item["ddl"].replace("\n) ENGINE", ",\n  KEY `idx_kb_witness_lookup` (`del_flag`,`plan_process`,`witness_point`,`product_type`)\n) ENGINE", 1)
    return result


def snapshot_pg(template, database, destination):
    """Capture one PG RR snapshot; refuse unknown tables/columns rather than lose new data."""
    destination = destination.resolve()
    partial = destination.with_suffix(destination.suffix + ".partial")
    if migrate.in_checkout(destination) or destination.exists() or partial.exists():
        raise RuntimeError("Recovery snapshot must be a new file outside Git")
    original, metadata = migrate.read_snapshot(template)
    with closing(original):
        require_current_inventory(metadata)
        metadata = mysql_contract(metadata)
    destination.parent.mkdir(parents=True, exist_ok=True)
    with migrate.pg_connection(database) as target, closing(sqlite3.connect(partial)) as output:
        target.execute("SET TRANSACTION ISOLATION LEVEL REPEATABLE READ, READ ONLY")
        marker = target.execute("SELECT schema_version,source_database,snapshot_sha256 FROM sfjz_migration.state WHERE id=1").fetchone()
        expected_hash = template.with_suffix(template.suffix + ".sha256").read_text(encoding="ascii").strip()
        if marker != (1, migrate.SOURCE_DATABASE, expected_hash):
            raise RuntimeError("Target schema version/template does not match this recovery contract")
        actual = set(target.execute("SELECT table_name,column_name FROM information_schema.columns WHERE table_catalog=current_database() AND table_schema='public'").fetchall())
        expected = {(c["TABLE_NAME"], c["COLUMN_NAME"]) for c in metadata["columns"]}
        if actual != expected:
            raise RuntimeError("PG schema changed: review the rollback mapping before export")
        metadata["mysql_restore_contract"] = metadata["source"]
        metadata["source"] = {"host": migrate.SOURCE_HOST, "port": 5432, "database": database}
        metadata["snapshot_kind"] = "postgresql-recovery"
        metadata["schema_contract_sha256"] = expected_hash
        metadata["snapshot_started_at"] = dt.datetime.now(dt.timezone.utc).isoformat()
        metadata["row_counts"], metadata["row_hashes"] = {}, {}
        output.executescript("CREATE TABLE metadata(key TEXT PRIMARY KEY,value TEXT NOT NULL); CREATE TABLE rows(table_name TEXT NOT NULL,ordinal INTEGER NOT NULL,data TEXT NOT NULL,PRIMARY KEY(table_name,ordinal));")
        for table in metadata["tables"]:
            name = table["TABLE_NAME"]
            columns = [c for c in metadata["columns"] if c["TABLE_NAME"] == name]
            keys = [i["COLUMN_NAME"] for i in metadata["indexes"] if i["TABLE_NAME"] == name and i["INDEX_NAME"] == "PRIMARY"]
            expressions = [sql.SQL("{}::text").format(sql.Identifier(c["COLUMN_NAME"]))
                           if c["DATA_TYPE"] == "json" else sql.Identifier(c["COLUMN_NAME"])
                           for c in columns]
            query = sql.SQL("SELECT {} FROM public.{} ORDER BY {}").format(
                sql.SQL(",").join(expressions),
                sql.Identifier(name), sql.SQL(",").join(map(sql.Identifier, keys)))
            digest, count = hashlib.sha256(), 0
            for row in target.execute(query):
                values = []
                for value, column in zip(row, columns, strict=True):
                    if value is not None and column_type(column) == "boolean":
                        value = int(value)
                    values.append(value)
                payload = migrate.dumps(values)
                output.execute("INSERT INTO rows VALUES(?,?,?)", (name, count, payload))
                digest.update(payload.encode("utf-8") + b"\n")
                count += 1
            metadata["row_counts"][name], metadata["row_hashes"][name] = count, digest.hexdigest()
            for column in columns:
                if "auto_increment" not in column["EXTRA"]:
                    continue
                sequence = target.execute("SELECT pg_get_serial_sequence(%s,%s)", ("public." + name, column["COLUMN_NAME"])).fetchone()[0]
                namespace, relation = target.execute("SELECT n.nspname,c.relname FROM pg_class c JOIN pg_namespace n ON n.oid=c.relnamespace WHERE c.oid=%s::regclass", (sequence,)).fetchone()
                last, called = target.execute(sql.SQL("SELECT last_value,is_called FROM {}.{}").format(sql.Identifier(namespace), sql.Identifier(relation))).fetchone()
                maximum = target.execute(sql.SQL("SELECT coalesce(max({}),0)+1 FROM public.{}").format(sql.Identifier(column["COLUMN_NAME"]), sql.Identifier(name))).fetchone()[0]
                table["AUTO_INCREMENT"] = max(int(maximum), int(last) + int(called), int(table["AUTO_INCREMENT"] or 1))
        metadata["snapshot_completed_at"] = dt.datetime.now(dt.timezone.utc).isoformat()
        for key, value in metadata.items():
            output.execute("INSERT INTO metadata VALUES(?,?)", (key, migrate.dumps(value)))
        output.commit()
    migrate.finalize_snapshot(destination)
    print(migrate.dumps({"postgresql_recovery_snapshot": str(destination), "tables": len(metadata["tables"]),
                         "rows": sum(metadata["row_counts"].values()), "mysql_restore": "ready for isolated verification"}))
