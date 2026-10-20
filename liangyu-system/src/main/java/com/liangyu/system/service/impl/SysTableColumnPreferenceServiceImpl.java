package com.liangyu.system.service.impl;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.common.utils.StringUtils;
import com.liangyu.system.domain.SysTableColumnOverride;
import com.liangyu.system.domain.dto.SysTableColumnDefaultItem;
import com.liangyu.system.domain.dto.SysTableColumnDefaultRequest;
import com.liangyu.system.domain.dto.SysTableColumnPreferenceRequest;
import com.liangyu.system.domain.dto.SysTableColumnPreferenceItem;
import com.liangyu.system.domain.vo.SysTableColumnApplyAllDefaultResultVo;
import com.liangyu.system.domain.vo.SysTableColumnApplyDefaultResultVo;
import com.liangyu.system.domain.vo.SysTableColumnDefaultSummaryVo;
import com.liangyu.system.domain.vo.SysTableColumnDefaultVo;
import com.liangyu.system.domain.vo.SysTableColumnPreferenceLayersVo;
import com.liangyu.system.domain.vo.SysTableColumnPreferenceVo;
import com.liangyu.system.domain.vo.SysTableColumnUserSummaryVo;
import com.liangyu.system.mapper.SysTableColumnPreferenceMapper;
import com.liangyu.system.registry.TableConfigurationRegistry;
import com.liangyu.system.service.ISysTableColumnPreferenceService;

/**
 * 表格列偏好应用服务实现。
 *
 * 功能职责：按照“系统默认后、个人偏好先”的优先级逐字段合并并保存稀疏覆盖。
 * 输入：系统默认记录、当前用户个人记录，以及 WIDTH 或 SETTINGS 保存请求。
 * 输出：当前用户有效覆盖，或严格限制在当前用户作用域的写入与重置。
 * 约束：本服务不接收客户端用户 ID，不处理代码静态列渲染或权限约束。
 */
@Service
public class SysTableColumnPreferenceServiceImpl implements ISysTableColumnPreferenceService
{
    private static final String WIDTH_MODE = "WIDTH";

    private static final String SETTINGS_MODE = "SETTINGS";

    /** 表格级保留键可承载默认或个人滚动，但不能进入真实业务列集合。 */
    public static final String TABLE_PREFERENCE_KEY = "__table_preference__";

    private static final int MAX_NAME_LENGTH = 128;

    private static final int MAX_BATCH_SIZE = 200;

    private static final int MAX_COLUMN_WIDTH = 2000;

    private final SysTableColumnPreferenceMapper preferenceMapper;

    /** 创建表格列偏好服务。 */
    public SysTableColumnPreferenceServiceImpl(SysTableColumnPreferenceMapper preferenceMapper)
    {
        this.preferenceMapper = preferenceMapper;
    }

    /** 查询全部已配置表格的系统默认摘要。 */
    @Override
    public List<SysTableColumnDefaultSummaryVo> selectDefaultSummaries()
    {
        Map<String, SysTableColumnDefaultSummaryVo> summaries = new LinkedHashMap<>();
        for (SysTableColumnOverride item : safeList(preferenceMapper.selectAllDefaultOverrides()))
        {
            if (!isRegisteredOverride(item) && !isScrollOverride(item))
            {
                continue;
            }
            SysTableColumnDefaultSummaryVo summary = summaries.computeIfAbsent(item.getTableName(), key ->
            {
                SysTableColumnDefaultSummaryVo value = new SysTableColumnDefaultSummaryVo();
                value.setTableName(key);
                value.setColumns(new ArrayList<>());
                return value;
            });
            if (isScrollOverride(item))
            {
                summary.setScrollMode(item.getScrollMode());
            }
            else
            {
                summary.getColumns().add(toDefaultVo(item));
            }
            if (summary.getUpdateTime() == null || item.getUpdateTime() != null
                    && item.getUpdateTime().after(summary.getUpdateTime()))
            {
                summary.setUpdateBy(StringUtils.isNotBlank(item.getUpdateBy())
                        ? item.getUpdateBy() : item.getCreateBy());
                summary.setUpdateTime(item.getUpdateTime() == null
                        ? item.getCreateTime() : item.getUpdateTime());
            }
        }
        return new ArrayList<>(summaries.values());
    }

