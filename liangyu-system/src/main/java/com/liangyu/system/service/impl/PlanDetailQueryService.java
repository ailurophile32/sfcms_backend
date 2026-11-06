package com.liangyu.system.service.impl;

import java.util.List;
import org.springframework.beans.BeanUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import com.github.pagehelper.PageHelper;
import com.github.pagehelper.PageInfo;
import com.liangyu.common.constant.HttpStatus;
import com.liangyu.common.core.domain.BaseEntity;
import com.liangyu.common.core.page.TableDataInfo;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.system.domain.SfComponentPlanDetail;
import com.liangyu.system.domain.SfDispatchPlanDetail;
import com.liangyu.system.domain.vo.PlanDetailQueryRequest;
import com.liangyu.system.enums.SfDispatchPlanWitnessStatus;
import com.liangyu.system.mapper.SfComponentPlanMapper;
import com.liangyu.system.mapper.SfDispatchPlanMapper;
import com.liangyu.system.utils.PlanDetailFilters;

/** 当前计划内的服务端分页和候选查询；独立于写操作，保留原 GET 明细接口。 */
@Service
public class PlanDetailQueryService
{
    @Autowired
    private SfDispatchPlanMapper dispatchMapper;
    @Autowired
    private SfComponentPlanMapper componentMapper;

    /** 查询生产调度明细或其去重候选；所有条件在数据库分页前生效。 */
    public TableDataInfo dispatch(PlanDetailQueryRequest request, boolean options)
    {
        validate(request, options, true);
        if (dispatchMapper.selectDispatchPlanById(request.getPlanId()) == null)
            throw new ServiceException("生产调度计划不存在或已失效", HttpStatus.BAD_REQUEST);
        SfDispatchPlanDetail detail = new SfDispatchPlanDetail();
        prepare(request, detail, options, true);
        // 状态标签来自权威枚举，不能在 SQL 或前端复制业务映射。
        detail.getParams().put("statusOptions", SfDispatchPlanWitnessStatus.options());
        return page(request, options, () -> options
            ? dispatchMapper.selectDispatchPlanDetailFilterOptions(detail)
            : dispatchMapper.selectDispatchPlanDetailList(detail));
    }

    /** 查询部套件明细或其去重候选，始终验证计划有效性。 */
    public TableDataInfo component(PlanDetailQueryRequest request, boolean options)
    {
        validate(request, options, false);
        if (componentMapper.selectComponentPlanById(request.getPlanId()) == null)
            throw new ServiceException("部套件计划不存在或已失效", HttpStatus.BAD_REQUEST);
        SfComponentPlanDetail detail = new SfComponentPlanDetail();
        prepare(request, detail, options, false);
        return page(request, options, () -> options
            ? componentMapper.selectComponentPlanDetailFilterOptions(detail)
            : componentMapper.selectComponentPlanDetailList(detail));
    }

    private void validate(PlanDetailQueryRequest request, boolean options, boolean dispatch)
    {
        if (request == null || request.getPlanId() == null || request.getPlanId() <= 0)
            throw new ServiceException("请选择有效的当前计划", HttpStatus.BAD_REQUEST);
        if (!request.unknownFieldPaths("").isEmpty())
            throw new ServiceException("存在不支持的查询字段", HttpStatus.BAD_REQUEST);
        if (request.getPageNum() == null || request.getPageNum() < 1 || request.getPageSize() == null
            || request.getPageSize() < 1 || request.getPageSize() > 1000)
            throw new ServiceException("分页参数无效", HttpStatus.BAD_REQUEST);
        if (options) PlanDetailFilters.assertColumn(request.getColumnKey(), dispatch);
    }

    /** 只拷贝已有同名业务搜索字段；技术参数放 params，不进入落库实体字段。 */
    private void prepare(PlanDetailQueryRequest request, BaseEntity detail, boolean options, boolean dispatch)
    {
        BeanUtils.copyProperties(request, detail);
        PlanDetailFilters.apply(request.getColumnFilters(), detail.getParams(), dispatch, options ? request.getColumnKey() : null);
        PlanDetailFilters.order(request.getOrderByColumn(), request.getIsAsc(), detail.getParams(), dispatch);
        if (options)
        {
            detail.getParams().put("optionColumn", request.getColumnKey());
            detail.getParams().put("optionKeyword", request.getKeyword() == null ? "" : request.getKeyword().trim());
        }
    }

    /** 验证及计划读取完成后再启动 PageHelper，避免计划查询提前消费分页上下文。 */
    private TableDataInfo page(PlanDetailQueryRequest request, boolean options, java.util.function.Supplier<List<?>> query)
    {
        try
        {
            PageHelper.startPage(request.getPageNum(), options ? 20 : request.getPageSize()).setReasonable(false);
            List<?> rows = query.get();
            TableDataInfo result = new TableDataInfo(rows, new PageInfo<>(rows).getTotal());
            result.setCode(HttpStatus.SUCCESS);
            result.setMsg("查询成功");
            return result;
        }
        finally { PageHelper.clearPage(); }
    }
}
