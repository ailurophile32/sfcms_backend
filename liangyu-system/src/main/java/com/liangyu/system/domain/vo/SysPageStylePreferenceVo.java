package com.liangyu.system.domain.vo;

import java.io.Serializable;
import java.util.Date;
import java.util.List;
import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.Data;

/**
 * 用户页面样式设置响应视图对象。
 *
 * 功能职责：向前端返回当前用户生效的页面样式参数、是否已自定义持久化，以及服务端内置推荐预设列表。
 * 输入：由服务层合并用户持久化记录与系统默认配置生成。
 * 输出：用于 GET /getInfo 与 /system/page-style-setting 接口返回。
 * 约束条件：当用户尚未保存记录时 configured=false，其余数值字段仍返回完整默认配置，禁止返回空字段。
 */
@Data
public class SysPageStylePreferenceVo implements Serializable
{
    private static final long serialVersionUID = 1L;

    /** 是否已在数据库中保存过个人配置 */
    private Boolean configured;

    /** 预设档位（0=标准默认 1=紧凑模式 2=高分屏适中 3=大屏舒适 4=自定义） */
    private Integer presetCode;

    /** 整页缩放模式（0=跟随系统自动缩放 1=手动指定缩放比例） */
    private Integer zoomMode;

    /** 手动缩放百分比（65~125） */
    private Integer zoomScale;

    /** 全局基准字号（px，12~18） */
    private Integer baseFontSize;

    /** 左侧菜单字号（px，12~18） */
    private Integer menuFontSize;

    /** 左侧菜单单项高度（px，28~52） */
    private Integer menuItemHeight;

    /** 左侧菜单项上下行间距（px，0~12） */
    private Integer menuItemGap;

    /** 左侧菜单栏展开宽度（px，180~280） */
    private Integer siderWidth;

    /** 表格内容与表头字号（px，12~16） */
    private Integer tableFontSize;

    /** 表格表头行高（px，34~56） */
    private Integer tableHeadHeight;

    /** 表格数据行高（px，36~64） */
    private Integer tableRowHeight;

    /** 最近更新人 */
    private String updateBy;

    /** 最近更新时间 */
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private Date updateTime;

    /** 服务端提供的推荐预设档位定义 */
    private List<PresetOptionVo> presets;

    /**
     * 页面样式推荐预设档位描述。
     *
     * 功能职责：由后端统一下发各档位编码、名称、适用屏幕说明与各项样式参数值，避免前端硬编码业务预设。
     */
    @Data
    public static class PresetOptionVo implements Serializable
    {
        private static final long serialVersionUID = 1L;

        /** 预设档位编码 */
        private Integer presetCode;

        /** 预设档位名称 */
        private String presetName;

        /** 适用分辨率与系统缩放说明 */
        private String sceneDescription;

        /** 整页缩放模式 */
        private Integer zoomMode;

        /** 手动缩放百分比 */
        private Integer zoomScale;

        /** 全局基准字号 */
        private Integer baseFontSize;

        /** 左侧菜单字号 */
        private Integer menuFontSize;

        /** 左侧菜单单项高度 */
        private Integer menuItemHeight;

        /** 左侧菜单项上下行间距 */
        private Integer menuItemGap;

        /** 左侧菜单栏展开宽度 */
        private Integer siderWidth;

        /** 表格字号 */
        private Integer tableFontSize;

        /** 表格表头行高 */
        private Integer tableHeadHeight;

        /** 表格数据行高 */
        private Integer tableRowHeight;
    }
}
