package com.liangyu.system.domain;

import lombok.Data;

/** 流程配置可选岗位；岗位来自HRP同步的 sys_hrp_post，不同部门可能存在同名岗位。 */
@Data
public class WorkflowPostOption
{
    private Long postId;

    private String postName;

    private Long deptId;

    private String deptName;

    /** 0正常 1停用 */
    private String status;

    /** 同名岗位靠部门前缀区分；HRP组织未匹配到本地部门时明确标注。 */
    public String getLabel()
    {
        String name = postName == null ? "" : postName.trim();
        String dept = deptName == null ? "" : deptName.trim();
        return dept.isEmpty() ? name + "（未匹配部门）" : dept + " / " + name;
    }
}
