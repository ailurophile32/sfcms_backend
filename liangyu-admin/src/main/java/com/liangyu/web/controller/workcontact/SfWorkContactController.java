package com.liangyu.web.controller.workcontact;

import java.util.List;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import com.liangyu.common.annotation.Log;
import com.liangyu.common.core.controller.BaseController;
import com.liangyu.common.core.domain.AjaxResult;
import com.liangyu.common.core.page.TableDataInfo;
import com.liangyu.common.enums.BusinessType;
import com.liangyu.system.domain.SfWorkContact;
import com.liangyu.system.service.ISfWorkContactService;

/**
 * 工作联系单草稿控制器。
 *
 * 功能职责：提供内部联系单草稿的元数据、项目候选、列表、详情和保存接口。
 * 输入：草稿查询条件、信息录入表单及项目候选搜索词。
 * 输出：统一 Ajax 响应或分页列表。
 * 约束：仅暴露厂内草稿能力，流程发起和节点办理由后续话题实现。
 */
@RestController
@RequestMapping("/workContact/internalContact")
public class SfWorkContactController extends BaseController
{
    @Autowired
    private ISfWorkContactService workContactService;

    /**
     * 获取信息录入页面所需的固定选项和有效部门。
     * 输入：当前登录用户的查询权限。
     * 输出：问题分类及部门候选。
     * 约束：不返回供方范围的数据来源。
     */
    @PreAuthorize("@ss.hasPermi('workContact:internalContact:list')")
    @GetMapping("/meta")
    public AjaxResult meta()
    {
        return success(workContactService.selectWorkContactMeta());
    }

    /**
     * 分页查询工作联系单草稿台账。
     * 输入：普通搜索条件和分页参数。
     * 输出：仅包含未删除草稿的分页列表。
     * 约束：当前节点和流程状态由服务端推导。
     */
    @PreAuthorize("@ss.hasPermi('workContact:internalContact:list')")
    @GetMapping("/list")
    public TableDataInfo list(SfWorkContact contact)
    {
        startPage();
        List<SfWorkContact> list = workContactService.selectWorkContactList(contact, getUsername());
        return getDataTable(list);
    }

    /**
     * 查看单个草稿详情。
     * 输入：联系单主键。
     * 输出：草稿字段和当前用户编辑权限。
     * 约束：已删除记录不可读取。
     */
    @PreAuthorize("@ss.hasPermi('workContact:internalContact:query')")
    @GetMapping("/{contactId}")
    public AjaxResult getInfo(@PathVariable Long contactId)
    {
        return success(workContactService.selectWorkContactById(contactId, getUsername()));
    }

    /**
     * 查询厂内见证计划项目候选。
     * 输入：可选的工号或项目名称过滤词。
     * 输出：去重后的工号和项目名称快照。
     * 约束：排除已删除、已撤回计划，允许已完成计划。
     */
    @PreAuthorize("@ss.hasAnyPermi('workContact:internalContact:add,workContact:internalContact:edit')")
    @GetMapping("/internalProjectOptions")
    public AjaxResult internalProjectOptions(@RequestParam(required = false) String filter)
    {
        return success(workContactService.selectInternalProjectOptions(filter));
    }

    /**
     * 新增并保存工作联系单草稿。
     * 输入：信息录入表单。
     * 输出：受影响行数及系统生成编号。
     * 约束：仅支持厂内范围，且不启动流程。
     */
    @Log(title = "工作联系单", businessType = BusinessType.INSERT)
    @PreAuthorize("@ss.hasPermi('workContact:internalContact:add')")
    @PostMapping
    public AjaxResult add(@Validated @RequestBody SfWorkContact contact)
    {
        return toAjax(workContactService.addDraft(contact, getUsername()));
    }

    /**
     * 更新当前创建人的工作联系单草稿。
     * 输入：携带联系单主键的表单。
     * 输出：受影响行数。
     * 约束：非创建人或已删除草稿不可更新。
     */
    @Log(title = "工作联系单", businessType = BusinessType.UPDATE)
    @PreAuthorize("@ss.hasPermi('workContact:internalContact:edit')")
    @PutMapping
    public AjaxResult edit(@Validated @RequestBody SfWorkContact contact)
    {
        return toAjax(workContactService.updateDraft(contact, getUsername()));
    }
}
