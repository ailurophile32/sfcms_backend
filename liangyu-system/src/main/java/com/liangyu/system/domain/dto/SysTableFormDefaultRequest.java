package com.liangyu.system.domain.dto;

import java.util.List;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 表单字段系统默认保存请求。
 *
 * 功能职责：一次性提交指定表格相对代码表单定义的完整稀疏覆盖。
 * 输入：最多200个已注册表单字段配置项。
 * 输出：由深度配置服务在全部校验通过后事务性替换系统表单默认层。
 * 约束：空列表表示恢复代码表单默认，不影响列表系统默认或用户个人偏好。
 */
@Data
public class SysTableFormDefaultRequest
{
    @Valid
    @NotNull(message = "表单默认设置不能为空")
    @Size(max = 200, message = "单次最多保存200个表单字段")
    private List<SysTableFormDefaultItem> fields;
}
