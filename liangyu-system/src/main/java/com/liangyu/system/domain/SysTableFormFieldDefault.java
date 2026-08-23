package com.liangyu.system.domain;

import com.liangyu.common.core.domain.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 表单字段系统默认稀疏覆盖记录。
 *
 * 功能职责：承载已注册字段在新增和编辑阶段的系统级表单表现覆盖。
 * 输入：稳定表格、字段标识及两个阶段的显隐、顺序、附加必填、区域、控件和属性JSON。
 * 输出：供Mapper持久化并由后续表单合并能力读取。
 * 约束：空属性表示不覆盖代码默认，不改变数据库字段、后端必填和权限规则。
 */
@Data
@EqualsAndHashCode(callSuper = true)
public class SysTableFormFieldDefault extends BaseEntity
{
    private static final long serialVersionUID = 1L;

    private Long id;
    private String tableName;
    private String columnKey;
    private String addVisible;
    private Integer addOrder;
    private String addRequired;
    private String addRegionKey;
    private String addComponent;
    private String addPropsJson;
    private String editVisible;
    private Integer editOrder;
    private String editRequired;
    private String editRegionKey;
    private String editComponent;
    private String editPropsJson;
}
