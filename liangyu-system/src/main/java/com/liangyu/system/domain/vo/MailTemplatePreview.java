package com.liangyu.system.domain.vo;

import java.util.List;

/** 模板预览：用示例数据在服务端渲染，与真实发出的版式一致；errors 为保存时会拦截的问题。 */
public record MailTemplatePreview(String subject, String bodyHtml, List<String> errors)
{
}
