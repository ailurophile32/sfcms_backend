package com.liangyu.system.service.impl;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.common.utils.StringUtils;
import com.liangyu.system.domain.SysTableColumnOverride;
import com.liangyu.system.domain.dto.SysTableColumnPreferenceRequest;
import com.liangyu.system.domain.dto.SysTableColumnWidthItem;
import com.liangyu.system.domain.vo.SysTableColumnPreferenceVo;
import com.liangyu.system.mapper.SysTableColumnPreferenceMapper;
import com.liangyu.system.service.ISysTableColumnPreferenceService;

/**
 * 表格列偏好应用服务实现。
 *
 * 功能职责：按照“系统默认后、个人偏好先”的优先级逐字段合并并保存稀疏覆盖。
 * 输入：系统默认记录、当前用户个人记录和 WIDTH 保存请求。
 * 输出：当前用户有效覆盖，或严格限制在当前用户作用域的写入与重置。
 * 约束：本服务不接收客户端用户 ID，不处理代码静态列渲染或权限约束。
 */
@Service
public class SysTableColumnPreferenceServiceImpl implements ISysTableColumnPreferenceService
{
    private static final String WIDTH_MODE = "WIDTH";

    private static final int MAX_NAME_LENGTH = 128;

    private static final int MAX_BATCH_SIZE = 200;

    private static final int MIN_COLUMN_WIDTH = 80;

    private static final int MAX_COLUMN_WIDTH = 2000;

    private final SysTableColumnPreferenceMapper preferenceMapper;

    /** 创建表格列偏好服务。 */
    public SysTableColumnPreferenceServiceImpl(SysTableColumnPreferenceMapper preferenceMapper)
    {
        this.preferenceMapper = preferenceMapper;
    }

    /** 查询并逐字段合并系统默认与当前用户个人覆盖。 */
    @Override
    public List<SysTableColumnPreferenceVo> selectEffectivePreference(String tableName, Long userId)
    {
        String normalizedTableName = validateScope(tableName, userId);
        Map<String, SysTableColumnPreferenceVo> merged = new LinkedHashMap<>();
        for (SysTableColumnOverride systemDefault : safeList(
                preferenceMapper.selectDefaultOverrides(normalizedTableName)))
        {
            merged.put(systemDefault.getColumnKey(), toVo(systemDefault));
        }
        for (SysTableColumnOverride userPreference : safeList(
                preferenceMapper.selectUserOverrides(userId, normalizedTableName)))
        {
            merged.compute(userPreference.getColumnKey(), (columnKey, inherited) ->
                    merge(inherited, userPreference));
        }
        return new ArrayList<>(merged.values());
    }

    /** 将 WIDTH 请求转换为只含宽度的个人覆盖并批量写入。 */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void savePreference(String tableName, Long userId, String username,
            SysTableColumnPreferenceRequest request)
    {
        String normalizedTableName = validateScope(tableName, userId);
        List<SysTableColumnWidthItem> columns = validateWidthRequest(request);
        List<SysTableColumnOverride> overrides = new ArrayList<>(columns.size());
        Set<String> columnKeys = new HashSet<>();
        for (SysTableColumnWidthItem item : columns)
        {
            String columnKey = validateColumn(item);
            if (!columnKeys.add(columnKey))
            {
                throw new ServiceException("同一请求中的列标识不能重复");
            }
            SysTableColumnOverride override = new SysTableColumnOverride();
            override.setUserId(userId);
            override.setTableName(normalizedTableName);
            override.setColumnKey(columnKey);
            override.setColumnWidth(item.getColumnWidth());
            override.setCreateBy(username);
            override.setUpdateBy(username);
            overrides.add(override);
        }
        preferenceMapper.upsertUserWidths(overrides);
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
        if (StringUtils.isBlank(tableName))
        {
            throw new ServiceException("表格标识不能为空");
        }
        String normalized = tableName.trim();
        if (normalized.length() > MAX_NAME_LENGTH)
        {
            throw new ServiceException("表格标识长度不能超过128个字符");
        }
        return normalized;
    }

    /** 校验 WIDTH 请求的模式、空值和批量上限。 */
    private List<SysTableColumnWidthItem> validateWidthRequest(SysTableColumnPreferenceRequest request)
    {
        if (request == null)
        {
            throw new ServiceException("列偏好请求不能为空");
        }
        if (!WIDTH_MODE.equals(request.getMode()))
        {
            throw new ServiceException("当前仅支持WIDTH保存模式");
        }
        if (request.getColumns() == null || request.getColumns().isEmpty())
        {
            throw new ServiceException("列偏好不能为空");
        }
        if (request.getColumns().size() > MAX_BATCH_SIZE)
        {
            throw new ServiceException("单次最多保存200列");
        }
        return request.getColumns();
    }

    /** 校验单列稳定标识和宽度范围。 */
    private String validateColumn(SysTableColumnWidthItem item)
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
        Integer width = item.getColumnWidth();
        if (width == null || width < MIN_COLUMN_WIDTH || width > MAX_COLUMN_WIDTH)
        {
            throw new ServiceException("列宽必须在80到2000之间");
        }
        return columnKey;
    }

    /** 防止模拟 Mapper 或非标准实现返回 null 破坏查询降级。 */
    private List<SysTableColumnOverride> safeList(List<SysTableColumnOverride> overrides)
    {
        return overrides == null ? Collections.emptyList() : overrides;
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

    /** 个人层只覆盖自身非空字段，避免修改一个属性时截断系统层的其他默认值。 */
    private SysTableColumnPreferenceVo merge(SysTableColumnPreferenceVo inherited,
            SysTableColumnOverride personal)
    {
        SysTableColumnPreferenceVo target = inherited == null ? new SysTableColumnPreferenceVo() : inherited;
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
