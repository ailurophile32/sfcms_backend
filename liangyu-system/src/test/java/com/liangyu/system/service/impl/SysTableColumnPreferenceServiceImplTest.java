package com.liangyu.system.service.impl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.times;

import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.system.domain.SysTableColumnOverride;
import com.liangyu.system.domain.dto.SysTableColumnDefaultItem;
import com.liangyu.system.domain.dto.SysTableColumnDefaultRequest;
import com.liangyu.system.domain.dto.SysTableColumnPreferenceRequest;
import com.liangyu.system.domain.dto.SysTableColumnPreferenceItem;
import com.liangyu.system.domain.vo.SysTableColumnApplyDefaultResultVo;
import com.liangyu.system.domain.vo.SysTableColumnApplyAllDefaultResultVo;
import com.liangyu.system.domain.vo.SysTableColumnDefaultVo;
import com.liangyu.system.domain.vo.SysTableColumnPreferenceLayersVo;
import com.liangyu.system.domain.vo.SysTableColumnPreferenceVo;
import com.liangyu.system.domain.vo.SysTableColumnUserSummaryVo;
import com.liangyu.system.registry.TableConfigurationRegistry;
import com.liangyu.system.mapper.SysTableColumnPreferenceMapper;

/**
 * 表格列偏好应用服务回归测试。
 *
 * 功能职责：验证系统默认与当前用户个人偏好通过公开服务接口逐字段合并和安全保存。
 * 输入：同一表格的系统默认覆盖、个人覆盖、列宽保存请求和重置请求。
 * 输出：个人字段优先，非法输入被拒绝，写入与重置严格限制在当前用户作用域。
 * 约束：不连接数据库，不测试 Mapper SQL 实现细节。
 */
class SysTableColumnPreferenceServiceImplTest
{
    /** 无覆盖的主页面统一为页面滚动，个人表体滚动覆盖及重置仍然有效。 */
    @Test
    void codeDefaultUsesPageScrollAndPreservesExplicitOverrides()
    {
        SysTableColumnPreferenceMapper mapper = mock(SysTableColumnPreferenceMapper.class);
        SysTableColumnPreferenceServiceImpl service = new SysTableColumnPreferenceServiceImpl(mapper);
        for (String tableName : TableConfigurationRegistry.getRegisteredTableNames())
        {
            assertEquals(TableConfigurationRegistry.getCodeDefaultScrollMode(tableName),
                    service.selectPreferenceLayers(tableName, 7L).getScrollMode(), tableName);
        }
        SysTableColumnOverride personal = override("__table_preference__", null, null, null, null);
        personal.setScrollMode(0);
        when(mapper.selectUserOverrides(7L, "system-user")).thenReturn(List.of(personal));
        assertEquals(0, service.selectPreferenceLayers("system-user", 7L).getScrollMode());
        assertEquals(1, service.selectPreferenceLayers("system-user", 8L).getScrollMode());
        service.resetPreference("system-user", 7L);
        when(mapper.selectUserOverrides(7L, "system-user")).thenReturn(List.of());
        assertEquals(1, service.selectPreferenceLayers("system-user", 7L).getScrollMode());
        SysTableColumnOverride defaults = override("__table_preference__", null, null, null, null);
        defaults.setScrollMode(0);
        when(mapper.selectDefaultOverrides("system-user")).thenReturn(List.of(defaults));
        assertEquals(0, service.selectPreferenceLayers("system-user", 7L).getScrollMode());
    }

    /** 字典数据在独立页面承载，和其它主页面一样允许个人滚动切换。 */
    @Test
    void dictDataPageAllowsScrollSettings()
    {
        SysTableColumnPreferenceMapper mapper = mock(SysTableColumnPreferenceMapper.class);
        SysTableColumnPreferenceServiceImpl service = new SysTableColumnPreferenceServiceImpl(mapper);
        SysTableColumnPreferenceRequest request = settingsRequest();
        request.setScrollMode(0);
        service.savePreference("system-dict-data", 7L, "tester", request);
        ArgumentCaptor<SysTableColumnOverride> captor = ArgumentCaptor.forClass(SysTableColumnOverride.class);
        verify(mapper).upsertUserScrollMode(captor.capture());
        assertEquals("system-dict-data", captor.getValue().getTableName());
        assertEquals(0, captor.getValue().getScrollMode());
    }
    /** 个人明确值优先，未配置账号继承菜单默认；保留记录不进入列集合。 */
    @Test
    void scrollDefaultsAreInheritedUntilPersonalOverrideAndAfterReset()
    {
        SysTableColumnPreferenceMapper mapper = mock(SysTableColumnPreferenceMapper.class);
        SysTableColumnPreferenceServiceImpl service = new SysTableColumnPreferenceServiceImpl(mapper);
        SysTableColumnOverride defaults = override("__table_preference__", null, null, null, null);
        defaults.setScrollMode(1);
        when(mapper.selectDefaultOverrides("system-user")).thenReturn(List.of(defaults));
        SysTableColumnPreferenceLayersVo inherited = service.selectPreferenceLayers("system-user", 8L);
        assertEquals(1, inherited.getScrollMode());
        assertEquals(1, inherited.getSystemScrollMode());
        assertEquals(null, inherited.getUserScrollMode());
        assertEquals(List.of(), inherited.getSystemDefaults());
        assertEquals(List.of(), service.selectDefaultOverrides("system-user"));
        SysTableColumnOverride personal = override("__table_preference__", null, null, null, null);
        personal.setScrollMode(0);
        when(mapper.selectUserOverrides(7L, "system-user")).thenReturn(List.of(personal));
        assertEquals(0, service.selectPreferenceLayers("system-user", 7L).getScrollMode());
        assertEquals(0, service.selectPreferenceLayers("system-user", 7L).getUserScrollMode());
        service.resetPreference("system-user", 7L);
        verify(mapper).deleteUserOverrides(7L, "system-user");
        when(mapper.selectUserOverrides(7L, "system-user")).thenReturn(List.of());
        assertEquals(1, service.selectPreferenceLayers("system-user", 7L).getScrollMode());
        personal.setScrollMode(9);
        when(mapper.selectUserOverrides(7L, "system-user")).thenReturn(List.of(personal));
        assertEquals(1, service.selectPreferenceLayers("system-user", 7L).getScrollMode());
    }

