package com.liangyu.system.service.impl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.system.domain.SysTableFormFieldDefault;
import com.liangyu.system.domain.dto.SysTableFormDefaultItem;
import com.liangyu.system.domain.dto.SysTableFormDefaultRequest;
import com.liangyu.system.domain.vo.SysTableColumnDefaultSummaryVo;
import com.liangyu.system.domain.vo.SysTableFormDefaultVo;
import com.liangyu.system.domain.vo.SysTableFormRuntimeConfigurationVo;
import com.liangyu.system.domain.vo.SysTableRegistrationDetailVo;
import com.liangyu.system.domain.vo.SysTableRegistrationSummaryVo;
import com.liangyu.system.mapper.SysTableFormFieldDefaultMapper;
import com.liangyu.system.registry.TableConfigurationRegistry;
import com.liangyu.system.service.ISysTableColumnPreferenceService;

/**
 * 实施人员表格深度配置服务测试。
 *
 * 功能职责：通过公开服务接口验证显式注册清单、配置能力范围和表单系统默认安全保存。
 * 输入：静态注册中心以及模拟的列表、表单系统默认持久化结果。
 * 输出：只暴露已注册配置范围，任一非法表单配置整批失败。
 * 约束：不连接数据库，不扫描菜单、Controller、实体或前端路由。
 */
class SysTableConfigurationServiceImplTest
{
    private final ObjectMapper objectMapper = JsonMapper.builder().build();

    @Test
    void registrationSummariesExposeExplicitScopeAndConfigurationStatus()
    {
        ISysTableColumnPreferenceService preferenceService =
                mock(ISysTableColumnPreferenceService.class);
        SysTableFormFieldDefaultMapper formMapper = mock(SysTableFormFieldDefaultMapper.class);
        SysTableColumnDefaultSummaryVo listConfigured = new SysTableColumnDefaultSummaryVo();
        listConfigured.setTableName("plan-production-schedule");
        when(preferenceService.selectDefaultSummaries()).thenReturn(List.of(listConfigured));
        when(formMapper.selectConfiguredTableNames())
                .thenReturn(List.of("plan-production-schedule-detail"));
        SysTableConfigurationServiceImpl service = service(preferenceService, formMapper);

        List<SysTableRegistrationSummaryVo> result = service.selectRegistrations();

        assertEquals(TableConfigurationRegistry.getRegisteredTableNames(),
                result.stream().map(SysTableRegistrationSummaryVo::getTableName).toList());
        SysTableRegistrationSummaryVo release = find(result, "plan-quality-monitor-release");
        assertEquals("质量监装放行", release.getMenuName());
        assertEquals(19, release.getListColumnCount());
        assertFalse(release.isSupportsAddForm());
        assertFalse(release.isSupportsEditForm());
        SysTableRegistrationSummaryVo production = find(result, "plan-production-schedule");
        assertEquals("生产调度计划", production.getMenuName());
        assertEquals(10, production.getListColumnCount());
        assertTrue(production.isListMetadataComplete());
        assertTrue(production.isSupportsAddForm());
        assertTrue(production.isSupportsEditForm());
        assertTrue(production.isListConfigured());
        assertFalse(production.isFormConfigured());

        SysTableRegistrationSummaryVo detail =
                find(result, "plan-production-schedule-detail");
        assertTrue(detail.isSupportsAddForm());
        assertTrue(detail.isSupportsEditForm());
        assertFalse(detail.isListConfigured());
        assertTrue(detail.isFormConfigured());
    }

    /** 仅注册列表的供方见证计划也必须返回完整的运行时表单响应。 */
    @Test
    void supplierWitnessPlanRuntimeFormReturnsRegistrationWithoutFormOverrides()
    {
        SysTableFormFieldDefaultMapper formMapper = mock(SysTableFormFieldDefaultMapper.class);
        SysTableConfigurationServiceImpl service = service(
                mock(ISysTableColumnPreferenceService.class), formMapper);

        SysTableFormRuntimeConfigurationVo result =
                service.selectRuntimeFormConfiguration("plan-supplier-witness-plan");

        assertEquals("plan-supplier-witness-plan", result.getRegistration().getTableName());
        // 列表字段默认全部显示后，注册的业务列全部计入默认列表列。
        assertEquals(30, result.getRegistration().getListColumns().size());
        assertFalse(result.getRegistration().isSupportsAddForm());
        assertFalse(result.getRegistration().isSupportsEditForm());
        assertEquals(List.of(), result.getRegistration().getRegions());
        assertEquals(List.of(), result.getRegistration().getAddFields());
        assertEquals(List.of(), result.getRegistration().getEditFields());
        assertEquals(List.of(), result.getDefaults());
        verifyNoInteractions(formMapper);
    }

