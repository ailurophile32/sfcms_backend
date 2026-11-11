package com.liangyu.system.service;

import java.util.List;
import java.util.Map;
import com.liangyu.system.domain.SysWorkflowConfig;
import com.liangyu.system.domain.WorkflowPostOption;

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

    /** 按“部门 + 岗位名”分组分页查询可选的启用岗位，并合并 ids（逗号分隔的分组键）指定的已选分组用于回显。 */
    List<WorkflowPostOption> selectWorkflowPostOptions(String keyword, String ids, Integer pageNum, Integer pageSize);

    /** 查询 ids（逗号分隔的分组键）对应岗位分组当前的可办理人员，用于配置页预览。 */
    List<WorkflowPostOption> selectWorkflowPostUsers(String ids);

    /** 返回发布后需提示配置人的非阻断问题，例如抄送岗位当前无可用人员。 */
    List<String> selectWorkflowPublishWarnings(Long configId);

    /** 发布入口锁定并重读配置后，统一执行归一化和业务校验。 */
    void prepareWorkflowConfigForPublish(SysWorkflowConfig workflowConfig);

    /** 计算运行配置指纹，兼容冻结快照并忽略版本、展示和编辑器数据。 */
    String workflowRuntimeFingerprint(SysWorkflowConfig workflowConfig);

    /** 逻辑删除未被运行实例引用的配置。 */
    int deleteWorkflowConfigByIds(Long[] configIds);
}
