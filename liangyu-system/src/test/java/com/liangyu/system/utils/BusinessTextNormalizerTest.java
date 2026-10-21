package com.liangyu.system.utils;

import static org.junit.jupiter.api.Assertions.assertEquals;
import java.util.List;
import org.junit.jupiter.api.Test;
import com.liangyu.common.annotation.BusinessText;
import com.liangyu.common.enums.BusinessTextMode;
import com.liangyu.common.utils.text.BusinessTextNormalizer;

/**
 * 验证全系统业务文本规范化内核的符号、空白、RAW 例外和幂等性。
 */
class BusinessTextNormalizerTest
{
    @Test
    void compactModeNormalizesChinesePunctuationAndAllUnicodeWhitespace()
    {
        String input = "  管 子【转子】、A：B。\u3000\n";

        assertEquals("管子[转子],A:B.", BusinessTextNormalizer.normalize(input, BusinessTextMode.COMPACT));
    }

    @Test
    void textModeKeepsInnerSpacesAndNewlines()
    {
        String input = "  原因：“尺寸 不符”。\n请复核  ";

        assertEquals("原因:\"尺寸 不符\".\n请复核", BusinessTextNormalizer.normalize(input, BusinessTextMode.TEXT));
    }

    @Test
    void rawModeAndRawFieldNamesRemainUnchanged()
    {
        SampleBean bean = new SampleBean();
        bean.productType = " 汽 轮机（A） ";
        bean.remark = " 说明：“保留 空格”。 ";
        bean.attachmentJson = "{\"name\":\"报告（终版）.pdf\"}";
        bean.content = "<p>富文本（原样）</p>";
        bean.tags = List.of(" 质量（问题） ", "见 证");

        BusinessTextNormalizer.normalizeBean(bean);

        assertEquals("汽轮机(A)", bean.productType);
        assertEquals("说明:\"保留 空格\".", bean.remark);
        assertEquals("{\"name\":\"报告（终版）.pdf\"}", bean.attachmentJson);
        assertEquals("<p>富文本（原样）</p>", bean.content);
        assertEquals(List.of("质量(问题)", "见 证"), bean.tags);
    }

    @Test
    void normalizationIsIdempotent()
    {
        String once = BusinessTextNormalizer.normalize("【部 件】……", BusinessTextMode.COMPACT);

        assertEquals(once, BusinessTextNormalizer.normalize(once, BusinessTextMode.COMPACT));
    }

    private static class SampleBean
    {
        private String productType;
        private String remark;
        private String attachmentJson;

        @BusinessText(BusinessTextMode.RAW)
        private String content;
        private List<String> tags;
    }
}
