package com.liangyu.system.domain.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

/**
 * 页面样式设置保存请求对象。
 *
 * 功能职责：接收前端提交的页面样式调节参数，并通过 Jakarta Validation 校验取值边界。
 * 输入：预设档位、整页缩放模式与比例、菜单排版参数、全局及表格字号与行高。
 * 输出：校验通过后转换为持久化实体保存。
 * 约束条件：各数值上下限必须与 sys_user_page_style_preference 表 CHECK 约束严格一致。
 */
@Data
public class SysPageStylePreferenceSaveRequest
{
    /** 预设档位（0=标准默认 1=紧凑模式 2=高分屏适中 3=大屏舒适 4=自定义） */
    @NotNull(message = "预设档位不能为空")
    @Min(value = 0, message = "预设档位取值无效")
    @Max(value = 4, message = "预设档位取值无效")
    private Integer presetCode;

    /** 整页缩放模式（0=跟随系统自动缩放 1=手动指定缩放比例） */
    @NotNull(message = "缩放模式不能为空")
    @Min(value = 0, message = "缩放模式取值无效")
    @Max(value = 1, message = "缩放模式取值无效")
    private Integer zoomMode;

    /** 手动缩放百分比（65~125） */
    @NotNull(message = "页面缩放比例不能为空")
    @Min(value = 65, message = "页面缩放比例不能小于65%")
    @Max(value = 125, message = "页面缩放比例不能大于125%")
    private Integer zoomScale;

    /** 全局基准字号（px，12~18） */
    @NotNull(message = "全局基准字号不能为空")
    @Min(value = 12, message = "全局基准字号不能小于12px")
    @Max(value = 18, message = "全局基准字号不能大于18px")
    private Integer baseFontSize;

    /** 左侧菜单字号（px，12~18） */
    @NotNull(message = "菜单文字大小不能为空")
    @Min(value = 12, message = "菜单文字大小不能小于12px")
    @Max(value = 18, message = "菜单文字大小不能大于18px")
    private Integer menuFontSize;

    /** 左侧菜单单项高度（px，28~52） */
    @NotNull(message = "菜单项高度不能为空")
    @Min(value = 28, message = "菜单项高度不能小于28px")
    @Max(value = 52, message = "菜单项高度不能大于52px")
    private Integer menuItemHeight;

    /** 左侧菜单项上下行间距（px，0~12） */
    @NotNull(message = "菜单项行间距不能为空")
    @Min(value = 0, message = "菜单项行间距不能小于0px")
    @Max(value = 12, message = "菜单项行间距不能大于12px")
    private Integer menuItemGap;

    /** 左侧菜单栏展开宽度（px，180~280） */
    @NotNull(message = "左侧菜单宽度不能为空")
    @Min(value = 180, message = "左侧菜单宽度不能小于180px")
    @Max(value = 280, message = "左侧菜单宽度不能大于280px")
    private Integer siderWidth;

    /** 表格内容与表头字号（px，12~16） */
    @NotNull(message = "表格文字大小不能为空")
    @Min(value = 12, message = "表格文字大小不能小于12px")
    @Max(value = 16, message = "表格文字大小不能大于16px")
    private Integer tableFontSize;

    /** 表格表头行高（px，34~56） */
    @NotNull(message = "表格表头高度不能为空")
    @Min(value = 34, message = "表格表头高度不能小于34px")
    @Max(value = 56, message = "表格表头高度不能大于56px")
    private Integer tableHeadHeight;

    /** 表格数据行高（px，36~64） */
    @NotNull(message = "表格数据行高不能为空")
    @Min(value = 36, message = "表格数据行高不能小于36px")
    @Max(value = 64, message = "表格数据行高不能大于64px")
    private Integer tableRowHeight;
}