    @Test
    void registrationSummariesNormalizePersistedTableNames()
    {
        ISysTableColumnPreferenceService preferenceService =
                mock(ISysTableColumnPreferenceService.class);
        SysTableFormFieldDefaultMapper formMapper = mock(SysTableFormFieldDefaultMapper.class);
        SysTableColumnDefaultSummaryVo listConfigured = new SysTableColumnDefaultSummaryVo();
        listConfigured.setTableName(" plan-production-schedule ");
        when(preferenceService.selectDefaultSummaries()).thenReturn(List.of(listConfigured));
        when(formMapper.selectConfiguredTableNames())
                .thenReturn(List.of(" plan-production-schedule-detail "));
        SysTableConfigurationServiceImpl service = service(preferenceService, formMapper);

        List<SysTableRegistrationSummaryVo> result = service.selectRegistrations();

        assertTrue(find(result, "plan-production-schedule").isListConfigured());
        assertTrue(find(result, "plan-production-schedule-detail").isFormConfigured());
    }

    @Test
    void registrationDetailDistinguishesFullMetadataFromWhitelistOnlyTables()
    {
        SysTableConfigurationServiceImpl service = service(
                mock(ISysTableColumnPreferenceService.class),
                mock(SysTableFormFieldDefaultMapper.class));

        SysTableRegistrationDetailVo production =
                service.selectRegistration("plan-production-schedule");
        assertTrue(production.isListMetadataComplete());
        assertEquals(10, production.getListColumns().size());
        assertEquals("调度日期", production.getListColumns().get(0).getCodeDisplayName());
        assertEquals(1, production.getRegions().size());
        assertEquals(4, production.getEditFields().size());
        assertEquals(5, production.getAddFields().size());

        SysTableRegistrationDetailVo users = service.selectRegistration("system-user");
        assertFalse(users.isListMetadataComplete());
        // 白名单表的列表列与注册中心白名单一致；序号列属前端辅助列，不在白名单中。
        assertEquals(TableConfigurationRegistry.getRegisteredColumnKeys("system-user").size(),
                users.getListColumns().size());
        assertEquals("userName", users.getListColumns().get(0).getColumnKey());
        assertEquals(null, users.getListColumns().get(0).getCodeDisplayName());
        assertTrue(users.getRegions().isEmpty());
        assertTrue(users.getAddFields().isEmpty());
        assertTrue(users.getEditFields().isEmpty());
    }

    @Test
    void runtimeFormConfigurationCombinesRegisteredMetadataAndFilteredDefaults()
    {
        SysTableFormFieldDefaultMapper mapper = mock(SysTableFormFieldDefaultMapper.class);
        SysTableFormFieldDefault valid = new SysTableFormFieldDefault();
        valid.setTableName("plan-production-schedule-detail");
        valid.setColumnKey("jobNo");
        valid.setAddVisible("0");
        SysTableFormFieldDefault retired = new SysTableFormFieldDefault();
        retired.setTableName("plan-production-schedule-detail");
        retired.setColumnKey("retiredColumn");
        retired.setAddVisible("1");
        when(mapper.selectFormDefaults("plan-production-schedule-detail"))
                .thenReturn(List.of(valid, retired));
        SysTableConfigurationServiceImpl service = service(
                mock(ISysTableColumnPreferenceService.class), mapper);

        SysTableFormRuntimeConfigurationVo result = service
                .selectRuntimeFormConfiguration("plan-production-schedule-detail");

        assertEquals("plan-production-schedule-detail",
                result.getRegistration().getTableName());
        assertTrue(result.getRegistration().isSupportsAddForm());
        assertEquals(List.of("jobNo"), result.getDefaults().stream()
                .map(SysTableFormDefaultVo::getColumnKey).toList());
        verify(mapper).selectFormDefaults("plan-production-schedule-detail");
    }

