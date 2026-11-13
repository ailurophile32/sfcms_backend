package com.liangyu.common.utils.security;

import com.liangyu.common.exception.ServiceException;
import org.springframework.context.EnvironmentAware;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

/** 供服务和静态Excel工具共用的运行时配置入口；不复用用户登录密钥，不写入构建产物。 */
@Component
public final class BusinessIntegrity implements EnvironmentAware
{
    private static volatile Environment environment;
    private static volatile Settings cached;

    @Override public void setEnvironment(Environment value) { environment = value; }

    public static String sign(String purpose, String... values) { return keys().sign(purpose, values); }
    public static String planKey(String purpose, String... values) { return keys().planKey(purpose, values); }
    public static boolean verify(String token, String purpose, String... values) { return keys().verify(token, purpose, values); }

    private static IntegrityKeyRing keys()
    {
        String active = property("security.integrity.active-key-id", "SFJZ_INTEGRITY_ACTIVE_KEY_ID");
        String plan = property("security.integrity.plan-key-id", "SFJZ_INTEGRITY_PLAN_KEY_ID");
        String ring = property("security.integrity.key-ring", "SFJZ_INTEGRITY_KEY_RING");
        Settings value = cached;
        if (value != null && value.active.equals(active) && value.plan.equals(plan) && value.ring.equals(ring))
            return value.keys;
        synchronized (BusinessIntegrity.class)
        {
            try
            {
                value = new Settings(active, plan, ring, new IntegrityKeyRing(active, plan, ring));
                cached = value;
                return value.keys;
            }
            catch (IllegalArgumentException e)
            {
                throw new ServiceException("业务完整性校验配置不可用，请联系管理员检查独立密钥配置");
            }
        }
    }

    private static String property(String key, String variable)
    {
        Environment current = environment;
        String value = System.getProperty(key);
        if (value == null && current != null) value = current.getProperty(key);
        if (value == null) value = current == null ? System.getenv(variable) : current.getProperty(variable);
        return value == null ? "" : value.trim();
    }

    // 不使用record或自动toString，避免异常诊断意外输出密钥配置。
    private static final class Settings
    {
        final String active, plan, ring;
        final IntegrityKeyRing keys;
        Settings(String active, String plan, String ring, IntegrityKeyRing keys)
        { this.active = active; this.plan = plan; this.ring = ring; this.keys = keys; }
    }
}
