package com.liangyu.system.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.context.properties.source.MapConfigurationPropertySource;

/** application.yml 用环境变量占位，未设置时为空串；空串必须绑定为“不限制”，而不是绑定失败。 */
class MailPropertiesBindingTest
{
    @Test
    void emptyPlaceholdersKeepSafeDefaults()
    {
        MailProperties properties = bind(Map.of("sfjz.mail.enabled", "false", "sfjz.mail.pilot-user-ids", "",
                "sfjz.mail.from-address", "", "sfjz.mail.link-base-url", ""));
        assertFalse(properties.isEnabled());
        assertFalse(properties.isPaused());
        assertTrue(properties.getPilotUserIds().isEmpty());
        assertEquals(List.of(1, 5, 30), properties.getRetryBackoffMinutes());
        assertEquals(3, properties.getMaxRetries());
        assertEquals(72, properties.getExpireHours());
    }

    @Test
    void commaSeparatedPilotUsers()
    {
        MailProperties properties = bind(Map.of("sfjz.mail.enabled", "true", "sfjz.mail.paused", "true",
                "sfjz.mail.pilot-user-ids", "101, 102"));
        assertTrue(properties.isEnabled());
        assertTrue(properties.isPaused());
        assertEquals(List.of(101L, 102L), properties.getPilotUserIds());
    }

    private static MailProperties bind(Map<String, String> values)
    {
        return new Binder(new MapConfigurationPropertySource(values)).bind("sfjz.mail", MailProperties.class).get();
    }
}