    /** 查询指定表格的系统默认原始稀疏覆盖。 */
    @Override
    public List<SysTableColumnDefaultVo> selectDefaultOverrides(String tableName)
    {
        String normalizedTableName = validateTableName(tableName);
        return toDefaultVoList(filterRegisteredOverrides(normalizedTableName,
                safeList(preferenceMapper.selectDefaultOverrides(normalizedTableName))));
    }
    /** 事务性替换指定表格的系统默认稀疏差异。 */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void replaceDefaults(String tableName, String username,
            SysTableColumnDefaultRequest request)
    {
        String normalizedTableName = validateTableName(tableName);
        if (request == null || request.getColumns() == null)
        {
            throw new ServiceException("列默认设置不能为空");
        }
        if (request.getColumns().size() > MAX_BATCH_SIZE)
        {
            throw new ServiceException("单次最多保存200列");
        }
        List<SysTableColumnOverride> overrides = new ArrayList<>();
        Set<String> columnKeys = new HashSet<>();
        Map<String, String> visibilityOverrides = new LinkedHashMap<>();
        for (SysTableColumnDefaultItem item : request.getColumns())
        {
            String columnKey = validateColumnKey(normalizedTableName, item);
            validateDuplicateColumnKey(columnKeys, columnKey);
            visibilityOverrides.put(columnKey, item.getColumnVisible());
            if (item.getColumnWidth() != null)
            {
                validateWidth(normalizedTableName, columnKey, item.getColumnWidth());
            }
            validateDefaultSettings(item);
            String displayName = normalizeDisplayName(item.getDisplayName());
            if (displayName == null && item.getColumnWidth() == null
                    && item.getColumnVisible() == null && item.getColumnPosition() == null
                    && item.getColumnOrder() == null && item.getUserCustomizable() == null)
            {
                continue;
            }
            SysTableColumnOverride override = createOverride(normalizedTableName, null, username,
                    columnKey);
            override.setDisplayName(displayName);
            override.setColumnWidth(item.getColumnWidth());
            override.setColumnVisible(item.getColumnVisible());
            override.setColumnPosition(item.getColumnPosition());
            override.setColumnOrder(item.getColumnOrder());
            override.setUserCustomizable(item.getUserCustomizable());
            overrides.add(override);
        }
        validateAtLeastOneVisibleColumn(normalizedTableName, visibilityOverrides);
        validateScrollMode(request.getScrollMode());
        if (request.getScrollMode() != null)
        {
            SysTableColumnOverride scroll = createOverride(
                    normalizedTableName, null, username, TABLE_PREFERENCE_KEY);
            scroll.setScrollMode(request.getScrollMode());
            overrides.add(scroll);
        }
        // 旧客户端只提交列配置时不能误删已有菜单滚动默认。
        preferenceMapper.deleteDefaultColumnOverrides(normalizedTableName);
        if (!overrides.isEmpty())
        {
            preferenceMapper.upsertDefaultOverrides(overrides);
        }
    }

    /** 物理删除系统默认覆盖，不影响任何用户个人偏好。 */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public int resetDefaults(String tableName)
    {
        return preferenceMapper.deleteDefaultOverrides(validateTableName(tableName));
    }

    /** 查询并逐字段合并系统默认与当前用户个人覆盖。 */
    @Override
    public List<SysTableColumnPreferenceVo> selectEffectivePreference(String tableName, Long userId)
    {
        return selectPreferenceLayers(tableName, userId).getEffectivePreferences();
    }

    /** 单次读取并返回系统默认、当前用户和最终有效三层安全覆盖。 */
    @Override
    public SysTableColumnPreferenceLayersVo selectPreferenceLayers(String tableName, Long userId)
    {
        String normalizedTableName = validateScope(tableName, userId);
        List<SysTableColumnOverride> rawSystemOverrides = safeList(
                preferenceMapper.selectDefaultOverrides(normalizedTableName));
        List<SysTableColumnOverride> systemOverrides = filterRegisteredOverrides(
                normalizedTableName, rawSystemOverrides);
        List<SysTableColumnOverride> rawUserOverrides = safeList(
                preferenceMapper.selectUserOverrides(userId, normalizedTableName));
        List<SysTableColumnOverride> userOverrides = filterRegisteredOverrides(normalizedTableName,
                rawUserOverrides);
        List<SysTableColumnPreferenceVo> systemDefaults = toVoList(systemOverrides);
        List<SysTableColumnPreferenceVo> userPreferences = toVoList(userOverrides);
        Map<String, SysTableColumnPreferenceVo> merged = new LinkedHashMap<>();
        for (SysTableColumnPreferenceVo systemDefault : systemDefaults)
        {
            merged.put(systemDefault.getColumnKey(), copyVo(systemDefault));
        }
        for (SysTableColumnOverride userPreference : userOverrides)
        {
            merged.compute(userPreference.getColumnKey(), (columnKey, inherited) ->
                    merge(inherited, userPreference));
        }

        SysTableColumnPreferenceLayersVo result = new SysTableColumnPreferenceLayersVo();
        Integer systemScrollMode = findScrollMode(normalizedTableName, rawSystemOverrides);
        Integer userScrollMode = findScrollMode(normalizedTableName, rawUserOverrides);
        result.setSystemScrollMode(systemScrollMode);
        result.setUserScrollMode(userScrollMode);
        result.setScrollMode(userScrollMode != null ? userScrollMode
                : systemScrollMode != null ? systemScrollMode
                : TableConfigurationRegistry.getCodeDefaultScrollMode(normalizedTableName));
        result.setSystemDefaults(systemDefaults);
        result.setUserPreferences(userPreferences);
        result.setEffectivePreferences(new ArrayList<>(merged.values()));
        return result;
    }

