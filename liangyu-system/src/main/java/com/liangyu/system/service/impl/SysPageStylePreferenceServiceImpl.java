package com.liangyu.system.service.impl;

import java.util.List;
import java.util.Objects;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.system.domain.SysUserPageStylePreference;
import com.liangyu.system.domain.dto.SysPageStylePreferenceSaveRequest;
import com.liangyu.system.domain.vo.SysPageStylePreferenceVo;
import com.liangyu.system.domain.vo.SysPageStylePreferenceVo.PresetOptionVo;
import com.liangyu.system.mapper.SysUserPageStylePreferenceMapper;
import com.liangyu.system.service.ISysPageStylePreferenceService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 用户页面样式设置应用服务实现。
 *
 * 功能职责：提供用户级页面样式偏好的查询、校验、幂等保存与恢复默认能力，并统一下发多分辨率推荐预设档位。
 * 输入：用户ID、SysPageStylePreferenceSaveRequest 请求及操作人标识。
 * 输出：包含当前生效参数与内置预设档位的 SysPageStylePreferenceVo。
 * 约束条件：未配置用户或查询异常时平稳回退至标准默认配置，避免阻塞登录信息初始化。
 */
@Service
public class SysPageStylePreferenceServiceImpl implements ISysPageStylePreferenceService
{
    private static final Logger LOG = LoggerFactory.getLogger(SysPageStylePreferenceServiceImpl.class);

    private static final int PRESET_STANDARD = 0;
    private static final int PRESET_COMPACT = 1;
    private static final int PRESET_HIDPI_BALANCED = 2;
    private static final int PRESET_LARGE_COMFORT = 3;
    private static final int PRESET_CUSTOM = 4;

    private static final int DEFAULT_ZOOM_MODE = 0;
    private static final int DEFAULT_ZOOM_SCALE = 100;
    private static final int DEFAULT_BASE_FONT_SIZE = 14;
    private static final int DEFAULT_MENU_FONT_SIZE = 14;
    private static final int DEFAULT_MENU_ITEM_HEIGHT = 40;
    private static final int DEFAULT_MENU_ITEM_GAP = 4;
    private static final int DEFAULT_SIDER_WIDTH = 200;
    private static final int DEFAULT_TABLE_FONT_SIZE = 14;
    private static final int DEFAULT_TABLE_HEAD_HEIGHT = 46;
    private static final int DEFAULT_TABLE_ROW_HEIGHT = 52;

    private static final List<PresetOptionVo> BUILTIN_PRESETS = List.of(
            buildPreset(
                    PRESET_STANDARD,
                    "标准默认",
                    "适用 1920×1080（100% 缩放，视口约 1920×919）标准桌面显示器",
                    DEFAULT_ZOOM_MODE,
                    DEFAULT_ZOOM_SCALE,
                    DEFAULT_BASE_FONT_SIZE,
                    DEFAULT_MENU_FONT_SIZE,
                    DEFAULT_MENU_ITEM_HEIGHT,
                    DEFAULT_MENU_ITEM_GAP,
                    DEFAULT_SIDER_WIDTH,
                    DEFAULT_TABLE_FONT_SIZE,
                    DEFAULT_TABLE_HEAD_HEIGHT,
                    DEFAULT_TABLE_ROW_HEIGHT),
            buildPreset(
                    PRESET_COMPACT,
                    "紧凑模式",
                    "适用 150% 系统缩放且可视高度较矮的笔记本（如视口 1280×639），收紧菜单与表格行高以同屏展示更多内容",
                    DEFAULT_ZOOM_MODE,
                    DEFAULT_ZOOM_SCALE,
                    13,
                    13,
                    34,
                    2,
                    188,
                    13,
                    38,
                    40),
            buildPreset(
                    PRESET_HIDPI_BALANCED,
                    "高分屏适中",
                    "适用 125%～150% 系统缩放屏幕（如视口 1536×703 或 1280×712），兼顾文字清晰度与同屏信息密度",
                    DEFAULT_ZOOM_MODE,
                    DEFAULT_ZOOM_SCALE,
                    14,
                    14,
                    36,
                    3,
                    196,
                    13,
                    40,
                    44),
            buildPreset(
                    PRESET_LARGE_COMFORT,
                    "大屏舒适",
                    "适用 2K/4K 大尺寸显示器或偏好更大字号与宽松行距的阅读场景",
                    DEFAULT_ZOOM_MODE,
                    DEFAULT_ZOOM_SCALE,
                    15,
                    15,
                    44,
                    6,
                    224,
                    15,
                    50,
                    56));

    private final SysUserPageStylePreferenceMapper preferenceMapper;

    public SysPageStylePreferenceServiceImpl(SysUserPageStylePreferenceMapper preferenceMapper)
    {
        this.preferenceMapper = preferenceMapper;
    }

