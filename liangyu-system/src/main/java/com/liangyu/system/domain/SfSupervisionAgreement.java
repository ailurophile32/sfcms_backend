package com.liangyu.system.domain;

import java.util.Date;
import com.fasterxml.jackson.annotation.JsonFormat;
import com.liangyu.common.annotation.Excel;
import com.liangyu.common.annotation.Excel.ColumnType;
import com.liangyu.common.annotation.Excel.Type;
import com.liangyu.common.config.serializer.FlexibleDateDeserializer;
import com.liangyu.common.core.domain.BaseEntity;
import com.liangyu.system.enums.BusinessYesNo;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;
import tools.jackson.databind.annotation.JsonDeserialize;

/**
 * 监造协议台账对象 sf_supervision_agreement。
 *
 * 功能职责：承载厂内工号、项目、协议签订、监理方、见证点数量和附件来源等台账字段。
 * 输入：页面表单、列表筛选条件和 Excel 导入行数据。
 * 输出：台账列表、详情、导出 Excel 行数据和后续业务风险识别依据。
 * 约束：有效台账按厂内工号及容量全局唯一，产品类型必须来自当前有效见证点模板。
 *
 * @author codex
 */
@Data
public class SfSupervisionAgreement extends BaseEntity
{
    private static final long serialVersionUID = 1L;

    /** 监造协议台账ID */
    @Excel(name = "台账ID", cellType = ColumnType.NUMERIC, type = Type.EXPORT)
    private Long agreementId;

    /** 维护状态：0待完善草稿，1已完善；普通保存由后端确定。 */
    private Integer maintenanceStatus;

    /** 列表、详情及导出共用后端维护状态名称，普通保存完成后为已完善。 */
    public String getMaintenanceStatusLabel()
    {
        return Integer.valueOf(0).equals(maintenanceStatus) ? "待完善草稿" : "已完善";
    }

    /** 厂内工号及容量；允许为空（存 NULL），有值时在有效台账中全局唯一。 */
    @Excel(name = "厂内工号及容量", comment = "可填；有值时作为有效监造协议和导入覆盖的唯一识别口径，为空时每行均新增。")
    @Size(max = 100, message = "厂内工号及容量长度不能超过100个字符")
    private String factoryJobNoCapacity;

    /** 排产情况（P1） */
    @Excel(name = "排产情况（P1）", dateFormat = "yyyy-MM-dd", comment = "填写日期格式 yyyy-MM-dd。")
    @JsonFormat(pattern = "yyyy-MM-dd", timezone = "GMT+8")
    @JsonDeserialize(using = FlexibleDateDeserializer.class)
    private Date scheduleP1;

    /** 见证点模板产品类型 */
    @Excel(name = "产品类型", comment = "必填，仅可填写当前有效见证点模板中的产品类型。")
    @NotBlank(message = "产品类型不能为空")
    @Size(max = 100, message = "产品类型长度不能超过100个字符")
    private String productType;

    /** 是否核电（0否 1是）；由用户维护，厂内见证计划从监造协议选取时按此带出。 */
    @Excel(name = "是否核电", readConverterExp = "0=否,1=是", comment = "可填：是、否；不填按否。")
    @Min(value = 0, message = "是否核电只能为0或1")
    @Max(value = 1, message = "是否核电只能为0或1")
    private Integer isNuclear;

    /** 项目名称 */
    @Excel(name = "项目名称", comment = "必填。")
    @NotBlank(message = "项目名称不能为空")
    @Size(max = 200, message = "项目名称长度不能超过200个字符")
    private String projectName;

    /** 合同号 */
    @Excel(name = "合同号")
    @Size(max = 120, message = "合同号长度不能超过120个字符")
    private String contractNo;

    /** 采购包号 */
    @Excel(name = "采购包号")
    @Size(max = 120, message = "采购包号长度不能超过120个字符")
    private String purchasePackageNo;

    /** 监造协议/ITP/MQCP签订情况 */
    @Excel(name = "监造协议/ITP/MQCP签订情况", readConverterExp = "0=监造协议已签订,1=监造协议待签订,2=监造协议洽谈中,3=无监造,4=核电MQCP,5=项目MPP，由服务事业部负责,6=预投工号，事业部负责", comment = "仅可填写模板下拉值；导入时按系统协议状态字典校验。")
    private Integer agreementStatus;

