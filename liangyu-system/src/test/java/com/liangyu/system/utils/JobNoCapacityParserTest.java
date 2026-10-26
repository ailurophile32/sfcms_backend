package com.liangyu.system.utils;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import org.junit.jupiter.api.Test;

/**
 * 项目工号容量解析规则测试。
 *
 * 功能职责：锁定标准四位、特殊三位、SAP 前缀、历史后缀和未分类边界。
 * 输入：工号制度覆盖的代表性工号及异常文本。
 * 输出：精确 MW 数值或空值。
 * 约束：测试只验证已确认规则，不为事业部自定义编码推断容量。
 */
class JobNoCapacityParserTest
{
    @Test
    void parsesStandardFourDigitCapacity()
    {
        assertEquals(1000, JobNoCapacityParser.parse("B1000W30C164"));
        assertEquals(300, JobNoCapacityParser.parse("C0300A26P001"));
        assertEquals(300, JobNoCapacityParser.parse("Y03002026001"));
    }

    @Test
    void parsesConfirmedThreeDigitPrefixes()
    {
        assertEquals(50, JobNoCapacityParser.parse("AB050A30J001"));
        assertEquals(50, JobNoCapacityParser.parse("AN050A30J001"));
        assertEquals(50, JobNoCapacityParser.parse("AS050F30B001"));
        assertEquals(50, JobNoCapacityParser.parse("BB050A30J001"));
        assertEquals(50, JobNoCapacityParser.parse("BN050A30J001"));
        assertEquals(50, JobNoCapacityParser.parse("BS050A30J001"));
        assertEquals(300, JobNoCapacityParser.parse("NE300A30L001"));
        assertEquals(300, JobNoCapacityParser.parse("NF300A26P001"));
    }

    @Test
    void normalizesSapPrefixCaseAndFullWidthCharacters()
    {
        assertEquals(1000, JobNoCapacityParser.parse("  z－１３０７ｂ１０００ｗ３０ｃ１６４  "));
    }

    @Test
    void fallsBackToExplicitLegacyMwSuffix()
    {
        assertEquals(1000, JobNoCapacityParser.parse("A123 1000MW"));
        assertEquals(50, JobNoCapacityParser.parse("历史工号 ５０ mw"));
    }

    @Test
    void invalidOrCustomJobNumbersRemainUnclassified()
    {
        assertNull(JobNoCapacityParser.parse(null));
        assertNull(JobNoCapacityParser.parse(""));
        assertNull(JobNoCapacityParser.parse("B0000W30C164"));
        assertNull(JobNoCapacityParser.parse("SPECIAL-2026-001"));
        assertNull(JobNoCapacityParser.parse("说明1000MW后还有内容"));
    }
}