    /** 仅滚动默认也必须被摘要识别，管理员旧请求不清理该值。 */
    @Test
    void administratorCanSaveScrollDefaultAndRejectInvalidOrExcludedModes()
    {
        SysTableColumnPreferenceMapper mapper = mock(SysTableColumnPreferenceMapper.class);
        SysTableColumnPreferenceServiceImpl service = new SysTableColumnPreferenceServiceImpl(mapper);
        SysTableColumnDefaultRequest request = new SysTableColumnDefaultRequest();
        request.setColumns(List.of());
        request.setScrollMode(1);
        service.replaceDefaults("system-user", "admin", request);
        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<SysTableColumnOverride>> captor = ArgumentCaptor.forClass(List.class);
        verify(mapper).upsertDefaultOverrides(captor.capture());
        SysTableColumnOverride saved = captor.getValue().get(0);
        assertEquals("__table_preference__", saved.getColumnKey());
        assertEquals(1, saved.getScrollMode());
        assertEquals(null, saved.getUserId());
        when(mapper.selectAllDefaultOverrides()).thenReturn(captor.getValue());
        assertEquals(1, service.selectDefaultSummaries().size());
        assertEquals(1, service.selectDefaultSummaries().get(0).getScrollMode());
        assertEquals(List.of(), service.selectDefaultSummaries().get(0).getColumns());
        request.setScrollMode(null);
        service.replaceDefaults("system-user", "admin", request);
        verify(mapper, times(1)).upsertDefaultOverrides(anyList());
        verify(mapper, never()).deleteDefaultOverrides("system-user");
        request.setScrollMode(2);
        assertThrows(ServiceException.class, () -> service.replaceDefaults("system-user", "admin", request));
        request.setScrollMode(1);
        service.replaceDefaults("system-dict-data", "admin", request);
    }

    /** 只保存滚动的菜单可批量发布，发布后状态变化且不计入字段数量。 */
    @Test
    void scrollOnlyPreferenceAppearsInSummaryAndCanBePublished()
    {
        SysTableColumnPreferenceMapper mapper = mock(SysTableColumnPreferenceMapper.class);
        SysTableColumnPreferenceServiceImpl service = new SysTableColumnPreferenceServiceImpl(mapper);
        SysTableColumnOverride personal = override("__table_preference__", null, null, null, null);
        personal.setScrollMode(1);
        when(mapper.selectAllUserOverrides(7L)).thenReturn(List.of(personal));
        assertEquals(1, service.selectUserPreferenceSummaries(7L).get(0).getPreferenceCount());
        assertEquals("PENDING", service.selectUserPreferenceSummaries(7L).get(0).getStatus());
        SysTableColumnApplyAllDefaultResultVo result =
                service.applyAllCurrentUserPreferencesAsDefault(7L, "admin");
        assertEquals(1, result.getAffectedMenuCount());
        assertEquals(0, result.getAffectedColumnCount());
        assertEquals(1, result.getAffectedScrollModeCount());
        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<SysTableColumnOverride>> captor = ArgumentCaptor.forClass(List.class);
        verify(mapper).upsertDefaultOverrides(captor.capture());
        when(mapper.selectAllDefaultOverrides()).thenReturn(captor.getValue());
        when(mapper.selectDefaultOverrides("system-user")).thenReturn(captor.getValue());
        assertEquals("APPLIED", service.selectUserPreferenceSummaries(7L).get(0).getStatus());
        assertEquals(0, service.applyAllCurrentUserPreferencesAsDefault(7L, "admin").getAffectedScrollModeCount());
        verify(mapper, never()).deleteUserOverrides(org.mockito.ArgumentMatchers.anyLong(),
                org.mockito.ArgumentMatchers.anyString());
    }

    /** 单表只发布列时保留既有默认滚动，不会为用户凭空创建个人覆盖。 */
    @Test
    void columnOnlyPublicationPreservesSystemScrollDefault()
    {
        SysTableColumnPreferenceMapper mapper = mock(SysTableColumnPreferenceMapper.class);
        SysTableColumnPreferenceServiceImpl service = new SysTableColumnPreferenceServiceImpl(mapper);
        SysTableColumnOverride defaults = override("__table_preference__", null, null, null, null);
        defaults.setScrollMode(1);
        when(mapper.selectDefaultOverrides("system-user")).thenReturn(List.of(defaults));
        when(mapper.selectUserOverrides(7L, "system-user")).thenReturn(
                List.of(override("userName", 180, null, null, null)));
        assertEquals(0, service.applyCurrentUserPreferenceAsDefault(
                "system-user", 7L, "admin").getAffectedScrollModeCount());
        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<SysTableColumnOverride>> captor = ArgumentCaptor.forClass(List.class);
        verify(mapper).upsertDefaultOverrides(captor.capture());
        assertEquals(1, captor.getValue().get(0).getScrollMode());
        verify(mapper, never()).upsertUserScrollMode(org.mockito.ArgumentMatchers.any());
    }

    /** 滚动保留记录只成为表格属性，不泄漏到三层业务列。 */
    @Test
    void scrollPreferenceIsAccountScopedAndExcludedFromColumns()
    {
        SysTableColumnPreferenceMapper mapper = mock(SysTableColumnPreferenceMapper.class);
        SysTableColumnPreferenceServiceImpl service = new SysTableColumnPreferenceServiceImpl(mapper);
        SysTableColumnOverride scroll = override("__table_preference__", null, null, null, null);
        scroll.setScrollMode(1);
        when(mapper.selectUserOverrides(7L, "system-user")).thenReturn(List.of(scroll));
        SysTableColumnPreferenceLayersVo layers = service.selectPreferenceLayers("system-user", 7L);
        assertEquals(1, layers.getScrollMode());
        assertEquals(List.of(), layers.getUserPreferences());
        assertEquals(List.of(), layers.getEffectivePreferences());
        assertEquals(1, service.selectPreferenceLayers("system-user", 8L).getScrollMode());
        assertEquals(1, service.selectPreferenceLayers("system-role", 7L).getScrollMode());
        scroll.setScrollMode(9);
        assertEquals(1, service.selectPreferenceLayers("system-user", 7L).getScrollMode());
    }

    /** SETTINGS 的列覆盖和滚动值共用服务事务；旧客户端省略滚动值时不覆盖。 */
    @Test
    void settingsWritesReservedScrollRowAndLegacySettingsPreserveIt()
    {
        SysTableColumnPreferenceMapper mapper = mock(SysTableColumnPreferenceMapper.class);
        SysTableColumnPreferenceServiceImpl service = new SysTableColumnPreferenceServiceImpl(mapper);
        SysTableColumnPreferenceRequest request = settingsRequest();
        request.setScrollMode(1);
        service.savePreference("system-user", 7L, "tester", request);
        ArgumentCaptor<SysTableColumnOverride> captor = ArgumentCaptor.forClass(SysTableColumnOverride.class);
        verify(mapper).upsertUserScrollMode(captor.capture());
        assertEquals(7L, captor.getValue().getUserId());
        assertEquals("system-user", captor.getValue().getTableName());
        assertEquals("__table_preference__", captor.getValue().getColumnKey());
        assertEquals(1, captor.getValue().getScrollMode());
        service.savePreference("system-user", 7L, "tester", settingsRequest());
        verify(mapper, times(1)).upsertUserScrollMode(org.mockito.ArgumentMatchers.any());
        service.resetPreference("system-user", 7L);
        verify(mapper).deleteUserOverrides(7L, "system-user");
    }

