"""Preserve the development database's routines, audit/notification triggers and timestamps."""

from schema import literal, name, short_name


def generate(metadata):
    """Translate reviewed source object families, refusing unknown trigger behavior."""
    from inventory import require_current_inventory

    require_current_inventory(metadata)
    required = {"sf_audit_resolve_user_id", "sf_audit_resolve_display_name", "sf_business_text_normalize_text", "sf_business_text_normalize_compact", "sp_sfjz_guard_required_new_value", "sp_sfjz_guard_unmapped_old_value"}
    if {r["ROUTINE_NAME"] for r in metadata["routines"]} != required:
        raise RuntimeError("Source routine inventory changed; review its definitions")
    statements = [r"""
CREATE OR REPLACE FUNCTION public.sf_audit_resolve_user_id(p_value varchar(64)) RETURNS bigint
LANGUAGE plpgsql SET search_path=public,pg_catalog AS $$
DECLARE candidate_count bigint; candidate_id bigint;
BEGIN
  IF nullif(btrim(p_value),'') IS NULL THEN RETURN NULL; END IF;
  SELECT count(*),min(user_id) INTO candidate_count,candidate_id
    FROM public.sys_user WHERE user_name=p_value AND del_flag='0';
  RETURN CASE WHEN candidate_count=1 THEN candidate_id ELSE NULL END;
END $$;

CREATE OR REPLACE FUNCTION public.sf_audit_resolve_display_name(p_value varchar(64)) RETURNS varchar(64)
LANGUAGE plpgsql SET search_path=public,pg_catalog AS $$
DECLARE candidate_id bigint; display_name varchar(64);
BEGIN
  candidate_id := public.sf_audit_resolve_user_id(p_value);
  IF candidate_id IS NULL THEN RETURN p_value; END IF;
  SELECT coalesce(nullif(nick_name,''),user_name) INTO display_name
    FROM public.sys_user WHERE user_id=candidate_id LIMIT 1;
  RETURN coalesce(display_name,p_value);
END $$;
"""]
    replacements = [
        ('　', ' '), ('，', ','), ('。', '.'), ('、', ','), ('：', ':'), ('；', ';'),
        ('！', '!'), ('？', '?'), ('（', '('), ('）', ')'), ('【', '['), ('】', ']'),
        ('〔', '['), ('〕', ']'), ('〖', '['), ('〗', ']'), ('《', '<'), ('》', '>'),
        ('〈', '<'), ('〉', '>'), ('“', '"'), ('”', '"'), ('「', '"'), ('」', '"'),
        ('‘', "'"), ('’', "'"), ('『', "'"), ('』', "'"), ('—', '-'), ('–', '-'),
        ('―', '-'), ('…', '...'), ('［', '['), ('］', ']'), ('｛', '{'), ('｝', '}'),
        ('／', '/'), ('＼', '\\'), ('＋', '+'), ('＝', '='), ('＠', '@'), ('＃', '#'),
        ('％', '%'), ('＆', '&'), ('＊', '*'), ('｜', '|'), ('～', '~'),
    ]
    original = next(r["ROUTINE_DEFINITION"] for r in metadata["routines"] if r["ROUTINE_NAME"] == "sf_business_text_normalize_text")
    if any(left not in original for left, _ in replacements):
        raise RuntimeError("Source text-normalization rules changed")
    body = "\n".join("  v_text := replace(v_text COLLATE \"C\", " + literal(left) + ", " + literal(right) + ");" for left, right in replacements)
    statements.append("CREATE OR REPLACE FUNCTION public.sf_business_text_normalize_text(input_value text) RETURNS text LANGUAGE plpgsql IMMUTABLE SET search_path=public,pg_catalog AS $$\nDECLARE v_text text := input_value;\nBEGIN\n  IF input_value IS NULL THEN RETURN NULL; END IF;\n" + body + "\n  RETURN btrim(v_text);\nEND $$;")
    statements.append(r"""
-- Only text-origin UNSIGNED casts remain in these Mappers. MySQL accepts a
-- numeric prefix, returns zero for other strings and saturates overflow.
CREATE OR REPLACE FUNCTION public.sfjz_mysql_unsigned(input_value text) RETURNS numeric
LANGUAGE plpgsql IMMUTABLE SET search_path=public,pg_catalog AS $$
DECLARE prefix text; magnitude text; negative boolean; number_value numeric;
BEGIN
  IF input_value IS NULL THEN RETURN NULL; END IF;
  prefix := substring(input_value COLLATE "C" from E'^[ \t]*([+-]?[0-9]+)');
  IF prefix IS NULL THEN RETURN 0; END IF;
  negative := left(prefix,1)='-';
  magnitude := ltrim(ltrim(prefix,'+-'),'0');
  IF magnitude='' THEN RETURN 0; END IF;
  IF length(magnitude)>20 THEN
    RETURN CASE WHEN negative THEN 9223372036854775808::numeric ELSE 18446744073709551615::numeric END;
  END IF;
  number_value := magnitude::numeric;
  IF negative THEN RETURN 18446744073709551616::numeric-least(number_value,9223372036854775808::numeric); END IF;
  RETURN least(number_value,18446744073709551615::numeric);
END $$;

CREATE OR REPLACE FUNCTION public.sf_business_text_normalize_compact(input_value text) RETURNS text
LANGUAGE sql IMMUTABLE SET search_path=public,pg_catalog AS $$
  SELECT regexp_replace(public.sf_business_text_normalize_text(input_value) COLLATE "C",
    U&'[\0009-\000D\0020\0085\00A0\1680\2000-\200A\2028\2029\202F\205F\3000]+','','g')
$$;

CREATE OR REPLACE PROCEDURE public.sp_sfjz_guard_required_new_value(
  p_table_name varchar(64),p_value_column_name varchar(64),p_label varchar(80))
LANGUAGE plpgsql SET search_path=public,pg_catalog AS $$
DECLARE missing_count bigint;
BEGIN
  IF p_table_name COLLATE "C" !~ '^[a-z_][a-z_0-9]*$'
     OR p_value_column_name COLLATE "C" !~ '^[a-z_][a-z_0-9]*$' THEN
    RAISE EXCEPTION 'Invalid migration identifier';
  END IF;
  EXECUTE format('SELECT count(*) FROM public.%I WHERE coalesce(del_flag,''0'')=''0'' AND nullif(%I,'''') IS NULL',p_table_name,p_value_column_name) INTO missing_count;
  IF missing_count>0 THEN RAISE EXCEPTION '标准字段迁移中止：%存在空字典值',p_label; END IF;
END $$;

CREATE OR REPLACE PROCEDURE public.sp_sfjz_guard_unmapped_old_value(
  p_table_name varchar(64),p_old_column_name varchar(64),p_value_column_name varchar(64),p_label varchar(80))
LANGUAGE plpgsql SET search_path=public,pg_catalog AS $$
DECLARE missing_count bigint;
BEGIN
  IF p_table_name COLLATE "C" !~ '^[a-z_][a-z_0-9]*$'
     OR p_old_column_name COLLATE "C" !~ '^[a-z_][a-z_0-9]*$'
     OR p_value_column_name COLLATE "C" !~ '^[a-z_][a-z_0-9]*$' THEN
    RAISE EXCEPTION 'Invalid migration identifier';
  END IF;
  IF EXISTS(SELECT 1 FROM information_schema.columns WHERE table_catalog=current_database() AND table_schema='public' AND table_name=p_table_name AND column_name=p_old_column_name) THEN
    EXECUTE format('SELECT count(*) FROM public.%I WHERE coalesce(del_flag,''0'')=''0'' AND nullif(%I,'''') IS NOT NULL AND nullif(%I,'''') IS NULL',p_table_name,p_old_column_name,p_value_column_name) INTO missing_count;
    IF missing_count>0 THEN RAISE EXCEPTION '标准字段迁移中止：%存在未匹配字典旧值',p_label; END IF;
  END IF;
END $$;

-- The source has five audit trigger families, including deliberate no-op updates.
CREATE OR REPLACE FUNCTION public.sfjz_audit_stamp() RETURNS trigger
LANGUAGE plpgsql SET search_path=public,pg_catalog AS $$
DECLARE actor_id bigint;
BEGIN
  IF TG_OP='INSERT' THEN
    IF TG_ARGV[0]='1' THEN
      actor_id := public.sf_audit_resolve_user_id(NEW.create_by);
      IF actor_id IS NOT NULL THEN
        NEW.create_user_id := actor_id;
        NEW.create_by := public.sf_audit_resolve_display_name(NEW.create_by);
      END IF;
    END IF;
    IF TG_ARGV[1]='1' THEN
      actor_id := public.sf_audit_resolve_user_id(NEW.update_by);
      IF actor_id IS NOT NULL THEN
        NEW.update_user_id := actor_id;
        NEW.update_by := public.sf_audit_resolve_display_name(NEW.update_by);
      END IF;
    END IF;
  ELSE
    IF TG_ARGV[2]='1' THEN
      IF NEW.update_by IS DISTINCT FROM OLD.update_by THEN
        actor_id := public.sf_audit_resolve_user_id(NEW.update_by);
        IF actor_id IS NOT NULL THEN
          NEW.update_user_id := actor_id;
          NEW.update_by := public.sf_audit_resolve_display_name(NEW.update_by);
        END IF;
      END IF;
    END IF;
  END IF;
  RETURN NEW;
END $$;

CREATE OR REPLACE FUNCTION public.sfjz_task_notification_version() RETURNS trigger
LANGUAGE plpgsql SET search_path=public,pg_catalog AS $$
BEGIN
  IF TG_OP='INSERT' THEN
    IF NEW.notify_status=1 THEN
      INSERT INTO public.sys_notification_user_state(user_id,content_version,attention_version,create_time,update_time)
      VALUES(NEW.assignee_user_id,1,CASE WHEN NEW.task_status=0 THEN 1 ELSE 0 END,date_trunc('second',statement_timestamp()),date_trunc('second',statement_timestamp()))
      ON CONFLICT(user_id) DO UPDATE SET content_version=sys_notification_user_state.content_version+1,
        attention_version=sys_notification_user_state.attention_version+EXCLUDED.attention_version,
        update_time=date_trunc('second',statement_timestamp());
    END IF;
  ELSIF OLD.assignee_user_id IS DISTINCT FROM NEW.assignee_user_id
     OR OLD.task_status IS DISTINCT FROM NEW.task_status
     OR OLD.read_status IS DISTINCT FROM NEW.read_status
     OR OLD.notify_status IS DISTINCT FROM NEW.notify_status
     OR OLD.deadline_remind_stage IS DISTINCT FROM NEW.deadline_remind_stage THEN
    INSERT INTO public.sys_notification_user_state(user_id,content_version,attention_version,create_time,update_time)
    VALUES(OLD.assignee_user_id,1,0,date_trunc('second',statement_timestamp()),date_trunc('second',statement_timestamp()))
    ON CONFLICT(user_id) DO UPDATE SET content_version=sys_notification_user_state.content_version+1,update_time=date_trunc('second',statement_timestamp());
    INSERT INTO public.sys_notification_user_state(user_id,content_version,attention_version,create_time,update_time)
    VALUES(NEW.assignee_user_id,1,
      CASE WHEN NEW.task_status=0 AND NEW.notify_status=1 AND
        (OLD.assignee_user_id IS DISTINCT FROM NEW.assignee_user_id OR OLD.notify_status=0 OR NEW.deadline_remind_stage>OLD.deadline_remind_stage)
      THEN 1 ELSE 0 END,date_trunc('second',statement_timestamp()),date_trunc('second',statement_timestamp()))
    ON CONFLICT(user_id) DO UPDATE SET content_version=sys_notification_user_state.content_version+1,
      attention_version=sys_notification_user_state.attention_version+EXCLUDED.attention_version,
      update_time=date_trunc('second',statement_timestamp());
  END IF;
  RETURN NEW;
END $$;

CREATE OR REPLACE FUNCTION public.sfjz_touch_timestamp() RETURNS trigger
LANGUAGE plpgsql SET search_path=public,pg_catalog AS $$
BEGIN
  -- UPDATE OF statement triggers distinguish an explicitly assigned OLD value
  -- from an omitted column, including ON CONFLICT's SET list.
  IF coalesce(current_setting('sfjz.explicit_timestamp_'||TG_RELID::text,true),'0')<>'1'
     AND NEW IS DISTINCT FROM OLD AND NEW.update_time IS NOT DISTINCT FROM OLD.update_time THEN
    NEW.update_time := date_trunc(TG_ARGV[0],statement_timestamp())::timestamp;
  END IF;
  RETURN NEW;
END $$;

CREATE OR REPLACE FUNCTION public.sfjz_timestamp_assignment() RETURNS trigger
LANGUAGE plpgsql SET search_path=public,pg_catalog AS $$
BEGIN
  PERFORM set_config('sfjz.explicit_timestamp_'||TG_RELID::text,TG_ARGV[0],true);
  RETURN NULL;
END $$;
""")
    for trigger in metadata["triggers"]:
        trigger_name = trigger["TRIGGER_NAME"]
        body = trigger["ACTION_STATEMENT"]
        event, timing = trigger["EVENT_MANIPULATION"], trigger["ACTION_TIMING"]
        if trigger_name.startswith("trg_audit_"):
            if timing != "BEFORE" or event not in {"INSERT", "UPDATE"}:
                raise RuntimeError("Unexpected source audit trigger event")
            create = event == "INSERT" and "NEW.create_user_id" in body
            update_insert = event == "INSERT" and "NEW.update_user_id" in body
            update_change = event == "UPDATE" and "OLD.update_by" in body
            arguments = ",".join(literal("1" if flag else "0") for flag in [create, update_insert, update_change])
            function = "sfjz_audit_stamp(" + arguments + ")"
        elif trigger_name in {"trg_workflow_task_notification_insert", "trg_workflow_task_notification_update"}:
            if timing != "AFTER" or trigger["EVENT_OBJECT_TABLE"] != "sys_workflow_task":
                raise RuntimeError("Unexpected source notification trigger event")
            function = "sfjz_task_notification_version()"
        else:
            raise RuntimeError("Unreviewed source trigger: " + trigger_name)
        statements.append("CREATE OR REPLACE TRIGGER " + name(trigger_name) + " " + timing + " " + event + " ON public." + name(trigger["EVENT_OBJECT_TABLE"]) + " FOR EACH ROW EXECUTE FUNCTION public." + function + ";")
    for column in metadata["columns"]:
        if "on update" in column["EXTRA"].lower():
            if column["COLUMN_NAME"] != "update_time":
                raise RuntimeError("Unreviewed automatic timestamp column")
            table = name(column["TABLE_NAME"])
            # Reset first on every statement, then mark explicit assignments;
            # the reviewed source triggers never recursively update this table.
            for prefix, event, flag in [("aa_sfjz_timestamp_", "UPDATE", "0"), ("ab_sfjz_timestamp_", "UPDATE OF update_time", "1")]:
                statements.append("CREATE OR REPLACE TRIGGER " + name(short_name(prefix + column["TABLE_NAME"])) + " BEFORE " + event + " ON public." + table + " FOR EACH STATEMENT EXECUTE FUNCTION public.sfjz_timestamp_assignment(" + literal(flag) + ");")
            unit = "milliseconds" if column["DATETIME_PRECISION"] == 3 else "microseconds" if column["DATETIME_PRECISION"] == 6 else "second"
            statements.append("CREATE OR REPLACE TRIGGER " + name(short_name("zz_sfjz_touch_" + column["TABLE_NAME"])) + " BEFORE UPDATE ON public." + table + " FOR EACH ROW EXECUTE FUNCTION public.sfjz_touch_timestamp(" + literal(unit) + ");")
    return "\n\n".join(statements) + "\n"
