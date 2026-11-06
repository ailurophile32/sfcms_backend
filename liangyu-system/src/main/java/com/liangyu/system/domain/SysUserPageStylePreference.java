package com.liangyu.system.domain;

import com.liangyu.common.core.domain.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 用户页面样式个性化偏好实体（对应表 sys_user_page_style_preference）。
 *
 * 功能职责：承载单用户的菜单栏密度、全局与表格字号、表头/数据行高及屏幕缩放策略持久化数据。
 * 输入/输出：用于 MyBatis 映射读写，字段范围与数据库 CHECK 约束一致。
 * 约束条件：每个 userId 仅保留唯一一条记录。
 */
@Data
@EqualsAndHashCode(callSuper = true)
public class SysUserPageStylePreference extends BaseEntity
{
    private static final long serialVersionUID = 1L;

    /** 主键ID */
    private Long preferenceId;

    /** 用户ID（关联 sys_user.user_id） */
    private Long userId;

    /** 预设档位（0=标准默认 1=紧凑模式 2=高分屏适中 3=大屏舒适 4=自定义） */
    private Integer presetCode;

    /** 整页缩放模式（0=跟随系统自动缩放 1=手动指定缩放比例） */
    private Integer zoomMode;

    /** 手动缩放百分比（65~125，默认 100） */
    private Integer zoomScale;

    /** 全局基准字号（px，12~18，默认 14） */
    private Integer baseFontSize;

    /** 左侧菜单文字大小（px，12~18，默认 14） */
    private Integer menuFontSize;

    /** 左侧菜单单项高度（px，28~52，默认 40） */
    private Integer menuItemHeight;

    /** 左侧菜单项上下行间距（px，0~12，默认 4） */
    private Integer menuItemGap;

    /** 左侧菜单栏展开宽度（px，180~280，默认 200） */
    private Integer siderWidth;

    /** 表格内容与表头字号（px，12~16，默认 14） */
    private Integer tableFontSize;

    /** 表格表头行高（px，34~56，默认 46） */
    private Integer tableHeadHeight;

    /** 表格数据行高（px，36~64，默认 52） */
    private Integer tableRowHeight;
}
