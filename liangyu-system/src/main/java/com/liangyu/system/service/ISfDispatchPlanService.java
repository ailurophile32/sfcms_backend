package com.liangyu.system.service;

import java.util.List;
import java.util.Map;
import org.springframework.web.multipart.MultipartFile;
import com.liangyu.system.domain.SfDispatchPlan;
import com.liangyu.system.domain.SfDispatchPlanDetail;

/**
 * 生产调度计划 Service。
 *
 * 功能职责：封装生产调度计划台账、制造作业计划明细、Excel 导入、复制草稿和软删除业务。
 * 输入：页面查询条件、台账/明细表单、Excel 文件、调度周期、纪要标题和当前操作人。
 * 输出：台账列表、明细列表、复制草稿、导入结果或数据库影响行数。
 * 约束：M-03 只维护前序计划数据，不创建见证计划、通知或现场执行记录。
 *
 * @author codex
 */
public interface ISfDispatchPlanService
{
    List<SfDispatchPlan> selectDispatchPlanList(SfDispatchPlan plan);

    SfDispatchPlan selectDispatchPlanById(Long planId);

    int insertDispatchPlan(SfDispatchPlan plan, String operName);

    int updateDispatchPlan(SfDispatchPlan plan, String operName);

    SfDispatchPlan copyDispatchPlan(Long planId);

    int deleteDispatchPlanByIds(Long[] planIds, String operName);

    List<SfDispatchPlanDetail> selectDispatchPlanDetailList(SfDispatchPlanDetail detail);

    SfDispatchPlanDetail selectDispatchPlanDetailById(Long detailId);

    int updateDispatchPlanDetail(SfDispatchPlanDetail detail, String operName);

    int deleteDispatchPlanDetailByIds(Long[] detailIds, String operName);

    Map<String, Object> importDispatchPlan(MultipartFile file, String planCycle, String meetingTitle, String operName);
}
