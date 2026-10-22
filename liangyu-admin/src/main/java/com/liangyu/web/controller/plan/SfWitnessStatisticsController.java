package com.liangyu.web.controller.plan;

import com.liangyu.common.annotation.Log;
import com.liangyu.common.constant.HttpStatus;
import com.liangyu.common.core.controller.BaseController;
import com.liangyu.common.core.domain.AjaxResult;
import com.liangyu.common.core.page.TableDataInfo;
import com.liangyu.common.enums.BusinessType;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.common.utils.file.FileUtils;
import com.liangyu.framework.web.service.PermissionService;
import com.liangyu.system.enums.SfWitnessProductClass;
import com.liangyu.system.service.SfStatisticsDashboardService;
import com.liangyu.system.service.SfStatisticsMonthlyReportService;
import com.liangyu.system.service.SfWitnessStatisticsService;
import jakarta.servlet.http.HttpServletResponse;
import java.util.Map;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 统计分析入口：看板聚合、双主体见证明细与PDF月报；汇总和明细分别鉴权，来源接口继续独立鉴权。 */
@RestController
@RequestMapping("/statistics")
public class SfWitnessStatisticsController extends BaseController
{
    private final SfWitnessStatisticsService service;
    private final SfStatisticsDashboardService dashboardService;
    private final SfStatisticsMonthlyReportService reportService;
    private final PermissionService permissionService;

    public SfWitnessStatisticsController(SfWitnessStatisticsService service,
            SfStatisticsDashboardService dashboardService, SfStatisticsMonthlyReportService reportService,
            PermissionService permissionService)
    {
        this.service = service;
        this.dashboardService = dashboardService;
        this.reportService = reportService;
        this.permissionService = permissionService;
    }

    /** 提供可用操作；现有来源查询权限控制下钻，不新增隐式角色授权。 */
    @PreAuthorize("@ss.hasPermi('statistics:list')")
    @GetMapping("/internal-witness/capabilities")
    public AjaxResult capabilities()
    {
        return success(Map.of("canViewDetails", permissionService.hasPermi("planManagement:internalWitnessPlan:query"),
                "canViewNotice", permissionService.hasPermi("planManagement:witnessNotice:query")));
    }

    /** 查询汇总与同期间趋势；只允许统计菜单授权用户访问。 */
    @PreAuthorize("@ss.hasPermi('statistics:list')")
    @GetMapping("/internal-witness/summary")
    public AjaxResult summary(@RequestParam int year, @RequestParam(required = false) Integer month)
    {
        return success(service.summary(year, month));
    }

    /** 下钻须同时具有统计与厂内计划查询权限，不能凭可见汇总获取记录。 */
    @PreAuthorize("@ss.hasPermi('statistics:list') and @ss.hasPermi('planManagement:internalWitnessPlan:query')")
    @GetMapping("/internal-witness/details")
    public TableDataInfo details(@RequestParam int year, @RequestParam(required = false) Integer month,
            @RequestParam(required = false) Integer productClass, @RequestParam(required = false) String productType,
            @RequestParam(defaultValue = "false") boolean issuesOnly,
            @RequestParam(defaultValue = "1") int pageNum, @RequestParam(defaultValue = "20") int pageSize,
            @RequestParam(required = false) String orderByColumn, @RequestParam(required = false) String isAsc)
    {
        var subject = SfWitnessStatisticsService.Subject.INTERNAL;
        return table(service.details(subject, filter(year, month, subject, productClass), productType, issuesOnly,
                pageNum, pageSize, orderByColumn, isAsc));
    }

    /** 兼容直接调用控制器方法的既有测试与内部适配器。 */
    TableDataInfo details(int year, Integer month, Integer productClass, String productType,
            boolean issuesOnly, int pageNum, int pageSize)
    {
        return details(year, month, productClass, productType, issuesOnly, pageNum, pageSize, null, null);
    }

    /** 总览汇总不暴露来源记录。 */
    @PreAuthorize("@ss.hasPermi('statistics:list')")
    @GetMapping("/witness/overview")
    public AjaxResult overview(@RequestParam int year, @RequestParam(required = false) Integer month)
    {
        return success(service.overview(year, month));
    }

    /** 有效计划存量与结果分布，全部时间，不与月度见证量混用。 */
    @PreAuthorize("@ss.hasPermi('statistics:list')")
    @GetMapping("/witness/stock")
    public AjaxResult stock()
    {
        return success(service.stock());
    }

    /** 供方下钻能力独立于厂内授权。 */
    @PreAuthorize("@ss.hasPermi('statistics:list')")
    @GetMapping("/supplier-witness/capabilities")
    public AjaxResult supplierCapabilities()
    {
        return success(Map.of("canViewDetails", permissionService.hasPermi("planManagement:supplierWitnessPlan:query"),
                "canViewNotice", permissionService.hasPermi("planManagement:witnessNotice:query")));
    }

    /** 供方汇总复用已确认见证量口径。 */
    @PreAuthorize("@ss.hasPermi('statistics:list')")
    @GetMapping("/supplier-witness/summary")
    public AjaxResult supplierSummary(@RequestParam int year, @RequestParam(required = false) Integer month)
    {
        return success(service.summary(SfWitnessStatisticsService.Subject.SUPPLIER, year, month));
    }

