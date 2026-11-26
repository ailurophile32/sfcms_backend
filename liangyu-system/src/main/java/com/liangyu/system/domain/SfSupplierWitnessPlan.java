package com.liangyu.system.domain;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.liangyu.common.annotation.Excel;
import com.liangyu.common.config.serializer.FlexibleDateDeserializer;
import com.liangyu.common.core.domain.BaseEntity;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.Date;
import java.util.List;
import java.util.Map;
import lombok.Data;
import lombok.EqualsAndHashCode;
import tools.jackson.databind.annotation.JsonDeserialize;

/**
 * 供方见证计划对象 sf_supplier_witness_plan。
 *
 * 职责：保存独立维护的供方见证台账快照、轻量状态及当前有效通知关联。
 * 约束：是否可编辑由当前有效通知关联计算，不使用永久锁定字段。
 */
@Data
@EqualsAndHashCode(callSuper = true)
public class SfSupplierWitnessPlan extends BaseEntity
{
    private static final long serialVersionUID = 1L;

    @Excel(name = "供方见证计划ID", type = Excel.Type.IMPORT)
    private Long planId;

    private Boolean hasLinkedWorkContact;

    private List<Map<String, Object>> linkedWorkContacts;

    @Size(max = 100, message = "产品类型长度不能超过100个字符")
    private String productType;
    private Long sourcePlanId;
    private String sourceRowKey;
    private String sourceSnapshotJson;

    /** 来源核电质量计划明细序号，只读快照，不参与旧Excel模板。 */
    private String serialNo;

    public String getSourcePlanLabel()
    {
        if (sourceSnapshotJson == null || sourceSnapshotJson.isBlank()) return null;
        try
        {
            var snapshot = com.alibaba.fastjson2.JSON.parseObject(sourceSnapshotJson);
            return snapshot.getString("planNo") + " / " + snapshot.getString("revision");
        }
        catch (RuntimeException ignored) { return null; }
    }

    private Boolean hasReissueDraft;

    /** 待重发用于列表整行提示，草稿保存期间仍保留。 */
    public boolean getRequiresReissue()
    {
        return Integer.valueOf(com.liangyu.system.enums.SfSupplierWitnessPlanStatus.REISSUE_REQUIRED.getCode()).equals(planStatus);
    }


    /** 未删除记录唯一键，软删除时置空。 */
    private String activeKey;

    @Excel(name = "项目工号", importAliases = {"工号"})
    @NotBlank(message = "项目工号不能为空")
    @Size(max = 100, message = "项目工号长度不能超过100个字符")
    private String jobNo;

    @Excel(name = "项目名称", importAliases = {"项目"})
    @Size(max = 200, message = "项目长度不能超过200个字符")
    private String projectName;

    @Excel(name = "计划依据类型", readConverterExp = "0=监造协议已签订,1=监造协议待签订,2=监造协议洽谈中,3=无监造,4=核电MQCP,5=项目MPP，由服务事业部负责,6=预投工号，事业部负责")
    private Integer planBasis;

    @Excel(name = "部件名称")
    @NotBlank(message = "部件名称不能为空")
    @Size(max = 100, message = "部件名称长度不能超过100个字符")
    private String componentName;

    @Excel(name = "工序名称", importAliases = {"工序"})
    @Size(max = 100, message = "工序名称长度不能超过100个字符")
    private String planProcess;

    /** 工序业务字典展示标签，仅用于响应和导出。 */
    private String planProcessLabel;

    @Excel(name = "见证点")
    @NotBlank(message = "见证点不能为空")
    @Size(max = 100, message = "见证点长度不能超过100个字符")
    private String witnessPoint;

    /** 见证点业务字典展示标签，仅用于响应和导出。 */
    private String witnessPointLabel;

    @Excel(name = "计划见证日期", dateFormat = "yyyy-MM-dd")
    @JsonFormat(pattern = "yyyy-MM-dd", timezone = "GMT+8")
    @JsonDeserialize(using = FlexibleDateDeserializer.class)
    private Date plannedWitnessDate;

    @Excel(name = "提前通知天数")
    private Integer noticeDays;

    @Excel(name = "提前通知日期", dateFormat = "yyyy-MM-dd")
    @JsonFormat(pattern = "yyyy-MM-dd", timezone = "GMT+8")
    @JsonDeserialize(using = FlexibleDateDeserializer.class)
    private Date noticeDate;

    @Excel(name = "负责人")
    @Size(max = 64, message = "负责人长度不能超过64个字符")
    private String ownerName;

    private Integer witnessResult;
    @Excel(name = "见证状态")
    private String witnessResultLabel;

    @Excel(name = "供方名称", importAliases = {"供方"})
    @Size(max = 200, message = "供方长度不能超过200个字符")
    private String supplierName;

    @Excel(name = "供方联系人")
    @Size(max = 64, message = "供方联系人长度不能超过64个字符")
    private String supplierContact;

    @Excel(name = "供方联系电话")
    @Size(max = 50, message = "供方联系电话长度不能超过50个字符")
    private String supplierPhone;

    @Excel(name = "监理单位")
    @Size(max = 200, message = "监理单位长度不能超过200个字符")
    private String supervisionUnit;

    @Excel(name = "监理方代表")
    @Size(max = 64, message = "监理方代表长度不能超过64个字符")
    private String supervisionRepresentative;

    @Excel(name = "监理联系电话")
    @Size(max = 50, message = "监理联系电话长度不能超过50个字符")
    private String supervisionPhone;

    @Excel(name = "采购条线负责人")
    @Size(max = 64, message = "采购条线负责人长度不能超过64个字符")
    private String purchaseOwnerName;

    @Excel(name = "产品入库日期", importAliases = {"产品入库期"}, dateFormat = "yyyy-MM-dd")
    @JsonFormat(pattern = "yyyy-MM-dd", timezone = "GMT+8")
    @JsonDeserialize(using = FlexibleDateDeserializer.class)
    private Date productStorageDate;

    private Integer mqcpFlag;
    @Excel(name = "是否已上MQCP平台")
    private String mqcpFlagLabel;

    private Integer isNuclear;
    @Excel(name = "是否核电")
    private String isNuclearLabel;

    private Integer planStatus;
    @Excel(name = "计划状态")
    private String planStatusLabel;

    /** 当前仍有效、因此锁定计划内容的通知单ID。 */
    private Long currentNoticeId;
    private String currentNoticeNo;
    private Integer noticeVersion;

    @JsonFormat(pattern = "yyyy-MM-dd", timezone = "GMT+8")
    @JsonDeserialize(using = FlexibleDateDeserializer.class)
    private Date actualWitnessDate;

    @Size(max = 500, message = "异常说明长度不能超过500个字符")
    private String exceptionNote;

    /** 乐观锁版本；更新和状态动作均要求请求版本与数据库一致。 */
    private Integer version;
    private String delFlag;

    /** 后端权威可编辑标记，仅用于响应。 */
    private Boolean editable;
    private String readonlyReason;

    /** 列表普通搜索关键字，仅用于查询。 */
    private String filter;
    private Long[] planIds;
}
