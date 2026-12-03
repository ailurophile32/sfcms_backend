package com.liangyu.web.controller.basic;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.core.context.SecurityContextHolder;
import com.liangyu.common.core.domain.entity.SysUser;
import com.liangyu.common.core.domain.model.LoginUser;
import com.liangyu.framework.web.service.PermissionService;
import com.liangyu.system.domain.dto.SfStandardProcessTemplateSync.*;
import com.liangyu.system.service.impl.SfStandardProcessTemplateSyncService;

class SfStandardProcessTemplateSyncControllerTest
{
    @Configuration @EnableMethodSecurity static class SecurityConfig { }
    @Test void jsonAcceptsSingleFieldMappingAndRejectsOldOrInvalidPayloads() throws Exception
    {
        var service=mock(SfStandardProcessTemplateSyncService.class);
        var validator=new org.springframework.validation.beanvalidation.LocalValidatorFactoryBean();validator.afterPropertiesSet();
        try
        {
            var mvc=org.springframework.test.web.servlet.setup.MockMvcBuilders.standaloneSetup(new SfStandardProcessTemplateSyncController(service)).setValidator(validator).build();
            when(service.preview()).thenReturn(new Preview("v1",List.of(new Field("workArea","工区",List.of(new Source("旧工区",2,null)),List.of(new Option(10L,"工区")))),2,List.of()));
            var previewJson=mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/basicSettings/standardProcessTemplate/sync/preview"))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isOk()).andReturn().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
            assertTrue(previewJson.contains("\"fields\":["));assertTrue(previewJson.contains("\"key\":\"workArea\""));assertTrue(previewJson.contains("\"value\":10"));assertFalse(previewJson.contains("\"groups\""));
            verify(service).preview();
            when(service.check(any())).thenReturn(new Check(2,0,List.of(),List.of(),List.of()));
            mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post("/basicSettings/standardProcessTemplate/sync/check")
                .contentType(org.springframework.http.MediaType.APPLICATION_JSON).content("{\"version\":\"v1\",\"mappings\":[{\"field\":\"productType\",\"source\":\"旧产品\",\"standardTemplateId\":10}]}"))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isOk());
            verify(service).check(argThat(request->request.mappings().size()==1&&request.mappings().get(0).field().equals("productType")));
            for(String payload:List.of("{\"version\":\"v1\",\"matches\":[{\"groupId\":\"g-1\",\"standardTemplateId\":10}]}",
                "{\"version\":\"v1\",\"mappings\":[]}","{\"version\":\"v1\",\"mappings\":[{\"field\":\"invalid\",\"source\":\"旧产品\",\"standardTemplateId\":10}]}"))
                mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post("/basicSettings/standardProcessTemplate/sync/check")
                    .contentType(org.springframework.http.MediaType.APPLICATION_JSON).content(payload))
                    .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isBadRequest());
            verifyNoMoreInteractions(service);
        }
        finally { validator.close(); }
    }
    @Test void allThreeEndpointsRequireSyncPermissionAndWriteUsesSessionIdentity()
    {
        try(var context=new AnnotationConfigApplicationContext())
        {
            var permission=mock(PermissionService.class);var service=mock(SfStandardProcessTemplateSyncService.class);
            context.register(SecurityConfig.class);context.registerBean("ss",PermissionService.class,()->permission);
            context.registerBean(SfStandardProcessTemplateSyncService.class,()->service);context.registerBean(SfStandardProcessTemplateSyncController.class);context.refresh();
            var controller=context.getBean(SfStandardProcessTemplateSyncController.class);
            var user=new SysUser();user.setUserId(7L);user.setUserName("operator");var login=new LoginUser(7L,1L,user,Set.of());
            SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(login,"",Set.of()));
            var request=new Request("version",List.of(new Mapping("productType","旧产品",10L)));
            try
            {
                when(permission.hasPermi("basicSettings:standardProcessTemplate:list")).thenReturn(true);
                assertThrows(AccessDeniedException.class,controller::preview);assertThrows(AccessDeniedException.class,()->controller.check(request));assertThrows(AccessDeniedException.class,()->controller.synchronize(request));verifyNoInteractions(service);
                when(permission.hasPermi("basicSettings:standardProcessTemplate:sync")).thenReturn(true);
                controller.preview();controller.check(request);controller.synchronize(request);
                verify(service).preview();verify(service).check(request);verify(service).synchronize(request,7L,"operator");
            }
            finally { SecurityContextHolder.clearContext(); }
        }
    }
}
