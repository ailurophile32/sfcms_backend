package com.liangyu.system.integration.hrp;

import lombok.Data;

/** sys_hrp_post记录；岗位只由HRP同步维护，按HRP岗位编码原位更新并保持postId稳定。 */
@Data
public class HrpPost
{
    private Long postId;
    private String hrpPostCode;
    private String postName;
    private String hrpDeptCode;
    private Long deptId;
    private String status;
    private String createBy;
    private String updateBy;
}