    /** 非法模式、列保留键及未注册表不能借偏好接口写入。 */
    @Test
    void rejectsInvalidScrollWritesAndReservedBusinessKeys()
    {
        SysTableColumnPreferenceServiceImpl service = serviceWithMockMapper();
        SysTableColumnPreferenceRequest request = settingsRequest();
        request.setScrollMode(2);
        assertThrows(ServiceException.class, () -> service.savePreference("system-user", 7L, "tester", request));
        request.setScrollMode(1);
        assertThrows(ServiceException.class, () -> service.savePreference("unknown-table", 7L, "tester", request));
        SysTableColumnPreferenceRequest width = widthRequest("userName", 180);
        width.setScrollMode(1);
        assertThrows(ServiceException.class, () -> service.savePreference("system-user", 7L, "tester", width));
        assertThrows(ServiceException.class, () -> service.savePreference("system-user", 7L, "tester",
                settingsRequest(settingItem("__table_preference__", "1", null, null))));
    }

    /** 发布滚动和真实列，滚动不能增加业务字段计数。 */
    @Test
    void publishingDefaultsIncludesIndependentScrollRow()
    {
        SysTableColumnPreferenceMapper mapper = mock(SysTableColumnPreferenceMapper.class);
        SysTableColumnPreferenceServiceImpl service = new SysTableColumnPreferenceServiceImpl(mapper);
        SysTableColumnOverride scroll = override("__table_preference__", null, null, null, null);
        scroll.setScrollMode(1);
        when(mapper.selectUserOverrides(7L, "system-user")).thenReturn(List.of(
                scroll, override("userName", 180, null, null, null)));
        SysTableColumnApplyDefaultResultVo result =
                service.applyCurrentUserPreferenceAsDefault("system-user", 7L, "tester");
        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<SysTableColumnOverride>> captor = ArgumentCaptor.forClass(List.class);
        verify(mapper).upsertDefaultOverrides(captor.capture());
        assertEquals(List.of("__table_preference__", "userName"),
                captor.getValue().stream().map(SysTableColumnOverride::getColumnKey).toList());
        assertEquals(1, captor.getValue().get(0).getScrollMode());
        assertEquals(1, result.getAffectedColumnCount());
        assertEquals(1, result.getAffectedScrollModeCount());
    }

    @Test
    void administratorDefaultReplacementDeletesThenUpsertsSparseOverrides()
    {
        SysTableColumnPreferenceMapper mapper = mock(SysTableColumnPreferenceMapper.class);
        SysTableColumnPreferenceServiceImpl service = new SysTableColumnPreferenceServiceImpl(mapper);
        SysTableColumnDefaultItem item = defaultItem("userName", "0", "left", 0);
        item.setColumnWidth(168);
        item.setDisplayName(" 用户名称 ");
        item.setUserCustomizable("0");
        SysTableColumnDefaultRequest request = new SysTableColumnDefaultRequest();
        request.setColumns(List.of(item));

        service.replaceDefaults("system-user", "admin", request);

        InOrder order = inOrder(mapper);
        order.verify(mapper).deleteDefaultColumnOverrides("system-user");
        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<SysTableColumnOverride>> captor = ArgumentCaptor.forClass(List.class);
        order.verify(mapper).upsertDefaultOverrides(captor.capture());
        SysTableColumnOverride saved = captor.getValue().get(0);
        assertEquals("system-user", saved.getTableName());
        assertEquals("userName", saved.getColumnKey());
        assertEquals(168, saved.getColumnWidth());
        assertEquals("0", saved.getColumnVisible());
        assertEquals("left", saved.getColumnPosition());
        assertEquals(0, saved.getColumnOrder());
        assertEquals("用户名称", saved.getDisplayName());
        assertEquals("0", saved.getUserCustomizable());
        assertEquals("admin", saved.getCreateBy());
        assertEquals("admin", saved.getUpdateBy());
    }

    @Test
    void administratorEmptyDefaultReplacementOnlyDeletesSystemScope()
    {
        SysTableColumnPreferenceMapper mapper = mock(SysTableColumnPreferenceMapper.class);
        SysTableColumnPreferenceServiceImpl service = new SysTableColumnPreferenceServiceImpl(mapper);
        SysTableColumnDefaultRequest request = new SysTableColumnDefaultRequest();
        request.setColumns(List.of());

        service.replaceDefaults("system-user", "admin", request);

        verify(mapper).deleteDefaultColumnOverrides("system-user");
        verify(mapper, never()).deleteDefaultOverrides("system-user");
        verify(mapper, never()).upsertDefaultOverrides(anyList());
        verify(mapper, never()).deleteUserOverrides(org.mockito.ArgumentMatchers.anyLong(), org.mockito.ArgumentMatchers.anyString());
    }

    @Test
    void administratorCanReadOneRegisteredTableDefaultLayer()
    {
        SysTableColumnPreferenceMapper mapper = mock(SysTableColumnPreferenceMapper.class);
        SysTableColumnOverride valid = override("userName", 120, "1", "left", 0);
        valid.setDisplayName("用户名称");
        valid.setUserCustomizable("0");
        SysTableColumnOverride retired = override("retiredColumn", 180, "0", null, 1);
        when(mapper.selectDefaultOverrides("system-user")).thenReturn(List.of(valid, retired));
        SysTableColumnPreferenceServiceImpl service = new SysTableColumnPreferenceServiceImpl(mapper);

        List<SysTableColumnDefaultVo> result = service.selectDefaultOverrides("system-user");

        assertEquals(1, result.size());
        assertEquals("userName", result.get(0).getColumnKey());
        assertEquals("用户名称", result.get(0).getDisplayName());
        assertEquals("0", result.get(0).getUserCustomizable());
    }

