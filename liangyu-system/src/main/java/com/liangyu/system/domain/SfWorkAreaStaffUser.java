package com.liangyu.system.domain;

import java.io.Serializable;
import lombok.Data;

/**
 * 工区关联人员明细对象 sf_work_area_staff_user。
 *
 * 功能职责：记录工区配置与系统用户的一对多关系，并保存姓名和部门快照。
 * 输入：工区配置保存时选择的用户ID。
 * 输出：详情页人员回显和列表人员名称展示。
 * 约束：同一配置下同一用户只能出现一次。
 *
 * @author codex
 */
@Data
public class SfWorkAreaStaffUser implements Serializable
{
    private static final long serialVersionUID = 1L;

    /** 工区人员关联ID */
    private Long relId;

    /** 工区人员配置ID */
    private Long configId;

    /** 用户ID */
    private Long userId;

    /** 用户登录名快照 */
    private String userName;

    /** 用户姓名快照 */
    private String nickName;

    /** 部门名称快照 */
    private String deptName;
}
