package com.liangyu.system.mapper;

import com.liangyu.system.domain.SysWorkflowConfig;
import java.util.List;
import org.apache.ibatis.annotations.Param;

/** 流程配置主表的数据访问接口。 */
public interface SysWorkflowConfigMapper
{
    /** 查询配置列表。 */
    List<SysWorkflowConfig> selectWorkflowConfigList(SysWorkflowConfig workflowConfig);

    /** 按主键查询配置。 */
    SysWorkflowConfig selectWorkflowConfigById(Long configId);

    /** 发布快照前锁定配置行，串行化同一配置的版本去重。 */
    Long selectWorkflowConfigIdForUpdate(Long configId);

    /** 按稳定流程编码查询配置。 */
    SysWorkflowConfig selectWorkflowConfigByFlowCode(String flowCode);

    /** 兼容旧菜单ID检查启用配置冲突。 */
    SysWorkflowConfig selectEnabledWorkflowConfigByFormType(@Param("formType") Long formType, @Param("excludeConfigId") Long excludeConfigId);

    /** 按业务表单编码查询唯一启用配置。 */
    SysWorkflowConfig selectEnabledWorkflowConfigByFormKey(@Param("formKey") Integer formKey, @Param("excludeConfigId") Long excludeConfigId);

    /** 查询全部启用流程配置，用于登录和动态菜单接口一次性计算动态权限。 */
    List<SysWorkflowConfig> selectEnabledWorkflowConfigs();

    /** 新增配置。 */
    int insertWorkflowConfig(SysWorkflowConfig workflowConfig);

    /** 更新配置正文。 */
    int updateWorkflowConfig(SysWorkflowConfig workflowConfig);

    /** 批量更新启停状态。 */
    int updateWorkflowConfigStatus(@Param("configIds") Long[] configIds, @Param("status") String status, @Param("updateBy") String updateBy);

    /** 更新发布状态和内容指纹。 */
    int updateWorkflowConfigPublishInfo(SysWorkflowConfig workflowConfig);

    /** 批量逻辑删除配置。 */
    int deleteWorkflowConfigByIds(Long[] configIds);
}
