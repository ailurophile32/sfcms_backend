package com.liangyu.system.service;

import java.util.List;
import java.util.Map;
import com.liangyu.system.domain.SysWorkflowConfig;

/** 流程配置的查询、校验、复制、发布和逻辑删除服务契约。 */
public interface ISysWorkflowConfigService
{
    /** 按筛选条件查询配置列表。 */
    List<SysWorkflowConfig> selectWorkflowConfigList(SysWorkflowConfig workflowConfig);

    /** 返回表单、节点、动作、策略等配置页面元数据。 */
    Map<String, Object> selectWorkflowConfigMeta();

    /** 按业务表单生成尚未保存的默认流程草稿。 */
    SysWorkflowConfig buildWorkflowConfigDraft(Long formType);

    /** 按主键查询流程配置详情。 */
    SysWorkflowConfig selectWorkflowConfigById(Long configId);

    /** 新增并校验流程配置。 */
    int insertWorkflowConfig(SysWorkflowConfig workflowConfig);

    /** 更新并校验流程配置，保持既有发布契约。 */
    int updateWorkflowConfig(SysWorkflowConfig workflowConfig);

    /** 复制配置为新的停用版本。 */
    SysWorkflowConfig copyWorkflowConfig(Long configId, String createBy);

    /** 批量启停配置，启用前检查业务表单冲突。 */
    int updateWorkflowConfigStatus(Long[] configIds, String status, String updateBy);

    /** 发布配置并生成供运行实例使用的冻结快照。 */
    int publishWorkflowConfig(Long configId, String updateBy);

    /** 逻辑删除未被运行实例引用的配置。 */
    int deleteWorkflowConfigByIds(Long[] configIds);
}
