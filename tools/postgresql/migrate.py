"""Snapshot, migrate and verify the complete sfjzcms_dev dataset without storing credentials.

The durable SQLite snapshot contains typed rows and original MySQL DDL. It must be
kept outside Git; all target writes are explicit commands against named databases.
"""

from __future__ import annotations

import argparse
import base64
from contextlib import closing
import datetime as dt
import decimal
import hashlib
import json
import os
from pathlib import Path
import re
import secrets
import sqlite3
import subprocess
import sys

import psycopg
from psycopg import sql
from psycopg.types.json import Jsonb, set_json_loads
import pymysql
import yaml

ROOT = Path(__file__).resolve().parents[2]
SOURCE_DATABASE = "sfjzcms_dev"
SOURCE_HOST = "47.113.184.171"


def in_checkout(path):
    """Keep real-data snapshots outside this and any adjacent Git checkout."""
    return path.is_relative_to(ROOT) or any((parent / ".git").exists() for parent in path.parents)


def approved_snapshot_source(metadata, allow_postgresql=False):
    """Distinguish a MySQL migration source from an explicit PG recovery snapshot."""
    mysql = {"host": SOURCE_HOST, "port": 3306, "database": SOURCE_DATABASE}
    if metadata.get("source") == mysql and metadata.get("snapshot_kind") != "postgresql-recovery":
        return True
    origin = metadata.get("source", {})
    return (allow_postgresql and metadata.get("snapshot_kind") == "postgresql-recovery"
            and metadata.get("mysql_restore_contract") == mysql
            and origin.get("host") == SOURCE_HOST and origin.get("port") == 5432
            and origin.get("database") in {"sfjzcms", "sfjzcms_test"})


