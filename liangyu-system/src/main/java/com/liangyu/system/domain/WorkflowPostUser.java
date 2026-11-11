package com.liangyu.system.domain;

import lombok.Data;

/** 岗位分组下的可办理人员；deptId/hrpDeptCode/postName 为所属岗位分组，用于回填分组键。 */
@Data
public class WorkflowPostUser
{
    private Long userId;

    private String userName;

    private String nickName;

    private Long deptId;

    private String hrpDeptCode;

    private String postName;

    public String getGroupKey()
    {
        return WorkflowPostOption.groupKey(deptId, hrpDeptCode, postName);
    }
}