    /** 查询当前用户存在明确个人覆盖的已注册表格摘要。 */
    @Override
    public List<SysTableColumnUserSummaryVo> selectUserPreferenceSummaries(Long userId)
    {
        if (userId == null)
        {
            throw new ServiceException("当前用户不能为空");
        }
        Map<String, List<SysTableColumnOverride>> defaultsByTable = groupRegisteredOverrides(
                safeList(preferenceMapper.selectAllDefaultOverrides()), false);
        Map<String, List<SysTableColumnOverride>> preferencesByTable = groupRegisteredOverrides(
                safeList(preferenceMapper.selectAllUserOverrides(userId)), true);
        List<SysTableColumnUserSummaryVo> result = new ArrayList<>();
        for (String tableName : TableConfigurationRegistry.getRegisteredTableNames())
        {
            List<SysTableColumnOverride> preferences = preferencesByTable.get(tableName);
            if (preferences == null || preferences.isEmpty())
            {
                continue;
            }
            List<SysTableColumnOverride> defaults = defaultsByTable.getOrDefault(
                    tableName, Collections.emptyList());
            Map<String, SysTableColumnOverride> effective = mergePublishableOverrides(
                    tableName, defaults, preferences, null);
            SysTableColumnUserSummaryVo summary = new SysTableColumnUserSummaryVo();
            summary.setMenuName(TableConfigurationRegistry.requireDefinition(tableName).menuName());
            summary.setTableName(tableName);
            summary.setPreferenceCount(preferences.size());
            summary.setPreferenceUpdateTime(latestUpdateTime(preferences));
            summary.setDefaultUpdateTime(latestUpdateTime(defaults));
            summary.setStatus(publishedSettingsEqual(defaults, effective)
                    ? "APPLIED" : "PENDING");
            result.add(summary);
        }
        return result;
    }

    /**
     * 将当前用户全部有效列表覆盖原子应用为系统默认。
     *
     * 输入：登录用户标识和审计用户名。
     * 输出：本次处理菜单数量和实际改变字段数量。
     * 约束：全部菜单完成预校验后才写入，任一异常由事务整批回滚。
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public SysTableColumnApplyAllDefaultResultVo applyAllCurrentUserPreferencesAsDefault(
            Long userId, String username)
    {
        if (userId == null)
        {
            throw new ServiceException("当前用户不能为空");
        }
        Map<String, List<SysTableColumnOverride>> rawPreferencesByTable =
                new LinkedHashMap<>();
        for (SysTableColumnOverride value : safeList(
                preferenceMapper.selectAllUserOverrides(userId)))
        {
            String tableName = TableConfigurationRegistry.requireTable(
                    value == null ? null : value.getTableName());
            rawPreferencesByTable.computeIfAbsent(tableName, key -> new ArrayList<>())
                    .add(value);
        }

        Map<String, List<SysTableColumnOverride>> mergedByTable = new LinkedHashMap<>();
        int affectedColumnCount = 0;
        int affectedScrollModeCount = 0;
        for (String tableName : TableConfigurationRegistry.getRegisteredTableNames())
        {
            List<SysTableColumnOverride> rawPreferences = rawPreferencesByTable.get(tableName);
            if (rawPreferences == null || rawPreferences.isEmpty())
            {
                continue;
            }
            try
            {
                List<SysTableColumnOverride> preferences = validatePublishablePreferences(
                        tableName, rawPreferences);
                if (preferences.isEmpty())
                {
                    continue;
                }
                List<SysTableColumnOverride> defaults = filterDefaultOverrides(tableName,
                        safeList(preferenceMapper.selectDefaultOverrides(tableName)));
                Map<String, SysTableColumnOverride> merged = mergePublishableOverrides(
                        tableName, defaults, preferences, username);
                Map<String, String> visibilityOverrides = new LinkedHashMap<>();
                merged.forEach((columnKey, value) ->
                        visibilityOverrides.put(columnKey, value.getColumnVisible()));
                validateAtLeastOneVisibleColumn(tableName, visibilityOverrides);
                affectedColumnCount += countChangedPublishedColumns(
                        defaults, merged, preferences);
                affectedScrollModeCount += countChangedScrollMode(tableName, defaults, merged);
                mergedByTable.put(tableName, new ArrayList<>(merged.values()));
            }
            catch (ServiceException error)
            {
                String menuName = TableConfigurationRegistry
                        .requireDefinition(tableName).menuName();
                throw new ServiceException("“" + menuName + "”应用失败："
                        + error.getMessage());
            }
        }
        if (mergedByTable.isEmpty())
        {
            throw new ServiceException("当前用户没有可应用的个人列设置");
        }

        for (Map.Entry<String, List<SysTableColumnOverride>> entry
                : mergedByTable.entrySet())
        {
            preferenceMapper.deleteDefaultOverrides(entry.getKey());
            if (!entry.getValue().isEmpty())
            {
                preferenceMapper.upsertDefaultOverrides(entry.getValue());
            }
        }
        SysTableColumnApplyAllDefaultResultVo result =
                new SysTableColumnApplyAllDefaultResultVo();
        result.setAffectedMenuCount(mergedByTable.size());
        result.setAffectedColumnCount(affectedColumnCount);
        result.setAffectedScrollModeCount(affectedScrollModeCount);
        return result;
    }

    /**
     * 将当前用户有效列表覆盖事务性应用为系统默认。
     *
     * 发布列宽、显隐、顺序、固定位置和个人明确滚动；系统专属列元数据保留。
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public SysTableColumnApplyDefaultResultVo applyCurrentUserPreferenceAsDefault(
            String tableName, Long userId, String username)
    {
        String normalizedTableName = validateScope(tableName, userId);
        List<SysTableColumnOverride> rawPreferences = safeList(
                preferenceMapper.selectUserOverrides(userId, normalizedTableName));
        List<SysTableColumnOverride> preferences = validatePublishablePreferences(
                normalizedTableName, rawPreferences);
        if (preferences.isEmpty())
        {
            throw new ServiceException("当前菜单没有可应用的个人列设置");
        }
        List<SysTableColumnOverride> defaults = filterDefaultOverrides(normalizedTableName,
                safeList(preferenceMapper.selectDefaultOverrides(normalizedTableName)));
        Map<String, SysTableColumnOverride> merged = mergePublishableOverrides(
                normalizedTableName, defaults, preferences, username);
        Map<String, String> visibilityOverrides = new LinkedHashMap<>();
        merged.forEach((columnKey, value) ->
                visibilityOverrides.put(columnKey, value.getColumnVisible()));
        validateAtLeastOneVisibleColumn(normalizedTableName, visibilityOverrides);

        int affectedColumnCount = countChangedPublishedColumns(defaults, merged, preferences);
        int affectedScrollModeCount = countChangedScrollMode(normalizedTableName, defaults, merged);
        preferenceMapper.deleteDefaultOverrides(normalizedTableName);
        if (!merged.isEmpty())
        {
            preferenceMapper.upsertDefaultOverrides(new ArrayList<>(merged.values()));
        }
        Date defaultUpdateTime = latestUpdateTime(filterDefaultOverrides(normalizedTableName,
                safeList(preferenceMapper.selectDefaultOverrides(normalizedTableName))));
        SysTableColumnApplyDefaultResultVo result = new SysTableColumnApplyDefaultResultVo();
        result.setAffectedColumnCount(affectedColumnCount);
        result.setAffectedScrollModeCount(affectedScrollModeCount);
        result.setDefaultUpdateTime(defaultUpdateTime == null ? new Date() : defaultUpdateTime);
        return result;
    }

    /** 按 WIDTH 或 SETTINGS 模式保存当前用户稀疏覆盖。 */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void savePreference(String tableName, Long userId, String username,
            SysTableColumnPreferenceRequest request)
    {
        String normalizedTableName = validateScope(tableName, userId);
        validateRequest(request);
        if (request.getScrollMode() != null
                && (!SETTINGS_MODE.equals(request.getMode())
                    || request.getScrollMode() < 0 || request.getScrollMode() > 1))
        {
            throw new ServiceException("当前表格滚动模式只支持SETTINGS保存0或1");
        }
        if (WIDTH_MODE.equals(request.getMode()))
        {
            saveWidths(normalizedTableName, userId, username, request.getColumns());
            return;
        }
        if (SETTINGS_MODE.equals(request.getMode()))
        {
            replaceSettings(normalizedTableName, userId, username, request.getColumns());
            // 与列设置处于同一事务，任何写入失败都不能留下部分成功的个人偏好。
            if (request.getScrollMode() != null)
            {
                SysTableColumnOverride scrollPreference = createOverride(
                        normalizedTableName, userId, username, TABLE_PREFERENCE_KEY);
                scrollPreference.setScrollMode(request.getScrollMode());
                preferenceMapper.upsertUserScrollMode(scrollPreference);
            }
            return;
        }
        throw new ServiceException("保存模式只能使用WIDTH或SETTINGS");
    }

