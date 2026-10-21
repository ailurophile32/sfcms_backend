package com.liangyu.system.domain.dto;

import java.util.List;
import lombok.Data;

/**
 * 厂内见证计划下达请求。
 *
 * 功能职责：承载单条或批量下达时的工区通知人员及流程意见。
 * 输入：计划 ID、按工区分组的通知人员，或单条下达的通知人员。
 * 输出：供服务层按锁定后的计划工区校验并创建只读通知。
 * 约束：通知人员不参与流程办理人解析，空名单仍允许下达。
 */
@Data
public class SfInternalWitnessPlanIssueRequest
{
    private Long[] planIds;

    private List<IssueGroup> groups;

    private List<Long> noticeUserIds;

    private String workflowOpinion;

    /** 批量下达中同一工区共用的通知人员。 */
    @Data
    public static class IssueGroup
    {
        private String workAreaValue;

        private List<Long> noticeUserIds;
    }
}
