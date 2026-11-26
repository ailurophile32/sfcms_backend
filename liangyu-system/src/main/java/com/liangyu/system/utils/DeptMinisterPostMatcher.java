package com.liangyu.system.utils;

import java.util.ArrayList;
import java.util.List;

/**
 * 部门正部长岗位有条件模糊匹配器。
 *
 * 规则：严格针对目标部门下的岗位名判定，命中“部长”“部长兼…”及带本部门全名/去父级前缀简称的“XX部长”，
 * 排除“副部长”“部长助理”以及挂在本部门下但明确归属其他部门的部长岗位。
 */
public final class DeptMinisterPostMatcher
{
    private static final String MINISTER = "部长";

    private static final String ASSISTANT_SUFFIX = "助理";

    private DeptMinisterPostMatcher()
    {
    }

    /**
     * 提取去掉父部门名前缀后的简称；例如父部门为“制造中心”、本部门为“制造中心制造部”时返回“制造部”。
     */
    public static String extractShortDeptName(String deptName, String parentDeptName)
    {
        String current = trimToEmpty(deptName);
        String parent = trimToEmpty(parentDeptName);
        if (current.isEmpty() || parent.isEmpty() || !current.startsWith(parent) || current.length() <= parent.length())
        {
            return null;
        }
        String suffix = current.substring(parent.length()).trim();
        return suffix.isEmpty() ? null : suffix;
    }

    /**
     * 判断指定岗位名是否为当前部门的正部长岗位。
     *
     * @param postName 岗位名称（来自 sys_hrp_post.post_name）
     * @param deptName 当前部门名称
     * @param parentDeptName 父部门名称，可空
     * @return 命中当前部门正部长岗位返回 true
     */
    public static boolean isDepartmentMinisterPost(String postName, String deptName, String parentDeptName)
    {
        String post = trimToEmpty(postName);
        if (post.isEmpty() || !post.contains(MINISTER))
        {
            return false;
        }
        if (matchesLeadingMinister(post))
        {
            return true;
        }
        for (String prefix : candidateDeptNames(deptName, parentDeptName))
        {
            if (matchesNamedDepartmentMinister(post, prefix))
            {
                return true;
            }
        }
        return false;
    }

    /** 命中以“部长”开头的本部门正部长岗（如“部长”“部长兼运营总监”“部长、兼…”），排除“部长助理”。 */
    private static boolean matchesLeadingMinister(String post)
    {
        if (!post.startsWith(MINISTER))
        {
            return false;
        }
        if (post.length() == MINISTER.length())
        {
            return true;
        }
        if (post.startsWith(ASSISTANT_SUFFIX, MINISTER.length()))
        {
            return false;
        }
        return isTrailingBoundary(post.charAt(MINISTER.length()));
    }

    /** 命中包含“{本部门全名/简称}部长”的岗位（如“数字技术部部长兼…”“制造中心副主任兼制造部部长”）。 */
    private static boolean matchesNamedDepartmentMinister(String post, String deptPrefix)
    {
        String token = deptPrefix + MINISTER;
        int fromIndex = 0;
        while (fromIndex < post.length())
        {
            int idx = post.indexOf(token, fromIndex);
            if (idx < 0)
            {
                return false;
            }
            boolean validBefore = idx == 0 || isLeadingBoundary(post.charAt(idx - 1));
            int afterIdx = idx + token.length();
            boolean validAfter = afterIdx == post.length()
                    || (!post.startsWith(ASSISTANT_SUFFIX, afterIdx) && isTrailingBoundary(post.charAt(afterIdx)));
            if (validBefore && validAfter)
            {
                return true;
            }
            fromIndex = idx + 1;
        }
        return false;
    }

    private static List<String> candidateDeptNames(String deptName, String parentDeptName)
    {
        List<String> names = new ArrayList<>(2);
        String full = trimToEmpty(deptName);
        if (!full.isEmpty())
        {
            names.add(full);
        }
        String shortName = extractShortDeptName(full, parentDeptName);
        if (shortName != null && !shortName.equals(full))
        {
            names.add(shortName);
        }
        return names;
    }

    /** 部门名前允许出现的词边界字符，避免“副XX部部长”或其他长部门名误匹配短后缀。 */
    private static boolean isLeadingBoundary(char ch)
    {
        return ch == '兼' || ch == '、' || ch == '，' || ch == ',' || ch == '(' || ch == '（'
                || ch == '/' || ch == '-' || Character.isWhitespace(ch);
    }

    /** “部长”后允许出现的分隔或兼任字符，自动排除“部长助理”等非正部长头衔。 */
    private static boolean isTrailingBoundary(char ch)
    {
        return ch == '兼' || ch == '、' || ch == '，' || ch == ',' || ch == '(' || ch == '（'
                || ch == ')' || ch == '）' || ch == '/' || ch == '-' || Character.isWhitespace(ch);
    }

    private static String trimToEmpty(String text)
    {
        return text == null ? "" : text.trim();
    }
}
