package com.liangyu.system.service.impl;

import static org.junit.jupiter.api.Assertions.*;
import com.liangyu.common.core.domain.entity.SysUser;
import com.liangyu.common.core.domain.model.LoginUser;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.system.utils.ImportConfirmationMac;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.util.ReflectionTestUtils;

/** 隔离确认回执分支，验证重试仍绑定原用户和文件，不触发字典或模板写入。 */
class SfWitnessTemplateConfirmationSecurityTest
{
    private SfWitnessPointTemplateServiceImpl service;
    private MockMultipartFile file;
    private String token;
    private Object confirmation;
    private final Map<String, Object> saved = Map.of("success", 1);

    @BeforeEach void setUp() throws Exception
    {
        login(1L);
        service = new SfWitnessPointTemplateServiceImpl();
        file = new MockMultipartFile("file", "template.xlsx", null, new byte[] { 1, 2, 3 });
        token = java.util.UUID.randomUUID().toString();
        ImportConfirmationMac mac = (ImportConfirmationMac) ReflectionTestUtils.getField(service, "confirmationMac");
        var type = Class.forName(SfWitnessPointTemplateServiceImpl.class.getName() + "$ImportConfirmation");
        var constructor = type.getDeclaredConstructor(Long.class, String.class, Set.class);
        constructor.setAccessible(true);
        confirmation = constructor.newInstance(1L, mac.sign("witness-template-file", file.getBytes()), Set.of());
        ReflectionTestUtils.setField(confirmation, "result", new HashMap<>(saved));
        confirmations().put(token, confirmation);
    }

    @AfterEach void clearUser() { SecurityContextHolder.clearContext(); }

    @Test void successfulConfirmationCanReplayWithoutRepeatingBusinessWrites()
    {
        Map<String, Object> first = service.importWitnessPointTemplate(file, "tester", token);
        assertEquals(saved, first);
        first.put("success", 99);
        assertEquals(saved, service.importWitnessPointTemplate(file, "tester", token));
    }

    @Test void changedFileOrUserCannotReplaySuccessfulConfirmation()
    {
        var changed = new MockMultipartFile("file", "template.xlsx", null, new byte[] { 1, 2, 4 });
        assertThrows(ServiceException.class, () -> service.importWitnessPointTemplate(changed, "tester", token));
        login(2L);
        assertThrows(ServiceException.class, () -> service.importWitnessPointTemplate(file, "tester", token));
    }

    @Test void expiredOrRecreatedCacheCannotReplayConfirmation()
    {
        ReflectionTestUtils.setField(confirmation, "expiresAt", 0L);
        assertThrows(ServiceException.class, () -> service.importWitnessPointTemplate(file, "tester", token));
        assertFalse(confirmations().containsKey(token));
        var restarted = new SfWitnessPointTemplateServiceImpl();
        assertThrows(ServiceException.class, () -> restarted.importWitnessPointTemplate(file, "tester", token));
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> confirmations()
    {
        return (Map<String, Object>) ReflectionTestUtils.getField(service, "importConfirmations");
    }

    private static void login(Long userId)
    {
        SysUser user = new SysUser();
        user.setUserId(userId);
        user.setUserName("tester");
        var login = new LoginUser(userId, 1L, user, Set.of());
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(login, null, Set.of()));
    }
}
