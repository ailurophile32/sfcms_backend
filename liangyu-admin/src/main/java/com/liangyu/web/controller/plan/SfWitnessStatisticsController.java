package com.liangyu.web.controller.plan;

import com.liangyu.common.constant.HttpStatus;
import com.liangyu.common.core.controller.BaseController;
import com.liangyu.common.core.domain.AjaxResult;
import com.liangyu.common.core.page.TableDataInfo;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.framework.web.service.PermissionService;
import com.liangyu.system.enums.SfWitnessProductClass;
import com.liangyu.system.service.SfStatisticsBoardService;
import com.liangyu.system.service.SfWitnessStatisticsService;
import java.util.Map;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 统计分析入口：月度看板聚合与客户见证/在制机组下钻；汇总和明细分别鉴权，来源接口继续独立鉴权。 */
@RestController
@RequestMapping("/statistics")
public class SfWitnessStatisticsController extends BaseController
{
    private final SfWitnessStatisticsService service;
    private final SfStatisticsBoardService boardService;
    private final PermissionService permissionService;

    public SfWitnessStatisticsController(SfWitnessStatisticsService service, SfStatisticsBoardService boardService,
            PermissionService permissionService)
    {
        this.service = service;
        this.boardService = boardService;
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

    /** 看板筛选与下钻选项（产品分类、容量档、见证结果），只含枚举文案不含业务数据。 */
    @PreAuthorize("@ss.hasPermi('statistics:list')")
    @GetMapping("/board/meta")
    public AjaxResult boardMeta()
    {
        return success(SfStatisticsBoardService.meta());
    }

    /** 看板一次返回统计月全部数字；联系单/RCA 按来源列表权限决定是否计算，下钻能力随结果返回。 */
    @PreAuthorize("@ss.hasPermi('statistics:list')")
    @GetMapping("/board")
    public AjaxResult board(@RequestParam int year, @RequestParam int month,
            @RequestParam(required = false) Integer productClass)
    {
        return success(boardService.board(year, month, productClass, access(), getUsername(), getUserId()));
    }

    /**
     * 客户见证点下钻：只返回有来源计划查询权限的主体，两个主体都无权限时拒绝，
     * 不能凭可见汇总获取记录。
     */
    @PreAuthorize("@ss.hasPermi('statistics:list') and @ss.hasAnyPermi('planManagement:internalWitnessPlan:query,planManagement:supplierWitnessPlan:query')")
    @GetMapping("/board/witness-details")
    public TableDataInfo boardWitnessDetails(@RequestParam int year, @RequestParam int month,
            @RequestParam(defaultValue = "false") boolean cumulative,
            @RequestParam(required = false) Integer productClass, @RequestParam(required = false) String result,
            @RequestParam(required = false) Integer capacityBand,
            @RequestParam(defaultValue = "false") boolean issuesOnly, @RequestParam(required = false) String keyword,
            @RequestParam(defaultValue = "1") int pageNum, @RequestParam(defaultValue = "20") int pageSize,
            @RequestParam(required = false) String orderByColumn, @RequestParam(required = false) String isAsc)
    {
        var page = boardService.witnessDetails(new SfStatisticsBoardService.WitnessQuery(year, month, cumulative,
                productClass, result, capacityBand, issuesOnly, keyword, pageNum, pageSize, orderByColumn, isAsc),
                access());
        return pageTable(page.rows(), page.total());
    }

    /** 在制机组下钻同时要求生产调度计划查询权限，工号明细来自调度台账。 */
    @PreAuthorize("@ss.hasPermi('statistics:list') and @ss.hasPermi('planManagement:productionSchedule:query')")
    @GetMapping("/board/unit-details")
    public TableDataInfo boardUnitDetails(@RequestParam int year, @RequestParam int month,
            @RequestParam(required = false) Integer productClass, @RequestParam(required = false) Integer capacityBand,
            @RequestParam(required = false) String keyword, @RequestParam(defaultValue = "1") int pageNum,
            @RequestParam(defaultValue = "20") int pageSize)
    {
        var page = boardService.unitDetails(year, month, productClass, capacityBand, keyword, pageNum, pageSize);
        return pageTable(page.rows(), page.total());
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

    /** 统计菜单权限只开放聚合数字；明细与模块数字分别沿用来源台账的查询/列表权限。 */
    private SfStatisticsBoardService.Access access()
    {
        return new SfStatisticsBoardService.Access(
                permissionService.hasPermi("planManagement:internalWitnessPlan:query"),
                permissionService.hasPermi("planManagement:supplierWitnessPlan:query"),
                permissionService.hasPermi("workContact:internalContact:list"),
                permissionService.hasPermi("planManagement:rca:list"),
                permissionService.hasPermi("planManagement:productionSchedule:query"));
    }

    private static TableDataInfo pageTable(java.util.List<?> rows, long total)
    {
        TableDataInfo table = new TableDataInfo(rows, total);
        table.setCode(200);
        table.setMsg("查询成功");
        return table;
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
