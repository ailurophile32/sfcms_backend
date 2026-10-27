"""Generate explicit PostgreSQL DDL from the approved MySQL development snapshot."""

from collections import defaultdict
import hashlib
import re


def name(value):
    """Quote a catalog identifier, keeping PostgreSQL's lower-case source names."""
    return '"' + value.replace('"', '""') + '"'


def literal(value):
    """Quote a string under standard_conforming_strings, without SQL interpolation."""
    return "'" + str(value).replace("'", "''") + "'"


def short_name(value):
    """Avoid PostgreSQL's silent identifier truncation and resulting collisions."""
    encoded = value.encode("utf-8")
    if len(encoded) <= 63:
        return value
    prefix = encoded[:50].decode("utf-8", errors="ignore")
    return prefix + "_" + hashlib.sha256(encoded).hexdigest()[:10]


def archive(table):
    """Prioritize original active index names needed by runtime schema probes."""
    return table.startswith("bak_") or "backup" in table or "_bak_" in table


def column_type(column):
    """Map source legal ranges without changing business numeric flags to booleans."""
    source = column["DATA_TYPE"].lower()
    unsigned = "unsigned" in column["COLUMN_TYPE"].lower()
    table, field = column["TABLE_NAME"], column["COLUMN_NAME"]
    # Quartz's PostgreSQL delegate binds actual JDBC booleans rather than strings.
    quartz_boolean = {"is_durable", "is_nonconcurrent", "is_update_data", "requests_recovery", "bool_prop_1", "bool_prop_2"}
    if table.startswith("qrtz_") and field in quartz_boolean:
        return "boolean"
    integer = {"tinyint": ("smallint", "smallint"), "smallint": ("smallint", "integer"), "int": ("integer", "bigint"), "bigint": ("bigint", "numeric(20,0)")}
    if source in integer:
        return integer[source][int(unsigned)]
    if source in {"varchar", "char"}:
        size = column["CHARACTER_MAXIMUM_LENGTH"]
        # These two active tables must support the existing PK-string soft delete.
        if field == "del_flag" and table in {"sf_work_contact_attachment_receipt", "sys_workflow_config_snapshot"}:
            return "varchar(20)"
        # MySQL returns CHAR without padding; varchar preserves that API behavior.
        return f"varchar({size})"
    if source in {"text", "mediumtext", "longtext", "tinytext"}:
        return "text"
    if source in {"blob", "mediumblob", "longblob", "tinyblob", "binary", "varbinary"}:
        return "bytea"
    if source in {"decimal", "numeric"}:
        return f"numeric({column['NUMERIC_PRECISION']},{column['NUMERIC_SCALE']})"
    if source in {"datetime", "timestamp"}:
        return f"timestamp({column['DATETIME_PRECISION'] or 0}) without time zone"
    if source == "time":
        return f"time({column['DATETIME_PRECISION'] or 0}) without time zone"
    if source == "date":
        return "date"
    if source == "json":
        return "jsonb"
    if source in {"double", "float"}:
        return "double precision" if source == "double" else "real"
    raise ValueError(f"Unsupported source type: {table}.{field} ({source})")


