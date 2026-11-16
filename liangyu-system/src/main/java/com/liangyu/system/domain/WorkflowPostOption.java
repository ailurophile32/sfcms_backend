package com.liangyu.system.domain;

import java.net.URLDecoder;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.List;
import lombok.Data;

/**
 * 流程配置可选岗位；岗位来自HRP同步的 sys_hrp_post。
 * HRP 同一部门下也会出现多条同名岗位，流程按“部门 + 岗位名”分组选择，postId 仅在按岗位ID回查时有值。
 */
@Data
public class WorkflowPostOption
{
    private static final String DEPT_PREFIX = "D";
    private static final String HRP_DEPT_PREFIX = "H";
    private static final String NO_DEPT_PREFIX = "N";
    private static final String SEPARATOR = ":";

    private Long postId;

    private String postName;

    private Long deptId;

    /** 未匹配本地部门时用 HRP 组织编码区分分组，避免不同的未匹配组织被合并。 */
    private String hrpDeptCode;

    private String deptName;

    /** 0正常 1停用；分组时任一岗位启用即为正常。 */
    private String status;

    /** 分组内岗位记录数。 */
    private Integer postCount;

    /** 分组当前可办理人员，仅人员预览接口填充。 */
    private List<WorkflowPostUser> users;

    /** 分组下正常但未激活的用户明细，仅用于配置页快捷激活。 */
    private List<WorkflowPostUser> inactiveUsers;

    /** 分组下正常但未激活的用户数；流程只取已激活用户，仅人员预览接口填充。 */
    private Integer inactiveUserCount;

    /** 同名岗位靠部门前缀区分；HRP组织未匹配到本地部门时明确标注。 */
    public String getLabel()
    {
        String name = postName == null ? "" : postName.trim();
        String dept = deptName == null ? "" : deptName.trim();
        return dept.isEmpty() ? name + "（未匹配部门）" : dept + " / " + name;
    }

    /** 分组稳定键，配置中保存该值。 */
    public String getKey()
    {
        return groupKey(deptId, hrpDeptCode, postName);
    }

    /**
     * 生成“部门 + 岗位名”分组键。名称做 URL 编码，保证键内不含逗号，可沿用远程下拉的逗号分隔回显参数。
     */
    public static String groupKey(Long deptId, String hrpDeptCode, String postName)
    {
        String name = encode(postName == null ? "" : postName.trim());
        if (deptId != null)
        {
            return DEPT_PREFIX + deptId + SEPARATOR + name;
        }
        String code = hrpDeptCode == null ? "" : hrpDeptCode.trim();
        return code.isEmpty() ? NO_DEPT_PREFIX + SEPARATOR + name : HRP_DEPT_PREFIX + encode(code) + SEPARATOR + name;
    }

    /**
     * 解析分组键。
     *
     * @param key 分组键
     * @return 只含 deptId/hrpDeptCode/postName 的查询条件；格式非法时返回 null
     */
    public static WorkflowPostOption parseGroupKey(String key)
    {
        String text = key == null ? "" : key.trim();
        int index = text.indexOf(SEPARATOR);
        if (index < 1)
        {
            return null;
        }
        String dept = text.substring(0, index);
        WorkflowPostOption group = new WorkflowPostOption();
        try
        {
            group.setPostName(URLDecoder.decode(text.substring(index + 1), StandardCharsets.UTF_8).trim());
            if (dept.startsWith(DEPT_PREFIX))
            {
                group.setDeptId(Long.parseLong(dept.substring(DEPT_PREFIX.length())));
            }
            else if (dept.startsWith(HRP_DEPT_PREFIX))
            {
                group.setHrpDeptCode(URLDecoder.decode(dept.substring(HRP_DEPT_PREFIX.length()), StandardCharsets.UTF_8).trim());
            }
            else if (!NO_DEPT_PREFIX.equals(dept))
            {
                return null;
            }
        }
        catch (IllegalArgumentException e)
        {
            return null;
        }
        boolean invalidHrpCode = dept.startsWith(HRP_DEPT_PREFIX) && group.getHrpDeptCode().isEmpty();
        return group.getPostName().isEmpty() || invalidHrpCode ? null : group;
    }

    private static String encode(String value)
    {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }
}
