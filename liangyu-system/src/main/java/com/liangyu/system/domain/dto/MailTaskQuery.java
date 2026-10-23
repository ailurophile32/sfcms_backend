package com.liangyu.system.domain.dto;

import java.util.Date;
import lombok.Data;

/**
 * 投递记录查询条件。生成时间区间由服务端补齐默认值（近 7 天），保证列表查询总能按时间索引收窄。
 * businessNo 按前缀匹配；recipient 同时匹配收件人姓名和邮箱；filter 为主搜索框，匹配业务单号、收件人、邮箱和标题。
 */
@Data
public class MailTaskQuery
{
    private String filter;
    private String businessNo;
    private String recipient;
    private Integer mailType;
    private String businessName;
    private Integer mailStatus;
    private Date beginTime;
    private Date endTime;
}
