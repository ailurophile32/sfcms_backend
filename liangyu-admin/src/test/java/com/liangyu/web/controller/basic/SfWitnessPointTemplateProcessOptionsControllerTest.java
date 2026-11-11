package com.liangyu.web.controller.basic;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import com.liangyu.framework.web.service.PermissionService;
import com.liangyu.system.service.ISfWitnessPointTemplateService;

/** 通过真实方法权限及 HTTP 参数绑定验证新入口，不启动服务。 */
class SfWitnessPointTemplateProcessOptionsControllerTest
{
    @Configuration
    @EnableMethodSecurity
    static class SecurityConfig {}

    @Test
    void requiresTemplateListPermissionAndBindsRemoteQuery() throws Exception
    {
        try (var context = new AnnotationConfigApplicationContext())
        {
            var permissions = mock(PermissionService.class);
            var service = mock(ISfWitnessPointTemplateService.class);
            context.register(SecurityConfig.class);
            context.registerBean("ss", PermissionService.class, () -> permissions);
            context.registerBean(ISfWitnessPointTemplateService.class, () -> service);
            context.registerBean(SfWitnessPointTemplateController.class);
            context.refresh();
            var controller = context.getBean(SfWitnessPointTemplateController.class);
            SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken("tester", "", List.of()));
            try
            {
                assertThrows(AccessDeniedException.class,
                    () -> controller.processOptions("产品甲", null, 1, 50, null));
                verifyNoInteractions(service);
                when(permissions.hasPermi("basicSettings:witnessTemplate:list")).thenReturn(true);
                when(service.selectProductProcessOptions("产品甲", "工序", 2, 10, "P1"))
                    .thenReturn(List.of(Map.of("label", "工序甲", "value", "P1")));
                var mvc = MockMvcBuilders.standaloneSetup(controller).build();
                mvc.perform(get("/basicSettings/witnessTemplate/process-options")
                        .param("productType", "产品甲").param("keyword", "工序")
                        .param("pageNum", "2").param("pageSize", "10").param("selectedValue", "P1"))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.code").value(200))
                    .andExpect(jsonPath("$.data[0].value").value("P1"));
                mvc.perform(get("/basicSettings/witnessTemplate/process-options").param("productType", "产品甲"))
                    .andExpect(status().isOk());
                verify(service).selectProductProcessOptions("产品甲", null, null, 50, null);
                mvc.perform(get("/basicSettings/witnessTemplate/process-options"))
                    .andExpect(status().isBadRequest());
            }
            finally
            {
                SecurityContextHolder.clearContext();
            }
        }
    }
}
