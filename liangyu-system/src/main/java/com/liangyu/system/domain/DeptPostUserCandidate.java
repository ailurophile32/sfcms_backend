package com.liangyu.system.domain;

import lombok.Data;

/** 按部门查询 HRP 岗位下的正常在职候选用户，供部长岗位有条件模糊匹配使用。 */
@Data
public class DeptPostUserCandidate
{
    private Long userId;

    private String userName;

    private String nickName;

    private Long deptId;

    private String postName;

    private String activeFlag;
}
