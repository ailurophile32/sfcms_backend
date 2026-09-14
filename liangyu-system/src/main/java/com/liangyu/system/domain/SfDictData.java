package com.liangyu.system.domain;

import com.liangyu.common.annotation.Excel;
import com.liangyu.common.annotation.Excel.ColumnType;
import com.liangyu.common.core.domain.BaseEntity;
import com.liangyu.system.enums.BusinessYesNo;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 业务字典数据对象 sf_dict_data。
 */
@Data
public class SfDictData extends BaseEntity
{
    private static final long serialVersionUID = 1L;

    /** 单独保存字典项时启用的校验组；聚合保存由服务端统一分配 dictId。 */
    public interface DirectSave
    {
    }

    /** 字典数据主键 */
    @Excel(name = "字典数据主键", cellType = ColumnType.NUMERIC)
    private Long dictCode;

    /** 业务字典类型ID */
    @Excel(name = "字典类型ID", cellType = ColumnType.NUMERIC)
    @NotNull(message = "字典类型不能为空", groups = DirectSave.class)
    private Long dictId;

    /** 字典排序 */
    @Excel(name = "字典排序", cellType = ColumnType.NUMERIC)
    private Long dictSort;

    /** 字典标签 */
    @Excel(name = "显示名称")
    @NotBlank(message = "显示名称不能为空")
    @Size(max = 100, message = "显示名称长度不能超过100个字符")
    private String dictLabel;

    /** 字典键值 */
    @Excel(name = "存储值")
    @NotBlank(message = "存储值不能为空")
    @Size(max = 100, message = "存储值长度不能超过100个字符")
    private String dictValue;

    /** 样式属性 */
    @Size(max = 100, message = "样式属性长度不能超过100个字符")
    private String cssClass;

    /** 表格回显样式 */
    private String listClass;

    /** 是否默认（0否 1是） */
    @Excel(name = "是否默认", readConverterExp = "0=否,1=是")
    private Integer isDefault;

    /** 状态（0启用 1停用） */
    @Excel(name = "状态", readConverterExp = "0=启用,1=停用")
    private String status;

    /** 删除标记：0未删除，删除后写入本行字典数据主键 */
    private String delFlag;

    public boolean getDefault()
    {
        return Integer.valueOf(1).equals(this.isDefault);
    }

    /**
     * Stores numeric 0/1.
     */
    public void setIsDefault(Object isDefault)
    {
        Integer code = BusinessYesNo.parseCode(isDefault);
        this.isDefault = code != null || !(isDefault instanceof Number number) ? code : number.intValue();
    }
}
