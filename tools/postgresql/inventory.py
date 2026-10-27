"""Backup tables retired from both live migration endpoints by explicit user request."""

RETIRED_BACKUP_TABLES = frozenset({
    'bak_business_menu_route_20261022',
    'bak_default_table_line_no_20261022',
    'bak_iwp_flow_restore_20261021_config',
    'bak_iwp_relation_20261022_archive_package',
    'bak_iwp_relation_20261022_archive_point',
    'bak_iwp_relation_20261022_business_notification',
    'bak_iwp_relation_20261022_notice',
    'bak_iwp_relation_20261022_plan',
    'bak_iwp_relation_20261022_workflow_instance',
    'bak_iwp_relation_20261022_workflow_log',
    'bak_iwp_relation_20261022_workflow_message',
    'bak_iwp_relation_20261022_workflow_message_recipient',
    'bak_iwp_relation_20261022_workflow_task',
    'bak_qmr_20261021_v3_config',
    'bak_qmr_20261021_v3_instance',
    'bak_qmr_20261021_v3_log',
    'bak_qmr_20261021_v3_release',
    'bak_qmr_20261021_v3_snapshot',
    'bak_qmr_20261021_v3_task',
    'bak_user_table_line_no_20261022',
    'sf_business_text_normalization_backup',
    'sf_dict_data_internal_witness_result_bak_20261026',
    'sf_internal_witness_plan_over_point_bak_20261026',
    'sf_iwp_source_point_backup_20260928',
    'sf_nqp_copy_menu_backup',
    'sf_nqp_copy_role_menu_backup',
    'sf_nqp_version_link_backup',
})


def require_current_inventory(metadata):
    """Refuse stale full snapshots so a rerun cannot silently recreate retired tables."""
    found = RETIRED_BACKUP_TABLES.intersection(t["TABLE_NAME"] for t in metadata["tables"])
    if found:
        raise RuntimeError("Snapshot predates the approved backup cleanup; use the post-cleanup snapshot")