    /** WIDTH 模式只写入宽度，不改变显隐、顺序和固定位置。 */
    private void saveWidths(String tableName, Long userId, String username,
            List<SysTableColumnPreferenceItem> columns)
    {
        if (columns.isEmpty())
        {
            throw new ServiceException("列偏好不能为空");
        }
        List<SysTableColumnOverride> overrides = new ArrayList<>(columns.size());
        Set<String> columnKeys = new HashSet<>();
        Map<String, String> visibilityOverrides = new LinkedHashMap<>();
        for (SysTableColumnPreferenceItem item : columns)
        {
            String columnKey = validateColumnKey(tableName, item);
            validateDuplicateColumnKey(columnKeys, columnKey);
            validateWidth(tableName, columnKey, item.getColumnWidth());
            SysTableColumnOverride override = createOverride(tableName, userId, username, columnKey);
            override.setColumnWidth(item.getColumnWidth());
            overrides.add(override);
        }
        preferenceMapper.upsertUserWidths(overrides);
    }

    /** SETTINGS 模式事务性替换设置字段，同时保留已有个人列宽。 */
    private void replaceSettings(String tableName, Long userId, String username,
            List<SysTableColumnPreferenceItem> columns)
    {
        List<SysTableColumnOverride> overrides = new ArrayList<>(columns.size());
        Set<String> columnKeys = new HashSet<>();
        Map<String, String> visibilityOverrides = new LinkedHashMap<>();
        for (SysTableColumnPreferenceItem item : columns)
        {
            String columnKey = validateColumnKey(tableName, item);
            validateDuplicateColumnKey(columnKeys, columnKey);
            validateSettings(item);
            if (item.getColumnVisible() == null && item.getColumnPosition() == null
                    && item.getColumnOrder() == null)
            {
                continue;
            }
            SysTableColumnOverride override = createOverride(tableName, userId, username, columnKey);
            override.setColumnVisible(item.getColumnVisible());
            override.setColumnPosition(item.getColumnPosition());
            override.setColumnOrder(item.getColumnOrder());
            overrides.add(override);
        }
        preferenceMapper.clearUserSettings(userId, tableName, username);
        if (!overrides.isEmpty())
        {
            preferenceMapper.upsertUserSettings(overrides);
        }
        preferenceMapper.deleteEmptyUserOverrides(userId, tableName);
    }

