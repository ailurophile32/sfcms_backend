package com.liangyu.system.integration.hrp;

import java.util.List;

/** 同步统计不依赖新表；异常明细限量返回，完整异常数量单独保留。 */
public record HrpSyncResult(String executionId, boolean preview, String startDate, String endDate,
        long departmentsFetched, long staffFetched, long departmentsCreated, long departmentsUpdated,
        long usersCreated, long usersUpdated, long departmentsSkipped, long usersSkipped,
        long usersDepartmentPending, List<PendingDepartment> pendingDepartments,
        long postsFetched, long postsCreated, long postsUpdated, long postsSkipped,
        long usersPostPending, List<PendingPost> pendingPosts,
        long issueCount, List<Issue> issues)
{
    /** 已成功保存但部门待匹配的人员样例，独立于失败样例，防止被组织跳过记录挤掉。 */
    public record PendingDepartment(String staffNo, String departmentCode, String reason) {}

    /** 已成功保存但岗位编码未匹配到HRP岗位的人员样例。 */
    public record PendingPost(String staffNo, String postCode, String reason) {}

    /** 仅返回组织编码/工号和可修正原因，不包含密码、签名或完整人事原文。 */
    public record Issue(String kind, String sourceCode, String reason) {}
}