    @Test
    void administratorCannotHideEveryRegisteredBusinessColumn()
    {
        SysTableColumnPreferenceMapper mapper = mock(SysTableColumnPreferenceMapper.class);
        SysTableColumnPreferenceServiceImpl service = new SysTableColumnPreferenceServiceImpl(mapper);
        SysTableColumnDefaultRequest request = new SysTableColumnDefaultRequest();
        request.setColumns(List.of(
                defaultItem("planCycle", "0", null, null),
                defaultItem("meetingTitle", "0", null, null),
                defaultItem("sourceFileName", "0", null, null),
                defaultItem("manufacturingPlanCount", "0", null, null),
                defaultItem("createTime", "0", null, null),
                defaultItem("meetingDate", "0", null, null),
                defaultItem("remark", "0", null, null),
                defaultItem("updateTime", "0", null, null),
                defaultItem("createBy", "0", null, null),
                defaultItem("updateBy", "0", null, null)));

        ServiceException error = assertThrows(ServiceException.class,
                () -> service.replaceDefaults("plan-production-schedule", "admin", request));

        assertEquals("至少保留一个可见业务列", error.getMessage());
        verifyNoInteractions(mapper);
    }
    @Test
    void administratorCannotHideEveryWhitelistOnlyBusinessColumn()
    {
        SysTableColumnPreferenceMapper mapper = mock(SysTableColumnPreferenceMapper.class);
        SysTableColumnPreferenceServiceImpl service = new SysTableColumnPreferenceServiceImpl(mapper);
        SysTableColumnDefaultRequest request = new SysTableColumnDefaultRequest();
        request.setColumns(List.of(
                defaultItem("tableLineNo", "0", null, null),
                defaultItem("userName", "0", null, null),
                defaultItem("nickName", "0", null, null),
                defaultItem("sex", "0", null, null),
                defaultItem("roleName", "0", null, null),
                defaultItem("phonenumber", "0", null, null),
                defaultItem("email", "0", null, null),
                defaultItem("userType", "0", null, null),
                defaultItem("companyName", "0", null, null),
                defaultItem("deptName", "0", null, null),
                defaultItem("activeFlag", "0", null, null)));

        ServiceException error = assertThrows(ServiceException.class,
                () -> service.replaceDefaults("system-user", "admin", request));

        assertEquals("至少保留一个可见业务列", error.getMessage());
        verifyNoInteractions(mapper);
    }

    @Test
    void administratorDefaultResetDoesNotDeleteUserPreferences()
    {
        SysTableColumnPreferenceMapper mapper = mock(SysTableColumnPreferenceMapper.class);
        when(mapper.deleteDefaultOverrides("system-user")).thenReturn(2);
        SysTableColumnPreferenceServiceImpl service = new SysTableColumnPreferenceServiceImpl(mapper);

        assertEquals(2, service.resetDefaults("system-user"));

        verify(mapper).deleteDefaultOverrides("system-user");
        verify(mapper, never()).deleteUserOverrides(org.mockito.ArgumentMatchers.anyLong(), org.mockito.ArgumentMatchers.anyString());
    }

    @Test
    void userWidthOverridesDefaultWithoutDiscardingOtherDefaultFields()
    {
        SysTableColumnPreferenceMapper mapper = mock(SysTableColumnPreferenceMapper.class);
        SysTableColumnOverride systemDefault = override("userName", 120, "1", "left", 0);
        SysTableColumnOverride userPreference = override("userName", 180, null, null, null);
        when(mapper.selectDefaultOverrides("system-user")).thenReturn(List.of(systemDefault));
        when(mapper.selectUserOverrides(7L, "system-user")).thenReturn(List.of(userPreference));
        SysTableColumnPreferenceServiceImpl service = new SysTableColumnPreferenceServiceImpl(mapper);

        List<SysTableColumnPreferenceVo> result = service.selectEffectivePreference("system-user", 7L);

        assertEquals(1, result.size());
        assertEquals("userName", result.get(0).getColumnKey());
        assertEquals(180, result.get(0).getColumnWidth());
        assertEquals("1", result.get(0).getColumnVisible());
        assertEquals("left", result.get(0).getColumnPosition());
        assertEquals(0, result.get(0).getColumnOrder());
    }

    @Test
    void preferenceLayersKeepRawLayersAndMergeOnlyNonNullUserFields()
    {
        SysTableColumnPreferenceMapper mapper = mock(SysTableColumnPreferenceMapper.class);
        SysTableColumnOverride systemDefault = override("userName", 120, "1", "left", 0);
        SysTableColumnOverride userPreference = override("userName", 180, null, null, null);
        SysTableColumnOverride personalOnly = override("nickName", null, "0", null, 1);
        when(mapper.selectDefaultOverrides("system-user")).thenReturn(List.of(systemDefault));
        when(mapper.selectUserOverrides(7L, "system-user"))
                .thenReturn(List.of(userPreference, personalOnly));
        SysTableColumnPreferenceServiceImpl service = new SysTableColumnPreferenceServiceImpl(mapper);

        SysTableColumnPreferenceLayersVo result = service.selectPreferenceLayers("system-user", 7L);

        assertEquals(1, result.getSystemDefaults().size());
        assertEquals(120, result.getSystemDefaults().get(0).getColumnWidth());
        assertEquals(2, result.getUserPreferences().size());
        assertEquals(null, result.getUserPreferences().get(0).getColumnVisible());
        assertEquals(2, result.getEffectivePreferences().size());
        SysTableColumnPreferenceVo effectiveUserName = result.getEffectivePreferences().get(0);
        assertEquals(180, effectiveUserName.getColumnWidth());
        assertEquals("1", effectiveUserName.getColumnVisible());
        assertEquals("left", effectiveUserName.getColumnPosition());
        assertEquals(0, effectiveUserName.getColumnOrder());
        assertEquals("nickName", result.getEffectivePreferences().get(1).getColumnKey());
        assertEquals("0", result.getEffectivePreferences().get(1).getColumnVisible());
    }

    @Test
    void widthSaveOnlyWritesWidthAndCurrentUserScope()
    {
        SysTableColumnPreferenceMapper mapper = mock(SysTableColumnPreferenceMapper.class);
        when(mapper.upsertUserWidths(anyList())).thenReturn(1);
        SysTableColumnPreferenceServiceImpl service = new SysTableColumnPreferenceServiceImpl(mapper);

        service.savePreference("system-user", 7L, "tester", widthRequest("userName", 188));

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<SysTableColumnOverride>> captor = ArgumentCaptor.forClass(List.class);
        verify(mapper).upsertUserWidths(captor.capture());
        SysTableColumnOverride saved = captor.getValue().get(0);
        assertEquals(7L, saved.getUserId());
        assertEquals("system-user", saved.getTableName());
        assertEquals("userName", saved.getColumnKey());
        assertEquals(188, saved.getColumnWidth());
        assertEquals(null, saved.getColumnVisible());
        assertEquals(null, saved.getColumnPosition());
        assertEquals(null, saved.getColumnOrder());
        assertEquals("tester", saved.getCreateBy());
        assertEquals("tester", saved.getUpdateBy());
    }

    @Test
    void rejectsWidthOutsideSupportedRange()
    {
        SysTableColumnPreferenceServiceImpl service = serviceWithMockMapper();

        ServiceException error = assertThrows(ServiceException.class,
                () -> service.savePreference("system-user", 7L, "tester",
                        widthRequest("userName", 79)));

        assertEquals("列宽必须在80到2000之间", error.getMessage());
    }