    /** 创建只包含用户作用域和审计信息的稀疏覆盖。 */
    private SysTableColumnOverride createOverride(String tableName, Long userId, String username,
            String columnKey)
    {
        SysTableColumnOverride override = new SysTableColumnOverride();
        override.setUserId(userId);
        override.setTableName(tableName);
        override.setColumnKey(columnKey);
        override.setCreateBy(username);
        override.setUpdateBy(username);
        return override;
    }

    /**
     * 重置采用物理删除，因为偏好记录本身不是业务台账，删除后语义即为重新继承系统默认。
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public int resetPreference(String tableName, Long userId)
    {
        return preferenceMapper.deleteUserOverrides(userId, validateScope(tableName, userId));
    }

    /** 校验表格和用户作用域，并返回规范化后的稳定表格标识。 */
    private String validateScope(String tableName, Long userId)
    {
        if (userId == null)
        {
            throw new ServiceException("当前用户不能为空");
        }
        return validateTableName(tableName);
    }

    /** 校验并规范化稳定表格标识。 */
    private String validateTableName(String tableName)
    {
        if (StringUtils.isBlank(tableName))
        {
            throw new ServiceException("表格标识不能为空");
        }
        String normalized = tableName.trim();
        if (normalized.length() > MAX_NAME_LENGTH)
        {
            throw new ServiceException("表格标识长度不能超过128个字符");
        }
        return TableConfigurationRegistry.requireTable(normalized);
    }

    /** 校验请求空值和批量上限，具体字段由保存模式继续校验。 */
    private void validateRequest(SysTableColumnPreferenceRequest request)
    {
        if (request == null)
        {
            throw new ServiceException("列偏好请求不能为空");
        }
        if (StringUtils.isBlank(request.getMode()))
        {
            throw new ServiceException("保存模式不能为空");
        }
        if (request.getColumns() == null)
        {
            throw new ServiceException("列偏好不能为空");
        }
        if (request.getColumns().size() > MAX_BATCH_SIZE)
        {
            throw new ServiceException("单次最多保存200列");
        }
    }

    /** 校验管理员默认列标识且确认字段属于指定正式表格。 */
    private String validateColumnKey(String tableName, SysTableColumnDefaultItem item)
    {
        if (item == null || StringUtils.isBlank(item.getColumnKey()))
        {
            throw new ServiceException("列标识不能为空");
        }
        String columnKey = item.getColumnKey().trim();
        if (columnKey.length() > MAX_NAME_LENGTH)
        {
            throw new ServiceException("列标识长度不能超过128个字符");
        }
        return TableConfigurationRegistry.requireColumn(tableName, columnKey);
    }
    /** 校验单列稳定标识且确认字段属于指定正式表格。 */
    private String validateColumnKey(String tableName, SysTableColumnPreferenceItem item)
    {
        if (item == null || StringUtils.isBlank(item.getColumnKey()))
        {
            throw new ServiceException("列标识不能为空");
        }
        String columnKey = item.getColumnKey().trim();
        if (columnKey.length() > MAX_NAME_LENGTH)
        {
            throw new ServiceException("列标识长度不能超过128个字符");
        }
        return TableConfigurationRegistry.requireColumn(tableName, columnKey);
    }

    /** 校验同一请求中的列标识唯一。 */
    private void validateDuplicateColumnKey(Set<String> columnKeys, String columnKey)
    {
        if (!columnKeys.add(columnKey))
        {
            throw new ServiceException("同一请求中的列标识不能重复");
        }
    }

    /** 校验 WIDTH 模式列宽范围。 */
    private void validateWidth(String tableName, String columnKey, Integer width)
    {
        int minWidth = TableConfigurationRegistry.getColumnMinWidth(tableName, columnKey);
        if (width == null || width < minWidth || width > MAX_COLUMN_WIDTH)
        {
            throw new ServiceException("列宽必须在" + minWidth + "到2000之间");
        }
    }

    /** 校验管理员系统默认扩展属性。 */
    private void validateDefaultSettings(SysTableColumnDefaultItem item)
    {
        validateSettingsValues(item.getColumnVisible(), item.getColumnPosition(), item.getColumnOrder());
        String userCustomizable = item.getUserCustomizable();
        if (userCustomizable != null && !"1".equals(userCustomizable)
                && !"0".equals(userCustomizable))
        {
            throw new ServiceException("是否允许用户自定义只能使用1、0或空值");
        }
    }

    /** 将空白系统显示名称规范化为空覆盖。 */
    private String normalizeDisplayName(String displayName)
    {
        if (StringUtils.isBlank(displayName))
        {
            return null;
        }
        String normalizedDisplayName = displayName.trim();
        if (normalizedDisplayName.length() > MAX_NAME_LENGTH)
        {
            throw new ServiceException("系统显示名称长度不能超过128个字符");
        }
        return normalizedDisplayName;
    }
    /** 校验 SETTINGS 模式的显隐、固定位置和顺序枚举。 */
    private void validateSettings(SysTableColumnPreferenceItem item)
    {
        validateSettingsValues(item.getColumnVisible(), item.getColumnPosition(), item.getColumnOrder());
    }

