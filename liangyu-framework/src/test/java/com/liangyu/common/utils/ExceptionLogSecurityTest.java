package com.liangyu.common.utils;

import static org.junit.jupiter.api.Assertions.*;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;

class ExceptionLogSecurityTest
{
    @Test void taskFailureLogsKeepEventWithoutExceptionSecrets()
    {
        var logger = (Logger) LoggerFactory.getLogger(Threads.class);
        var appender = new ListAppender<ILoggingEvent>();appender.start();logger.addAppender(appender);
        try
        {
            Threads.printException(() -> {}, new IllegalStateException("token=secret\r\nforged-log"));
            assertEquals(1,appender.list.size());
            var event = appender.list.getFirst();
            assertTrue(event.getFormattedMessage().contains("IllegalStateException"));
            assertFalse(event.getFormattedMessage().contains("secret"));
            assertNull(event.getThrowableProxy());
        }
        finally { logger.detachAppender(appender);appender.stop(); }
    }
}