    @Test
    void supervisionAgreementSerialAllowsNarrowWidthOnlyWithinItsOwnTable()
    {
        SysTableColumnPreferenceMapper mapper = mock(SysTableColumnPreferenceMapper.class);
        SysTableColumnPreferenceServiceImpl service = new SysTableColumnPreferenceServiceImpl(mapper);

        service.savePreference("basic-supervision-agreement", 7L, "tester",
                widthRequest("tableLineNo", 56));
        verify(mapper).upsertUserWidths(anyList());

        ServiceException tooNarrow = assertThrows(ServiceException.class,
                () -> service.savePreference("basic-supervision-agreement", 7L, "tester",
                        widthRequest("tableLineNo", 55)));
        assertEquals("列宽必须在56到2000之间", tooNarrow.getMessage());
        ServiceException otherColumn = assertThrows(ServiceException.class,
                () -> service.savePreference("basic-supervision-agreement", 7L, "tester",
                        widthRequest("factoryJobNoCapacity", 56)));
        assertEquals("列宽必须在80到2000之间", otherColumn.getMessage());
    }

    @Test
    void rejectsDuplicateColumnKeys()
    {
        SysTableColumnPreferenceServiceImpl service = serviceWithMockMapper();
        SysTableColumnPreferenceRequest request = new SysTableColumnPreferenceRequest();
        request.setMode("WIDTH");
        request.setColumns(List.of(widthItem("userName", 120), widthItem("userName", 180)));

        ServiceException error = assertThrows(ServiceException.class,
                () -> service.savePreference("system-user", 7L, "tester", request));

        assertEquals("同一请求中的列标识不能重复", error.getMessage());
    }

    @Test
    void rejectsMoreThanTwoHundredColumns()
    {
        SysTableColumnPreferenceServiceImpl service = serviceWithMockMapper();
        SysTableColumnPreferenceRequest request = new SysTableColumnPreferenceRequest();
        request.setMode("WIDTH");
        List<SysTableColumnPreferenceItem> columns = new ArrayList<>();
        for (int index = 0; index < 201; index++)
        {
            columns.add(widthItem("column-" + index, 120));
        }
        request.setColumns(columns);

        ServiceException error = assertThrows(ServiceException.class,
                () -> service.savePreference("system-user", 7L, "tester", request));

        assertEquals("单次最多保存200列", error.getMessage());
    }

    @Test
    void rejectsUnsupportedSaveMode()
    {
        SysTableColumnPreferenceServiceImpl service = serviceWithMockMapper();
        SysTableColumnPreferenceRequest request = widthRequest("userName", 120);
        request.setMode("OTHER");

        ServiceException error = assertThrows(ServiceException.class,
                () -> service.savePreference("system-user", 7L, "tester", request));

        assertEquals("保存模式只能使用WIDTH或SETTINGS", error.getMessage());
    }

    @Test
    void settingsSaveReplacesSettingsWithoutWritingColumnWidth()
    {
        SysTableColumnPreferenceMapper mapper = mock(SysTableColumnPreferenceMapper.class);
        SysTableColumnPreferenceServiceImpl service = new SysTableColumnPreferenceServiceImpl(mapper);
        SysTableColumnPreferenceRequest request = settingsRequest(
                settingItem("userName", "1", "left", 0),
                settingItem("nickName", "0", "none", 1));

        service.savePreference("system-user", 7L, "tester", request);

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<SysTableColumnOverride>> captor = ArgumentCaptor.forClass(List.class);
        InOrder ordered = inOrder(mapper);
        ordered.verify(mapper).clearUserSettings(7L, "system-user", "tester");
        ordered.verify(mapper).upsertUserSettings(captor.capture());
        ordered.verify(mapper).deleteEmptyUserOverrides(7L, "system-user");
        assertEquals(2, captor.getValue().size());
        SysTableColumnOverride saved = captor.getValue().get(0);
        assertEquals(null, saved.getColumnWidth());
        assertEquals("1", saved.getColumnVisible());
        assertEquals("left", saved.getColumnPosition());
        assertEquals(0, saved.getColumnOrder());
    }

    @Test
    void emptySettingsClearsSettingsButDoesNotDeleteWidths()
    {
        SysTableColumnPreferenceMapper mapper = mock(SysTableColumnPreferenceMapper.class);
        SysTableColumnPreferenceServiceImpl service = new SysTableColumnPreferenceServiceImpl(mapper);
        SysTableColumnPreferenceRequest request = new SysTableColumnPreferenceRequest();
        request.setMode("SETTINGS");
        request.setColumns(List.of());

        service.savePreference("system-user", 7L, "tester", request);

        InOrder ordered = inOrder(mapper);
        ordered.verify(mapper).clearUserSettings(7L, "system-user", "tester");
        ordered.verify(mapper).deleteEmptyUserOverrides(7L, "system-user");
        verify(mapper, never()).upsertUserSettings(anyList());
    }

    @Test
    void settingsAllowSingleHiddenSparseDifference()
    {
        SysTableColumnPreferenceMapper mapper = mock(SysTableColumnPreferenceMapper.class);
        SysTableColumnPreferenceServiceImpl service = new SysTableColumnPreferenceServiceImpl(mapper);

        service.savePreference("system-user", 7L, "tester",
                settingsRequest(settingItem("userName", "0", null, null)));

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<SysTableColumnOverride>> captor = ArgumentCaptor.forClass(List.class);
        verify(mapper).upsertUserSettings(captor.capture());
        SysTableColumnOverride saved = captor.getValue().get(0);
        assertEquals("0", saved.getColumnVisible());
        assertEquals(null, saved.getColumnPosition());
        assertEquals(null, saved.getColumnOrder());
        assertEquals(null, saved.getColumnWidth());
    }

    @Test
    void settingsRejectInvalidVisiblePositionAndOrder()
    {
        SysTableColumnPreferenceServiceImpl service = serviceWithMockMapper();

        ServiceException visibleError = assertThrows(ServiceException.class,
                () -> service.savePreference("system-user", 7L, "tester",
                        settingsRequest(settingItem("userName", "2", "none", 0))));
        ServiceException positionError = assertThrows(ServiceException.class,
                () -> service.savePreference("system-user", 7L, "tester",
                        settingsRequest(settingItem("userName", "1", "center", 0))));
        ServiceException orderError = assertThrows(ServiceException.class,
                () -> service.savePreference("system-user", 7L, "tester",
                        settingsRequest(settingItem("userName", "1", "none", -1))));

        assertEquals("列显隐只能使用1、0或空值", visibleError.getMessage());
        assertEquals("列固定位置只能使用left、none、right或空值", positionError.getMessage());
        assertEquals("列顺序必须为非负整数", orderError.getMessage());
    }

    @Test
    void resetDeletesOnlyCurrentUserCurrentTablePreferences()
    {
        SysTableColumnPreferenceMapper mapper = mock(SysTableColumnPreferenceMapper.class);
        when(mapper.deleteUserOverrides(7L, "system-user")).thenReturn(2);
        SysTableColumnPreferenceServiceImpl service = new SysTableColumnPreferenceServiceImpl(mapper);

        int deleted = service.resetPreference("system-user", 7L);

        assertEquals(2, deleted);
        verify(mapper).deleteUserOverrides(7L, "system-user");
    }

