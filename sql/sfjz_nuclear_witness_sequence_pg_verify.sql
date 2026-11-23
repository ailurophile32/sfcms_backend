-- 只读核验；记录目标身份和结构。历史序号不要求回填。
SELECT current_database(), current_user, inet_server_addr(), inet_server_port();
SELECT table_name,column_name,data_type,character_maximum_length,is_nullable,column_default
FROM information_schema.columns WHERE table_schema='public'
AND table_name IN ('sf_internal_witness_plan','sf_supplier_witness_plan','sf_witness_notice') AND column_name='serial_no'
ORDER BY table_name;
SELECT indexname,indexdef FROM pg_indexes WHERE schemaname='public' AND indexname='idx_sf_iwp_nuclear_sequence';
