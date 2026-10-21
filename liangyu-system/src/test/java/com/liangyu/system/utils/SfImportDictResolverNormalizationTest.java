package com.liangyu.system.utils;

import static org.junit.jupiter.api.Assertions.assertEquals;
import java.util.List;
import org.junit.jupiter.api.Test;
import com.liangyu.common.constant.UserConstants;
import com.liangyu.system.domain.SfDictData;

/** 验证自定义 POI 导入按字段语义兼容中英文符号和匹配字段空白。 */
class SfImportDictResolverNormalizationTest
{
    @Test
    void compactBusinessDictionaryLabelsMatchAcrossPunctuationAndWhitespace()
    {
        SfDictData item = new SfDictData();
        item.setDictLabel("转 子（总装）、检查");
        item.setDictValue("P001");
        item.setStatus(UserConstants.DICT_NORMAL);
        item.setDelFlag("0");

        assertEquals("P001", SfImportDictResolver.resolveValueByLabel(
                "转子(总装)，检查", List.of(item), "作业计划工序", false));
    }
}
