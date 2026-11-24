package com.liangyu.web.controller.workcontact;

import java.util.List;
import java.util.Set;
import org.apache.commons.lang3.StringUtils;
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
import com.liangyu.common.core.domain.entity.SysUser;
import com.liangyu.common.core.page.PageDomain;
import com.liangyu.common.core.page.TableDataInfo;
import com.liangyu.common.core.page.TableSupport;
import com.liangyu.common.enums.BusinessType;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.common.utils.SecurityUtils;
import com.liangyu.common.utils.PageUtils;
import com.liangyu.system.domain.SfDqtUploadRecord;
import com.liangyu.system.domain.SfWorkContact;
import com.liangyu.system.domain.vo.SfDqtUploadIgnoreRequest;
import com.liangyu.system.domain.vo.SfDqtUploadLinkRequest;
import com.liangyu.system.enums.SfDqtUploadDisplayStatus;
import com.liangyu.system.service.ISfDqtUploadRecordService;
import com.liangyu.system.utils.SfBusinessListOrderBy;

/**
 * 电气通手工上传记录控制器。
 *
 * 功能职责：提供 CMS 页面登记、列表、状态筛选、详情、待处理编辑、据此创建草稿和提醒计数接口。
 * 输入：来源文本、唯一主文档、分页搜索条件及登录用户身份。
 * 输出：统一响应、分页记录或待处理数量。
 * 约束：不接入电气通 App/H5，不自动匹配项目或联系单，不提供删除；据此创建不启动流程。
 */
@RestController
@RequestMapping("/workContact/dqtUpload")
public class SfDqtUploadRecordController extends BaseController
{
    private static final String HANDLE_PERMISSION = "workContact:dqtUpload:handle";

    private static final String INTERNAL_SCOPE_ONLY_MESSAGE = "当前仅支持厂内联系单范围";

    @Autowired
    private ISfDqtUploadRecordService uploadRecordService;

    /** 分页查询上传记录；普通搜索和状态筛选由后端执行。 */
    @PreAuthorize("@ss.hasPermi('workContact:dqtUpload:list')")
    @GetMapping("/list")
    public TableDataInfo list(SfDqtUploadRecord record)
    {
        PageDomain pageDomain = TableSupport.buildPageRequest();
        PageUtils.startPage(SfBusinessListOrderBy.resolveDqtUpload(
            pageDomain.getOrderByColumn(), pageDomain.getIsAsc()));
        List<SfDqtUploadRecord> rows = uploadRecordService.selectUploadRecordList(record, getUserId(), canHandle());
        return getDataTable(rows);
    }

    /** 查询上传记录详情；来源项目名称只按原始文本返回。 */
    @PreAuthorize("@ss.hasPermi('workContact:dqtUpload:query')")
    @GetMapping("/{uploadId}")
    public AjaxResult getInfo(@PathVariable Long uploadId)
    {
        return success(uploadRecordService.selectUploadRecordById(uploadId, getUserId(), canHandle()));
    }

    /** 实时查询待处理数量；仅处理专员用于页签和全局提醒。 */
    @PreAuthorize("@ss.hasPermi('workContact:dqtUpload:handle')")
    @GetMapping("/pendingCount")
    public AjaxResult pendingCount()
    {
        return success(uploadRecordService.countPendingUploadRecords());
    }

    /** 返回上传处理状态筛选和回显使用的编码与文案，样式由前端统一控制。 */
    @PreAuthorize("@ss.hasAnyPermi('workContact:dqtUpload:list,workContact:dqtUpload:handle')")
    @GetMapping("/options")
    public AjaxResult options()
    {
        return success(SfDqtUploadDisplayStatus.options());
    }

