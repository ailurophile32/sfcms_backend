package com.liangyu.system.service;

import com.liangyu.common.exception.ServiceException;
import com.liangyu.system.enums.WitnessNoticeTemplateType;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

/** 三类通知模板的内容槽位唯一清单，供弹窗、保存校验及文件生成共同使用。 */
public final class WitnessNoticeAliasFields
{
    private WitnessNoticeAliasFields() { }

    /** key 为稳定导出语义，不要求对应实体属性或数据库列。列表顺序即弹窗顺序。 */
    public record Field(String key, String label, String section) { }

    private static final List<Field> COMMON = List.of(
            new Field("notice_entry.componentName", "部件名称", "见证通知信息录入"),
            new Field("notice_entry.supplierName", "供方名称", "见证通知信息录入"),
            new Field("notice_entry.serialNo", "序号", "见证通知信息录入"),
            new Field("notice_entry.witnessPoint", "见证点", "见证通知信息录入"),
            new Field("notice_entry.witnessLocation", "见证地点", "见证通知信息录入"),
            new Field("notice_entry.onsiteContacts", "现场联系人", "见证通知信息录入"),
            new Field("notice_entry.contactPhone", "手机号", "见证通知信息录入"),
            new Field("notice_entry.witnessDate", "见证日期", "见证通知信息录入"),
            new Field("cust_attend.remark", "备注", "备注"));

    /** 模板独有字段在此声明；字段增删不改变别名配置表结构。 */
    public static List<Field> fields(WitnessNoticeTemplateType type)
    {
        return type == WitnessNoticeTemplateType.CGN
                ? Stream.concat(Stream.of(new Field("notice_entry.noticeNo", "通知单编号", "见证通知信息录入")),
                        COMMON.stream()).toList()
                : COMMON;
    }

    /** 别名只允许普通文本和已注册槽位，禁止公式执行或模板表达式求值。 */
    public static void validate(Map<String, String> aliases, WitnessNoticeTemplateType type)
    {
        if (aliases == null) return;
        if (aliases.size() > 250) throw new ServiceException("导出别名最多支持250个字段");
        var supported = fields(type).stream().map(Field::key).toList();
        for (var entry : aliases.entrySet())
        {
            if (entry.getKey() == null || !supported.contains(entry.getKey()))
                throw new ServiceException("所选模板不支持导出别名字段：" + entry.getKey());
            String value = entry.getValue();
            if (value != null && (value.length() > 500 || value.chars().anyMatch(c -> c < 32 && c != '\n' && c != '\t')))
                throw new ServiceException("导出别名不能超过500字或包含控制字符");
        }
    }
}
