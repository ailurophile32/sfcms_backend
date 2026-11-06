package com.liangyu.system.mapper;

import java.util.List;
import java.util.Map;
import org.apache.ibatis.annotations.Param;
import com.liangyu.system.domain.SfDispatchPlanDetail;
import com.liangyu.system.domain.SfComponentPlanDetail;

/** 两类计划确认导入的批量读取、行锁及受保护同步；不参与普通页面保存。 */
public interface SfPlanImportSyncMapper
{
    /** 在事务内串行化两类导入，保证跨模块最新基准判定一致。 */
    void lockImports();
    /** 锁定作为比较基准的原始明细，防止确认期间被普通编辑接口改写。 */
    List<Long> lockRows(@Param("menu") String menu, @Param("planId") Long planId);
    /** 批量更新已确认的协议产品类型。 */
    int updateAgreementTypes(@Param("rows") List<Map<String, Object>> rows, @Param("operName") String operName);
    /** 批量更新带状态保护条件的见证快照。 */
    int updateWitnesses(@Param("rows") List<Map<String, Object>> rows, @Param("operName") String operName);
    /** 批量逻辑删除仍满足保护条件的见证计划。 */
    int deleteWitnesses(@Param("ids") List<Long> ids, @Param("operName") String operName);
    /** 同一次查询取得两类最新成功导入标识。 */
    Map<String, Object> selectLatestPlanIds();
    /** 返回原始导入字段，避免展示补空值改写历史事实。 */
    List<Map<String, Object>> selectRows(@Param("menu") String menu, @Param("planId") Long planId);
    /** 读取本轮工号内的有效协议及完整版本事实。 */
    List<Map<String, Object>> selectAgreements(@Param("jobNos") List<String> jobNos);
    /** 同时读取流程和通知单保护事实，禁止按前端状态猜测是否可同步。 */
    List<Map<String, Object>> selectWitnessPlans(@Param("jobNos") List<String> jobNos);
    /** 只读取产品类型去重集合，不搬运模板明细。 */
    List<String> selectTemplateProductTypes();
    /** 按固定顺序锁定本轮协议，确认后重新读取版本。 */
    List<Long> lockAgreements(@Param("jobNos") List<String> jobNos);
    /** 按固定顺序锁定本轮见证计划，配合条件更新阻止状态穿透。 */
    List<Long> lockWitnessPlans(@Param("jobNos") List<String> jobNos);
    /** 批量落库已校验的生产调度明细。 */
    int insertDispatchRows(@Param("rows") List<SfDispatchPlanDetail> rows, @Param("planId") Long planId, @Param("operName") String operName);
    /** 批量落库已校验的部套件明细。 */
    int insertComponentRows(@Param("rows") List<SfComponentPlanDetail> rows, @Param("planId") Long planId, @Param("operName") String operName);
    /** 工号唯一的新协议先以不完整草稿入库，普通保存仍执行完整校验。 */
    int insertDrafts(@Param("rows") List<Map<String, Object>> rows, @Param("operName") String operName, @Param("fileName") String fileName);
}
