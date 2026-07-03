package com.liangyu.system.utils;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class FormCodeUtils
{
    private static final Pattern RULE_CODE_PATTERN = Pattern.compile("^[A-Z][A-Z0-9_]{2,31}$");
    private static final Pattern SEQUENCE_PATTERN = Pattern.compile("\\{SEQ(?::\\d+)?\\}");
    private static final Pattern TOKEN_PATTERN = Pattern.compile("\\{[A-Z]+(?::\\d+)?\\}");

    private FormCodeUtils()
    {
    }

    public static boolean isValidRuleCode(String ruleCode)
    {
        return ruleCode != null && RULE_CODE_PATTERN.matcher(ruleCode).matches();
    }

    public static boolean hasSequenceVariable(String template)
    {
        return template != null && SEQUENCE_PATTERN.matcher(template).find();
    }

    public static String render(String template, String prefix, Integer seqLength, Long sequence, LocalDate date)
    {
        if (template == null || template.isBlank())
        {
            throw new IllegalArgumentException("编码模板不能为空");
        }
        if (!hasSequenceVariable(template))
        {
            throw new IllegalArgumentException("编码模板须包含 {SEQ} 或 {SEQ:n} 流水号变量");
        }

        LocalDate actualDate = date == null ? LocalDate.now() : date;
        String code = template
                .replace("{PREFIX}", prefix == null ? "" : prefix)
                .replace("{YYYY}", actualDate.format(DateTimeFormatter.ofPattern("yyyy")))
                .replace("{YY}", actualDate.format(DateTimeFormatter.ofPattern("yy")))
                .replace("{MM}", actualDate.format(DateTimeFormatter.ofPattern("MM")))
                .replace("{DD}", actualDate.format(DateTimeFormatter.ofPattern("dd")));

        Matcher seqMatcher = SEQUENCE_PATTERN.matcher(code);
        StringBuffer buffer = new StringBuffer();
        while (seqMatcher.find())
        {
            String token = seqMatcher.group();
            Integer length = parseSequenceLength(token, seqLength);
            seqMatcher.appendReplacement(buffer, Matcher.quoteReplacement(pad(sequence, length)));
        }
        seqMatcher.appendTail(buffer);

        Matcher unknownMatcher = TOKEN_PATTERN.matcher(buffer.toString());
        if (unknownMatcher.find())
        {
            throw new IllegalArgumentException("编码模板包含不支持的变量: " + unknownMatcher.group());
        }

        return buffer.toString();
    }

    public static String period(String resetCycle, LocalDate date)
    {
        LocalDate actualDate = date == null ? LocalDate.now() : date;
        if ("每日".equals(resetCycle))
        {
            return actualDate.format(DateTimeFormatter.BASIC_ISO_DATE);
        }
        if ("每月".equals(resetCycle))
        {
            return actualDate.format(DateTimeFormatter.ofPattern("yyyyMM"));
        }
        if ("每年".equals(resetCycle))
        {
            return actualDate.format(DateTimeFormatter.ofPattern("yyyy"));
        }
        return "NONE";
    }

    private static Integer parseSequenceLength(String token, Integer fallback)
    {
        int colon = token.indexOf(':');
        if (colon > -1)
        {
            return Integer.valueOf(token.substring(colon + 1, token.length() - 1));
        }
        return fallback == null || fallback < 1 ? 4 : fallback;
    }

    private static String pad(Long sequence, Integer length)
    {
        long value = sequence == null || sequence < 1 ? 1L : sequence;
        int width = length == null || length < 1 ? 4 : length;
        return String.format("%0" + width + "d", value);
    }
}
