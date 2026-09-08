package com.liangyu.system.domain;

import com.liangyu.common.core.domain.BaseEntity;
import java.util.Date;
import lombok.Data;
import lombok.EqualsAndHashCode;

/** 规则保存后异步执行的存量校准进度。 */
@Data
@EqualsAndHashCode(callSuper = true)
public class SysNotificationSyncJob extends BaseEntity
{
    private static final long serialVersionUID = 1L;

    private Long syncJobId;
    private String jobType;
    private Integer ruleVersion;
    private Integer jobStatus;
    private Integer totalCount;
    private Integer processedCount;
    private String failureMessage;
    private Integer retryCount;
    private Date startedTime;
    private Date finishedTime;
}