    /** 校验显隐、固定位置和顺序的公共取值。 */
    private void validateSettingsValues(String visible, String position, Integer order)
    {
        if (visible != null && !"1".equals(visible) && !"0".equals(visible))
        {
            throw new ServiceException("列显隐只能使用1、0或空值");
        }
        if (position != null && !"left".equals(position) && !"none".equals(position)
                && !"right".equals(position))
        {
            throw new ServiceException("列固定位置只能使用left、none、right或空值");
        }
        if (order != null && order < 0)
        {
            throw new ServiceException("列顺序必须为非负整数");
        }
    }
    /** 确保系统默认合并代码默认后至少保留一个可见业务列。 */
    private void validateAtLeastOneVisibleColumn(
            String tableName, Map<String, String> visibilityOverrides)
    {
        TableConfigurationRegistry.TableDefinition table =
                TableConfigurationRegistry.requireDefinition(tableName);
        for (String columnKey : table.listColumnKeys())
        {
            String visibleOverride = visibilityOverrides.get(columnKey);
            if ("1".equals(visibleOverride))
            {
                return;
            }
            if (!"0".equals(visibleOverride))
            {
                TableConfigurationRegistry.ColumnDefinition column =
                        table.listColumns().get(columnKey);
                if (column == null || column.defaultVisible())
                {
                    return;
                }
            }
        }
        throw new ServiceException("至少保留一个可见业务列");
    }
    /** 按表格汇总已注册且包含明确列表属性的覆盖。 */
    private Map<String, List<SysTableColumnOverride>> groupRegisteredOverrides(
            List<SysTableColumnOverride> overrides, boolean requirePublishableValue)
    {
        Map<String, List<SysTableColumnOverride>> result = new LinkedHashMap<>();
        for (SysTableColumnOverride override : overrides)
        {
            if ((!isRegisteredOverride(override) && !isScrollOverride(override))
                    || requirePublishableValue && !hasPublishableValue(override))
            {
                continue;
            }
            result.computeIfAbsent(override.getTableName(), key -> new ArrayList<>())
                    .add(override);
        }
        return result;
    }

    /** 校验个人数据库记录仍属于当前注册清单且属性值可安全发布。 */
    private List<SysTableColumnOverride> validatePublishablePreferences(
            String tableName, List<SysTableColumnOverride> preferences)
    {
        List<SysTableColumnOverride> result = new ArrayList<>();
        for (SysTableColumnOverride preference : preferences)
        {
            // 保留记录只发布滚动值，不允许混入业务列属性或绕过滚动范围校验。
            if (preference != null && tableName.equals(preference.getTableName())
                    && TABLE_PREFERENCE_KEY.equals(preference.getColumnKey()))
            {
                validateScrollMode(preference.getScrollMode());
                if (preference.getScrollMode() != null)
                {
                    SysTableColumnOverride scroll = createOverride(
                            tableName, null, null, TABLE_PREFERENCE_KEY);
                    scroll.setScrollMode(preference.getScrollMode());
                    result.add(scroll);
                }
                continue;
            }
            if (preference == null || !tableName.equals(preference.getTableName())
                    || !TableConfigurationRegistry.isRegisteredColumn(
                            tableName, preference.getColumnKey()))
            {
                String columnKey = preference == null ? "null" : preference.getColumnKey();
                throw new ServiceException("个人列设置包含未注册字段：" + columnKey);
            }
            if (preference.getColumnWidth() != null)
            {
                validateWidth(tableName, preference.getColumnKey(), preference.getColumnWidth());
            }
            validateSettingsValues(preference.getColumnVisible(),
                    preference.getColumnPosition(), preference.getColumnOrder());
            if (hasPublishableValue(preference))
            {
                result.add(preference);
            }
        }
        return result;
    }

    /** 合并系统默认与个人可发布属性，滚动保留记录始终与业务列分离。 */
    private Map<String, SysTableColumnOverride> mergePublishableOverrides(
            String tableName, List<SysTableColumnOverride> defaults,
            List<SysTableColumnOverride> preferences, String username)
    {
        Map<String, SysTableColumnOverride> result = new LinkedHashMap<>();
        for (SysTableColumnOverride value : defaults)
        {
            result.put(value.getColumnKey(), copyDefaultOverride(value, username));
        }
        for (SysTableColumnOverride preference : preferences)
        {
            SysTableColumnOverride target = result.computeIfAbsent(
                    preference.getColumnKey(), columnKey ->
                            createOverride(tableName, null, username, columnKey));
            if (TABLE_PREFERENCE_KEY.equals(preference.getColumnKey()))
            {
                target.setScrollMode(preference.getScrollMode());
                continue;
            }
            if (preference.getColumnWidth() != null)
            {
                target.setColumnWidth(preference.getColumnWidth());
            }
            if (preference.getColumnVisible() != null)
            {
                target.setColumnVisible(preference.getColumnVisible());
            }
            if (preference.getColumnPosition() != null)
            {
                target.setColumnPosition(preference.getColumnPosition());
            }
            if (preference.getColumnOrder() != null)
            {
                target.setColumnOrder(preference.getColumnOrder());
            }
        }
        result.entrySet().removeIf(entry -> !hasAnyDefaultValue(entry.getValue()));
        return result;
    }

    /** 复制系统默认并统一本次发布审计人，不复制数据库主键。 */
    private SysTableColumnOverride copyDefaultOverride(
            SysTableColumnOverride source, String username)
    {
        SysTableColumnOverride target = createOverride(
                source.getTableName(), null, username, source.getColumnKey());
        target.setDisplayName(source.getDisplayName());
        target.setColumnWidth(source.getColumnWidth());
        target.setColumnVisible(source.getColumnVisible());
        target.setColumnPosition(source.getColumnPosition());
        target.setColumnOrder(source.getColumnOrder());
        target.setUserCustomizable(source.getUserCustomizable());
        target.setScrollMode(isScrollOverride(source) ? source.getScrollMode() : null);
        return target;
    }