    @Test
    void runtimeFormConfigurationForTableWithoutFormsReturnsEmptyDefaults()
    {
        SysTableFormFieldDefaultMapper mapper = mock(SysTableFormFieldDefaultMapper.class);
        SysTableConfigurationServiceImpl service = service(
                mock(ISysTableColumnPreferenceService.class), mapper);

        SysTableFormRuntimeConfigurationVo result =
                service.selectRuntimeFormConfiguration("system-user");

        assertEquals("system-user", result.getRegistration().getTableName());
        assertFalse(result.getRegistration().isSupportsAddForm());
        assertFalse(result.getRegistration().isSupportsEditForm());
        assertTrue(result.getRegistration().getRegions().isEmpty());
        assertTrue(result.getRegistration().getAddFields().isEmpty());
        assertTrue(result.getRegistration().getEditFields().isEmpty());
        assertTrue(result.getDefaults().isEmpty());
        verifyNoInteractions(mapper);
    }

    @Test
    void formDefaultReplacementValidatesThenReplacesBothStages() throws Exception
    {
        SysTableFormFieldDefaultMapper mapper = mock(SysTableFormFieldDefaultMapper.class);
        SysTableConfigurationServiceImpl service = service(
                mock(ISysTableColumnPreferenceService.class), mapper);
        SysTableFormDefaultItem item = new SysTableFormDefaultItem();
        item.setColumnKey("productType");
        item.setAddVisible("1");
        item.setAddOrder(11);
        item.setAddRequired("1");
        item.setAddRegionKey("manufacturing-plan-detail");
        item.setAddComponent("input");
        Map<String, Object> addProps = new LinkedHashMap<>();
        addProps.put("placeholder", "请输入工号");
        addProps.put("maxLength", 64);
        item.setAddProps(addProps);
        item.setEditVisible("0");
        item.setEditOrder(11);
        item.setEditRequired("0");
        item.setEditRegionKey("manufacturing-plan-detail");
        item.setEditComponent("input");
        item.setEditProps(Map.of("maxLength", 80));
        SysTableFormDefaultRequest request = new SysTableFormDefaultRequest();
        request.setFields(List.of(item));

        service.replaceFormDefaults("plan-production-schedule-detail", "admin", request);

        InOrder order = inOrder(mapper);
        order.verify(mapper).deleteFormDefaults("plan-production-schedule-detail");
        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<SysTableFormFieldDefault>> captor =
                ArgumentCaptor.forClass(List.class);
        order.verify(mapper).upsertFormDefaults(captor.capture());
        SysTableFormFieldDefault saved = captor.getValue().get(0);
        assertEquals("plan-production-schedule-detail", saved.getTableName());
        assertEquals("productType", saved.getColumnKey());
        assertEquals("1", saved.getAddRequired());
        assertEquals("0", saved.getEditVisible());
        assertEquals("请输入工号",
                objectMapper.readTree(saved.getAddPropsJson()).get("placeholder").asText());
        assertEquals(80,
                objectMapper.readTree(saved.getEditPropsJson()).get("maxLength").asInt());
        assertEquals("admin", saved.getCreateBy());
        assertEquals("admin", saved.getUpdateBy());
    }

    @Test
    void textareaPropertiesAreValidatedAndPersisted() throws Exception
    {
        SysTableFormFieldDefaultMapper mapper = mock(SysTableFormFieldDefaultMapper.class);
        SysTableConfigurationServiceImpl service = service(
                mock(ISysTableColumnPreferenceService.class), mapper);
        SysTableFormDefaultItem item = new SysTableFormDefaultItem();
        item.setColumnKey("remark");
        item.setAddComponent("textarea");
        item.setAddProps(Map.of("rows", 6, "showCount", false, "maxLength", 300));
        SysTableFormDefaultRequest request = new SysTableFormDefaultRequest();
        request.setFields(List.of(item));

        service.replaceFormDefaults("plan-production-schedule", "admin", request);

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<SysTableFormFieldDefault>> captor =
                ArgumentCaptor.forClass(List.class);
        verify(mapper).upsertFormDefaults(captor.capture());
        SysTableFormFieldDefault saved = captor.getValue().get(0);
        assertEquals("textarea", saved.getAddComponent());
        assertEquals(6, objectMapper.readTree(saved.getAddPropsJson()).get("rows").asInt());
        assertFalse(objectMapper.readTree(saved.getAddPropsJson()).get("showCount").asBoolean());
        assertEquals(300,
                objectMapper.readTree(saved.getAddPropsJson()).get("maxLength").asInt());
    }

