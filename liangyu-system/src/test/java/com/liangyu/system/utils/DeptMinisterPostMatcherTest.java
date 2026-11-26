package com.liangyu.system.utils;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/** 验证本部门正部长岗位的有条件模糊匹配：命中正部长及兼任，排除副部长、部长助理和其他部门部长。 */
class DeptMinisterPostMatcherTest
{
    @Test
    void extractsShortDeptNameWhenPrefixedByParent()
    {
        assertEquals("制造部", DeptMinisterPostMatcher.extractShortDeptName("制造中心制造部", "制造中心"));
        assertEquals("工艺部", DeptMinisterPostMatcher.extractShortDeptName("技术中心工艺部", "技术中心"));
        assertNull(DeptMinisterPostMatcher.extractShortDeptName("能源电力事业部", "上海电气电站设备有限公司发电机厂"));
        assertNull(DeptMinisterPostMatcher.extractShortDeptName("制造中心", "制造中心"));
    }

    @Test
    void matchesLeadingAndNamedMinisterPostsOfCurrentDepartment()
    {
        assertTrue(DeptMinisterPostMatcher.isDepartmentMinisterPost("部长", "调相机事业部", "发电机厂"));
        assertTrue(DeptMinisterPostMatcher.isDepartmentMinisterPost("部长兼结构设计专业总工程师", "能源电力事业部", "发电机厂"));
        assertTrue(DeptMinisterPostMatcher.isDepartmentMinisterPost("部长、兼商务第二党支部书记", "服务事业部", "发电机厂"));
        assertTrue(DeptMinisterPostMatcher.isDepartmentMinisterPost("能源电力事业部部长", "能源电力事业部", "发电机厂"));
        assertTrue(DeptMinisterPostMatcher.isDepartmentMinisterPost("数字技术部部长兼技术中心副主任", "数字技术部", "发电机厂"));
        assertTrue(DeptMinisterPostMatcher.isDepartmentMinisterPost("制造中心副主任兼质控部部长、制造中心第二党支部书记", "质控部", "发电机厂"));
        assertTrue(DeptMinisterPostMatcher.isDepartmentMinisterPost("制造中心副主任兼制造部部长", "制造中心制造部", "制造中心"));
        assertTrue(DeptMinisterPostMatcher.isDepartmentMinisterPost("制造中心副主任兼临港发电机部部长", "制造中心临港发电机部", "制造中心"));
        assertTrue(DeptMinisterPostMatcher.isDepartmentMinisterPost("数字技术部部长兼采购部副部长", "数字技术部", "发电机厂"));
    }

    @Test
    void rejectsDeputiesAssistantsAndOtherDepartmentMinisters()
    {
        assertFalse(DeptMinisterPostMatcher.isDepartmentMinisterPost("副部长", "能源电力事业部", "发电机厂"));
        assertFalse(DeptMinisterPostMatcher.isDepartmentMinisterPost("副部长兼服务销售产业总监", "服务事业部", "发电机厂"));
        assertFalse(DeptMinisterPostMatcher.isDepartmentMinisterPost("副部长（主持工作）、结构设计室主任", "技术中心设计部", "技术中心"));
        assertFalse(DeptMinisterPostMatcher.isDepartmentMinisterPost("部长助理", "财务部", "发电机厂"));
        assertFalse(DeptMinisterPostMatcher.isDepartmentMinisterPost("部长助理（负责部门全面工作）兼市场处处长", "新产业事业部", "发电机厂"));
        assertFalse(DeptMinisterPostMatcher.isDepartmentMinisterPost("服务事业部副部长", "服务事业部", "发电机厂"));
        assertFalse(DeptMinisterPostMatcher.isDepartmentMinisterPost("服务事业部部长助理", "服务事业部", "发电机厂"));
        assertFalse(DeptMinisterPostMatcher.isDepartmentMinisterPost("调相机事业部部长", "新能源事业部", "发电机厂"));
        assertFalse(DeptMinisterPostMatcher.isDepartmentMinisterPost("调相机事业部部长", "新产业事业部", "发电机厂"));
        assertFalse(DeptMinisterPostMatcher.isDepartmentMinisterPost("质控部部长、制造中心第二党支部书记", "制造中心", "发电机厂"));
        assertFalse(DeptMinisterPostMatcher.isDepartmentMinisterPost("技术中心主任、工艺部部长兼总工程师", "技术中心", "发电机厂"));
        assertFalse(DeptMinisterPostMatcher.isDepartmentMinisterPost("总装工艺部部长", "技术中心工艺部", "技术中心"));
        assertFalse(DeptMinisterPostMatcher.isDepartmentMinisterPost("高级工程师", "能源电力事业部", "发电机厂"));
        assertFalse(DeptMinisterPostMatcher.isDepartmentMinisterPost(null, "能源电力事业部", "发电机厂"));
    }
}