    /** 计算本次实际改变系统默认四类列表属性的字段数量。 */
    private int countChangedPublishedColumns(List<SysTableColumnOverride> defaults,
            Map<String, SysTableColumnOverride> merged,
            List<SysTableColumnOverride> preferences)
    {
        Map<String, SysTableColumnOverride> current = new LinkedHashMap<>();
        defaults.forEach(value -> current.put(value.getColumnKey(), value));
        Set<String> preferenceKeys = new HashSet<>();
        preferences.stream().filter(value -> !TABLE_PREFERENCE_KEY.equals(value.getColumnKey()))
                .forEach(value -> preferenceKeys.add(value.getColumnKey()));
        int count = 0;
        for (String columnKey : preferenceKeys)
        {
            if (!publishedValuesEqual(current.get(columnKey), merged.get(columnKey)))
            {
                count++;
            }
        }
        return count;
    }

    /** 判断当前系统默认四类属性是否已与用户有效层一致。 */
    private boolean publishedSettingsEqual(List<SysTableColumnOverride> defaults,
            Map<String, SysTableColumnOverride> effective)
    {
        Map<String, SysTableColumnOverride> current = new LinkedHashMap<>();
        defaults.forEach(value -> current.put(value.getColumnKey(), value));
        Set<String> keys = new HashSet<>(current.keySet());
        keys.addAll(effective.keySet());
        for (String columnKey : keys)
        {
            if (!publishedValuesEqual(current.get(columnKey), effective.get(columnKey)))
            {
                return false;
            }
        }
        return true;
    }

    /** 比较可发布属性；表级滚动独立比较，不受列显示名称和可定制性影响。 */
    private boolean publishedValuesEqual(SysTableColumnOverride left,
            SysTableColumnOverride right)
    {
        if (left != null && TABLE_PREFERENCE_KEY.equals(left.getColumnKey())
                || right != null && TABLE_PREFERENCE_KEY.equals(right.getColumnKey()))
        {
            return Objects.equals(left == null ? null : left.getScrollMode(),
                    right == null ? null : right.getScrollMode());
        }
        return Objects.equals(left == null ? null : left.getColumnWidth(),
                right == null ? null : right.getColumnWidth())
                && Objects.equals(left == null ? null : left.getColumnVisible(),
                        right == null ? null : right.getColumnVisible())
                && Objects.equals(left == null ? null : left.getColumnPosition(),
                        right == null ? null : right.getColumnPosition())
                && Objects.equals(left == null ? null : left.getColumnOrder(),
                        right == null ? null : right.getColumnOrder());
    }

    /** 判断个人记录是否至少包含一项可发布列表属性。 */
    private boolean hasPublishableValue(SysTableColumnOverride value)
    {
        return isScrollOverride(value) || value != null && (value.getColumnWidth() != null
                || value.getColumnVisible() != null
                || value.getColumnPosition() != null
                || value.getColumnOrder() != null);
    }

    /** 判断系统默认记录是否仍包含任一需要持久化的属性。 */
    private boolean hasAnyDefaultValue(SysTableColumnOverride value)
    {
        return value != null && (StringUtils.isNotBlank(value.getDisplayName())
                || hasPublishableValue(value)
                || value.getUserCustomizable() != null);
    }

    /** 返回覆盖列表中最新的数据库更新时间，缺失时回退创建时间。 */
    private Date latestUpdateTime(List<SysTableColumnOverride> overrides)
    {
        Date latest = null;
        for (SysTableColumnOverride value : overrides)
        {
            Date candidate = value.getUpdateTime() == null
                    ? value.getCreateTime() : value.getUpdateTime();
            if (candidate != null && (latest == null || candidate.after(latest)))
            {
                latest = candidate;
            }
        }
        return latest;
    }

    /** 校验表格级滚动值；0和1分别表示表体滚动与页面滚动。 */
    private void validateScrollMode(Integer scrollMode)
    {
        if (scrollMode != null && (scrollMode < 0 || scrollMode > 1))
        {
            throw new ServiceException("当前表格滚动模式只支持0表格内滚动或1页面滚动");
        }
    }

    /** 只识别已接入表格的合法保留记录，历史脏值不能成为默认继承来源。 */
    private boolean isScrollOverride(SysTableColumnOverride value)
    {
        return value != null && TABLE_PREFERENCE_KEY.equals(value.getColumnKey())
                && TableConfigurationRegistry.isRegisteredTable(value.getTableName())
                && (Integer.valueOf(0).equals(value.getScrollMode())
                        || Integer.valueOf(1).equals(value.getScrollMode()));
    }

    /** 读取指定表格的明确滚动覆盖，null 保留“未设置”的继承语义。 */
    private Integer findScrollMode(String tableName, List<SysTableColumnOverride> overrides)
    {
        return overrides.stream().filter(this::isScrollOverride)
                .filter(value -> tableName.equals(value.getTableName()))
                .map(SysTableColumnOverride::getScrollMode).findFirst().orElse(null);
    }

    /** 发布内部保留业务默认及独立滚动记录，对外列响应仍使用纯业务列过滤。 */
    private List<SysTableColumnOverride> filterDefaultOverrides(
            String tableName, List<SysTableColumnOverride> overrides)
    {
        return overrides.stream().filter(value -> isRegisteredOverride(value) || isScrollOverride(value))
                .filter(value -> tableName.equals(value.getTableName())).toList();
    }