    @Test
    void registeredScopeIsRequiredBeforeAnyReadWriteOrResetMapperCall()
    {
        SysTableColumnPreferenceMapper mapper = mock(SysTableColumnPreferenceMapper.class);
        SysTableColumnPreferenceServiceImpl service = new SysTableColumnPreferenceServiceImpl(mapper);
        SysTableColumnDefaultRequest defaults = new SysTableColumnDefaultRequest();
        defaults.setColumns(List.of(defaultItem("userName", "1", "none", 0)));

        assertThrows(ServiceException.class,
                () -> service.replaceDefaults("unknown-table", "admin", defaults));
        assertThrows(ServiceException.class,
                () -> service.savePreference("unknown-table", 7L, "tester",
                        widthRequest("userName", 180)));
        assertThrows(ServiceException.class,
                () -> service.selectPreferenceLayers("unknown-table", 7L));
        assertThrows(ServiceException.class,
                () -> service.resetDefaults("unknown-table"));
        assertThrows(ServiceException.class,
                () -> service.resetPreference("unknown-table", 7L));

        verifyNoInteractions(mapper);
    }

    @Test
    void unregisteredColumnIsRejectedBeforeDefaultOrPersonalMapperMutation()
    {
        SysTableColumnPreferenceMapper mapper = mock(SysTableColumnPreferenceMapper.class);
        SysTableColumnPreferenceServiceImpl service = new SysTableColumnPreferenceServiceImpl(mapper);
        SysTableColumnDefaultRequest defaults = new SysTableColumnDefaultRequest();
        defaults.setColumns(List.of(defaultItem("unknownColumn", "1", "none", 0)));

        ServiceException defaultError = assertThrows(ServiceException.class,
                () -> service.replaceDefaults("system-user", "admin", defaults));
        ServiceException preferenceError = assertThrows(ServiceException.class,
                () -> service.savePreference("system-user", 7L, "tester",
                        widthRequest("unknownColumn", 180)));

        assertEquals("列未在表格代码注册中心登记：system-user.unknownColumn",
                defaultError.getMessage());
        assertEquals(defaultError.getMessage(), preferenceError.getMessage());
        verifyNoInteractions(mapper);
    }

    @Test
    void preferenceReadIgnoresRetiredColumnsWithoutDeletingHistory()
    {
        SysTableColumnPreferenceMapper mapper = mock(SysTableColumnPreferenceMapper.class);
        SysTableColumnOverride validDefault = override("userName", 120, "1", "left", 0);
        SysTableColumnOverride retiredDefault = override("retiredColumn", 200, "0", null, 1);
        SysTableColumnOverride wrongTableDefault = override("userName", 160, "0", null, 2);
        wrongTableDefault.setTableName("system-role");
        SysTableColumnOverride retiredPersonal = override("retiredColumn", 220, null, null, null);
        when(mapper.selectDefaultOverrides("system-user"))
                .thenReturn(List.of(validDefault, retiredDefault, wrongTableDefault));
        when(mapper.selectUserOverrides(7L, "system-user"))
                .thenReturn(List.of(retiredPersonal));
        SysTableColumnPreferenceServiceImpl service = new SysTableColumnPreferenceServiceImpl(mapper);

        SysTableColumnPreferenceLayersVo result = service.selectPreferenceLayers("system-user", 7L);

        assertEquals(List.of("userName"), result.getSystemDefaults().stream()
                .map(SysTableColumnPreferenceVo::getColumnKey).toList());
        assertEquals(List.of(), result.getUserPreferences());
        assertEquals(List.of("userName"), result.getEffectivePreferences().stream()
                .map(SysTableColumnPreferenceVo::getColumnKey).toList());
        verify(mapper, never()).deleteDefaultOverrides("system-user");
        verify(mapper, never()).deleteUserOverrides(7L, "system-user");
    }

    @Test
    void defaultSummaryReadIgnoresUnregisteredTablesAndRetiredColumns()
    {
        SysTableColumnPreferenceMapper mapper = mock(SysTableColumnPreferenceMapper.class);
        SysTableColumnOverride valid = override("userName", 120, "1", "left", 0);
        SysTableColumnOverride retired = override("retiredColumn", 200, "0", null, 1);
        SysTableColumnOverride unknownTable = override("userName", 180, "1", null, 0);
        unknownTable.setTableName("unknown-table");
        when(mapper.selectAllDefaultOverrides())
                .thenReturn(List.of(valid, retired, unknownTable));
        SysTableColumnPreferenceServiceImpl service = new SysTableColumnPreferenceServiceImpl(mapper);

        List<com.liangyu.system.domain.vo.SysTableColumnDefaultSummaryVo> result =
                service.selectDefaultSummaries();

        assertEquals(1, result.size());
        assertEquals("system-user", result.get(0).getTableName());
        assertEquals(List.of("userName"), result.get(0).getColumns().stream()
                .map(SysTableColumnDefaultVo::getColumnKey).toList());
    }
    @Test
    void administratorDefaultReplacementRejectsWidthOutsideSupportedRangeBeforeWriting()
    {
        for (Integer width : List.of(79, 2001))
        {
            SysTableColumnPreferenceMapper mapper = mock(SysTableColumnPreferenceMapper.class);
            SysTableColumnPreferenceServiceImpl service = new SysTableColumnPreferenceServiceImpl(mapper);
            SysTableColumnDefaultItem item = defaultItem("userName", "1", "none", 0);
            item.setColumnWidth(width);
            SysTableColumnDefaultRequest request = new SysTableColumnDefaultRequest();
            request.setColumns(List.of(item));

            ServiceException error = assertThrows(ServiceException.class,
                    () -> service.replaceDefaults("system-user", "admin", request));

            assertEquals("列宽必须在80到2000之间", error.getMessage());
            verifyNoInteractions(mapper);
        }
    }

    @Test
    void administratorDefaultReplacementRejectsInvalidUserCustomizableBeforeWriting()
    {
        SysTableColumnPreferenceMapper mapper = mock(SysTableColumnPreferenceMapper.class);
        SysTableColumnPreferenceServiceImpl service = new SysTableColumnPreferenceServiceImpl(mapper);
        SysTableColumnDefaultItem item = defaultItem("userName", "1", "none", 0);
        item.setUserCustomizable("2");
        SysTableColumnDefaultRequest request = new SysTableColumnDefaultRequest();
        request.setColumns(List.of(item));

        ServiceException error = assertThrows(ServiceException.class,
                () -> service.replaceDefaults("system-user", "admin", request));

        assertEquals("是否允许用户自定义只能使用1、0或空值", error.getMessage());
        verifyNoInteractions(mapper);
    }

