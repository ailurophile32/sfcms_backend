package com.liangyu.system.domain.vo;

import lombok.Data;

/** 发送前读取的收件人当前状态；邮箱以发送时为准，排队期间补填或修改都能生效。 */
@Data
public class MailRecipient
{
    private Long userId;
    private String email;
    /** sys_user.status：0 正常。 */
    private String status;
    /** sys_user.del_flag：0 未删除。 */
    private String delFlag;
}
