package com.liangyu.common.annotation;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import com.liangyu.common.enums.BusinessTextMode;

/**
 * 覆盖字段名推断得到的业务文本规范化模式。
 *
 * <p>仅用于字段名不足以区分正文、匹配键或原始技术数据的场景。</p>
 */
@Retention(RetentionPolicy.RUNTIME)
@Target({ ElementType.FIELD, ElementType.METHOD })
public @interface BusinessText
{
    BusinessTextMode value() default BusinessTextMode.TEXT;
}