def encode(value):
    """Serialize SQL values losslessly, including binary, decimals and MySQL TIME."""
    if isinstance(value, bytes):
        return {"$bytes": base64.b64encode(value).decode("ascii")}
    if isinstance(value, decimal.Decimal):
        return {"$decimal": str(value)}
    if isinstance(value, dt.datetime):
        return {"$datetime": value.isoformat(sep=" ")}
    if isinstance(value, dt.date):
        return {"$date": value.isoformat()}
    if isinstance(value, dt.time):
        return {"$time": value.isoformat()}
    if isinstance(value, dt.timedelta):
        return {"$duration_us": value // dt.timedelta(microseconds=1)}
    raise TypeError(f"Unsupported SQL value type: {type(value).__name__}")


def decode(value):
    """Reverse only the explicitly supported scalar tags; never unpickle SQL data."""
    if set(value) == {"$bytes"}:
        return base64.b64decode(value["$bytes"], validate=True)
    if set(value) == {"$decimal"}:
        return decimal.Decimal(value["$decimal"])
    if set(value) == {"$datetime"}:
        return dt.datetime.fromisoformat(value["$datetime"])
    if set(value) == {"$date"}:
        return dt.date.fromisoformat(value["$date"])
    if set(value) == {"$time"}:
        return dt.time.fromisoformat(value["$time"])
    if set(value) == {"$duration_us"}:
        return dt.timedelta(microseconds=value["$duration_us"])
    return value


def dumps(value):
    return json.dumps(value, default=encode, ensure_ascii=False, separators=(",", ":"))


def mysql_name(value):
    """Quote names read from the source catalog, never interpolate user-provided SQL."""
    return "`" + value.replace("`", "``") + "`"


def source_connection(read_only=True, database=SOURCE_DATABASE):
    """Read the existing development credentials without printing or copying them."""
    from urllib.parse import urlparse

    # pssql's configuration is PostgreSQL-only; the untouched master retains the source definition.
    original = subprocess.check_output(["git", "-C", str(ROOT), "show", "master:liangyu-admin/src/main/resources/application-dev.yml"], encoding="utf-8")
    config = yaml.safe_load(original)
    master = config["spring"]["datasource"]["druid"]["master"]
    parsed = urlparse(master["url"][5:])
    if (parsed.hostname, parsed.port, parsed.path[1:]) != (SOURCE_HOST, 3306, SOURCE_DATABASE):
        raise RuntimeError("Source must be the approved MySQL sfjzcms_dev endpoint")
    import ssl

    connection = pymysql.connect(
        host=parsed.hostname, port=parsed.port, database=database,
        user=master["username"], password=master["password"], charset="utf8mb4",
        connect_timeout=10, read_timeout=60, write_timeout=60,
        ssl={"check_hostname": False, "verify_mode": ssl.CERT_NONE}, autocommit=False,
    )
    if read_only:
        with connection.cursor() as cursor:
            cursor.execute("SET SESSION TRANSACTION ISOLATION LEVEL REPEATABLE READ")
            cursor.execute("SET SESSION TRANSACTION READ ONLY")
            cursor.execute("START TRANSACTION WITH CONSISTENT SNAPSHOT")
    return connection


def catalog(connection):
    """Capture every table, column, constraint and programmable source object."""
    queries = {
        "server": "SELECT VERSION() version,DATABASE() database_name,@@transaction_isolation isolation_name,@@sql_mode sql_mode,@@time_zone time_zone",
        "tables": "SELECT * FROM information_schema.tables WHERE table_schema=DATABASE() ORDER BY table_name",
        "columns": "SELECT * FROM information_schema.columns WHERE table_schema=DATABASE() ORDER BY table_name,ordinal_position",
        "indexes": "SELECT * FROM information_schema.statistics WHERE table_schema=DATABASE() ORDER BY table_name,index_name,seq_in_index",
        "keys": "SELECT * FROM information_schema.key_column_usage WHERE table_schema=DATABASE() ORDER BY table_name,constraint_name,ordinal_position",
        "foreign_keys": "SELECT * FROM information_schema.referential_constraints WHERE constraint_schema=DATABASE() ORDER BY table_name,constraint_name",
        "triggers": "SELECT * FROM information_schema.triggers WHERE trigger_schema=DATABASE() ORDER BY trigger_name",
        "routines": "SELECT * FROM information_schema.routines WHERE routine_schema=DATABASE() ORDER BY routine_name",
        "parameters": "SELECT * FROM information_schema.parameters WHERE specific_schema=DATABASE() ORDER BY specific_name,ordinal_position",
        "events": "SELECT * FROM information_schema.events WHERE event_schema=DATABASE() ORDER BY event_name",
    }
    result = {}
    with connection.cursor(pymysql.cursors.DictCursor) as cursor:
        for name, query in queries.items():
            cursor.execute(query)
            result[name] = list(cursor.fetchall())
        result["mysql_ddl"] = []
        for item in result["tables"]:
            cursor.execute("SHOW CREATE TABLE " + mysql_name(item["TABLE_NAME"]))
            row = cursor.fetchone()
            result["mysql_ddl"].append({"type": item["TABLE_TYPE"], "name": item["TABLE_NAME"], "ddl": row.get("Create Table") or row.get("Create View")})
        for kind, items, key in [("TRIGGER", result["triggers"], "TRIGGER_NAME"), ("ROUTINE", result["routines"], "ROUTINE_NAME")]:
            for item in items:
                actual = item["ROUTINE_TYPE"] if kind == "ROUTINE" else kind
                cursor.execute("SHOW CREATE " + actual + " " + mysql_name(item[key]))
                row = cursor.fetchone()
                definition = row.get("SQL Original Statement") or row.get("Create Function") or row.get("Create Procedure")
                if not definition:
                    raise RuntimeError(f"Missing SHOW CREATE definition for {item[key]}")
                result["mysql_ddl"].append({"type": actual, "name": item[key], "ddl": definition})
    if result["events"] or any(t["TABLE_TYPE"] != "BASE TABLE" or t["ENGINE"] != "InnoDB" for t in result["tables"]):
        raise RuntimeError("Unexpected source views, events or nontransactional tables: review before snapshot")
    return result


def snapshot(destination):
    """Atomically export all source rows in primary-key order from one RR snapshot."""
    destination = destination.resolve()
    if in_checkout(destination) or destination.exists():
        raise RuntimeError("Snapshot must be a new file outside the repository")
    destination.parent.mkdir(parents=True, exist_ok=True)
    partial = destination.with_suffix(destination.suffix + ".partial")
    if partial.exists():
        raise RuntimeError("Partial snapshot already exists; do not overwrite it")
    with source_connection() as connection, closing(sqlite3.connect(partial)) as output:
        metadata = catalog(connection)
        metadata["snapshot_started_at"] = dt.datetime.now(dt.timezone.utc).isoformat()
        metadata["source"] = {"host": SOURCE_HOST, "port": 3306, "database": SOURCE_DATABASE}
        output.executescript("CREATE TABLE metadata (key TEXT PRIMARY KEY,value TEXT NOT NULL); CREATE TABLE rows (table_name TEXT NOT NULL,ordinal INTEGER NOT NULL,data TEXT NOT NULL,PRIMARY KEY(table_name,ordinal));")
        metadata["row_counts"] = {}
        metadata["row_hashes"] = {}
        with connection.cursor() as cursor:
            for table in metadata["tables"]:
                name = table["TABLE_NAME"]
                columns = [c["COLUMN_NAME"] for c in metadata["columns"] if c["TABLE_NAME"] == name]
                primary = [i["COLUMN_NAME"] for i in metadata["indexes"] if i["TABLE_NAME"] == name and i["INDEX_NAME"] == "PRIMARY"]
                if not primary:
                    raise RuntimeError(f"Stable snapshot requires primary key: {name}")
                cursor.execute("SELECT " + ",".join(map(mysql_name, columns)) + " FROM " + mysql_name(name) + " ORDER BY " + ",".join(map(mysql_name, primary)))
                digest, count = hashlib.sha256(), 0
                while batch := cursor.fetchmany(500):
                    serialized = []
                    for row in batch:
                        payload = dumps(row)
                        digest.update(payload.encode("utf-8") + b"\n")
                        serialized.append((name, count, payload))
                        count += 1
                    output.executemany("INSERT INTO rows VALUES (?,?,?)", serialized)
                metadata["row_counts"][name] = count
                metadata["row_hashes"][name] = digest.hexdigest()
                print(dumps({"table": name, "rows": count}), flush=True)
        # A parallel DDL would invalidate the metadata contract even under RR.
        ending = catalog(connection)
        for field in ["columns", "indexes", "keys", "triggers", "routines", "parameters"]:
            # InnoDB may refresh index cardinality while rows are being read;
            # statistics are not DDL and must not invalidate a consistent dump.
            before, after = metadata[field], ending[field]
            if field == "indexes":
                before = [{k: v for k, v in row.items() if k != "CARDINALITY"} for row in before]
                after = [{k: v for k, v in row.items() if k != "CARDINALITY"} for row in after]
            if dumps(before) != dumps(after):
                raise RuntimeError(f"Source schema changed during snapshot: {field}")
        metadata["snapshot_completed_at"] = dt.datetime.now(dt.timezone.utc).isoformat()
        for key, value in metadata.items():
            output.execute("INSERT INTO metadata VALUES (?,?)", (key, dumps(value)))
        output.commit()
    finalize_snapshot(destination)
    print(dumps({"snapshot": str(destination), "tables": len(metadata["tables"]), "rows": sum(metadata["row_counts"].values())}))


def finalize_snapshot(destination):
    """Recover a committed snapshot after interruption before its final rename."""
    destination = destination.resolve()
    partial = destination.with_suffix(destination.suffix + ".partial")
    if in_checkout(destination) or destination.exists() or not partial.is_file():
        raise RuntimeError("Invalid snapshot finalization target")
    with closing(sqlite3.connect(f"file:{partial.as_posix()}?mode=ro", uri=True)) as source:
        if source.execute("PRAGMA integrity_check").fetchone()[0] != "ok":
            raise RuntimeError("Partial snapshot integrity check failed")
        meta = {k: json.loads(v, object_hook=decode) for k, v in source.execute("SELECT key,value FROM metadata")}
        if not meta.get("snapshot_completed_at") or not approved_snapshot_source(meta, allow_postgresql=True):
            raise RuntimeError("Snapshot was not committed completely")
        for table, expected_count in meta["row_counts"].items():
            digest, count = hashlib.sha256(), 0
            for (payload,) in source.execute("SELECT data FROM rows WHERE table_name=? ORDER BY ordinal", (table,)):
                digest.update(payload.encode("utf-8") + b"\n")
                count += 1
            if count != expected_count or digest.hexdigest() != meta["row_hashes"][table]:
                raise RuntimeError(f"Incomplete snapshot table: {table}")
    partial.rename(destination)
    with destination.open("rb") as stream:
        digest = hashlib.file_digest(stream, "sha256").hexdigest()
    destination.with_suffix(destination.suffix + ".sha256").write_text(digest + "\n", encoding="ascii")
    print(dumps({"snapshot": str(destination), "sha256": digest, "status": "durable"}))


def read_snapshot(path, allow_postgresql=False):
    """Validate the durable snapshot before any restore or target operation."""
    expected = path.with_suffix(path.suffix + ".sha256").read_text(encoding="ascii").strip()
    with path.open("rb") as stream:
        actual = hashlib.file_digest(stream, "sha256").hexdigest()
    if actual != expected:
        raise RuntimeError("Snapshot file checksum mismatch")
    connection = sqlite3.connect(f"file:{path.resolve().as_posix()}?mode=ro", uri=True)
    metadata = {k: json.loads(v, object_hook=decode) for k, v in connection.execute("SELECT key,value FROM metadata")}
    if not approved_snapshot_source(metadata, allow_postgresql=allow_postgresql):
        raise RuntimeError("Snapshot source identity mismatch")
    for table, count in metadata["row_counts"].items():
        digest, seen = hashlib.sha256(), 0
        for (payload,) in connection.execute("SELECT data FROM rows WHERE table_name=? ORDER BY ordinal", (table,)):
            digest.update(payload.encode("utf-8") + b"\n")
            seen += 1
        if count != seen or digest.hexdigest() != metadata["row_hashes"][table]:
            raise RuntimeError(f"Snapshot table checksum mismatch: {table}")
    return connection, metadata


def pg_connection(database):
    """Connect only to named migration targets; the user explicitly permits non-TLS."""
    if database not in {"postgres", "sfjzcms", "sfjzcms_test"}:
        raise RuntimeError("Unapproved PostgreSQL target database")
    password = os.environ.get("SFJ_PG_ADMIN_PASSWORD")
    if not password:
        raise RuntimeError("Set SFJ_PG_ADMIN_PASSWORD in the process environment")
    connection = psycopg.connect(
        host=SOURCE_HOST, port=5432, dbname=database,
        user=os.environ.get("SFJ_PG_ADMIN_USERNAME", "postgres"), password=password,
        sslmode=os.environ.get("SFJ_PG_SSLMODE", "disable"), connect_timeout=10,
        options="-c timezone=Asia/Shanghai -c statement_timeout=120000",
    )
    set_json_loads(lambda text: json.loads(text, parse_float=decimal.Decimal), connection)
    return connection


def provision_pg(path, database):
    """Create only a new approved database and apply the reviewed snapshot schema."""
    from schema import generate

    connection, metadata = read_snapshot(path)
    with closing(connection):
        ddl, mapping = generate(metadata)
    with pg_connection("postgres") as admin:
        admin.autocommit = True
        with admin.cursor() as cursor:
            cursor.execute("SELECT 1 FROM pg_database WHERE datname=%s", (database,))
            if cursor.fetchone():
                raise RuntimeError("Target database already exists; provision will not overwrite it")
            cursor.execute(sql.SQL("CREATE DATABASE {} TEMPLATE template0 ENCODING 'UTF8'").format(sql.Identifier(database)))
    with pg_connection(database) as target:
        target.execute(ddl)
    (path.parent / f"schema-{database}.sql").write_text(ddl, encoding="utf-8")
    (path.parent / "schema-postgresql.mapping.json").write_text(dumps(mapping), encoding="utf-8")
    print(dumps({"provisioned": database, "tables": len(metadata["tables"]), "columns": len(metadata["columns"])}))


def configure_local(database):
    """Grant a non-superuser application role; keep its credential outside Git."""
    location = Path.home() / ".sfjzcms" / "pssql.yml"
    location.parent.mkdir(parents=True, exist_ok=True)
    config = yaml.safe_load(location.read_text(encoding="utf-8")) if location.exists() else {}
    config = config or {}
    if config.get("SFJ_PG_USERNAME", "sfjzcms_app") != "sfjzcms_app":
        raise RuntimeError("Existing local credential file belongs to a different role")
    password = config.get("SFJ_PG_PASSWORD") or secrets.token_urlsafe(36)
    with pg_connection("postgres") as admin:
        with admin.cursor() as cursor:
            cursor.execute("SELECT rolsuper,rolcreatedb,rolcreaterole FROM pg_roles WHERE rolname='sfjzcms_app'")
            existing = cursor.fetchone()
            if existing and any(existing):
                raise RuntimeError("Existing application role has excessive privileges")
            if not existing:
                cursor.execute(sql.SQL("CREATE ROLE sfjzcms_app LOGIN PASSWORD {}").format(sql.Literal(password)))
            elif not config.get("SFJ_PG_PASSWORD"):
                raise RuntimeError("Application role exists but its local credential is unavailable")
            cursor.execute(sql.SQL("GRANT CONNECT ON DATABASE {} TO sfjzcms_app").format(sql.Identifier(database)))
            cursor.execute(sql.SQL("ALTER ROLE sfjzcms_app IN DATABASE {} SET timezone='Asia/Shanghai'").format(sql.Identifier(database)))
            # MySQL locking reads see the latest committed row after waiting;
            # PostgreSQL RR instead raises 40001. Existing version/row-lock guards
            # require RC and native concurrency verification, not a label match.
            cursor.execute(sql.SQL("ALTER ROLE sfjzcms_app IN DATABASE {} SET default_transaction_isolation='read committed'").format(sql.Identifier(database)))
    with pg_connection(database) as target:
        target.execute("GRANT USAGE ON SCHEMA public TO sfjzcms_app; GRANT SELECT,INSERT,UPDATE,DELETE ON ALL TABLES IN SCHEMA public TO sfjzcms_app; GRANT USAGE,SELECT ON ALL SEQUENCES IN SCHEMA public TO sfjzcms_app; GRANT EXECUTE ON ALL ROUTINES IN SCHEMA public TO sfjzcms_app;")
        target.execute("ALTER DEFAULT PRIVILEGES IN SCHEMA public GRANT SELECT,INSERT,UPDATE,DELETE ON TABLES TO sfjzcms_app; ALTER DEFAULT PRIVILEGES IN SCHEMA public GRANT USAGE,SELECT ON SEQUENCES TO sfjzcms_app;")
    config["SFJ_PG_USERNAME"], config["SFJ_PG_PASSWORD"] = "sfjzcms_app", password
    if not location.exists():
        location.write_text(yaml.safe_dump(config, allow_unicode=True), encoding="utf-8")
    print(dumps({"application_role": "sfjzcms_app", "database": database, "credentials": str(location), "superuser": False}))


def seal_pg(path, database):
    """Record a verified data snapshot, distinct from later application acceptance."""
    connection, metadata = read_snapshot(path)
    with closing(connection), pg_connection(database) as target:
        report = verify_pg(connection, metadata, target)
        with target.cursor() as cursor:
            cursor.execute("SELECT count(*) FROM pg_trigger WHERE NOT tgisinternal AND tgrelid IN(SELECT oid FROM pg_class WHERE relnamespace='public'::regnamespace)")
            expected = len(metadata["triggers"]) + 3 * sum("on update" in c["EXTRA"].lower() for c in metadata["columns"])
            if cursor.fetchone()[0] != expected:
                raise RuntimeError("Target trigger inventory is incomplete")
            cursor.execute("CREATE SCHEMA IF NOT EXISTS sfjz_migration; REVOKE CREATE ON SCHEMA public FROM PUBLIC; CREATE TABLE IF NOT EXISTS sfjz_migration.state(id integer PRIMARY KEY CHECK(id=1),schema_version integer NOT NULL,source_database text NOT NULL,snapshot_sha256 text NOT NULL,data_verified boolean NOT NULL,verified_at timestamptz NOT NULL)")
            digest = path.with_suffix(path.suffix + ".sha256").read_text(encoding="ascii").strip()
            cursor.execute("INSERT INTO sfjz_migration.state VALUES(1,1,%s,%s,true,clock_timestamp()) ON CONFLICT(id) DO UPDATE SET schema_version=1,source_database=EXCLUDED.source_database,snapshot_sha256=EXCLUDED.snapshot_sha256,data_verified=true,verified_at=EXCLUDED.verified_at", (SOURCE_DATABASE, digest))
            cursor.execute("GRANT USAGE ON SCHEMA sfjz_migration TO sfjzcms_app; GRANT SELECT ON sfjz_migration.state TO sfjzcms_app")
    (path.parent / f"verification-{database}.json").write_text(dumps(report), encoding="utf-8")
    print(dumps({"database": database, "data_verified": True, "application_acceptance": "pending"}))


def compatibility_pg(database):
    """Apply the latest code's missing source upgrade only on the target, atomically."""
    ddl = (Path(__file__).parent / "compatibility.sql").read_text(encoding="utf-8")
    with pg_connection(database) as target:
        target.execute(ddl)
    print(dumps({"database": database, "compatibility_upgrade": "knowledge-witness-lookup"}))


def pg_value(value, column):
    """Adapt known SQL types explicitly; never send JSON through floating point."""
    from schema import column_type

    if value is None:
        return None
    if column_type(column) == "boolean":
        if str(value).lower() not in {"0", "1", "true", "false"}:
            raise RuntimeError("Invalid Quartz boolean in snapshot")
        return str(value).lower() in {"1", "true"}
    if column["DATA_TYPE"] == "json":
        return Jsonb(value, dumps=lambda raw: raw)
    if isinstance(value, dt.timedelta):
        micros = value // dt.timedelta(microseconds=1)
        if not 0 <= micros < 86400_000000:
            raise RuntimeError("MySQL TIME outside PostgreSQL clock-time range")
        seconds, microseconds = divmod(micros, 1_000000)
        hours, seconds = divmod(seconds, 3600)
        minutes, seconds = divmod(seconds, 60)
        return dt.time(hours, minutes, seconds, microseconds)
    return value


def json_canonical(value):
    """Use unambiguous JSON type tags and exact decimal values for comparison."""
    if value is None:
        return ["null"]
    if isinstance(value, bool):
        return ["bool", value]
    if isinstance(value, (int, decimal.Decimal)):
        number = str(value) if isinstance(value, int) else format(value, "f")
        if "." in number:
            number = number.rstrip("0").rstrip(".")
        return ["number", "0" if number in {"-0", ""} else number]
    if isinstance(value, str):
        return ["string", value]
    if isinstance(value, list):
        return ["array", [json_canonical(v) for v in value]]
    if isinstance(value, dict):
        return ["object", [[k, json_canonical(value[k])] for k in sorted(value)]]
    raise TypeError("Unexpected JSON value during exact verification")


def canonical_row(row, columns, postgres=False):
    """Normalize only declared type mappings; text snapshots remain byte-exact."""
    from schema import column_type

    result = []
    for value, column in zip(row, columns, strict=True):
        if value is not None:
            if column_type(column) == "boolean":
                value = bool(value) if postgres else str(value).lower() in {"1", "true"}
            elif column["DATA_TYPE"] == "json":
                # PG verification selects jsonb::text so JSON null remains
                # distinguishable from SQL NULL, including scalar JSON values.
                raw = json.loads(value, parse_float=decimal.Decimal) if isinstance(value, str) else value
                value = json_canonical(raw)
            elif column["DATA_TYPE"] in {"tinyint", "smallint", "int", "bigint"}:
                value = int(value)
            elif column["DATA_TYPE"] == "time" and isinstance(value, dt.timedelta):
                value = pg_value(value, column)
        result.append(value)
    return dumps(result)


def verify_pg(snapshot_connection, metadata, target):
    """Compare every column and row, including generated outputs, without SQL collation ordering."""
    from inventory import require_current_inventory

    require_current_inventory(metadata)
    report = {"source": metadata["source"], "snapshot_at": metadata["snapshot_completed_at"], "tables": {}}
    for table in metadata["tables"]:
        table_name = table["TABLE_NAME"]
        columns = [c for c in metadata["columns"] if c["TABLE_NAME"] == table_name]
        expected = []
        for (payload,) in snapshot_connection.execute("SELECT data FROM rows WHERE table_name=? ORDER BY ordinal", (table_name,)):
            expected.append(canonical_row(json.loads(payload, object_hook=decode), columns))
        with target.cursor() as cursor:
            expressions = [sql.SQL("{}::text").format(sql.Identifier(c["COLUMN_NAME"]))
                           if c["DATA_TYPE"] == "json" else sql.Identifier(c["COLUMN_NAME"])
                           for c in columns]
            cursor.execute(sql.SQL("SELECT {} FROM public.{}").format(sql.SQL(",").join(expressions), sql.Identifier(table_name)))
            actual = [canonical_row(row, columns, postgres=True) for row in cursor]
        # Full-row multiset verification preserves duplicate multiplicity and all PKs.
        left = hashlib.sha256("\n".join(sorted(expected)).encode("utf-8")).hexdigest()
        right = hashlib.sha256("\n".join(sorted(actual)).encode("utf-8")).hexdigest()
        if len(expected) != len(actual) or left != right:
            raise RuntimeError(f"Full-row verification failed: {table_name}")
        report["tables"][table_name] = {"rows": len(actual), "sha256": right}
        print(dumps({"table": table_name, "rows": len(actual), "content": "verified"}), flush=True)
    report["verified_at"] = dt.datetime.now(dt.timezone.utc).isoformat()
    return report


def load_pg(path, database):
    """Load a validated snapshot into an empty, fully provisioned target atomically."""
    snapshot_connection, metadata = read_snapshot(path)
    from inventory import require_current_inventory

    require_current_inventory(metadata)
    with closing(snapshot_connection), pg_connection(database) as target:
        with target.cursor() as cursor:
            cursor.execute("SELECT current_database(),current_schema(),version()")
            identity = cursor.fetchone()
            if identity[0] != database or identity[1] != "public" or not identity[2].startswith("PostgreSQL 18."):
                raise RuntimeError("Target database/schema/version mismatch")
            cursor.execute("SELECT count(*) FROM pg_trigger WHERE NOT tgisinternal AND tgrelid IN (SELECT oid FROM pg_class WHERE relnamespace='public'::regnamespace)")
            if cursor.fetchone()[0]:
                raise RuntimeError("Install user triggers only after historical data is loaded")
            for table in metadata["tables"]:
                cursor.execute(sql.SQL("SELECT EXISTS(SELECT 1 FROM public.{} LIMIT 1)").format(sql.Identifier(table["TABLE_NAME"])))
                if cursor.fetchone()[0]:
                    raise RuntimeError("Refusing to merge or overwrite a nonempty target")
        # Preserve immediate foreign keys: parent tables are copied before children.
        remaining = {t["TABLE_NAME"] for t in metadata["tables"]}
        copied = set()
        dependencies = {name: {k["REFERENCED_TABLE_NAME"] for k in metadata["keys"] if k["TABLE_NAME"] == name and k["REFERENCED_TABLE_NAME"] and k["REFERENCED_TABLE_NAME"] != name} for name in remaining}
        while remaining:
            ready = sorted(t for t in remaining if dependencies[t] <= copied)
            if not ready:
                raise RuntimeError("Foreign key cycle requires an explicit migration strategy")
            for table_name in ready:
                all_columns = [c for c in metadata["columns"] if c["TABLE_NAME"] == table_name]
                copied_columns = [c for c in all_columns if not c["GENERATION_EXPRESSION"]]
                indices = [i for i, c in enumerate(all_columns) if not c["GENERATION_EXPRESSION"]]
                query = sql.SQL("COPY public.{} ({}) FROM STDIN").format(sql.Identifier(table_name), sql.SQL(",").join(sql.Identifier(c["COLUMN_NAME"]) for c in copied_columns))
                with target.cursor() as cursor, cursor.copy(query) as copy:
                    for (payload,) in snapshot_connection.execute("SELECT data FROM rows WHERE table_name=? ORDER BY ordinal", (table_name,)):
                        row = json.loads(payload, object_hook=decode)
                        copy.write_row([pg_value(row[i], column) for i, column in zip(indices, copied_columns, strict=True)])
                remaining.remove(table_name)
                copied.add(table_name)
                print(dumps({"loaded": table_name, "rows": metadata["row_counts"][table_name]}), flush=True)
        with target.cursor() as cursor:
            for column in metadata["columns"]:
                if "auto_increment" not in column["EXTRA"]:
                    continue
                table_name, field = column["TABLE_NAME"], column["COLUMN_NAME"]
                table = next(t for t in metadata["tables"] if t["TABLE_NAME"] == table_name)
                cursor.execute(sql.SQL("SELECT coalesce(max({}),0)+1 FROM public.{}").format(sql.Identifier(field), sql.Identifier(table_name)))
                next_id = max(int(cursor.fetchone()[0]), int(table["AUTO_INCREMENT"] or 1), 1)
                cursor.execute("SELECT setval(pg_get_serial_sequence(%s,%s),%s,false)", ("public." + table_name, field, next_id))
        report = verify_pg(snapshot_connection, metadata, target)
    (path.parent / f"verification-{database}.json").write_text(dumps(report), encoding="utf-8")
    print(dumps({"database": database, "tables": len(metadata["tables"]), "rows": sum(metadata["row_counts"].values()), "transaction": "committed", "verification": "all columns, all rows"}))


def restore_mysql(path, database):
    """Prove recoverability in a new isolated MySQL database; never overwrite the source."""
    if not re.fullmatch(r"sfjzcms_dev_restore_[a-z0-9_]+", database):
        raise RuntimeError("Restore database must have the isolated sfjzcms_dev_restore_ prefix")
    snapshot_connection, metadata = read_snapshot(path, allow_postgresql=True)
    with closing(snapshot_connection), source_connection(read_only=False) as target:
        with target.cursor() as cursor:
            cursor.execute("SELECT COUNT(*) FROM information_schema.schemata WHERE schema_name=%s", (database,))
            if cursor.fetchone()[0]:
                raise RuntimeError("Refusing to overwrite an existing MySQL restore database")
            cursor.execute("CREATE DATABASE " + mysql_name(database) + " CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci")
            cursor.execute("USE " + mysql_name(database))
            cursor.execute("SELECT DATABASE()")
            if cursor.fetchone()[0] != database:
                raise RuntimeError("Isolated restore database selection failed")
            cursor.execute("SET SESSION FOREIGN_KEY_CHECKS=0")
            for item in metadata["mysql_ddl"]:
                if item["type"] == "BASE TABLE":
                    cursor.execute(item["ddl"].replace(mysql_name(SOURCE_DATABASE) + ".", mysql_name(database) + "."))
            for table in metadata["tables"]:
                table_name = table["TABLE_NAME"]
                all_columns = [c for c in metadata["columns"] if c["TABLE_NAME"] == table_name]
                fields = [c["COLUMN_NAME"] for c in all_columns if not c["GENERATION_EXPRESSION"]]
                indices = [i for i, c in enumerate(all_columns) if not c["GENERATION_EXPRESSION"]]
                insert = "INSERT INTO " + mysql_name(table_name) + " (" + ",".join(map(mysql_name, fields)) + ") VALUES (" + ",".join(["%s"] * len(fields)) + ")"
                batch = []
                for (payload,) in snapshot_connection.execute("SELECT data FROM rows WHERE table_name=? ORDER BY ordinal", (table_name,)):
                    row = json.loads(payload, object_hook=decode)
                    batch.append(tuple(row[i] for i in indices))
                    if len(batch) == 200:
                        cursor.executemany(insert, batch)
                        batch.clear()
                if batch:
                    cursor.executemany(insert, batch)
                # Explicit ID inserts do not preserve unused/reserved sequence values.
                if table.get("AUTO_INCREMENT") is not None:
                    cursor.execute("ALTER TABLE " + mysql_name(table_name) + " AUTO_INCREMENT="
                                   + str(int(table["AUTO_INCREMENT"])))
            target.commit()
            cursor.execute("SET SESSION FOREIGN_KEY_CHECKS=1")
            # Preserve the SQL mode that originally parsed each programmable object.
            source_objects = {r["ROUTINE_NAME"]: r for r in metadata["routines"]}
            source_objects.update({t["TRIGGER_NAME"]: t for t in metadata["triggers"]})
            for item in metadata["mysql_ddl"]:
                if item["type"] not in {"FUNCTION", "PROCEDURE", "TRIGGER"}:
                    continue
                source_object = source_objects[item["name"]]
                cursor.execute("SET SESSION sql_mode=%s", (source_object["SQL_MODE"],))
                definition = item["ddl"].replace(mysql_name(SOURCE_DATABASE) + ".", mysql_name(database) + ".")
                if re.search(r"\bsfjzcms_dev\s*\.", definition):
                    raise RuntimeError("Unexpected explicit source database reference in restore DDL")
                cursor.execute(definition)
            report = {"database": database, "snapshot_at": metadata["snapshot_completed_at"], "tables": {}}
            for table in metadata["tables"]:
                table_name = table["TABLE_NAME"]
                columns = [c for c in metadata["columns"] if c["TABLE_NAME"] == table_name]
                expected = [canonical_row(json.loads(row[0], object_hook=decode), columns) for row in snapshot_connection.execute("SELECT data FROM rows WHERE table_name=?", (table_name,))]
                cursor.execute("SELECT " + ",".join(mysql_name(c["COLUMN_NAME"]) for c in columns) + " FROM " + mysql_name(table_name))
                actual = [canonical_row(row, columns) for row in cursor]
                left = hashlib.sha256("\n".join(sorted(expected)).encode("utf-8")).hexdigest()
                right = hashlib.sha256("\n".join(sorted(actual)).encode("utf-8")).hexdigest()
                if len(expected) != len(actual) or left != right:
                    raise RuntimeError(f"MySQL recovery verification failed: {table_name}")
                report["tables"][table_name] = {"rows": len(actual), "sha256": right}
            cursor.execute("SELECT COUNT(*) FROM information_schema.triggers WHERE trigger_schema=%s", (database,))
            if cursor.fetchone()[0] != len(metadata["triggers"]):
                raise RuntimeError("Recovered trigger count mismatch")
            cursor.execute("SELECT COUNT(*) FROM information_schema.routines WHERE routine_schema=%s", (database,))
            if cursor.fetchone()[0] != len(metadata["routines"]):
                raise RuntimeError("Recovered routine count mismatch")
        target.commit()
    (path.parent / f"recovery-{database}.json").write_text(dumps(report), encoding="utf-8")
    print(dumps({"mysql_recovery": database, "tables": len(metadata["tables"]), "rows": sum(metadata["row_counts"].values()), "triggers": len(metadata["triggers"]), "routines": len(metadata["routines"]), "full_content": "verified"}))


def main():
    """Dispatch explicit migration stages; no stage implicitly overwrites a database."""
    parser = argparse.ArgumentParser(description=__doc__)
    commands = parser.add_subparsers(dest="command", required=True)
    export = commands.add_parser("snapshot")
    export.add_argument("path", type=Path)
    inspect = commands.add_parser("inspect")
    inspect.add_argument("path", type=Path)
    finalize = commands.add_parser("finalize-snapshot")
    finalize.add_argument("path", type=Path)
    schema = commands.add_parser("schema")
    schema.add_argument("path", type=Path)
    load = commands.add_parser("load-pg")
    load.add_argument("path", type=Path)
    load.add_argument("database", choices=["sfjzcms", "sfjzcms_test"])
    verify = commands.add_parser("verify-pg")
    verify.add_argument("path", type=Path)
    verify.add_argument("database", choices=["sfjzcms", "sfjzcms_test"])
    restore = commands.add_parser("restore-mysql")
    restore.add_argument("path", type=Path)
    restore.add_argument("database")
    objects = commands.add_parser("objects")
    objects.add_argument("path", type=Path)
    objects.add_argument("database", choices=["sfjzcms", "sfjzcms_test"])
    provision = commands.add_parser("provision-pg")
    provision.add_argument("path", type=Path)
    provision.add_argument("database", choices=["sfjzcms", "sfjzcms_test"])
    local = commands.add_parser("configure-local")
    local.add_argument("database", choices=["sfjzcms", "sfjzcms_test"])
    seal = commands.add_parser("seal-pg")
    seal.add_argument("path", type=Path)
    seal.add_argument("database", choices=["sfjzcms", "sfjzcms_test"])
    compat = commands.add_parser("compat-pg")
    compat.add_argument("database", choices=["sfjzcms", "sfjzcms_test"])
    recovery = commands.add_parser("snapshot-pg")
    recovery.add_argument("template", type=Path)
    recovery.add_argument("database", choices=["sfjzcms", "sfjzcms_test"])
    recovery.add_argument("path", type=Path)
    args = parser.parse_args()
    if args.command == "snapshot":
        snapshot(args.path)
    elif args.command == "finalize-snapshot":
        finalize_snapshot(args.path)
    elif args.command == "schema":
        from schema import generate

        connection, metadata = read_snapshot(args.path)
        with closing(connection):
            ddl, mapping = generate(metadata)
        output = args.path.parent / "schema-postgresql.sql"
        output.write_text(ddl, encoding="utf-8")
        output.with_suffix(".mapping.json").write_text(dumps(mapping), encoding="utf-8")
        print(dumps({"schema": str(output), "tables": mapping["source_tables"], "columns": len(mapping["types"]), "secondary_indexes": len(mapping["indexes"])}))
    elif args.command == "load-pg":
        load_pg(args.path, args.database)
    elif args.command == "verify-pg":
        connection, metadata = read_snapshot(args.path)
        with closing(connection), pg_connection(args.database) as target:
            report = verify_pg(connection, metadata, target)
        (args.path.parent / f"verification-{args.database}.json").write_text(dumps(report), encoding="utf-8")
    elif args.command == "restore-mysql":
        restore_mysql(args.path, args.database)
    elif args.command == "objects":
        from objects import generate

        connection, metadata = read_snapshot(args.path)
        with closing(connection):
            ddl = generate(metadata)
        (args.path.parent / "objects-postgresql.sql").write_text(ddl, encoding="utf-8")
        with pg_connection(args.database) as target:
            target.execute(ddl)
        print(dumps({"database": args.database, "source_triggers": len(metadata["triggers"]), "routines": len(metadata["routines"]), "status": "installed"}))
    elif args.command == "provision-pg":
        provision_pg(args.path, args.database)
    elif args.command == "configure-local":
        configure_local(args.database)
    elif args.command == "seal-pg":
        seal_pg(args.path, args.database)
    elif args.command == "compat-pg":
        compatibility_pg(args.database)
    elif args.command == "snapshot-pg":
        from recovery import snapshot_pg

        snapshot_pg(args.template, args.database, args.path)
    elif args.command == "inspect":
        connection, metadata = read_snapshot(args.path, allow_postgresql=True)
        with connection:
            print(dumps({"source": metadata["source"], "tables": len(metadata["tables"]), "columns": len(metadata["columns"]), "rows": sum(metadata["row_counts"].values()), "triggers": len(metadata["triggers"]), "routines": len(metadata["routines"]), "checksums": "verified"}))


if __name__ == "__main__":
    try:
        main()
    except Exception as error:
        # Do not expose driver exceptions: they can contain DSNs or row contents.
        detail = str(error) if isinstance(error, RuntimeError) else getattr(error, "sqlstate", "")
        print(f"Migration failed: {type(error).__name__} {detail}", file=sys.stderr)
        raise SystemExit(1)
