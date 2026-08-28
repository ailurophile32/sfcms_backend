package com.liangyu.system.domain.vo;

import java.util.List;
import lombok.Data;

/**
 * 业务页面运行时表单配置。
 *
 * 功能职责：向已登录业务用户返回代码注册约束和系统表单默认稀疏覆盖。
 * 输入：稳定且已注册的表格标识。
 * 输出：注册详情及经过注册过滤的表单默认。
 * 约束：只读，不包含实施人员写入能力、审计字段或用户个人别名。
 */
@Data
public class SysTableFormRuntimeConfigurationVo
{
    private SysTableRegistrationDetailVo registration;
    private List<SysTableFormDefaultVo> defaults;
}
