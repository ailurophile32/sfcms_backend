package com.liangyu.system.utils;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalDate;
import org.junit.jupiter.api.Test;

class FormCodeUtilsTest
{
    @Test
    void validatesRuleCodeFormat()
    {
        assertTrue(FormCodeUtils.isValidRuleCode("QMJZ_CODE"));
        assertFalse(FormCodeUtils.isValidRuleCode("qmjz_code"));
        assertFalse(FormCodeUtils.isValidRuleCode("1QMJZ"));
    }

    @Test
    void requiresSequenceVariable()
    {
        assertTrue(FormCodeUtils.hasSequenceVariable("{PREFIX}-{YYYY}-{SEQ:4}"));
        assertTrue(FormCodeUtils.hasSequenceVariable("{PREFIX}-{SEQ}"));
        assertFalse(FormCodeUtils.hasSequenceVariable("{PREFIX}-{YYYY}"));
    }

    @Test
    void rendersPreviewWithoutIncrementingSequence()
    {
        String code = FormCodeUtils.render("{PREFIX}-{YYYY}{MM}-{SEQ:4}", "HDQP", 4, 7L, LocalDate.of(2026, 7, 3));

        assertEquals("HDQP-202607-0007", code);
    }

    @Test
    void rejectsUnknownTemplateVariable()
    {
        IllegalArgumentException error = assertThrows(IllegalArgumentException.class, () ->
                FormCodeUtils.render("{PREFIX}-{BAD}-{SEQ:3}", "RCA", 3, 1L, LocalDate.of(2026, 7, 3)));

        assertEquals("编码模板包含不支持的变量: {BAD}", error.getMessage());
    }
}
