package com.liangyu.system.enums;

import static org.junit.jupiter.api.Assertions.assertEquals;
import org.junit.jupiter.api.Test;

class BusinessFormKeyNameTest
{
    @Test
    void internalNamesKeepStableBusinessAndMenuKeys()
    {
        assertEquals("厂内核电质量计划", BusinessFormKey.fromCode(0).formName());
        assertEquals("厂内见证通知单", BusinessFormKey.fromCode(4).formName());
        assertEquals(153L, BusinessFormKey.NUCLEAR_QUALITY_PLAN.legacyMenuId());
        assertEquals(157L, BusinessFormKey.WITNESS_NOTICE.legacyMenuId());
        assertEquals("供方见证通知单", BusinessFormKey.fromCode(8).formName());
        assertEquals(BusinessFormKey.SUPPLIER_WITNESS_NOTICE, BusinessFormKey.fromCode(8));
    }
}
