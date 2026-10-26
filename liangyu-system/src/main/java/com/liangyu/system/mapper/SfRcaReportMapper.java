package com.liangyu.system.mapper;

import com.liangyu.system.domain.SfRcaReport;
import com.liangyu.system.domain.SfDictData;
import com.liangyu.system.domain.vo.SfRcaSourcePlanOptionVo;
import java.util.List;
import java.util.Map;
import org.apache.ibatis.annotations.Param;

/** RCA 报告主表和来源计划下拉的数据访问接口。 */
public interface SfRcaReportMapper
{
    /** 按完整结果集查询 RCA 列表，分页由 Controller 在 SQL 前启动。 */
    List<SfRcaReport> selectRcaReportList(SfRcaReport report);

    /** 按主键读取未删除 RCA 报告。 */
    SfRcaReport selectRcaReportById(Long reportId);

    /** 按工作联系单链路查询厂内见证计划关联的全部未删除 RCA。 */
    List<Map<String, Object>> selectLinkedRcasByInternalPlanId(@Param("internalPlanId") Long internalPlanId);

    /** 流程动作前加业务行锁，和实例行锁共同阻断并发推进。 */
    SfRcaReport selectRcaReportByIdForUpdate(Long reportId);

    /** 按报告编号查询未删除记录，用于唯一校验。 */
    SfRcaReport selectRcaReportByNo(String reportNo);

    /** 查询可归档到知识库的已关闭 RCA，selectedValue 用于编辑回显。 */
    List<SfRcaReport> selectKnowledgeCandidates(@Param("keyword") String keyword,
            @Param("selectedValue") Long selectedValue, @Param("offset") long offset,
            @Param("pageSize") int pageSize);

    /** 按稳定主键和字典类型读取启用项，业务名称只采用服务端快照。 */
    SfDictData selectEnabledRcaDictData(@Param("dictCode") Long dictCode, @Param("dictType") String dictType);

    /** 新增 RCA 草稿并回填主键。 */
    int insertRcaReport(SfRcaReport report);

    /** 更新 RCA 业务字段、流程摘要和分阶段 JSON。 */
    int updateRcaReport(SfRcaReport report);

    /** 批量逻辑删除服务层已经校验可删除的 RCA。 */
    int deleteRcaReportByIds(Long[] reportIds);

    /** 远程检索厂内见证计划，稳定 planId 作为下拉值。 */
    List<SfRcaSourcePlanOptionVo> selectSourcePlanOptions(@Param("keyword") String keyword,
            @Param("selectedValue") Long selectedValue, @Param("offset") long offset, @Param("pageSize") int pageSize);

    /** 查询厂内见证计划中的唯一项目名称。 */
    List<String> selectProjectOptions(@Param("keyword") String keyword,
            @Param("selectedValue") String selectedValue, @Param("offset") long offset, @Param("pageSize") int pageSize);

    /** 校验 RCA 项目名称确实来自见证计划台账。 */
    int countProjectName(@Param("projectName") String projectName);

    /** 查询厂内见证计划去重后的产品类型，并校验新选值。 */
    List<String> selectProductTypeOptions(@Param("keyword") String keyword,
            @Param("selectedValue") String selectedValue, @Param("offset") long offset, @Param("pageSize") int pageSize);

    int countProductType(@Param("productType") String productType);

    /** 按项目查询厂内见证计划工号，并返回可稳定关联的计划快照。 */
    List<Map<String, Object>> selectJobNoOptions(@Param("projectName") String projectName,
            @Param("keyword") String keyword, @Param("selectedValue") String selectedValue,
            @Param("offset") long offset, @Param("pageSize") int pageSize);

    /** 检索当前用户可见的非草稿联系单；分页和已选回显均受同一状态及权限约束。 */
    List<SfRcaSourcePlanOptionVo> selectWorkContactOptions(@Param("keyword") String keyword,
            @Param("selectedValue") Long selectedValue, @Param("offset") long offset, @Param("pageSize") int pageSize,
            @Param("currentUsername") String currentUsername, @Param("currentUserId") Long currentUserId,
            @Param("currentUserAdmin") boolean currentUserAdmin, @Param("params") Map<String, Object> params);
}
