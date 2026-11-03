-- PostgreSQL：监造协议台账增加合同号、采购包号；存量记录保持 NULL。
ALTER TABLE sf_supervision_agreement
    ADD COLUMN IF NOT EXISTS contract_no varchar(120),
    ADD COLUMN IF NOT EXISTS purchase_package_no varchar(120);

COMMENT ON COLUMN sf_supervision_agreement.contract_no IS '合同号';
COMMENT ON COLUMN sf_supervision_agreement.purchase_package_no IS '采购包号';
