alter table sys_user
  add column external_company varchar(100) default '' comment '外部公司' after user_type,
  add column external_dept varchar(100) default '' comment '外部部门' after external_company_name;
