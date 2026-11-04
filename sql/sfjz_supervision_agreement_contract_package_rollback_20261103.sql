-- PostgreSQL：回滚前先导出两列数据；删除列后已录入号码无法从表中恢复。
ALTER TABLE sf_supervision_agreement
    DROP COLUMN IF EXISTS contract_no,
    DROP COLUMN IF EXISTS purchase_package_no;