    @Test
    void invalidFormPropertyTypeFailsBeforeAnyMapperMutation()
    {
        SysTableFormFieldDefaultMapper mapper = mock(SysTableFormFieldDefaultMapper.class);
        SysTableConfigurationServiceImpl service = service(
                mock(ISysTableColumnPreferenceService.class), mapper);
        SysTableFormDefaultItem item = new SysTableFormDefaultItem();
        item.setColumnKey("jobNo");
        item.setAddComponent("input");
        item.setAddProps(Map.of("maxLength", "64"));
        SysTableFormDefaultRequest request = new SysTableFormDefaultRequest();
        request.setFields(List.of(item));

        ServiceException error = assertThrows(ServiceException.class,
                () -> service.replaceFormDefaults(
                        "plan-production-schedule-detail", "admin", request));

        assertEquals("表单控件属性maxLength必须为正整数", error.getMessage());
        verifyNoInteractions(mapper);
    }

    @Test
    void tableWithoutFormConfigurationFailsBeforeAnyMapperMutation()
    {
        SysTableFormFieldDefaultMapper mapper = mock(SysTableFormFieldDefaultMapper.class);
        SysTableConfigurationServiceImpl service = service(
                mock(ISysTableColumnPreferenceService.class), mapper);
        SysTableFormDefaultItem item = new SysTableFormDefaultItem();
        item.setColumnKey("userName");
        item.setAddVisible("1");
        SysTableFormDefaultRequest request = new SysTableFormDefaultRequest();
        request.setFields(List.of(item));

        ServiceException error = assertThrows(ServiceException.class,
                () -> service.replaceFormDefaults("system-user", "admin", request));

        assertEquals("表格未开放表单配置：system-user", error.getMessage());
        verifyNoInteractions(mapper);
    }

    @Test
    void duplicateFormFieldsFailBeforeAnyMapperMutation()
    {
        SysTableFormFieldDefaultMapper mapper = mock(SysTableFormFieldDefaultMapper.class);
        SysTableConfigurationServiceImpl service = service(
                mock(ISysTableColumnPreferenceService.class), mapper);
        SysTableFormDefaultItem first = item("jobNo");
        first.setAddVisible("1");
        SysTableFormDefaultItem duplicate = item(" jobNo ");
        duplicate.setEditVisible("1");
        SysTableFormDefaultRequest request = request(first, duplicate);

        ServiceException error = assertThrows(ServiceException.class,
                () -> service.replaceFormDefaults(
                        "plan-production-schedule-detail", "admin", request));

        assertEquals("同一请求中的表单字段标识不能重复", error.getMessage());
        verifyNoInteractions(mapper);
    }

    @Test
    void unregisteredFormFieldFailsBeforeAnyMapperMutation()
    {
        SysTableFormFieldDefaultMapper mapper = mock(SysTableFormFieldDefaultMapper.class);
        SysTableConfigurationServiceImpl service = service(
                mock(ISysTableColumnPreferenceService.class), mapper);
        SysTableFormDefaultItem item = item("responsiblePerson");
        item.setAddVisible("1");

        ServiceException error = assertThrows(ServiceException.class,
                () -> service.replaceFormDefaults(
                        "plan-production-schedule-detail", "admin", request(item)));

        assertEquals("表单字段未在表格代码注册中心登记："
                + "plan-production-schedule-detail.responsiblePerson", error.getMessage());
        verifyNoInteractions(mapper);
    }

    @Test
    void unregisteredRegionFailsBeforeAnyMapperMutation()
    {
        SysTableFormFieldDefaultMapper mapper = mock(SysTableFormFieldDefaultMapper.class);
        SysTableConfigurationServiceImpl service = service(
                mock(ISysTableColumnPreferenceService.class), mapper);
        SysTableFormDefaultItem item = item("jobNo");
        item.setAddRegionKey("unknown-region");

        ServiceException error = assertThrows(ServiceException.class,
                () -> service.replaceFormDefaults(
                        "plan-production-schedule-detail", "admin", request(item)));

        assertEquals("区域未在表格新增表单注册："
                + "plan-production-schedule-detail.unknown-region", error.getMessage());
        verifyNoInteractions(mapper);
    }

