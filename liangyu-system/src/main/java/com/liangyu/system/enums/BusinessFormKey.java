package com.liangyu.system.enums;

/** 业务表单数值编码与历史菜单 ID 的映射。 */
public enum BusinessFormKey
{
    /** 厂内核电质量计划。 */
    NUCLEAR_QUALITY_PLAN(0, "厂内核电质量计划", 153L),
    /** 工作联系单。 */
    WORK_CONTACT(1, "工作联系单", 221L),
    /** 质量监装放行。 */
    QUALITY_RELEASE(2, "质量监装放行", 155L),
    /** RCA。 */
    RCA(3, "意见整改单", 156L),
    /** 厂内见证通知单。 */
    WITNESS_NOTICE(4, "厂内见证通知单", 157L),
    /** 厂内见证计划。 */
    INTERNAL_WITNESS_PLAN(5, "厂内见证计划", 158L),
    /** 中核质量计划变更单。 */
    CNNC_QUALITY_PLAN_CHANGE(6, "中核质量计划变更单", 189L),
    /** 问题知识库。 */
    KNOWLEDGE_BASE(7, "问题知识库", null),
    /** 供方见证通知单，菜单ID由实际菜单配置解析。 */
    SUPPLIER_WITNESS_NOTICE(8, "供方见证通知单", null);

    public boolean isWitnessNotice()
    {
        return this == WITNESS_NOTICE || this == SUPPLIER_WITNESS_NOTICE;
    }

    public static boolean isWitnessNotice(Integer code)
    {
        BusinessFormKey form = fromCode(code);
        return form != null && form.isWitnessNotice();
    }

    /** 数据库存储的稳定数值编码。 */
    private final Integer code;

    /** 业务表单展示名称。 */
    private final String name;

    /** 兼容现有菜单关联的菜单 ID。 */
    private final Long legacyMenuId;

    BusinessFormKey(Integer code, String name, Long legacyMenuId)
    {
        this.code = code;
        this.name = name;
        this.legacyMenuId = legacyMenuId;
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
