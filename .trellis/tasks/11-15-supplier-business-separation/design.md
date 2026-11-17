# 已确认设计

- 质量计划复用sf_nuclear_quality_plan，增加plan_scope smallint非空默认0，0厂内1供方。新接口固定scope=1，旧接口固定0，所有ID和历史访问复核范围。
- 供方保存和升版直接status=3/stage=6，无workflow_instance_id；已入库正文只读。扩展form_json保留参与方、点和外部签字。
- sf_supplier_witness_plan增加product_type varchar(100)、source_plan_id bigint、source_row_key varchar(200)、source_snapshot_json jsonb（允许空）；按Ⅱ/B方W/H生成候选，供方字典未匹配需补选。系统外工号合法，协议仅可选带入。
- 通知复用sf_witness_notice.category_type及来源ID；新业务编码8。旧供方实例沿用4，新启动供方流程用8。新增菜单动态分配ID并统一解析绑定，原枚举旧ID不变。
- 新流程独立复制原启用发布快照与人员；通知编号规则从原规则复制，格式加GF-，独立流水。
- 菜单角色权限逐按钮复制，字典引用和列白名单同批维护。SQL幂等、有事务、原配置不变，附回滚保护及核验。
