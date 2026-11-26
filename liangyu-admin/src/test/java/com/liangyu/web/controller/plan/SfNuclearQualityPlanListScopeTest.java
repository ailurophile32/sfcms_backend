package com.liangyu.web.controller.plan;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import com.github.pagehelper.PageHelper;
import com.liangyu.common.core.domain.model.LoginUser;
import com.liangyu.system.domain.SfNuclearQualityPlan;
import com.liangyu.system.service.ISfNuclearQualityPlanService;

/** 列表范围仅信任会话创建人，供方参数不影响共用的厂内入口。 */
class SfNuclearQualityPlanListScopeTest
{
    private ISfNuclearQualityPlanService service;
    private MockMvc mvc;

    @BeforeEach
    void setUp()
    {
        LoginUser login = new LoginUser();
        login.setUserId(7L);
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(login, null, List.of()));
        service = mock(ISfNuclearQualityPlanService.class);
        when(service.selectNuclearQualityPlanList(any(SfNuclearQualityPlan.class), eq(7L))).thenReturn(List.of());
        SfNuclearQualityPlanController controller = new SfNuclearQualityPlanController();
        ReflectionTestUtils.setField(controller, "planService", service);
        mvc = MockMvcBuilders.standaloneSetup(controller).build();
    }

    @AfterEach
    void tearDown()
    {
        PageHelper.clearPage();
        SecurityContextHolder.clearContext();
    }

    @ParameterizedTest
    @CsvSource({
        "supplierNuclearQualityPlan,true,7",
        "supplierNuclearQualityPlan,false,",
        "supplierNuclearQualityPlan,,",
        "nuclearQualityPlan,true,",
        "nuclearQualityPlan,false,",
        "nuclearQualityPlan,,"
    })
    void onlySupplierMineUsesSessionUserAndAlwaysOverwritesClientContext(
            String entry, String onlyMine, Long expectedCreator) throws Exception
    {
        String path = "/planManagement/" + entry + "/list";
        var request = get(path).servletPath(path).param("params[ledgerCreatorUserId]", "99");
        if (onlyMine != null) request.param("onlyMine", onlyMine);
        mvc.perform(request).andExpect(status().isOk());
        var query = ArgumentCaptor.forClass(SfNuclearQualityPlan.class);
        verify(service).selectNuclearQualityPlanList(query.capture(), eq(7L));
        assertEquals(expectedCreator, query.getValue().getParams().get("ledgerCreatorUserId"));
    }
}
