package com.liangyu.web.controller.system;

import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import org.springframework.http.ResponseEntity;
import com.github.pagehelper.PageHelper;
import com.liangyu.common.core.controller.BaseController;
import com.liangyu.common.core.domain.AjaxResult;
import com.liangyu.common.core.page.TableDataInfo;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.system.domain.vo.AuthAuditQuery;
import com.liangyu.system.domain.vo.AuthAuditExportRequest;
import com.liangyu.system.service.SysAuthAuditService;

/** 认证审计管理只读入口；列表/详情共用查看权限，导出还须独立授权。 */
@RestController
@RequestMapping("/system/auth-audit")
@RequiredArgsConstructor
public class SysAuthAuditController extends BaseController
{
    private final SysAuthAuditService service;

    /** 按已校验条件分页，不使用请求中的原始 SQL 排序。 */
    @PreAuthorize("@ss.hasPermi('system:authAudit:list')")
    @GetMapping("/list")
    public TableDataInfo list(AuthAuditQuery query, @RequestParam(defaultValue="1") int pageNum,
        @RequestParam(defaultValue="20") int pageSize)
    {
        if (pageNum <= 0 || pageSize <= 0) throw new ServiceException("分页参数必须为正整数",400);
        if (pageSize > 1000) throw new ServiceException("每页最多查询1000条日志",400);
        query.setAuditIds(null);
        service.prepareQuery(query);
        try {
            PageHelper.startPage(pageNum, pageSize);
            return getDataTable(service.list(query));
        } finally { PageHelper.clearPage(); }
    }

    /** 返回单条审计快照。 */
    @PreAuthorize("@ss.hasPermi('system:authAudit:list')")
    @GetMapping("/{auditId}")
    public AjaxResult detail(@PathVariable Long auditId) { return AjaxResult.success(service.detail(auditId)); }

    /** 提供列表展示及筛选所需枚举。 */
    @PreAuthorize("@ss.hasPermi('system:authAudit:list')")
    @GetMapping("/options")
    public AjaxResult options() { return AjaxResult.success(service.options()); }

    /** 全部/所选当前视图 Excel 导出，均受查看与导出权限约束。 */
    @PreAuthorize("@ss.hasPermi('system:authAudit:list') and @ss.hasPermi('system:authAudit:export')")
    @PostMapping("/export")
    public void export(HttpServletResponse response, @RequestBody(required=false) AuthAuditExportRequest request)
    {
        service.export(response, request);
    }

    /** 参数及记录不可查错误保持统一响应，供页面和下载错误提示读取。 */
    @ExceptionHandler(ServiceException.class)
    public ResponseEntity<AjaxResult> error(ServiceException e)
    {
        int status = e.getCode() == null ? 500 : e.getCode();
        return ResponseEntity.status(status).body(AjaxResult.error(status, e.getMessage()));
    }
}
