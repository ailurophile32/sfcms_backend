package com.liangyu.framework.web.service;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import com.liangyu.common.core.domain.entity.SysUser;
import com.liangyu.common.core.domain.model.LoginUser;
import com.liangyu.common.enums.*;
import com.liangyu.common.utils.http.UserAgentUtils;
import com.liangyu.common.utils.ip.IpUtils;
import com.liangyu.system.domain.SysAuthAudit;
import com.liangyu.system.service.*;

/** 认证与审计的异常隔离边界：审计失败只写服务器日志，绝不改变原认证/退出结果。 */
@Component
@RequiredArgsConstructor
public class AuthAuditRecorder
{
    private static final Logger log = LoggerFactory.getLogger(AuthAuditRecorder.class);
    private final SysAuthAuditService audit;
    private final ISysUserService users;

    /** 记录认证服务的一次结果；读取姓名失败仍可按提交账号记录，不接收密码或票据。 */
    public void login(String account, AuthLoginMethod method, boolean success, Throwable failure)
    {
        SysUser user = null;
        try {
            if (account != null && !account.isBlank() && account.length() <= 64)
                user = users.selectUserByUserName(account.trim());
        } catch (Exception unavailableUserLookup) {
            log.warn("认证审计身份快照读取失败，异常类型={}", unavailableUserLookup.getClass().getSimpleName());
        }
        String reason = success ? null : reason(user, failure);
        write(user, account, AuthAuditEvent.LOGIN, method.getCode(), success, reason,
            success ? "认证通过，已签发登录凭证。" : "认证未完成。");
    }

    /** 记录 SSO 进入用户认证前或凭证交接阶段的可观测失败，原因必须由服务端固定文案提供。 */
    public void ssoStageFailure(String reason)
    {
        write(null, null, AuthAuditEvent.LOGIN, AuthLoginMethod.SSO.getCode(), false, reason, "单点登录阶段失败。");
    }

    /** 退出只记录已识别会话，旧会话登录方式为空时保留未知值。 */
    public void logout(LoginUser user, boolean success)
    {
        if (user == null) return;
        write(user.getUser(), user.getUsername(), AuthAuditEvent.LOGOUT, user.getLoginMethod(), success,
            success ? null : "会话注销失败", success ? "用户主动退出，会话已注销。" : "主动退出未完成。");
    }

    private void write(SysUser user, String account, AuthAuditEvent event, Integer method,
        boolean success, String reason, String detail)
    {
        try {
            SysAuthAudit row = new SysAuthAudit();
            row.setUserId(user == null ? null : user.getUserId());
            row.setUserName(clean(account,64));
            row.setNickName(user == null ? null : clean(user.getNickName(),64));
            row.setEventType(event.getCode());
            row.setLoginMethod(method);
            row.setStatus(success ? AuthAuditStatus.SUCCESS.getCode() : AuthAuditStatus.FAILURE.getCode());
            row.setOccurredAt(LocalDateTime.now(ZoneOffset.ofHours(8)));
            row.setFailureReason(clean(reason,500));
            row.setDetail(clean(detail,2000));
            if (RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attributes) {
                HttpServletRequest request = attributes.getRequest();
                row.setIpAddress(clean(IpUtils.getIpAddr(request),64));
                String agent = request.getHeader("User-Agent");
                row.setClientInfo(clean(UserAgentUtils.getBrowser(agent) + " / " + UserAgentUtils.getOperatingSystem(request),500));
            }
            audit.append(row);
        } catch (Exception failure) {
            // 不打印异常原文/请求体，驱动异常可能携带 SQL 值或认证请求中的秘密。
            log.error("认证审计写入失败：event={} account={} method={} success={} errorType={}",
                event.name(), clean(account,64), method, success, failure.getClass().getSimpleName());
        }
    }

    /** 失败原因只使用可核对分类，不回显可能含凭据的异常原文。 */
    private String reason(SysUser user, Throwable failure)
    {
        if (user != null && UserStatus.DISABLE.getCode().equals(user.getStatus())) return "账号已停用";
        if (user != null && !UserStatus.OK.getCode().equals(user.getDelFlag())) return "账号已删除";
        String type = failure == null ? "" : failure.getClass().getSimpleName();
        if (type.contains("Password") || type.contains("Credentials")) return "用户名或密码错误";
        if (type.contains("BlackList")) return "登录来源受限";
        if (type.contains("UserNotExists")) return "账号或密码为空";
        return user == null ? "账号不存在或身份无法识别" : "认证处理失败";
    }

    private String clean(String value, int limit)
    {
        if (value == null) return null;
        String cleaned = value.replaceAll("[\\p{Cntrl}]", " ");
        return cleaned.length() <= limit ? cleaned : cleaned.substring(0,limit);
    }
}
