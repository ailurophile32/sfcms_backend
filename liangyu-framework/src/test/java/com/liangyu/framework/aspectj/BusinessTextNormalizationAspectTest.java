package com.liangyu.framework.aspectj;

import static org.junit.jupiter.api.Assertions.assertEquals;
import org.junit.jupiter.api.Test;
import com.liangyu.system.domain.SfWitnessPointTemplate;

/** 验证 Service 写入边界会规范化领域对象而不修改独立技术字符串。 */
class BusinessTextNormalizationAspectTest
{
    @Test
    void serviceArgumentsNormalizeDomainObjectsOnly()
    {
        SfWitnessPointTemplate template = new SfWitnessPointTemplate();
        template.setProductType(" 汽 轮机（A） ");
        template.setComponentName(" 转 子、总装 ");
        new BusinessTextNormalizationAspect().normalizeArguments(
                new Object[] { template, "https://example.com/原始（地址）" });

        assertEquals("汽轮机(A)", template.getProductType());
        assertEquals("转子,总装", template.getComponentName());
    }
}
