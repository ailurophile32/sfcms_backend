package com.liangyu.web.controller.system;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import java.util.List;
import org.junit.jupiter.api.Test;
import com.liangyu.system.domain.dto.SysTableColumnDefaultRequest;
import com.liangyu.system.domain.dto.SysTableColumnPreferenceRequest;
import com.liangyu.system.domain.dto.SysTableFormDefaultRequest;
import com.liangyu.system.service.ISysTableColumnPreferenceService;
import com.liangyu.system.service.ISysTableConfigurationService;

/**
 * 表格列偏好控制器用户作用域契约测试。
 *
 * 功能职责：验证查询、保存和重置入口始终使用服务端登录上下文中的用户。
 * 输入：不包含用户 ID 的公开控制器方法参数。
 * 输出：Service 收到控制器登录上下文中的用户 ID 和用户名。
 * 约束：不启动 Web 容器，不验证应用服务内部合并逻辑。
 */
class SysTableColumnControllerTest
{
    @Test
    void allPreferenceEndpointsUseAuthenticatedUserScope()
    {
        ISysTableColumnPreferenceService service = mock(ISysTableColumnPreferenceService.class);
        ISysTableConfigurationService configurationService =
                mock(ISysTableConfigurationService.class);
        SysTableColumnController controller =
                new TestSysTableColumnController(service, configurationService);
        SysTableColumnPreferenceRequest request = new SysTableColumnPreferenceRequest();
        request.setMode("WIDTH");
        request.setColumns(List.of());

        SysTableColumnDefaultRequest defaultRequest = new SysTableColumnDefaultRequest();
        defaultRequest.setColumns(List.of());
        controller.getDefaults();
        controller.saveDefaults("system-user", defaultRequest);
        controller.resetDefaults("system-user");

        controller.getMyPreferenceSummaries();
        controller.applyCurrentUserPreferenceAsDefault("system-user");
        controller.applyAllCurrentUserPreferencesAsDefault();
        controller.getPreference("system-user");
        controller.getPreferenceLayers("system-user");
        controller.savePreference("system-user", request);
        controller.resetPreference("system-user");

        verify(service).selectDefaultSummaries();
        verify(service).replaceDefaults("system-user", "tester", defaultRequest);
        verify(service).resetDefaults("system-user");
        verify(service).selectUserPreferenceSummaries(7L);
        verify(service).applyCurrentUserPreferenceAsDefault("system-user", 7L, "tester");
        verify(service).applyAllCurrentUserPreferencesAsDefault(7L, "tester");
        verify(service).selectEffectivePreference("system-user", 7L);
        verify(service).selectPreferenceLayers("system-user", 7L);
        verify(service).savePreference("system-user", 7L, "tester", request);
        verify(service).resetPreference("system-user", 7L);
    }

    @Test
    void deepConfigurationEndpointsDelegateToRegisteredServices()
    {
        ISysTableColumnPreferenceService preferenceService =
                mock(ISysTableColumnPreferenceService.class);
        ISysTableConfigurationService configurationService =
                mock(ISysTableConfigurationService.class);
        SysTableColumnController controller =
                new TestSysTableColumnController(preferenceService, configurationService);
        SysTableFormDefaultRequest request = new SysTableFormDefaultRequest();
        request.setFields(List.of());

        controller.getRegistrations();
        controller.getRegistration("plan-production-schedule-detail");
        controller.getDefaultOverrides("plan-production-schedule-detail");
        controller.getFormDefaults("plan-production-schedule-detail");
        controller.getRuntimeFormConfiguration("plan-production-schedule-detail");
        controller.saveFormDefaults("plan-production-schedule-detail", request);
        controller.resetFormDefaults("plan-production-schedule-detail");

        verify(configurationService).selectRegistrations();
        verify(configurationService).selectRegistration("plan-production-schedule-detail");
        verify(preferenceService).selectDefaultOverrides("plan-production-schedule-detail");
        verify(configurationService).selectFormDefaults("plan-production-schedule-detail");
        verify(configurationService).selectRuntimeFormConfiguration(
                "plan-production-schedule-detail");
        verify(configurationService).replaceFormDefaults(
                "plan-production-schedule-detail", "tester", request);
        verify(configurationService).resetFormDefaults("plan-production-schedule-detail");
    }

    /**
     * 用固定登录上下文替代安全框架，测试公开控制器边界而不依赖静态安全工具。
     */
    private static class TestSysTableColumnController extends SysTableColumnController
    {
        TestSysTableColumnController(
                ISysTableColumnPreferenceService preferenceService,
                ISysTableConfigurationService configurationService)
        {
            super(preferenceService, configurationService);
        }

        @Override
        public Long getUserId()
        {
            return 7L;
        }

        @Override
        public String getUsername()
        {
            return "tester";
        }
    }
}