    /** 监理方 */
    @Excel(name = "监理方", comment = "仅可填写系统维护的监理方显示名称。")
    @Size(max = 100, message = "监理方长度不能超过100个字符")
    private String supervisorParty;

    /** 监理，自由文本（多人用/分隔）；历史数据可能为userId串，查询时仍会翻译为姓名展示 */
    @Excel(name = "监理", comment = "直接填写监理姓名或单位，多个用/分隔。")
    @Size(max = 500, message = "监理长度不能超过500个字符")
    private String supervisors;

    /** 手工填写的监理联系方式，仅表单维护，不参与 Excel 导入导出。 */
    @Size(max = 100, message = "监理联系方式长度不能超过100个字符")
    private String supervisorContact;

    /** 监理展示串（瞬态，不写入数据库），由 Service 查询后翻译历史 userId 注入，文本原样保留，用于列表展示和表单回显 */
    private String supervisorNames;

    /** 见证计划分解情况：系统按工号是否进入生产调度或厂内见证计划自动计算，只导出不导入。 */
    @Excel(name = "见证计划分解情况", readConverterExp = "0=未分解,2=已分解", type = Type.EXPORT)
    private String decomposeStatus;

    /** 负责人userId列表，多userId用/分隔；前端选人时写入userId，后端翻译为姓名展示 */
    @Excel(name = "负责人", comment = "填写系统用户姓名，多个用/分隔并按填写顺序保存；第一位为A角、第二位为B角，其余仅作台账记录，生成厂内见证计划仅取A角；不存在或重名会导入失败。")
    @Size(max = 500, message = "负责人长度不能超过500个字符")
    private String ownerNames;

    /** 负责人姓名展示串（瞬态，不写入数据库），由 Service 查询后按 userId 批量翻译注入，用于列表展示和表单回显 */
    private String ownerDisplayNames;

    /** 是否含A、B类见证点（0否 1是） */
    @Excel(name = "含A、B类见证点", readConverterExp = "0=否,1=是", comment = "仅可填写：是、否。")
    @Min(value = 0, message = "含A、B类见证点只能为0或1")
    @Max(value = 1, message = "含A、B类见证点只能为0或1")
    private Integer hasAbWitness;

    /** 厂内见证点数（不含R点） */
    @Excel(name = "厂内见证点数（不含R点）", cellType = ColumnType.NUMERIC, comment = "填写非负整数，不能小于0。")
    private Integer internalWitnessCount;

    /** 供方见证点数 */
    @Excel(name = "供方见证点数", cellType = ColumnType.NUMERIC, comment = "填写非负整数，不能小于0。")
    private Integer supplierWitnessCount;

    /** 需重点关注内容 */
    @Excel(name = "需重点关注内容")
    @Size(max = 1000, message = "需重点关注内容长度不能超过1000个字符")
    private String focusContent;

    /** 协议附件或来源文件元数据JSON */
    private String attachmentJson;

    /** 来源文件名称 */
    @Excel(name = "来源文件名称", type = Type.EXPORT)
    @Size(max = 255, message = "来源文件名称长度不能超过255个字符")
    private String sourceFileName;

    /** 提醒状态：0未提醒 1已提醒 2已处理 */
    @Excel(name = "提醒状态", type = Type.EXPORT, readConverterExp = "0=未提醒,1=已提醒,2=已处理")
    private String remindStatus;

    /** 删除标记：0未删除，删除后写入本行协议ID */
    private String delFlag;

    /** 列表通用搜索 */
    private String filter;

    /**
     * Stores numeric 0/1.
     */
    public void setHasAbWitness(Object hasAbWitness)
    {
        Integer code = BusinessYesNo.parseCode(hasAbWitness);
        this.hasAbWitness = code != null || !(hasAbWitness instanceof Number number) ? code : number.intValue();
    }

    /**
     * 兼容导入的“是/否”与接口的 0/1；超出范围的数字原样保留，交给保存校验报错。
     */
    public void setIsNuclear(Object isNuclear)
    {
        Integer code = BusinessYesNo.parseCode(isNuclear);
        this.isNuclear = code != null || !(isNuclear instanceof Number number) ? code : number.intValue();
    }
}
