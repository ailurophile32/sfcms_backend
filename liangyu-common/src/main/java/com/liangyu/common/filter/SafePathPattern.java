package com.liangyu.common.filter;

/** 有界的 Ant 路径子集（?、*、独立 **），不构建正则表达式。 */
final class SafePathPattern
{
    static final int MAX_PATH_LENGTH = 8192;
    private final String[] segments;

    SafePathPattern(String pattern)
    {
        if (pattern == null || !pattern.startsWith("/") || pattern.length() > 256
                || pattern.contains("{") || pattern.contains("}") || pattern.contains("\\")
                || pattern.chars().anyMatch(Character::isISOControl))
            throw new IllegalArgumentException("XSS 排除规则格式无效");
        segments = pattern.split("/", -1);
        for (String segment : segments)
            if (segment.contains("**") && !segment.equals("**"))
                throw new IllegalArgumentException("双星号只能作为独立路径段");
    }

    boolean matches(String path)
    {
        if (path == null || path.length() > MAX_PATH_LENGTH) return false;
        String[] parts = path.split("/", -1);
        boolean[] previous = new boolean[parts.length + 1];
        previous[0] = true;
        for (String segment : segments)
        {
            boolean[] next = new boolean[parts.length + 1];
            if (segment.equals("**"))
            {
                next[0] = previous[0];
                for (int i = 1; i <= parts.length; i++) next[i] = previous[i] || next[i - 1];
            }
            else
            {
                for (int i = 1; i <= parts.length; i++)
                    next[i] = previous[i - 1] && matchesSegment(segment, parts[i - 1]);
            }
            previous = next;
        }
        return previous[parts.length];
    }

    private boolean matchesSegment(String pattern, String value)
    {
        boolean[] previous = new boolean[value.length() + 1];
        previous[0] = true;
        for (int p = 0; p < pattern.length(); p++)
        {
            char token = pattern.charAt(p);
            boolean[] next = new boolean[value.length() + 1];
            next[0] = token == '*' && previous[0];
            for (int i = 1; i <= value.length(); i++)
                next[i] = token == '*' ? previous[i] || next[i - 1]
                        : previous[i - 1] && (token == '?' || token == value.charAt(i - 1));
            previous = next;
        }
        return previous[value.length()];
    }
}