    /** 供方明细同时校验统计与供方来源查询授权。 */
    @PreAuthorize("@ss.hasPermi('statistics:list') and @ss.hasPermi('planManagement:supplierWitnessPlan:query')")
    @GetMapping("/supplier-witness/details")
    public TableDataInfo supplierDetails(@RequestParam int year, @RequestParam(required = false) Integer month,
            @RequestParam(required = false) Integer productClass, @RequestParam(required = false) String productType,
            @RequestParam(defaultValue = "false") boolean issuesOnly,
            @RequestParam(defaultValue = "1") int pageNum, @RequestParam(defaultValue = "20") int pageSize,
            @RequestParam(required = false) String orderByColumn, @RequestParam(required = false) String isAsc)
    {
        var subject = SfWitnessStatisticsService.Subject.SUPPLIER;
        return table(service.details(subject, filter(year, month, subject, productClass), productType, issuesOnly,
                pageNum, pageSize, orderByColumn, isAsc));
    }

    /** 兼容直接调用控制器方法的既有测试与内部适配器。 */
    TableDataInfo supplierDetails(int year, Integer month, Integer productClass, String productType,
            boolean issuesOnly, int pageNum, int pageSize)
    {
        return supplierDetails(year, month, productClass, productType, issuesOnly, pageNum, pageSize, null, null);
    }

    /** 看板一次返回全部数字；各模块按来源列表权限决定是否计算，下钻能力随结果返回。 */
    @PreAuthorize("@ss.hasPermi('statistics:list')")
    @GetMapping("/dashboard")
    public AjaxResult dashboard(@RequestParam int year, @RequestParam(required = false) Integer month,
            @RequestParam(required = false) String subject, @RequestParam(required = false) Integer productClass)
    {
        return success(dashboardService.dashboard(filter(year, month, subject(subject), productClass), access(),
                getUsername(), getUserId()));
    }

    /**
     * 按当前筛选导出PDF月报；与看板同一聚合结果，日期待核对清单仍受主体来源查询权限约束。
     * 失败时重置响应返回JSON错误，避免浏览器把错误文本当成PDF保存。
     */
    @Log(title = "统计分析月报", businessType = BusinessType.EXPORT)
    @PreAuthorize("@ss.hasPermi('statistics:list')")
    @PostMapping("/monthly-report/export")
    public Object exportMonthlyReport(HttpServletResponse response, @RequestParam int year,
            @RequestParam(required = false) Integer month, @RequestParam(required = false) String subject,
            @RequestParam(required = false) Integer productClass)
    {
        try
        {
            byte[] pdf = reportService.export(filter(year, month, subject(subject), productClass), access(),
                    getUsername(), getUserId());
            String fileName = "监造管理月报-" + year + (month == null ? "年" : "年" + month + "月") + ".pdf";
            response.setContentType("application/pdf");
            FileUtils.setAttachmentResponseHeader(response, fileName);
            response.getOutputStream().write(pdf);
            return null;
        }
        catch (ServiceException | java.io.IOException exception)
        {
            response.reset();
            response.setStatus(HttpStatus.ERROR);
            return AjaxResult.error(exception.getMessage());
        }
    }

    /** 主体参数只接受 internal/supplier，空值表示全部；非法值直接拒绝而不是静默当成全部。 */
    private static SfWitnessStatisticsService.Subject subject(String value)
    {
        if (value == null || value.isBlank()) return null;
        return switch (value)
        {
            case "internal" -> SfWitnessStatisticsService.Subject.INTERNAL;
            case "supplier" -> SfWitnessStatisticsService.Subject.SUPPLIER;
            default -> throw new ServiceException("见证主体只能为厂内或供方", HttpStatus.BAD_REQUEST);
        };
    }

    /** 产品分类只接受常规/核电编码，非法值拒绝而不是退化为“全部”，避免看板与导出显示错误范围。 */
    private static SfWitnessStatisticsService.Filter filter(int year, Integer month,
            SfWitnessStatisticsService.Subject subject, Integer productClass)
    {
        SfWitnessProductClass resolved = SfWitnessProductClass.fromCode(productClass);
        if (productClass != null && resolved == null)
            throw new ServiceException("产品分类只能为常规或核电", HttpStatus.BAD_REQUEST);
        return new SfWitnessStatisticsService.Filter(year, month, subject, resolved);
    }

    /** 统计菜单权限只开放聚合数字；模块数字与明细分别沿用来源台账的列表/查询权限。 */
    private SfStatisticsDashboardService.Access access()
    {
        return new SfStatisticsDashboardService.Access(
                permissionService.hasPermi("planManagement:internalWitnessPlan:query"),
                permissionService.hasPermi("planManagement:supplierWitnessPlan:query"),
                permissionService.hasPermi("planManagement:witnessNotice:query"),
                permissionService.hasPermi("workContact:internalContact:list"),
                permissionService.hasPermi("planManagement:rca:list"));
    }

    private TableDataInfo table(SfWitnessStatisticsService.Details result)
    {
        // 没有通知查询权限时不返回其编号和ID；计划明细仍可按自身授权查看。
        var rows = permissionService.hasPermi("planManagement:witnessNotice:query") ? result.rows()
                : result.rows().stream().map(SfWitnessStatisticsService.Detail::withoutNotices).toList();
        TableDataInfo table = new TableDataInfo(rows, result.total());
        table.setCode(200);
        table.setMsg("查询成功");
        return table;
    }
}
