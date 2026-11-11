package com.liangyu.web.controller.system;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.config.YamlPropertiesFactoryBean;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.PropertiesPropertySource;
import org.springframework.core.io.ClassPathResource;
import com.liangyu.framework.config.properties.NauthmProperties;

/** 校验实际 YAML 的占位符、配置绑定和部署覆盖；断言不输出真实凭据。 */
class NauthmConfigurationTest
{
    private ApplicationContextRunner context(boolean release)
    {
        return new ApplicationContextRunner().withUserConfiguration(Binding.class).withInitializer(ctx -> {
            var yaml = new YamlPropertiesFactoryBean();
            if (release)
                yaml.setResources(new ClassPathResource("application.yml"), new ClassPathResource("application-release.yml"));
            else
                yaml.setResources(new ClassPathResource("application.yml"));
            ctx.getEnvironment().getPropertySources().addLast(new PropertiesPropertySource("applicationYaml", yaml.getObject()));
        });
    }

    @Test
    void bindsActualBackendYamlWithoutStartingDatabaseOrCallingNauthm()
    {
        context(true).run(ctx -> {
            assertNull(ctx.getStartupFailure());
            var properties = ctx.getBean(NauthmProperties.class);
            assertEquals("SGPSPC", properties.getAppCode());
            assertEquals("SGPSPC2AUTH", properties.getUsername());
            assertEquals("xapi.db.ad01.sec.com", properties.validatedLoginUri().getHost());
            assertEquals("/apigateway/NAUTHM/NAUTHM/services/api/account/login", properties.validatedLoginUri().getPath());
            assertNull(properties.validatedLoginUri().getQuery(), "网关Key由客户端从独立配置项拼接");
            assertFalse(properties.getPassword().isBlank(), "后端密码配置应完成绑定");
            assertFalse(properties.getAppAuthKey().isBlank(), "后端网关Key配置应完成绑定");
            assertEquals(2000, properties.getConnectTimeoutMs());
            assertEquals(5000, properties.getReadTimeoutMs());
            assertEquals("true", ctx.getEnvironment().getProperty("sso.enabled"));
        });
    }

    @Test
    void deploymentValuesCanOverrideBundledCredentials()
    {
        context(true).withPropertyValues("SSO_NAUTHM_APP_CODE=OTHER_APP", "SSO_NAUTHM_USERNAME=OTHER_ACCOUNT",
                "SSO_NAUTHM_LOGIN_URL=http://localhost:18080/other-login", "SSO_NAUTHM_PASSWORD=test-password-override",
                "SSO_NAUTHM_APP_AUTH_KEY=test-key-override", "SSO_ENABLED=false").run(ctx -> {
            assertNull(ctx.getStartupFailure());
            var properties = ctx.getBean(NauthmProperties.class);
            assertEquals("OTHER_APP", properties.getAppCode());
            assertEquals("OTHER_ACCOUNT", properties.getUsername());
            assertEquals("http://localhost:18080/other-login", properties.getLoginUrl());
            assertTrue("test-password-override".equals(properties.getPassword()), "密码覆盖应生效");
            assertTrue("test-key-override".equals(properties.getAppAuthKey()), "网关Key覆盖应生效");
            assertEquals("false", ctx.getEnvironment().getProperty("sso.enabled"));
        });
    }

    @Test
    void commonConfigurationDoesNotExposeProductionSsoSettings()
    {
        context(false).run(ctx -> {
            assertNull(ctx.getStartupFailure());
            var properties = ctx.getBean(NauthmProperties.class);
            assertNull(ctx.getEnvironment().getProperty("sso.enabled"));
            assertTrue(properties.getLoginUrl().isBlank());
            assertTrue(properties.getAppCode().isBlank());
            assertTrue(properties.getUsername().isBlank());
            assertTrue(properties.getPassword().isBlank());
            assertTrue(properties.getAppAuthKey().isBlank());
        });
    }

    @Configuration(proxyBeanMethods = false)
    @EnableConfigurationProperties(NauthmProperties.class)
    static class Binding {}
}