    /** 表级改变单独计数，不能把滚动记录冒充为一个业务字段。 */
    private int countChangedScrollMode(String tableName, List<SysTableColumnOverride> defaults,
            Map<String, SysTableColumnOverride> merged)
    {
        SysTableColumnOverride scroll = merged.get(TABLE_PREFERENCE_KEY);
        return Objects.equals(findScrollMode(tableName, defaults),
                scroll == null ? null : scroll.getScrollMode()) ? 0 : 1;
    }

    /** 判断数据库历史覆盖是否仍属于当前代码注册清单。 */
    private boolean isRegisteredOverride(SysTableColumnOverride override)
    {
        return override != null
                && TableConfigurationRegistry.isRegisteredTable(override.getTableName())
                && TableConfigurationRegistry.isRegisteredColumn(
                        override.getTableName(), override.getColumnKey());
    }

    /** 读取时忽略已废弃字段，但不删除任何历史覆盖记录。 */
    private List<SysTableColumnOverride> filterRegisteredOverrides(String tableName,
            List<SysTableColumnOverride> overrides)
    {
        List<SysTableColumnOverride> result = new ArrayList<>(overrides.size());
        for (SysTableColumnOverride override : overrides)
        {
            if (override != null && tableName.equals(override.getTableName())
                    && TableConfigurationRegistry.isRegisteredColumn(
                            tableName, override.getColumnKey()))
            {
                result.add(override);
            }
        }
        return result;
    }

    /** 防止模拟 Mapper 或非标准实现返回 null 破坏查询降级。 */
    private List<SysTableColumnOverride> safeList(List<SysTableColumnOverride> overrides)
    {
        return overrides == null ? Collections.emptyList() : overrides;
    }

    /** 将系统默认覆盖列表转换为互相独立的管理员响应。 */
    private List<SysTableColumnDefaultVo> toDefaultVoList(
            List<SysTableColumnOverride> overrides)
    {
        List<SysTableColumnDefaultVo> result = new ArrayList<>(overrides.size());
        for (SysTableColumnOverride override : overrides)
        {
            result.add(toDefaultVo(override));
        }
        return result;
    }
    /** 将数据库覆盖列表转换为互相独立的安全响应对象。 */
    private List<SysTableColumnPreferenceVo> toVoList(List<SysTableColumnOverride> overrides)
    {
        List<SysTableColumnPreferenceVo> result = new ArrayList<>(overrides.size());
        for (SysTableColumnOverride override : overrides)
        {
            result.add(toVo(override));
        }
        return result;
    }

    /** 将系统默认覆盖转换为管理员安全响应。 */
    private SysTableColumnDefaultVo toDefaultVo(SysTableColumnOverride source)
    {
        SysTableColumnDefaultVo target = new SysTableColumnDefaultVo();
        target.setColumnKey(source.getColumnKey());
        target.setDisplayName(source.getDisplayName());
        target.setColumnWidth(source.getColumnWidth());
        target.setColumnVisible(source.getColumnVisible());
        target.setColumnPosition(source.getColumnPosition());
        target.setColumnOrder(source.getColumnOrder());
        target.setUserCustomizable(source.getUserCustomizable());
        return target;
    }
    /** 将数据库稀疏覆盖转换为安全响应，不暴露主键、用户和审计字段。 */
    private SysTableColumnPreferenceVo toVo(SysTableColumnOverride source)
    {
        SysTableColumnPreferenceVo target = new SysTableColumnPreferenceVo();
        target.setColumnKey(source.getColumnKey());
        target.setColumnWidth(source.getColumnWidth());
        target.setColumnVisible(source.getColumnVisible());
        target.setColumnPosition(source.getColumnPosition());
        target.setColumnOrder(source.getColumnOrder());
        return target;
    }

    /** 复制安全覆盖，避免有效层合并时修改系统原始层。 */
    private SysTableColumnPreferenceVo copyVo(SysTableColumnPreferenceVo source)
    {
        SysTableColumnPreferenceVo target = new SysTableColumnPreferenceVo();
        target.setColumnKey(source.getColumnKey());
        target.setColumnWidth(source.getColumnWidth());
        target.setColumnVisible(source.getColumnVisible());
        target.setColumnPosition(source.getColumnPosition());
        target.setColumnOrder(source.getColumnOrder());
        return target;
    }

    /** 个人层只覆盖自身非空字段，避免修改一个属性时截断系统层的其他默认值。 */
    private SysTableColumnPreferenceVo merge(SysTableColumnPreferenceVo inherited,
            SysTableColumnOverride personal)
    {
        SysTableColumnPreferenceVo target = inherited == null
                ? new SysTableColumnPreferenceVo() : copyVo(inherited);
        target.setColumnKey(personal.getColumnKey());
        if (personal.getColumnWidth() != null)
        {
            target.setColumnWidth(personal.getColumnWidth());
        }
        if (personal.getColumnVisible() != null)
        {
            target.setColumnVisible(personal.getColumnVisible());
        }
        if (personal.getColumnPosition() != null)
        {
            target.setColumnPosition(personal.getColumnPosition());
        }
        if (personal.getColumnOrder() != null)
        {
            target.setColumnOrder(personal.getColumnOrder());
        }
        return target;
    }
}
