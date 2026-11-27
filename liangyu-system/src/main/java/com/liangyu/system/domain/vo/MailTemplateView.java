package com.liangyu.system.domain.vo;

import com.liangyu.system.domain.SysMailTemplate;

/**
 * 单个模板及其说明。businessNoRequired 为 true 时（流程类邮件），标题或卡片至少一处要包含业务单号，
 * 与保存时的服务端校验一致，页面可提前提示；supportsDueSoonPreview 为 true 时预览可切换查看发出即临期效果。
 */
public record MailTemplateView(SysMailTemplate template, String label, String groupLabel, String trigger,
        boolean businessNoRequired, boolean modified, boolean supportsDueSoonPreview)
{
}