    @Test
    void unregisteredComponentFailsBeforeAnyMapperMutation()
    {
        SysTableFormFieldDefaultMapper mapper = mock(SysTableFormFieldDefaultMapper.class);
        SysTableConfigurationServiceImpl service = service(
                mock(ISysTableColumnPreferenceService.class), mapper);
        SysTableFormDefaultItem item = item("jobNo");
        item.setAddComponent("select");

        ServiceException error = assertThrows(ServiceException.class,
                () -> service.replaceFormDefaults(
                        "plan-production-schedule-detail", "admin", request(item)));

        assertEquals("控件未在表格新增表单字段白名单登记："
                + "plan-production-schedule-detail.jobNo.select", error.getMessage());
        verifyNoInteractions(mapper);
    }

    @Test
    void unregisteredPropertyFailsBeforeAnyMapperMutation()
    {
        SysTableFormFieldDefaultMapper mapper = mock(SysTableFormFieldDefaultMapper.class);
        SysTableConfigurationServiceImpl service = service(
                mock(ISysTableColumnPreferenceService.class), mapper);
        SysTableFormDefaultItem item = item("jobNo");
        item.setAddComponent("input");
        item.setAddProps(Map.of("showSearch", true));

        ServiceException error = assertThrows(ServiceException.class,
                () -> service.replaceFormDefaults(
                        "plan-production-schedule-detail", "admin", request(item)));

        assertEquals("属性未在表格新增表单字段白名单登记："
                + "plan-production-schedule-detail.jobNo.input.showSearch", error.getMessage());
        verifyNoInteractions(mapper);
    }

    @Test
    void duplicateEffectiveOrderFailsBeforeAnyMapperMutation()
    {
        SysTableFormFieldDefaultMapper mapper = mock(SysTableFormFieldDefaultMapper.class);
        SysTableConfigurationServiceImpl service = service(
                mock(ISysTableColumnPreferenceService.class), mapper);
        SysTableFormDefaultItem item = item("jobNo");
        item.setAddOrder(2);

        ServiceException error = assertThrows(ServiceException.class,
                () -> service.replaceFormDefaults(
                        "plan-production-schedule-detail", "admin", request(item)));

        assertEquals("新增表单字段顺序不能重复", error.getMessage());
        verifyNoInteractions(mapper);
    }

    @Test
    void invalidFormFlagFailsBeforeAnyMapperMutation()
    {
        SysTableFormFieldDefaultMapper mapper = mock(SysTableFormFieldDefaultMapper.class);
        SysTableConfigurationServiceImpl service = service(
                mock(ISysTableColumnPreferenceService.class), mapper);
        SysTableFormDefaultItem item = item("jobNo");
        item.setEditRequired("2");

        ServiceException error = assertThrows(ServiceException.class,
                () -> service.replaceFormDefaults(
                        "plan-production-schedule-detail", "admin", request(item)));

        assertEquals("编辑表单附加必填只能使用1、0或空值", error.getMessage());
        verifyNoInteractions(mapper);
    }

    @Test
    void codeRequiredFieldCannotBeHiddenOrMadeOptional()
    {
        SysTableFormFieldDefaultMapper mapper = mock(SysTableFormFieldDefaultMapper.class);
        SysTableConfigurationServiceImpl service = service(
                mock(ISysTableColumnPreferenceService.class), mapper);
        SysTableFormDefaultItem hidden = item("jobNo");
        hidden.setAddVisible("0");
        SysTableFormDefaultItem optional = item("jobNo");
        optional.setAddRequired("0");

        ServiceException hiddenError = assertThrows(ServiceException.class,
                () -> service.replaceFormDefaults(
                        "plan-production-schedule-detail", "admin", request(hidden)));
        ServiceException optionalError = assertThrows(ServiceException.class,
                () -> service.replaceFormDefaults(
                        "plan-production-schedule-detail", "admin", request(optional)));

        assertEquals("新增表单代码硬必填字段不能隐藏：jobNo", hiddenError.getMessage());
        assertEquals("新增表单不能取消代码硬必填：jobNo", optionalError.getMessage());
        verifyNoInteractions(mapper);
    }

