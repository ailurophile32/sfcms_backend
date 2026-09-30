package com.liangyu.web.controller.plan;

import com.liangyu.common.core.controller.BaseController;
import com.liangyu.common.core.domain.AjaxResult;
import com.liangyu.common.core.page.TableDataInfo;
import com.liangyu.framework.web.service.PermissionService;
import com.liangyu.system.service.SfWitnessStatisticsService;
import java.util.Map;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 统计菜单双主体见证量入口；汇总和明细分别鉴权，来源接口继续独立鉴权。 */
@RestController
@RequestMapping("/statistics")
public class SfWitnessStatisticsController extends BaseController
{
    private final SfWitnessStatisticsService service;
    private final PermissionService permissionService;

    public SfWitnessStatisticsController(SfWitnessStatisticsService service, PermissionService permissionService)
    {
        this.service = service;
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
            @RequestParam(defaultValue = "false") boolean issuesOnly,
            @RequestParam(defaultValue = "1") int pageNum, @RequestParam(defaultValue = "20") int pageSize)
    {
        var result = service.details(year, month, issuesOnly, pageNum, pageSize);
        return table(result);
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
            @RequestParam(defaultValue = "false") boolean issuesOnly,
            @RequestParam(defaultValue = "1") int pageNum, @RequestParam(defaultValue = "20") int pageSize)
    {
        return table(service.details(SfWitnessStatisticsService.Subject.SUPPLIER, year, month, issuesOnly, pageNum, pageSize));
    }

    private TableDataInfo table(SfWitnessStatisticsService.Details result)
    {
        // 没有通知查询权限时不返回其编号和ID；计划明细仍可按自身授权查看。
        var rows = permissionService.hasPermi("planManagement:witnessNotice:query") ? result.rows()
                : result.rows().stream().map(row -> new SfWitnessStatisticsService.Detail(row.planId(), row.jobNo(),
                        row.projectName(), row.componentName(), row.witnessPoint(), row.resultLabel(),
                        row.executionDate(), row.dateIssue(), java.util.List.of())).toList();
        TableDataInfo table = new TableDataInfo(rows, result.total());
        table.setCode(200);
        table.setMsg("查询成功");
        return table;
    }
}
