package com.liangyu.system.domain.vo;

import java.util.Date;

/** 模板列表的一行；modified 表示当前内容或主题色与默认值不同，页面据此显示“已修改”。 */
public record MailTemplateSummary(int mailType, String label, String group, String groupLabel, String trigger,
        String subjectTemplate, String themeColor, boolean modified, Integer version, String updateBy, Date updateTime)
{
}