    @Test
    void administratorDefaultReplacementValidatesWholeBatchBeforeDeletingExistingDefaults()
    {
        SysTableColumnPreferenceMapper mapper = mock(SysTableColumnPreferenceMapper.class);
        SysTableColumnPreferenceServiceImpl service = new SysTableColumnPreferenceServiceImpl(mapper);
        SysTableColumnDefaultItem valid = defaultItem("userName", "1", "none", 0);
        valid.setColumnWidth(160);
        SysTableColumnDefaultItem invalid = defaultItem("nickName", "1", "none", 1);
        invalid.setColumnWidth(79);
        SysTableColumnDefaultRequest request = new SysTableColumnDefaultRequest();
        request.setColumns(List.of(valid, invalid));

        assertThrows(ServiceException.class,
                () -> service.replaceDefaults("system-user", "admin", request));

        verifyNoInteractions(mapper);
    }

    @Test
    void userSummaryOnlyIncludesRegisteredTablesWithExplicitPreferences()
    {
        SysTableColumnPreferenceMapper mapper = mock(SysTableColumnPreferenceMapper.class);
        SysTableColumnOverride valid = override("userName", 160, null, null, null);
        valid.setUpdateTime(new Date(2000L));
        SysTableColumnOverride retired = override("retiredColumn", 180, null, null, null);
        SysTableColumnOverride unknownTable = override("userName", 180, null, null, null);
        unknownTable.setTableName("unknown-table");
        when(mapper.selectAllUserOverrides(7L))
                .thenReturn(List.of(valid, retired, unknownTable));
        when(mapper.selectAllDefaultOverrides()).thenReturn(List.of());
        SysTableColumnPreferenceServiceImpl service = new SysTableColumnPreferenceServiceImpl(mapper);

        List<SysTableColumnUserSummaryVo> result = service.selectUserPreferenceSummaries(7L);

        assertEquals(1, result.size());
        assertEquals("system-user", result.get(0).getTableName());
        assertEquals("用户管理", result.get(0).getMenuName());
        assertEquals(1, result.get(0).getPreferenceCount());
        assertEquals("PENDING", result.get(0).getStatus());
    }

    @Test
    void applyingAllCurrentUserPreferencesPublishesEveryMenuAfterValidation()
    {
        SysTableColumnPreferenceMapper mapper = mock(SysTableColumnPreferenceMapper.class);
        SysTableColumnOverride userPreference = overrideForTable(
                "system-user", "userName", 180, null, null, null);
        SysTableColumnOverride rolePreference = overrideForTable(
                "system-role", "roleName", 190, null, null, null);
        when(mapper.selectAllUserOverrides(7L))
                .thenReturn(List.of(userPreference, rolePreference));
        when(mapper.selectDefaultOverrides("system-user")).thenReturn(List.of());
        when(mapper.selectDefaultOverrides("system-role")).thenReturn(List.of());
        SysTableColumnPreferenceServiceImpl service = new SysTableColumnPreferenceServiceImpl(mapper);

        SysTableColumnApplyAllDefaultResultVo result =
                service.applyAllCurrentUserPreferencesAsDefault(7L, "tester");

        assertEquals(2, result.getAffectedMenuCount());
        assertEquals(2, result.getAffectedColumnCount());
        InOrder order = inOrder(mapper);
        order.verify(mapper).selectAllUserOverrides(7L);
        order.verify(mapper).selectDefaultOverrides("system-user");
        order.verify(mapper).selectDefaultOverrides("system-role");
        order.verify(mapper).deleteDefaultOverrides("system-user");
        order.verify(mapper).upsertDefaultOverrides(anyList());
        order.verify(mapper).deleteDefaultOverrides("system-role");
        order.verify(mapper).upsertDefaultOverrides(anyList());
        verify(mapper, never()).deleteUserOverrides(7L, "system-user");
        verify(mapper, never()).deleteUserOverrides(7L, "system-role");
    }

    @Test
    void applyingAllCurrentUserPreferencesRejectsAnyInvalidMenuBeforeWriting()
    {
        SysTableColumnPreferenceMapper mapper = mock(SysTableColumnPreferenceMapper.class);
        SysTableColumnOverride valid = overrideForTable(
                "system-user", "userName", 180, null, null, null);
        SysTableColumnOverride invalid = overrideForTable(
                "retired-table", "retiredColumn", 180, null, null, null);
        when(mapper.selectAllUserOverrides(7L)).thenReturn(List.of(valid, invalid));
        SysTableColumnPreferenceServiceImpl service = new SysTableColumnPreferenceServiceImpl(mapper);

        ServiceException error = assertThrows(ServiceException.class, () ->
                service.applyAllCurrentUserPreferencesAsDefault(7L, "tester"));

        assertEquals("表格未在代码注册中心登记：retired-table", error.getMessage());
        verify(mapper, never()).selectDefaultOverrides("system-user");
        verify(mapper, never()).deleteDefaultOverrides("system-user");
        verify(mapper, never()).upsertDefaultOverrides(anyList());
    }

    @Test
    void applyingAllCurrentUserPreferencesIncludesMenuNameForValidationFailure()
    {
        SysTableColumnPreferenceMapper mapper = mock(SysTableColumnPreferenceMapper.class);
        SysTableColumnOverride invalid = overrideForTable(
                "system-role", "roleName", 79, null, null, null);
        when(mapper.selectAllUserOverrides(7L)).thenReturn(List.of(invalid));
        SysTableColumnPreferenceServiceImpl service = new SysTableColumnPreferenceServiceImpl(mapper);

        ServiceException error = assertThrows(ServiceException.class, () ->
                service.applyAllCurrentUserPreferencesAsDefault(7L, "tester"));

        assertEquals("“角色管理”应用失败：列宽必须在80到2000之间", error.getMessage());
        verify(mapper, never()).deleteDefaultOverrides(org.mockito.ArgumentMatchers.anyString());
        verify(mapper, never()).upsertDefaultOverrides(anyList());
    }

    @Test
    void applyingAllCurrentUserPreferencesRejectsEmptyScopeWithoutWriting()
    {
        SysTableColumnPreferenceMapper mapper = mock(SysTableColumnPreferenceMapper.class);
        when(mapper.selectAllUserOverrides(7L)).thenReturn(List.of());
        SysTableColumnPreferenceServiceImpl service = new SysTableColumnPreferenceServiceImpl(mapper);

        ServiceException error = assertThrows(ServiceException.class, () ->
                service.applyAllCurrentUserPreferencesAsDefault(7L, "tester"));

        assertEquals("当前用户没有可应用的个人列设置", error.getMessage());
        verify(mapper, never()).deleteDefaultOverrides(org.mockito.ArgumentMatchers.anyString());
        verify(mapper, never()).upsertDefaultOverrides(anyList());
    }

