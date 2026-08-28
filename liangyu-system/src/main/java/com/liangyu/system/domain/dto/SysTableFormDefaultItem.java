package com.liangyu.system.domain.dto;

import java.util.Map;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 单个表单字段系统默认保存项。
 *
 * 功能职责：承载一个已注册字段在新增、编辑阶段各自的稀疏覆盖。
 * 输入：稳定字段标识、阶段显隐、顺序、附加必填、区域、控件和受限附加属性。
 * 输出：供深度配置服务整批校验并持久化。
 * 约束：新增与编辑互不覆盖；字段、区域、控件和属性必须在代码注册中心声明。
 */
@Data
public class SysTableFormDefaultItem
{
    @NotBlank(message = "表单字段标识不能为空")
    @Size(max = 128, message = "表单字段标识长度不能超过128个字符")
    private String columnKey;

    private String addVisible;

    @Min(value = 0, message = "新增表单顺序必须为非负整数")
    private Integer addOrder;

    private String addRequired;

    @Size(max = 64, message = "新增表单区域标识长度不能超过64个字符")
    private String addRegionKey;

    @Size(max = 64, message = "新增表单控件标识长度不能超过64个字符")
    private String addComponent;

    private Map<String, Object> addProps;

    private String editVisible;

    @Min(value = 0, message = "编辑表单顺序必须为非负整数")
    private Integer editOrder;

    private String editRequired;

    @Size(max = 64, message = "编辑表单区域标识长度不能超过64个字符")
    private String editRegionKey;

    @Size(max = 64, message = "编辑表单控件标识长度不能超过64个字符")
    private String editComponent;

    private Map<String, Object> editProps;
}
