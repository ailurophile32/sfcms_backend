package com.liangyu.system.enums;

/** 表单保存留痕的变化类型；表格行增删单独标记，避免逐字段展开成一串"空 → 值"。 */
public enum WorkflowFormChangeKind
{
    MODIFY(0, "修改"),
    ADD_ROW(1, "新增行"),
    REMOVE_ROW(2, "删除行");

    private final int code;
    private final String label;

    WorkflowFormChangeKind(int code, String label)
    {
        this.code = code;
        this.label = label;
    }

    /** 返回写入 detail_json 的数值编码。 */
    public int getCode() { return code; }
    /** 返回日志展示文案。 */
    public String getLabel() { return label; }
}
