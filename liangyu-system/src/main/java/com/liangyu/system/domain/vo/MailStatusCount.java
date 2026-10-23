package com.liangyu.system.domain.vo;

import lombok.Data;

/** 按邮件状态分组的数量；retrying 只在异常汇总中使用，区分发送失败中仍会自动重试的部分。 */
@Data
public class MailStatusCount
{
    private Integer mailStatus;
    private Boolean retrying;
    private Long total;
}
