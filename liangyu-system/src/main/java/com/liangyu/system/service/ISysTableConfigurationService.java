package com.liangyu.system.service;

import java.util.List;
import com.liangyu.system.domain.dto.SysTableFormDefaultRequest;
import com.liangyu.system.domain.vo.SysTableFormDefaultVo;
import com.liangyu.system.domain.vo.SysTableFormRuntimeConfigurationVo;
import com.liangyu.system.domain.vo.SysTableRegistrationDetailVo;
import com.liangyu.system.domain.vo.SysTableRegistrationSummaryVo;

/**
 * 实施人员表格深度配置应用服务。
 *
 * 功能职责：提供显式注册元数据及表单系统默认管理边界。
 * 输入：稳定表格标识和经过强类型绑定的系统配置请求。
 * 输出：安全注册详情、系统默认覆盖或受影响行数。
 * 约束：不扫描菜单、Controller、实体、数据库和前端路由，不创建业务字段。
 */
public interface ISysTableConfigurationService
{
    /** 查询全部代码显式注册表格摘要。 */
    List<SysTableRegistrationSummaryVo> selectRegistrations();

    /** 查询指定代码显式注册表格的完整允许范围。 */
    SysTableRegistrationDetailVo selectRegistration(String tableName);

    /** 查询指定表格的表单系统默认原始稀疏覆盖。 */
    List<SysTableFormDefaultVo> selectFormDefaults(String tableName);

    /** 查询业务页面运行时所需的注册约束和表单系统默认。 */
    SysTableFormRuntimeConfigurationVo selectRuntimeFormConfiguration(String tableName);

    /** 事务性替换指定表格的表单系统默认稀疏覆盖。 */
    void replaceFormDefaults(String tableName, String username,
            SysTableFormDefaultRequest request);

    /** 物理删除指定表格的表单系统默认覆盖。 */
    int resetFormDefaults(String tableName);
}
