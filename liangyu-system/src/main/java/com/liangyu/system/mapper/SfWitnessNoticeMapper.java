package com.liangyu.system.mapper;

import com.liangyu.system.domain.SfInternalWitnessPlan;
import com.liangyu.system.domain.SfSupplierWitnessPlan;
import com.liangyu.system.domain.SfWitnessNotice;
import com.liangyu.system.domain.vo.SfWitnessNoticeCandidatePlan;
import java.util.Date;
import java.util.List;
import java.util.Map;
import org.apache.ibatis.annotations.Param;

public interface SfWitnessNoticeMapper
{
    /** 新通知从旧厂内计划读取原版本序号，读取不补写历史计划。 */
    String selectNuclearPlanFormJson(Long sourcePlanId);

    java.util.List<Long> selectSupplierNoticeIds(@org.apache.ibatis.annotations.Param("ids") java.util.List<Long> ids);
    /** 同一重发链的未删除版本，按业务版本倒序。 */
    List<SfWitnessNotice> selectNoticeVersions(@Param("rootId") Long rootId);
    /** 来源行锁内分配版本；已删除草稿的版本号也不复用。 */
    int nextRevisionNo(@Param("rootId") Long rootId);

    List<SfWitnessNotice> selectWitnessNoticeList(SfWitnessNotice notice);

    /** 查询符合通知创建前置条件的厂内、供方统一候选计划。 */
    List<SfWitnessNoticeCandidatePlan> selectCandidateWitnessPlanList(SfWitnessNoticeCandidatePlan plan);

    SfWitnessNotice selectWitnessNoticeById(Long noticeId);

    /** 同一见证点其它有效通知是否已提交执行结论；同单反复办理不增加尝试次数。 */
    boolean hasPriorInternalExecution(@Param("internalPlanId") Long internalPlanId, @Param("noticeId") Long noticeId);

    SfWitnessNotice selectWitnessNoticeByIdForUpdate(Long noticeId);

    /** 按通知 ID 固定顺序锁定完整批次，不以客户端成员列表决定锁定范围。 */
    List<SfWitnessNotice> selectBatchNoticesForUpdate(@Param("batchId") String batchId);

    /** 集中写入通知最终版本，并返回数据库生成的更新时间，保证响应与落库事实一致。 */
    List<SfWitnessNotice> updateWitnessNotices(@Param("rows") List<SfWitnessNotice> rows);

    /** 按全部有效通知事实合并回写来源计划，保持手工关闭终态不被覆盖。 */
    int reconcileInternalPlanNotices(@Param("planIds") List<Long> planIds, @Param("updateBy") String updateBy);

    /** 查询厂内计划未取消的有效通知单，用于首节点草稿删除校验。 */
    SfWitnessNotice selectActiveWitnessNoticeByInternalPlanId(@Param("internalPlanId") Long internalPlanId);

    /** 查询厂内计划当前草稿或流程进行中的通知单。 */
    SfWitnessNotice selectOngoingWitnessNoticeByInternalPlanId(@Param("internalPlanId") Long internalPlanId);

    /** 查询厂内计划最新一条未删除通知单。 */
    SfWitnessNotice selectLatestWitnessNoticeByInternalPlanId(@Param("internalPlanId") Long internalPlanId);

    /** 统计计划下尚未关闭或终止的未删除通知，作为手工关闭的服务端最终校验。 */
    int countNonTerminalWitnessNoticesByInternalPlanId(@Param("internalPlanId") Long internalPlanId);

    /** 按当前页计划批量查询通知历史、进行中状态和最新通知。 */
    List<SfInternalWitnessPlan> selectInternalPlanNoticeSummaries(@Param("planIds") List<Long> planIds);

    /** 查询厂内见证计划详情页全部未删除关联通知单，按通知 ID 倒序。 */
    List<Map<String, Object>> selectLinkedNoticesByInternalPlanId(@Param("internalPlanId") Long internalPlanId);

    SfWitnessNotice selectActiveWitnessNoticeBySupplierPlanId(Long supplierPlanId);

    SfSupplierWitnessPlan selectSupplierWitnessPlanById(Long planId);

    /** 按供方计划的工号和项目查询唯一有效监造协议中的实际产品类型。 */
    String selectSupplierSourceProductType(@Param("planId") Long planId);

    /** 查询通知单关联的厂内见证计划实时展示信息。 */
    SfInternalWitnessPlan selectInternalWitnessPlanById(Long planId);

    /** 一次读取整批通知的来源计划展示信息，不改变来源关联。 */
    List<SfInternalWitnessPlan> selectInternalWitnessPlansByIds(@Param("planIds") List<Long> planIds);

    SfInternalWitnessPlan selectInternalWitnessPlanByIdForUpdate(Long planId);

    /** 读取本轮完整通知批次，不混入同一来源计划的历史轮次。 */
    List<SfWitnessNotice> selectBatchNotices(@Param("batchId") String batchId);

    /** 新一轮创建事务内绑定固定批次，客户端不能修改。 */
    int assignNoticeBatch(@Param("noticeId") Long noticeId, @Param("batchId") String batchId);

    /** 分页后批量补充任务所属批次，避免逐任务查询。 */
    List<Map<String, Object>> selectWorkflowBatchIds(@Param("instanceIds") List<Long> instanceIds,
            @Param("noticeFormKey") Integer noticeFormKey, @Param("planFormKey") Integer planFormKey);

    int insertWitnessNotice(SfWitnessNotice notice);

    int updateWitnessNotice(SfWitnessNotice notice);

    int deleteWitnessNoticeByIds(@Param("noticeIds") Long[] noticeIds, @Param("updateBy") String updateBy);

    /** 释放厂内计划历史终态通知单的技术唯一键，业务快照保持不变。 */
    int releaseTerminalInternalPlanActiveKeys(@Param("internalPlanId") Long internalPlanId);

    /** 确保进行中通知持有计划唯一键，由数据库唯一约束兜底并发重复。 */
    int ensureOngoingInternalPlanActiveKey(@Param("internalPlanId") Long internalPlanId,
            @Param("activeKey") String activeKey);

    int updateInternalWitnessNoticeLink(@Param("planId") Long planId, @Param("noticeDate") Date noticeDate,
            @Param("noticeNo") String noticeNo, @Param("planStatus") Integer planStatus,
            @Param("updateBy") String updateBy);

    int clearInternalWitnessNoticeLink(@Param("planId") Long planId, @Param("planStatus") Integer planStatus,
            @Param("updateBy") String updateBy);
}
