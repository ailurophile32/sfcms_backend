package com.liangyu.web.controller.system;

import com.liangyu.common.annotation.Log;
import com.liangyu.common.core.controller.BaseController;
import com.liangyu.common.core.domain.AjaxResult;
import com.liangyu.common.core.page.TableDataInfo;
import com.liangyu.common.enums.BusinessType;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.system.domain.SysWorkflowConfig;
import com.liangyu.system.enums.WorkflowAction;
import com.liangyu.system.service.ISysWorkflowConfigService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 流程配置管理接口，运行实例和任务操作由独立控制器负责。 */
@RestController
@RequestMapping("/system/workflow-config")
public class SysWorkflowConfigController extends BaseController
{
    @Autowired
    private ISysWorkflowConfigService workflowConfigService;

    /** 分页查询流程配置。 */
    @PreAuthorize("@ss.hasPermi('system:workflowConfig:list')")
    @GetMapping("/list")
    public TableDataInfo list(SysWorkflowConfig workflowConfig)
    {
        startPage();
        return getDataTable(workflowConfigService.selectWorkflowConfigList(workflowConfig));
    }

    /** 返回流程配置页面可选择的动作。 */
    @PreAuthorize("@ss.hasPermi('system:workflowConfig:query')")
    @GetMapping("/actions")
    public AjaxResult actions()
    {
        return success(WorkflowAction.configurableOptions());
    }

    /** 返回节点类型、策略和业务表单等配置元数据。 */
    @PreAuthorize("@ss.hasPermi('system:workflowConfig:query')")
    @GetMapping("/meta")
    public AjaxResult meta()
    {
        return success(workflowConfigService.selectWorkflowConfigMeta());
    }

    /** 远程查询“按岗位”可选岗位分组；ids 为已选分组键，用于回显。 */
    @PreAuthorize("@ss.hasPermi('system:workflowConfig:query')")
    @GetMapping("/post-options")
    public AjaxResult postOptions(@RequestParam(required = false) String keyword,
            @RequestParam(required = false) String ids, @RequestParam(required = false) Integer pageNum,
            @RequestParam(required = false) Integer pageSize)
    {
        return success(workflowConfigService.selectWorkflowPostOptions(keyword, ids, pageNum, pageSize));
    }

    /** 查询已选岗位分组当前的可办理人员；ids 为逗号分隔的分组键。 */
    @PreAuthorize("@ss.hasPermi('system:workflowConfig:query')")
    @GetMapping("/post-users")
    public AjaxResult postUsers(@RequestParam(required = false) String ids)
    {
        return success(workflowConfigService.selectWorkflowPostUsers(ids));
    }

    /** 按业务表单生成默认流程草稿，不直接落库。 */
    @PreAuthorize("@ss.hasPermi('system:workflowConfig:query')")
    @GetMapping("/draft")
    public AjaxResult draft(@RequestParam Long formType)
    {
        return success(workflowConfigService.buildWorkflowConfigDraft(formType));
    }

    /** 查询流程配置详情。 */
    @PreAuthorize("@ss.hasPermi('system:workflowConfig:query')")
    @GetMapping("/{configId}")
    public AjaxResult getInfo(@PathVariable Long configId)
    {
        return success(workflowConfigService.selectWorkflowConfigById(configId));
    }

    /** 新增流程配置，保存前执行完整业务校验。 */
    @PreAuthorize("@ss.hasPermi('system:workflowConfig:add')")
    @Log(title = "流程配置", businessType = BusinessType.INSERT)
    @PostMapping
    public AjaxResult add(@Validated @RequestBody SysWorkflowConfig workflowConfig)
    {
        checkWorkflowConfigBody(workflowConfig);
        workflowConfig.setCreateBy(getUsername());
        return toAjax(workflowConfigService.insertWorkflowConfig(workflowConfig));
    }

    /** 更新流程配置，已发布实例仍使用原冻结快照。 */
    @PreAuthorize("@ss.hasPermi('system:workflowConfig:edit')")
    @Log(title = "流程配置", businessType = BusinessType.UPDATE)
    @PutMapping
    public AjaxResult edit(@Validated @RequestBody SysWorkflowConfig workflowConfig)
    {
        checkWorkflowConfigBody(workflowConfig);
        workflowConfig.setUpdateBy(getUsername());
        return toAjax(workflowConfigService.updateWorkflowConfig(workflowConfig));
    }

    /** 复制配置为新的停用版本。 */
    @PreAuthorize("@ss.hasPermi('system:workflowConfig:add')")
    @Log(title = "流程配置", businessType = BusinessType.INSERT)
    @PostMapping("/{configId}/copy")
    public AjaxResult copy(@PathVariable Long configId)
    {
        return success(workflowConfigService.copyWorkflowConfig(configId, getUsername()));
    }

    /** 批量启停配置，启用时仍需保证业务表单唯一。 */
    @PreAuthorize("@ss.hasPermi('system:workflowConfig:edit')")
    @Log(title = "流程配置", businessType = BusinessType.UPDATE)
    @PutMapping("/batchChangeStatus")
    public AjaxResult batchChangeStatus(@RequestBody WorkflowConfigStatusBatchRequest request)
    {
        if (request == null)
        {
            throw new ServiceException("请求参数不能为空");
        }
        return toAjax(workflowConfigService.updateWorkflowConfigStatus(request.getConfigIds(), request.getStatus(), getUsername()));
    }

    /** 发布配置并生成不可变运行快照。 */
    @PreAuthorize("@ss.hasPermi('system:workflowConfig:edit')")
    @Log(title = "流程配置发布", businessType = BusinessType.UPDATE)
    @PostMapping("/{configId}/publish")
    public AjaxResult publish(@PathVariable Long configId)
    {
        workflowConfigService.publishWorkflowConfig(configId, getUsername());
        // 发布已成功；warnings 仅提示配置人，例如抄送岗位当前无人。
        AjaxResult result = success();
        result.put("warnings", workflowConfigService.selectWorkflowPublishWarnings(configId));
        return result;
    }

    /** 逻辑删除未被运行实例引用的配置。 */
    @PreAuthorize("@ss.hasPermi('system:workflowConfig:remove')")
    @Log(title = "流程配置", businessType = BusinessType.DELETE)
    @DeleteMapping("/{configIds}")
    public AjaxResult remove(@PathVariable Long[] configIds)
    {
        return toAjax(workflowConfigService.deleteWorkflowConfigByIds(configIds));
    }

    private void checkWorkflowConfigBody(SysWorkflowConfig workflowConfig)
    {
        if (workflowConfig == null)
        {
            throw new ServiceException("请求参数不能为空");
        }
    }

    /** 批量启停请求，只接受配置ID集合和目标状态。 */
    public static class WorkflowConfigStatusBatchRequest
    {
        private Long[] configIds;

        private String status;

        public Long[] getConfigIds()
        {
            return configIds;
        }

        public void setConfigIds(Long[] configIds)
        {
            this.configIds = configIds;
        }

        public String getStatus()
        {
            return status;
        }

        public void setStatus(String status)
        {
            this.status = status;
        }
    }
}
