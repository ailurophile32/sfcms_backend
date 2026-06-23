package com.liangyu.framework.web.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

/**
 * SysLoginService 登录流程测试。
 * 输入：用户名、密码以及为空的验证码参数；输出：验证登录流程不再执行验证码校验。
 * 约束：测试只覆盖登录入口是否绕过验证码，不启动 Spring 容器、不访问认证管理器和数据库。
 */
class SysLoginServiceTest
{
    /**
     * 验证登录入口不执行验证码校验。
     * 输入：有效格式的用户名和密码、空 code、空 uuid；输出：验证码校验调用次数为 0。
     * 约束：通过测试子类在登录前置校验处主动停止流程，避免触发认证和异步登录日志。
     */
    @Test
    void loginShouldSkipCaptchaValidation()
    {
        CaptchaTrackingLoginService loginService = new CaptchaTrackingLoginService();

        assertThrows(StopAfterPreCheckException.class,
                () -> loginService.login("admin", "admin123", null, null));

        assertEquals(0, loginService.getValidateCaptchaCount());
    }

    /**
     * 记录验证码校验调用次数的登录服务测试替身。
     * 输入：登录流程传入的 code/uuid；输出：验证码校验调用次数。
     * 约束：登录前置校验处抛出测试专用异常，用于截断真实认证链路。
     */
    private static class CaptchaTrackingLoginService extends SysLoginService
    {
        private int validateCaptchaCount;

        @Override
        public void validateCaptcha(String username, String code, String uuid)
        {
            validateCaptchaCount++;
        }

        @Override
        public void loginPreCheck(String username, String password)
        {
            throw new StopAfterPreCheckException();
        }

        int getValidateCaptchaCount()
        {
            return validateCaptchaCount;
        }
    }

    /**
     * 测试专用流程截断异常。
     * 输入：登录前置校验触发点；输出：终止后续认证逻辑。
     * 约束：仅用于本测试类，不表达业务异常。
     */
    private static class StopAfterPreCheckException extends RuntimeException
    {
        private static final long serialVersionUID = 1L;
    }
}
