package com.liangyu.system.enums;

/** 业务表单数值编码与历史菜单 ID 的映射。 */
public enum BusinessFormKey
{
    /** 核电质量计划。 */
    NUCLEAR_QUALITY_PLAN(0, "核电质量计划", 153L, "sf_nuclear_quality_plan", "plan_id"),
    /** 工作联系单。 */
    WORK_CONTACT(1, "工作联系单", 221L, "sf_work_contact", "contact_id"),
    /** 质量监装放行。 */
    QUALITY_RELEASE(2, "质量监装放行", 155L, "sf_quality_monitor_release", "release_id"),
    /** RCA。 */
    RCA(3, "RCA", 156L, "sf_rca_report", "report_id"),
    /** 见证通知管理。 */
    WITNESS_NOTICE(4, "见证通知管理", 157L, "sf_witness_notice", "notice_id"),
    /** 厂内见证计划。 */
    INTERNAL_WITNESS_PLAN(5, "厂内见证计划", 158L, "sf_internal_witness_plan", "plan_id"),
    /** 中核质量计划变更单。 */
    CNNC_QUALITY_PLAN_CHANGE(6, "中核质量计划变更单", 189L, "sf_cnnc_quality_plan_change", "change_id"),
    /** 问题知识库。 */
    KNOWLEDGE_BASE(7, "问题知识库", null, "sf_kb_document", "document_id");

    /** 数据库存储的稳定数值编码。 */
    private final Integer code;

    /** 业务表单展示名称。 */
    private final String name;

    /** 兼容现有菜单关联的菜单 ID。 */
    private final Long legacyMenuId;

    /** 流程实例关联的业务表名，仅允许枚举白名单参与动态 SQL。 */
    private final String businessTable;

    /** 业务表主键列名，仅允许枚举白名单参与动态 SQL。 */
    private final String businessIdColumn;

    BusinessFormKey(Integer code, String name, Long legacyMenuId, String businessTable, String businessIdColumn)
    {
        this.code = code;
        this.name = name;
        this.legacyMenuId = legacyMenuId;
        this.businessTable = businessTable;
        this.businessIdColumn = businessIdColumn;
    }

    /** 返回数据库存储编码。 */
    public Integer code()
    {
        return code;
    }

    /** 返回业务表单展示名称。 */
    public String formName()
    {
        return name;
    }

    /** 返回兼容使用的菜单 ID。 */
    public Long legacyMenuId()
    {
        return legacyMenuId;
    }

    /** 返回流程实例可查询的业务表名；为空表示当前表单暂未接入范围办理人。 */
    public String businessTable()
    {
        return businessTable;
    }

    /** 返回流程实例可查询的业务表主键列名；为空表示当前表单暂未接入范围办理人。 */
    public String businessIdColumn()
    {
        return businessIdColumn;
    }

    /** 按数值编码解析业务表单。 */
    public static BusinessFormKey fromCode(Integer code)
    {
        if (code == null)
        {
            return null;
        }
        for (BusinessFormKey item : values())
        {
            if (item.code.equals(code))
            {
                return item;
            }
        }
        return null;
    }

    /** 按历史菜单 ID 解析业务表单。 */
    public static BusinessFormKey fromMenuId(Long menuId)
    {
        if (menuId == null)
        {
            return null;
        }
        for (BusinessFormKey item : values())
        {
            if (item.legacyMenuId != null && item.legacyMenuId.equals(menuId))
            {
                return item;
            }
        }
        return null;
    }

    /** 优先使用数值编码，缺失时兼容历史菜单 ID。 */
    public static BusinessFormKey resolve(Integer code, Long menuId)
    {
        BusinessFormKey byCode = fromCode(code);
        if (byCode != null)
        {
            return byCode;
        }
        return fromMenuId(menuId);
    }
}
