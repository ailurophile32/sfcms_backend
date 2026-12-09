package com.liangyu.web.controller.basic;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.mock.web.MockMultipartFile;
import com.liangyu.common.core.domain.entity.SysUser;
import com.liangyu.common.core.domain.model.LoginUser;
import com.liangyu.framework.web.service.PermissionService;
import com.liangyu.system.domain.SfStandardProcessTemplate;
import com.liangyu.system.service.impl.SfStandardProcessTemplateService;

/** 真实方法权限守卫：导入权限独立，未授权请求不能触达业务服务。 */
class SfStandardProcessTemplateControllerTest
{
    @Configuration @EnableMethodSecurity static class SecurityConfig { }

    @Test
    void enforcesCrudAndImportPermissionsIndependently() throws Exception
    {
        try(var context=new AnnotationConfigApplicationContext())
        {
            var permission=mock(PermissionService.class); var service=mock(SfStandardProcessTemplateService.class);
            context.register(SecurityConfig.class);
            context.registerBean("ss",PermissionService.class,()->permission);
            context.registerBean(SfStandardProcessTemplateService.class,()->service);
            context.registerBean(SfStandardProcessTemplateController.class); context.refresh();
            var controller=context.getBean(SfStandardProcessTemplateController.class);
            var user=new SysUser(); user.setUserId(1L); user.setUserName("tester");
            var login=new LoginUser(1L,1L,user,Set.of());
            SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(login,"",Set.of()));
            try
            {
                var input=new SfStandardProcessTemplate(); var file=new MockMultipartFile("file",new byte[]{1});
                assertThrows(AccessDeniedException.class,()->controller.detail(1L));
                assertThrows(AccessDeniedException.class,()->controller.add(input));
                assertThrows(AccessDeniedException.class,()->controller.edit(input));
                assertThrows(AccessDeniedException.class,()->controller.remove(new Long[]{1L}));
                assertThrows(AccessDeniedException.class,()->controller.importData(file));
                verifyNoInteractions(service);
                when(permission.hasPermi("basicSettings:standardProcessTemplate:import")).thenReturn(true);
                controller.importData(file);
                verify(service).importData(file,1L,"tester");
                assertThrows(AccessDeniedException.class,()->controller.edit(input));
                when(permission.hasPermi("basicSettings:standardProcessTemplate:add")).thenReturn(true);
                controller.add(input); verify(service).save(input,false,1L,"tester");
            }
            finally { SecurityContextHolder.clearContext(); }
        }
    }
}
