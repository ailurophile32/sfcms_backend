package com.liangyu.system.enums;

public enum BusinessFormKey
{
    NUCLEAR_QUALITY_PLAN("nuclear_quality_plan", "核电质量计划", 2010L),
    WORK_CONTACT("work_contact", "工作联系单", 2011L),
    QUALITY_RELEASE("quality_release", "质量监督放行", 2012L),
    RCA("rca", "RCA", 2013L),
    WITNESS_NOTICE("witness_notice", "见证通知管理", 2014L),
    INTERNAL_WITNESS_PLAN("internal_witness_plan", "厂内见证计划", 2015L);

    private final String key;

    private final String name;

    private final Long legacyMenuId;

    BusinessFormKey(String key, String name, Long legacyMenuId)
    {
        this.key = key;
        this.name = name;
        this.legacyMenuId = legacyMenuId;
    }

    public String key()
    {
        return key;
    }

    public String formName()
    {
        return name;
    }

    public Long legacyMenuId()
    {
        return legacyMenuId;
    }

    public static BusinessFormKey fromKey(String key)
    {
        String text = trim(key);
        if (text == null)
        {
            return null;
        }
        for (BusinessFormKey item : values())
        {
            if (item.key.equals(text))
            {
                return item;
            }
        }
        return null;
    }

    public static BusinessFormKey fromMenuId(Long menuId)
    {
        if (menuId == null)
        {
            return null;
        }
        for (BusinessFormKey item : values())
        {
            if (item.legacyMenuId.equals(menuId))
            {
                return item;
            }
        }
        return null;
    }

    public static String resolveKey(String formKey, Long formType)
    {
        BusinessFormKey byKey = fromKey(formKey);
        if (byKey != null)
        {
            return byKey.key;
        }
        BusinessFormKey byMenu = fromMenuId(formType);
        return byMenu == null ? trim(formKey) : byMenu.key;
    }

    private static String trim(String value)
    {
        if (value == null)
        {
            return null;
        }
        String text = value.trim();
        return text.isEmpty() ? null : text;
    }
}