    @Test
    void applyingCurrentUserPreferencePreservesSystemOnlyMetadataAndPersonalLayer()
    {
        SysTableColumnPreferenceMapper mapper = mock(SysTableColumnPreferenceMapper.class);
        SysTableColumnOverride system = override("userName", 120, "1", "none", 0);
        system.setDisplayName("系统用户名称");
        system.setUserCustomizable("0");
        SysTableColumnOverride userName = override("userName", 180, null, null, null);
        SysTableColumnOverride nickName = override("nickName", null, "0", "right", 1);
        SysTableColumnOverride saved = override("userName", 180, "1", "none", 0);
        saved.setUpdateTime(new Date(3000L));
        when(mapper.selectUserOverrides(7L, "system-user"))
                .thenReturn(List.of(userName, nickName));
        when(mapper.selectDefaultOverrides("system-user"))
                .thenReturn(List.of(system), List.of(saved));
        SysTableColumnPreferenceServiceImpl service = new SysTableColumnPreferenceServiceImpl(mapper);

        SysTableColumnApplyDefaultResultVo result =
                service.applyCurrentUserPreferenceAsDefault("system-user", 7L, "tester");

        assertEquals(2, result.getAffectedColumnCount());
        assertEquals(new Date(3000L), result.getDefaultUpdateTime());
        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<SysTableColumnOverride>> captor = ArgumentCaptor.forClass(List.class);
        verify(mapper).upsertDefaultOverrides(captor.capture());
        SysTableColumnOverride publishedUserName = captor.getValue().stream()
                .filter(value -> "userName".equals(value.getColumnKey()))
                .findFirst().orElseThrow();
        assertEquals(180, publishedUserName.getColumnWidth());
        assertEquals("系统用户名称", publishedUserName.getDisplayName());
        assertEquals("0", publishedUserName.getUserCustomizable());
        verify(mapper, never()).deleteUserOverrides(7L, "system-user");
    }

    @Test
    void applyingCurrentUserPreferenceRejectsUnknownPersonalColumnBeforeWriting()
    {
        SysTableColumnPreferenceMapper mapper = mock(SysTableColumnPreferenceMapper.class);
        when(mapper.selectUserOverrides(7L, "system-user"))
                .thenReturn(List.of(override("retiredColumn", 180, null, null, null)));
        SysTableColumnPreferenceServiceImpl service = new SysTableColumnPreferenceServiceImpl(mapper);

        ServiceException error = assertThrows(ServiceException.class, () ->
                service.applyCurrentUserPreferenceAsDefault("system-user", 7L, "tester"));

        assertEquals("个人列设置包含未注册字段：retiredColumn", error.getMessage());
        verify(mapper, never()).deleteDefaultOverrides("system-user");
    }

    @Test
    void applyingCurrentUserPreferenceRejectsHidingAllRegisteredBusinessColumns()
    {
        SysTableColumnPreferenceMapper mapper = mock(SysTableColumnPreferenceMapper.class);
        List<SysTableColumnOverride> preferences = TableConfigurationRegistry
                .requireDefinition("system-user").listColumnKeys().stream()
                .map(columnKey -> override(columnKey, null, "0", null, null))
                .toList();
        when(mapper.selectUserOverrides(7L, "system-user")).thenReturn(preferences);
        when(mapper.selectDefaultOverrides("system-user")).thenReturn(List.of());
        SysTableColumnPreferenceServiceImpl service = new SysTableColumnPreferenceServiceImpl(mapper);

        ServiceException error = assertThrows(ServiceException.class, () ->
                service.applyCurrentUserPreferenceAsDefault("system-user", 7L, "tester"));

        assertEquals("至少保留一个可见业务列", error.getMessage());
        verify(mapper, never()).deleteDefaultOverrides("system-user");
    }

    /**
     * 构造只依赖模拟 Mapper 的服务。
     */
    private SysTableColumnPreferenceServiceImpl serviceWithMockMapper()
    {
        return new SysTableColumnPreferenceServiceImpl(mock(SysTableColumnPreferenceMapper.class));
    }

    /**
     * 构造单列 WIDTH 保存请求。
     */
    private SysTableColumnPreferenceRequest widthRequest(String columnKey, Integer width)
    {
        SysTableColumnPreferenceRequest request = new SysTableColumnPreferenceRequest();
        request.setMode("WIDTH");
        request.setColumns(List.of(widthItem(columnKey, width)));
        return request;
    }

    /** 构造 SETTINGS 保存请求。 */
    private SysTableColumnPreferenceRequest settingsRequest(SysTableColumnPreferenceItem... items)
    {
        SysTableColumnPreferenceRequest request = new SysTableColumnPreferenceRequest();
        request.setMode("SETTINGS");
        request.setColumns(List.of(items));
        return request;
    }

    /** 构造管理员系统默认列项。 */
    private SysTableColumnDefaultItem defaultItem(String columnKey, String visible,
            String position, Integer order)
    {
        SysTableColumnDefaultItem item = new SysTableColumnDefaultItem();
        item.setColumnKey(columnKey);
        item.setColumnVisible(visible);
        item.setColumnPosition(position);
        item.setColumnOrder(order);
        return item;
    }

    /** 构造 SETTINGS 列项。 */
    private SysTableColumnPreferenceItem settingItem(String columnKey, String visible,
            String position, Integer order)
    {
        SysTableColumnPreferenceItem item = new SysTableColumnPreferenceItem();
        item.setColumnKey(columnKey);
        item.setColumnVisible(visible);
        item.setColumnPosition(position);
        item.setColumnOrder(order);
        return item;
    }

    /**
     * 构造列宽保存项。
     */
    private SysTableColumnPreferenceItem widthItem(String columnKey, Integer width)
    {
        SysTableColumnPreferenceItem item = new SysTableColumnPreferenceItem();
        item.setColumnKey(columnKey);
        item.setColumnWidth(width);
        return item;
    }

    /** 构造指定表格的单层稀疏覆盖。 */
    private SysTableColumnOverride overrideForTable(String tableName, String columnKey,
            Integer width, String visible, String position, Integer order)
    {
        SysTableColumnOverride override = new SysTableColumnOverride();
        override.setTableName(tableName);
        override.setColumnKey(columnKey);
        override.setColumnWidth(width);
        override.setColumnVisible(visible);
        override.setColumnPosition(position);
        override.setColumnOrder(order);
        return override;
    }

    /**
     * 构造单层稀疏覆盖，未提供的字段保持为空以验证逐字段继承。
     */
    private SysTableColumnOverride override(String columnKey, Integer width, String visible,
            String position, Integer order)
    {
        SysTableColumnOverride override = overrideForTable(
                "system-user", columnKey, width, visible, position, order);
        return override;
    }
}
