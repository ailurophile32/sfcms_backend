package com.liangyu.system.domain;

import java.time.LocalDateTime;
import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.Data;
import com.liangyu.common.enums.AuthAuditEvent;
import com.liangyu.common.enums.AuthLoginMethod;
import com.liangyu.common.enums.AuthAuditStatus;

/** 逐次认证审计快照；只追加，不通过用户主数据回填历史姓名或提供修改/删除能力。 */
@Data
public class SysAuthAudit
{
    private Long auditId;
    private Long userId;
    private String userName;
    private String nickName;
    private Integer eventType;
    private Integer loginMethod;
    private Integer status;
    private String ipAddress;
    private String clientInfo;
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss.SSS")
    private LocalDateTime occurredAt;
    private String failureReason;
    private String detail;

    /** 事件类型展示。 */
    public String getEventTypeLabel() { return AuthAuditEvent.labelOf(eventType); }
    /** 登录方式展示，旧会话未知值不推断。 */
    public String getLoginMethodLabel() { return AuthLoginMethod.labelOf(loginMethod); }
    /** 执行结果展示。 */
    public String getStatusLabel() { return AuthAuditStatus.labelOf(status); }
}