    /**
     * 查询指定用户的页面样式偏好；当用户未配置或数据库尚未初始化时返回默认配置。
     *
     * @param userId 用户ID
     * @return 页面样式配置视图对象
     */
    @Override
    public SysPageStylePreferenceVo selectUserPreference(Long userId)
    {
        if (userId == null)
        {
            return createDefaultVo();
        }
        try
        {
            SysUserPageStylePreference stored = preferenceMapper.selectByUserId(userId);
            if (stored == null)
            {
                return createDefaultVo();
            }
            return toVo(stored, true);
        }
        catch (Exception ex)
        {
            // getInfo 在首屏必经链路上调用，异常时降级为默认样式，不阻断用户正常登录。
            LOG.warn("读取用户页面样式偏好失败，已回退默认配置，userId={}：{}", userId, ex.getMessage());
            return createDefaultVo();
        }
    }

    /**
     * 保存指定用户的页面样式偏好，自动校准预设档位标识并返回最新视图对象。
     *
     * @param userId 用户ID
     * @param request 页面样式保存请求
     * @param operator 操作人账号
     * @return 保存后的页面样式配置视图对象
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public SysPageStylePreferenceVo saveUserPreference(Long userId, SysPageStylePreferenceSaveRequest request, String operator)
    {
        if (userId == null)
        {
            throw new ServiceException("未获取到当前登录用户信息，无法保存页面样式设置");
        }
        validateRequest(request);
        SysUserPageStylePreference entity = new SysUserPageStylePreference();
        entity.setUserId(userId);
        entity.setPresetCode(resolvePresetCode(request));
        entity.setZoomMode(request.getZoomMode());
        entity.setZoomScale(request.getZoomScale());
        entity.setBaseFontSize(request.getBaseFontSize());
        entity.setMenuFontSize(request.getMenuFontSize());
        entity.setMenuItemHeight(request.getMenuItemHeight());
        entity.setMenuItemGap(request.getMenuItemGap());
        entity.setSiderWidth(request.getSiderWidth());
        entity.setTableFontSize(request.getTableFontSize());
        entity.setTableHeadHeight(request.getTableHeadHeight());
        entity.setTableRowHeight(request.getTableRowHeight());
        entity.setCreateBy(operator);
        entity.setUpdateBy(operator);
        preferenceMapper.upsertPreference(entity);
        SysUserPageStylePreference saved = preferenceMapper.selectByUserId(userId);
        return saved != null ? toVo(saved, true) : toVo(entity, true);
    }

    /**
     * 删除指定用户的自定义页面样式记录，恢复为系统默认配置。
     *
     * @param userId 用户ID
     * @return 恢复默认后的页面样式配置视图对象
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public SysPageStylePreferenceVo resetUserPreference(Long userId)
    {
        if (userId == null)
        {
            throw new ServiceException("未获取到当前登录用户信息，无法恢复默认页面样式");
        }
        preferenceMapper.deleteByUserId(userId);
        return createDefaultVo();
    }

    private void validateRequest(SysPageStylePreferenceSaveRequest request)
    {
        if (request == null)
        {
            throw new ServiceException("页面样式设置参数不能为空");
        }
        checkRange(request.getPresetCode(), 0, 4, "预设档位");
        checkRange(request.getZoomMode(), 0, 1, "缩放模式");
        checkRange(request.getZoomScale(), 65, 125, "页面缩放比例");
        checkRange(request.getBaseFontSize(), 12, 18, "全局基准字号");
        checkRange(request.getMenuFontSize(), 12, 18, "菜单文字大小");
        checkRange(request.getMenuItemHeight(), 28, 52, "菜单项高度");
        checkRange(request.getMenuItemGap(), 0, 12, "菜单项行间距");
        checkRange(request.getSiderWidth(), 180, 280, "左侧菜单宽度");
        checkRange(request.getTableFontSize(), 12, 16, "表格文字大小");
        checkRange(request.getTableHeadHeight(), 34, 56, "表格表头高度");
        checkRange(request.getTableRowHeight(), 36, 64, "表格数据行高");
    }

    private void checkRange(Integer value, int min, int max, String fieldLabel)
    {
        if (value == null || value < min || value > max)
        {
            throw new ServiceException(fieldLabel + "取值必须在 " + min + "～" + max + " 之间");
        }
    }

    private int resolvePresetCode(SysPageStylePreferenceSaveRequest request)
    {
        for (PresetOptionVo preset : BUILTIN_PRESETS)
        {
            if (Objects.equals(preset.getZoomMode(), request.getZoomMode())
                    && Objects.equals(preset.getZoomScale(), request.getZoomScale())
                    && Objects.equals(preset.getBaseFontSize(), request.getBaseFontSize())
                    && Objects.equals(preset.getMenuFontSize(), request.getMenuFontSize())
                    && Objects.equals(preset.getMenuItemHeight(), request.getMenuItemHeight())
                    && Objects.equals(preset.getMenuItemGap(), request.getMenuItemGap())
                    && Objects.equals(preset.getSiderWidth(), request.getSiderWidth())
                    && Objects.equals(preset.getTableFontSize(), request.getTableFontSize())
                    && Objects.equals(preset.getTableHeadHeight(), request.getTableHeadHeight())
                    && Objects.equals(preset.getTableRowHeight(), request.getTableRowHeight()))
            {
                return preset.getPresetCode();
            }
        }
        return PRESET_CUSTOM;
    }

    private SysPageStylePreferenceVo createDefaultVo()
    {
        SysPageStylePreferenceVo vo = new SysPageStylePreferenceVo();
        vo.setConfigured(false);
        vo.setPresetCode(PRESET_STANDARD);
        vo.setZoomMode(DEFAULT_ZOOM_MODE);
        vo.setZoomScale(DEFAULT_ZOOM_SCALE);
        vo.setBaseFontSize(DEFAULT_BASE_FONT_SIZE);
        vo.setMenuFontSize(DEFAULT_MENU_FONT_SIZE);
        vo.setMenuItemHeight(DEFAULT_MENU_ITEM_HEIGHT);
        vo.setMenuItemGap(DEFAULT_MENU_ITEM_GAP);
        vo.setSiderWidth(DEFAULT_SIDER_WIDTH);
        vo.setTableFontSize(DEFAULT_TABLE_FONT_SIZE);
        vo.setTableHeadHeight(DEFAULT_TABLE_HEAD_HEIGHT);
        vo.setTableRowHeight(DEFAULT_TABLE_ROW_HEIGHT);
        vo.setPresets(BUILTIN_PRESETS);
        return vo;
    }

    private SysPageStylePreferenceVo toVo(SysUserPageStylePreference entity, boolean configured)
    {
        SysPageStylePreferenceVo vo = new SysPageStylePreferenceVo();
        vo.setConfigured(configured);
        vo.setPresetCode(entity.getPresetCode() != null ? entity.getPresetCode() : PRESET_STANDARD);
        vo.setZoomMode(entity.getZoomMode() != null ? entity.getZoomMode() : DEFAULT_ZOOM_MODE);
        vo.setZoomScale(entity.getZoomScale() != null ? entity.getZoomScale() : DEFAULT_ZOOM_SCALE);
        vo.setBaseFontSize(entity.getBaseFontSize() != null ? entity.getBaseFontSize() : DEFAULT_BASE_FONT_SIZE);
        vo.setMenuFontSize(entity.getMenuFontSize() != null ? entity.getMenuFontSize() : DEFAULT_MENU_FONT_SIZE);
        vo.setMenuItemHeight(entity.getMenuItemHeight() != null ? entity.getMenuItemHeight() : DEFAULT_MENU_ITEM_HEIGHT);
        vo.setMenuItemGap(entity.getMenuItemGap() != null ? entity.getMenuItemGap() : DEFAULT_MENU_ITEM_GAP);
        vo.setSiderWidth(entity.getSiderWidth() != null ? entity.getSiderWidth() : DEFAULT_SIDER_WIDTH);
        vo.setTableFontSize(entity.getTableFontSize() != null ? entity.getTableFontSize() : DEFAULT_TABLE_FONT_SIZE);
        vo.setTableHeadHeight(entity.getTableHeadHeight() != null ? entity.getTableHeadHeight() : DEFAULT_TABLE_HEAD_HEIGHT);
        vo.setTableRowHeight(entity.getTableRowHeight() != null ? entity.getTableRowHeight() : DEFAULT_TABLE_ROW_HEIGHT);
        vo.setUpdateBy(entity.getUpdateBy());
        vo.setUpdateTime(entity.getUpdateTime());
        vo.setPresets(BUILTIN_PRESETS);
        return vo;
    }

    private static PresetOptionVo buildPreset(
            int presetCode,
            String presetName,
            String sceneDescription,
            int zoomMode,
            int zoomScale,
            int baseFontSize,
            int menuFontSize,
            int menuItemHeight,
            int menuItemGap,
            int siderWidth,
            int tableFontSize,
            int tableHeadHeight,
            int tableRowHeight)
    {
        PresetOptionVo preset = new PresetOptionVo();
        preset.setPresetCode(presetCode);
        preset.setPresetName(presetName);
        preset.setSceneDescription(sceneDescription);
        preset.setZoomMode(zoomMode);
        preset.setZoomScale(zoomScale);
        preset.setBaseFontSize(baseFontSize);
        preset.setMenuFontSize(menuFontSize);
        preset.setMenuItemHeight(menuItemHeight);
        preset.setMenuItemGap(menuItemGap);
        preset.setSiderWidth(siderWidth);
        preset.setTableFontSize(tableFontSize);
        preset.setTableHeadHeight(tableHeadHeight);
        preset.setTableRowHeight(tableRowHeight);
        return preset;
    }
}