def generate(metadata):
    """Generate a complete fresh-database schema and stable index mapping; never DROP."""
    from inventory import require_current_inventory

    require_current_inventory(metadata)
    columns = defaultdict(list)
    indexes = defaultdict(list)
    for column in metadata["columns"]:
        columns[column["TABLE_NAME"]].append(column)
    for index in metadata["indexes"]:
        indexes[(index["TABLE_NAME"], index["INDEX_NAME"])].append(index)
    generated = {
        ("sf_work_contact_dqt_source", "active_upload_id"): "CASE WHEN del_flag = '0' THEN upload_id ELSE NULL END",
        ("sys_workflow_task", "notice_kind"): "CASE WHEN record_type = 2 THEN coalesce(action_code, '') ELSE '' END",
    }
    statements = [
        "-- Generated from the complete sfjzcms_dev snapshot; apply only to an empty approved target.",
        "SET standard_conforming_strings = on;",
        "SET TIME ZONE 'Asia/Shanghai';",
        "CREATE COLLATION IF NOT EXISTS public.sfjz_ai_ci (provider=icu, locale='und-u-ks-level1', deterministic=false);",
    ]
    type_map = {}
    for table in metadata["tables"]:
        table_name = table["TABLE_NAME"]
        definitions = []
        for column in columns[table_name]:
            field = column["COLUMN_NAME"]
            target_type = column_type(column)
            type_map[f"{table_name}.{field}"] = target_type
            definition = name(field) + " " + target_type
            if column["COLLATION_NAME"] and target_type != "boolean":
                definition += " COLLATE public.sfjz_ai_ci"
            extra = column["EXTRA"].lower()
            if column["GENERATION_EXPRESSION"]:
                expression = generated.get((table_name, field))
                if not expression:
                    raise ValueError(f"Unreviewed generated column: {table_name}.{field}")
                definition += " GENERATED ALWAYS AS (" + expression + ") STORED"
            elif "auto_increment" in extra:
                definition += " GENERATED BY DEFAULT AS IDENTITY"
            elif column["COLUMN_DEFAULT"] is not None:
                default = column["COLUMN_DEFAULT"]
                if re.fullmatch(r"current_timestamp(?:\(\d?\))?", str(default), flags=re.I):
                    precision = column["DATETIME_PRECISION"] or 0
                    unit = "milliseconds" if precision == 3 else "microseconds" if precision == 6 else "second"
                    definition += " DEFAULT (date_trunc(" + literal(unit) + ", statement_timestamp())::timestamp)"
                elif target_type == "boolean":
                    if str(default).lower() not in {"0", "1", "true", "false"}:
                        raise ValueError(f"Unsupported Quartz boolean default: {table_name}.{field}")
                    definition += " DEFAULT " + ("true" if str(default).lower() in {"1", "true"} else "false")
                elif "default_generated" in extra:
                    raise ValueError(f"Unreviewed default expression: {table_name}.{field}")
                else:
                    definition += " DEFAULT " + literal(default)
            if column["IS_NULLABLE"] == "NO":
                definition += " NOT NULL"
            if "unsigned" in column["COLUMN_TYPE"].lower() and target_type != "boolean":
                maxima = {"tinyint": 255, "smallint": 65535, "int": 4294967295, "bigint": 18446744073709551615}
                definition += f" CHECK ({name(field)} BETWEEN 0 AND {maxima[column['DATA_TYPE']]})"
            definitions.append(definition)
        primary = indexes.get((table_name, "PRIMARY"), [])
        if not primary:
            raise ValueError(f"Source table has no primary key: {table_name}")
        definitions.append("CONSTRAINT " + name(short_name(table_name + "_pkey")) + " PRIMARY KEY (" + ", ".join(name(i["COLUMN_NAME"]) for i in primary) + ")")
        statements.append("CREATE TABLE public." + name(table_name) + " (\n  " + ",\n  ".join(definitions) + "\n);")
        if table["TABLE_COMMENT"]:
            statements.append("COMMENT ON TABLE public." + name(table_name) + " IS " + literal(table["TABLE_COMMENT"]) + ";")
        for column in columns[table_name]:
            if column["COLUMN_COMMENT"]:
                statements.append("COMMENT ON COLUMN public." + name(table_name) + "." + name(column["COLUMN_NAME"]) + " IS " + literal(column["COLUMN_COMMENT"]) + ";")
    # Relation names (tables, indexes, sequences) share the schema namespace.
    used = {t["TABLE_NAME"] for t in metadata["tables"]}
    used.update(short_name(t["TABLE_NAME"] + "_pkey") for t in metadata["tables"])
    used.update(short_name(c["TABLE_NAME"] + "_" + c["COLUMN_NAME"] + "_seq") for c in metadata["columns"] if "auto_increment" in c["EXTRA"])
    index_map = {}
    for (table_name, original), parts in sorted(indexes.items(), key=lambda item: (archive(item[0][0]), item[0])):
        if original == "PRIMARY":
            continue
        target = short_name(original)
        if target in used:
            target = short_name(table_name + "_" + original)
        if target in used:
            raise ValueError(f"Index name collision: {table_name}.{original}")
        used.add(target)
        index_map[f"{table_name}.{original}"] = target
        expressions = []
        for part in parts:
            if part["INDEX_TYPE"] != "BTREE" or part.get("EXPRESSION") or not part["COLUMN_NAME"]:
                raise ValueError(f"Unreviewed source index: {table_name}.{original}")
            expression = name(part["COLUMN_NAME"])
            if part["SUB_PART"]:
                expression = f"left({expression}, {int(part['SUB_PART'])})"
            if part["COLLATION"] == "D":
                expression += " DESC"
            expressions.append(expression)
        statements.append("CREATE " + ("UNIQUE " if parts[0]["NON_UNIQUE"] == 0 else "") + "INDEX " + name(target) + " ON public." + name(table_name) + " (" + ", ".join(expressions) + ");")
    foreign_parts = defaultdict(list)
    for key in metadata["keys"]:
        if key["REFERENCED_TABLE_NAME"]:
            foreign_parts[(key["TABLE_NAME"], key["CONSTRAINT_NAME"])].append(key)
    for constraint in metadata["foreign_keys"]:
        table_name, constraint_name = constraint["TABLE_NAME"], constraint["CONSTRAINT_NAME"]
        parts = foreign_parts[(table_name, constraint_name)]
        statements.append("ALTER TABLE public." + name(table_name) + " ADD CONSTRAINT " + name(short_name(constraint_name)) + " FOREIGN KEY (" + ", ".join(name(p["COLUMN_NAME"]) for p in parts) + ") REFERENCES public." + name(parts[0]["REFERENCED_TABLE_NAME"]) + " (" + ", ".join(name(p["REFERENCED_COLUMN_NAME"]) for p in parts) + ") ON DELETE " + constraint["DELETE_RULE"] + " ON UPDATE " + constraint["UPDATE_RULE"] + ";")
    return "\n\n".join(statements) + "\n", {"types": type_map, "indexes": index_map, "source_tables": len(metadata["tables"])}
