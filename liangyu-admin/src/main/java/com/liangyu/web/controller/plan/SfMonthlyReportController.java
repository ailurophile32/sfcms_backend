package com.liangyu.web.controller.plan;

import com.liangyu.common.annotation.Log;
import com.liangyu.common.config.LiangYuConfig;
import com.liangyu.common.constant.HttpStatus;
import com.liangyu.common.core.controller.BaseController;
import com.liangyu.common.core.domain.AjaxResult;
import com.liangyu.common.enums.BusinessType;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.common.utils.DateUtils;
import com.liangyu.common.utils.file.FileUploadUtils;
import com.liangyu.common.utils.file.FileUtils;
import com.liangyu.framework.config.ServerConfig;
import com.liangyu.system.domain.SfMonthlyReport;
import com.liangyu.system.service.SfMonthlyReportDocumentService;
import com.liangyu.system.service.SfMonthlyReportService;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/**
 * 月报管理：月份列表、详情、新建（生成系统快照）、保存人工数据、刷新快照、来源附件上传与 Word 导出。
 * 权限点与菜单 SQL 的 statistics:monthlyReport 命名空间一致；打印/PDF 由前端渲染同一份详情。
 */
@RestController
@RequestMapping("/statistics/monthly-report")
public class SfMonthlyReportController extends BaseController
{
    private final SfMonthlyReportService reportService;
    private final SfMonthlyReportDocumentService documentService;
    private final ServerConfig serverConfig;

    public SfMonthlyReportController(SfMonthlyReportService reportService,
            SfMonthlyReportDocumentService documentService, ServerConfig serverConfig)
    {
        this.reportService = reportService;
        this.documentService = documentService;
        this.serverConfig = serverConfig;
    }

    /** 某年月报列表（不含快照与正文），供左侧月份列表使用。 */
    @PreAuthorize("@ss.hasPermi('statistics:monthlyReport:list')")
    @GetMapping("/list")
    public AjaxResult list(@RequestParam int year)
    {
        return success(reportService.list(year));
    }

    /** 月报详情：人工数据、驻厂人员、附件、解析后的系统快照与合同指标定义。 */
    @PreAuthorize("@ss.hasPermi('statistics:monthlyReport:query')")
    @GetMapping("/{reportId}")
    public AjaxResult getInfo(@PathVariable Long reportId)
    {
        return success(reportService.detail(reportId));
    }

    /** 同月份已有月报时返回已有ID（created=false），前端直接打开而不重复创建。 */
    @Log(title = "监造月报", businessType = BusinessType.INSERT)
    @PreAuthorize("@ss.hasPermi('statistics:monthlyReport:add')")
    @PostMapping
    public AjaxResult add(@RequestBody SfMonthlyReport report)
    {
        if (report == null) throw new ServiceException("请选择报告月份");
        return success(reportService.create(report.getReportYear(), report.getReportMonth(), getUsername()));
    }

    /** 保存人工数据、正文、附件与驻厂人员行，按 revision 拒绝并发覆盖；系统快照不随保存变化。 */
    @Log(title = "监造月报", businessType = BusinessType.UPDATE)
    @PreAuthorize("@ss.hasPermi('statistics:monthlyReport:edit')")
    @PutMapping
    public AjaxResult edit(@RequestBody SfMonthlyReport report)
    {
        return success(reportService.save(report, getUsername()));
    }

    /** 只重算系统快照；需带当前版本号，避免覆盖他人刚保存的内容。 */
    @Log(title = "监造月报系统数据", businessType = BusinessType.UPDATE)
    @PreAuthorize("@ss.hasPermi('statistics:monthlyReport:edit')")
    @PostMapping("/{reportId}/refresh")
    public AjaxResult refresh(@PathVariable Long reportId, @RequestParam Integer revision)
    {
        return success(reportService.refresh(reportId, revision, getUsername()));
    }

    /** 来源附件先上传到服务器，保存月报时再随 attachmentJson 落库。 */
    @Log(title = "监造月报附件", businessType = BusinessType.IMPORT)
    @PreAuthorize("@ss.hasPermi('statistics:monthlyReport:edit')")
    @PostMapping("/attachment/upload")
    public AjaxResult uploadAttachment(@RequestParam("file") MultipartFile file) throws Exception
    {
        reportService.validateAttachmentFile(file);
        FileUploadUtils.UploadedFile uploaded = FileUploadUtils.uploadOriginalNameWithPreview(
                LiangYuConfig.getUploadPath(), file, SfMonthlyReportService.ATTACHMENT_EXTENSIONS.toArray(String[]::new));
        String fileName = uploaded.getFileName();
        AjaxResult result = AjaxResult.success();
        result.put("url", serverConfig.getUrl() + fileName);
        result.put("fileName", fileName);
        result.put("previewFileName", uploaded.getPreviewFileName());
        result.put("originalFilename", file.getOriginalFilename());
        result.put("size", file.getSize());
        result.put("uploadBy", getUsername());
        result.put("uploadTime", DateUtils.getTime());
        return result;
    }

    /** 导出已保存内容；失败时重置响应返回JSON错误，避免浏览器把错误文本当成文档保存。 */
    @Log(title = "监造月报", businessType = BusinessType.EXPORT)
    @PreAuthorize("@ss.hasPermi('statistics:monthlyReport:export')")
    @PostMapping("/{reportId}/export")
    public Object export(HttpServletResponse response, @PathVariable Long reportId)
    {
        try
        {
            SfMonthlyReport report = reportService.detail(reportId);
            byte[] document = documentService.export(reportId);
            response.setContentType("application/vnd.openxmlformats-officedocument.wordprocessingml.document");
            FileUtils.setAttachmentResponseHeader(response,
                    report.getReportYear() + "年" + report.getReportMonth() + "月监造月报.docx");
            response.getOutputStream().write(document);
            return null;
        }
        catch (ServiceException | java.io.IOException exception)
        {
            response.reset();
            response.setStatus(HttpStatus.ERROR);
            return AjaxResult.error(exception.getMessage());
        }
    }
}
