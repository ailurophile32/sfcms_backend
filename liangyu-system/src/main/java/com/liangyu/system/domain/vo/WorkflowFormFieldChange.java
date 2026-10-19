package com.liangyu.system.domain.vo;

import com.liangyu.system.enums.WorkflowFormChangeKind;

/**
 * 流程节点内一次保存中单个字段（或表格行）的改前改后值。
 *
 * 写入流程日志 detail_json，用于或签多人编辑同一表单时追溯谁改了什么；值统一保存为展示文本，
 * 避免日志依赖业务字典或枚举在未来的变化。
 */
public class WorkflowFormFieldChange
{
    /** 机器路径，表格行用 [rowId] 或 [序号] 定位，如 form.analysis.participants[r1].professionalOpinion。 */
    private String field;
    /** 保存时的中文字段名快照，如 组织原因分析 / 分析人员第1行 / 专业意见。 */
    private String label;
    /** {@link com.liangyu.system.enums.WorkflowFormChangeKind} 编码。 */
    private Integer changeKind;
    private String oldValue;
    private String newValue;

    public WorkflowFormFieldChange()
    {
    }

    public WorkflowFormFieldChange(String field, String label, int changeKind, String oldValue, String newValue)
    {
        this.field = field;
        this.label = label;
        this.changeKind = changeKind;
        this.oldValue = oldValue;
        this.newValue = newValue;
    }

    public String getField() { return field; }
    public void setField(String field) { this.field = field; }
    public String getLabel() { return label; }
    public void setLabel(String label) { this.label = label; }
    public Integer getChangeKind() { return changeKind; }
    public void setChangeKind(Integer changeKind) { this.changeKind = changeKind; }

    /** 随明细序列化进 detail_json 的变化类型文案，前端直接展示，不在页面维护编码映射。 */
    public String getChangeKindLabel()
    {
        for (WorkflowFormChangeKind kind : WorkflowFormChangeKind.values())
        {
            if (Integer.valueOf(kind.getCode()).equals(changeKind)) return kind.getLabel();
        }
        return null;
    }
    public String getOldValue() { return oldValue; }
    public void setOldValue(String oldValue) { this.oldValue = oldValue; }
    public String getNewValue() { return newValue; }
    public void setNewValue(String newValue) { this.newValue = newValue; }
}
