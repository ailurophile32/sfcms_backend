package com.liangyu.system.domain;

import com.liangyu.common.core.domain.BaseEntity;
import java.util.Date;
import lombok.Data;
import lombok.EqualsAndHashCode;

/** 邮件登记器某类扫描已处理到的时间水位；首次启用时初始化为启用时刻，因此不补发历史消息。 */
@Data
@EqualsAndHashCode(callSuper = true)
public class SysMailScanCursor extends BaseEntity
{
    private static final long serialVersionUID = 1L;

    /** 编码见 MailScanType。 */
    private Integer scanType;
    private Date watermarkTime;
}