    /** 查询当前监理（专员编辑时为原上传人）在监造协议台账中关联的项目名称候选。 */
    @PreAuthorize("@ss.hasAnyPermi('workContact:dqtUpload:add,workContact:dqtUpload:edit,workContact:dqtUpload:handle')")
    @GetMapping("/projectOptions")
    public AjaxResult projectOptions(@RequestParam(required = false) Long uploadId,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) Integer pageNum,
            @RequestParam(required = false) Integer pageSize)
    {
        return success(uploadRecordService.selectSupervisorProjectOptions(getUserId(), currentDisplayName(),
                canHandle(), uploadId, keyword, pageNum, pageSize));
    }

    /** CMS 用户手工登记来源资料并生成待处理记录。 */
    @Log(title = "电气通上传记录", businessType = BusinessType.INSERT)
    @PreAuthorize("@ss.hasPermi('workContact:dqtUpload:add')")
    @PostMapping
    public AjaxResult add(@Validated @RequestBody SfDqtUploadRecord record)
    {
        int rows = uploadRecordService.addPending(record, getUserId(), getUsername(), currentDisplayName());
        return saveResult(rows, record);
    }

    /** 上传人或处理专员修改尚未处理的来源资料。 */
    @Log(title = "电气通上传记录", businessType = BusinessType.UPDATE)
    @PreAuthorize("@ss.hasAnyPermi('workContact:dqtUpload:add,workContact:dqtUpload:edit,workContact:dqtUpload:handle')")
    @PutMapping
    public AjaxResult edit(@Validated @RequestBody SfDqtUploadRecord record)
    {
        int rows = uploadRecordService.updatePending(record, getUserId(), getUsername(), canHandle());
        return saveResult(rows, record);
    }

    /**
     * 从待处理上传记录创建内部联系单草稿。
     * 输入：上传记录主键、读取时版本和重新选择正式项目后的完整草稿。
     * 输出：已生成联系单编号和主键的草稿。
     * 约束：只依赖电气通处理权限，不要求普通联系单新增权限，且不启动流程。
     */
    @Log(title = "电气通上传记录据此创建草稿", businessType = BusinessType.INSERT)
    @PreAuthorize("@ss.hasPermi('workContact:dqtUpload:handle')")
    @PostMapping("/{uploadId}/internalDraft")
    public AjaxResult createInternalDraft(@PathVariable Long uploadId,
            @RequestParam Integer expectedRevision, @Validated @RequestBody SfWorkContact draft)
    {
        return success(uploadRecordService.createInternalDraft(
                uploadId, expectedRevision, draft, getUsername(), getUserId()));
    }

    /** 查询专员人工筛选的既有工作联系单候选；不根据来源项目名称自动绑定。 */
    @PreAuthorize("@ss.hasPermi('workContact:dqtUpload:handle')")
    @GetMapping("/contactCandidates")
    public AjaxResult contactCandidates(@RequestParam Integer contactScope, @RequestParam String jobNo,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) Integer pageNum,
            @RequestParam(required = false) Integer pageSize,
            @RequestParam(required = false) String selectedValue)
    {
        validateInternalScope(contactScope);
        return success(uploadRecordService.selectContactCandidates(contactScope, jobNo, keyword, selectedValue, pageNum,
                pageSize));
    }

    /** 查询人工关联既有联系单可选择的工号，不读取见证计划状态。 */
    @PreAuthorize("@ss.hasPermi('workContact:dqtUpload:handle')")
    @GetMapping("/linkJobOptions")
    public AjaxResult linkJobOptions(@RequestParam(required = false) String filter,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) Integer pageNum,
            @RequestParam(required = false) Integer pageSize,
            @RequestParam(required = false) String selectedValue)
    {
        return success(uploadRecordService.selectLinkJobOptions(filter, keyword, selectedValue, pageNum, pageSize));
    }

    /**
     * 将待处理上传记录关联到专员人工选择的既有联系单。
     * 输入：上传记录版本和范围、工号、联系单ID。
     * 输出：处理成功响应。
     * 约束：只写来源关系和上传记录状态，不复制字段且不推进工作联系单流程。
     */
    @Log(title = "电气通上传记录关联已有联系单", businessType = BusinessType.UPDATE)
    @PreAuthorize("@ss.hasPermi('workContact:dqtUpload:handle')")
    @PostMapping("/{uploadId}/linkExisting")
    public AjaxResult linkExisting(@PathVariable Long uploadId, @RequestParam Integer expectedRevision,
            @Validated @RequestBody SfDqtUploadLinkRequest request)
    {
        validateInternalScope(request == null ? null : request.getContactScope());
        uploadRecordService.linkExistingContact(uploadId, expectedRevision, request, getUsername());
        return success();
    }

    /**
     * 忽略待处理上传记录并保留原因。
     * 输入：上传记录版本和必填忽略原因。
     * 输出：处理成功响应。
     * 约束：已处理记录不可重复忽略，状态由服务层在版本校验后更新。
     */
    @Log(title = "电气通上传记录忽略", businessType = BusinessType.UPDATE)
    @PreAuthorize("@ss.hasPermi('workContact:dqtUpload:handle')")
    @PostMapping("/{uploadId}/ignore")
    public AjaxResult ignore(@PathVariable Long uploadId, @RequestParam Integer expectedRevision,
            @Validated @RequestBody SfDqtUploadIgnoreRequest request)
    {
        uploadRecordService.ignoreUploadRecord(uploadId, expectedRevision, request, getUsername());
        return success();
    }

    private AjaxResult saveResult(int rows, SfDqtUploadRecord record)
    {
        AjaxResult result = toAjax(rows);
        if (rows > 0 && !record.isNotificationAvailable())
        {
            result.put("notificationWarning", "记录已保存，未生成提醒。请检查来源项目名称、台账 A/B 角和电气通提醒开关。");
        }
        return result;
    }

    /** 从可信登录态读取上传人名称快照。 */
    private String currentDisplayName()
    {
        SysUser user = getLoginUser().getUser();
        return user == null ? getUsername() : StringUtils.defaultIfBlank(user.getNickName(), getUsername());
    }

    /** 判断当前登录用户是否具备电气通处理职责。 */
    private boolean canHandle()
    {
        if (SecurityUtils.isAdmin(getUserId()))
        {
            return true;
        }
        Set<String> permissions = getLoginUser().getPermissions();
        return permissions != null && (permissions.contains("*:*:*") || permissions.contains(HANDLE_PERMISSION));
    }

    /**
     * 校验电气通关联仅可使用已实施的厂内联系单范围。
     * 输入：请求中的联系单范围；输出：无效范围时抛出业务异常。
     * 约束：供方范围尚未实施，不得通过直接接口绕过前端禁用状态。
     */
    private void validateInternalScope(Integer contactScope)
    {
        if (!Integer.valueOf(1).equals(contactScope))
        {
            throw new ServiceException(INTERNAL_SCOPE_ONLY_MESSAGE);
        }
    }
}