    @Test
    void emptyFormDefaultsOnlyDeleteRegisteredTable()
    {
        SysTableFormFieldDefaultMapper mapper = mock(SysTableFormFieldDefaultMapper.class);
        SysTableConfigurationServiceImpl service = service(
                mock(ISysTableColumnPreferenceService.class), mapper);

        service.replaceFormDefaults(
                "plan-production-schedule-detail", "admin", request());

        verify(mapper).deleteFormDefaults("plan-production-schedule-detail");
        verify(mapper, never()).upsertFormDefaults(anyList());
    }

    @Test
    void tableWithoutFormRegistrationRejectsReadWriteAndReset()
    {
        SysTableFormFieldDefaultMapper mapper = mock(SysTableFormFieldDefaultMapper.class);
        SysTableConfigurationServiceImpl service = service(
                mock(ISysTableColumnPreferenceService.class), mapper);

        assertThrows(ServiceException.class, () -> service.selectFormDefaults("system-user"));
        assertThrows(ServiceException.class,
                () -> service.replaceFormDefaults("system-user", "admin", request()));
        assertThrows(ServiceException.class, () -> service.resetFormDefaults("system-user"));
        verifyNoInteractions(mapper);
    }

    @Test
    void formDefaultReadParsesPropertiesAndIgnoresRetiredFields()
    {
        SysTableFormFieldDefaultMapper mapper = mock(SysTableFormFieldDefaultMapper.class);
        SysTableFormFieldDefault valid = formDefault("jobNo");
        valid.setAddPropsJson("{\"placeholder\":\"请输入工号\"}");
        SysTableFormFieldDefault retired = formDefault("retiredField");
        when(mapper.selectFormDefaults("plan-production-schedule-detail"))
                .thenReturn(List.of(valid, retired));
        SysTableConfigurationServiceImpl service = service(
                mock(ISysTableColumnPreferenceService.class), mapper);

        List<SysTableFormDefaultVo> result =
                service.selectFormDefaults("plan-production-schedule-detail");

        assertEquals(1, result.size());
        assertEquals("jobNo", result.get(0).getColumnKey());
        assertEquals("请输入工号", result.get(0).getAddProps().get("placeholder"));
        verify(mapper, never()).deleteFormDefaults("plan-production-schedule-detail");
    }

    @Test
    void formDefaultResetOnlyDeletesRequestedRegisteredTable()
    {
        SysTableFormFieldDefaultMapper mapper = mock(SysTableFormFieldDefaultMapper.class);
        when(mapper.deleteFormDefaults("plan-production-schedule-detail")).thenReturn(2);
        SysTableConfigurationServiceImpl service = service(
                mock(ISysTableColumnPreferenceService.class), mapper);

        assertEquals(2, service.resetFormDefaults("plan-production-schedule-detail"));

        verify(mapper).deleteFormDefaults("plan-production-schedule-detail");
        verify(mapper, never()).upsertFormDefaults(anyList());
    }

    /** 构造表单配置请求。 */
    private SysTableFormDefaultRequest request(SysTableFormDefaultItem... items)
    {
        SysTableFormDefaultRequest request = new SysTableFormDefaultRequest();
        request.setFields(List.of(items));
        return request;
    }

    /** 构造指定字段的表单配置项。 */
    private SysTableFormDefaultItem item(String columnKey)
    {
        SysTableFormDefaultItem item = new SysTableFormDefaultItem();
        item.setColumnKey(columnKey);
        return item;
    }

    /** 构造测试服务。 */
    private SysTableConfigurationServiceImpl service(
            ISysTableColumnPreferenceService preferenceService,
            SysTableFormFieldDefaultMapper formMapper)
    {
        return new SysTableConfigurationServiceImpl(preferenceService, formMapper, objectMapper);
    }

    /** 构造表单覆盖持久化记录。 */
    private SysTableFormFieldDefault formDefault(String columnKey)
    {
        SysTableFormFieldDefault value = new SysTableFormFieldDefault();
        value.setTableName("plan-production-schedule-detail");
        value.setColumnKey(columnKey);
        value.setAddVisible("1");
        return value;
    }

    /** 按稳定表格标识查找测试目标。 */
    private SysTableRegistrationSummaryVo find(
            List<SysTableRegistrationSummaryVo> values, String tableName)
    {
        return values.stream().filter(value -> tableName.equals(value.getTableName()))
                .findFirst().orElseThrow();
    }
}
