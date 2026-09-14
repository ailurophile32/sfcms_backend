package com.liangyu.system.domain;

import com.liangyu.common.core.domain.BaseEntity;
import java.util.Date;
import lombok.Data;
import lombok.EqualsAndHashCode;

/** 供方见证计划不可变操作日志；只允许追加写入。 */
@Data
@EqualsAndHashCode(callSuper = true)
public class SfSupplierWitnessPlanLog extends BaseEntity
{
    private static final long serialVersionUID = 1L;

    private Long logId;
    private Long planId;
    private Integer actionType;
    private String actionLabel;
    private Integer beforeStatus;
    private String beforeStatusLabel;
    private Integer afterStatus;
    private String afterStatusLabel;
    private Integer planVersion;
    private String opinion;
    private Long noticeId;
    private Integer noticeVersion;
    private Long operatorUserId;
    private String operatorName;
    private Date createTime;
}
