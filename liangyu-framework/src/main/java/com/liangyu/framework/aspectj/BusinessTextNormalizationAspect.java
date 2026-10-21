package com.liangyu.framework.aspectj;

import org.aspectj.lang.JoinPoint;
import org.aspectj.lang.annotation.Aspect;
import org.aspectj.lang.annotation.Before;
import org.springframework.stereotype.Component;
import com.liangyu.common.utils.text.BusinessTextNormalizer;

/**
 * 业务写入边界的文本规范化切面。
 *
 * <p>输入：系统 Service 的领域对象，以及 Mapper 新增/更新时内部构造的领域对象；输出：原位规范化后的参数。
 * 约束：只处理系统领域对象和公共系统实体，独立字符串、Map 和外部原始对象保持不变。</p>
 */
@Aspect
@Component
public class BusinessTextNormalizationAspect
{
    /**
     * 在 Service 业务校验前统一页面、导入和外部映射得到的领域对象。
     *
     * @param point Service 调用连接点
     */
    @Before("execution(public * com.liangyu.system.service..*(..))")
    public void normalizeServiceArguments(JoinPoint point)
    {
        normalizeArguments(point.getArgs());
    }

    /**
     * 在 Mapper 写入前兜底处理 Service 内部新建的领域对象。
     *
     * @param point Mapper 写入连接点
     */
    @Before("execution(* com.liangyu.system.mapper..*.insert*(..)) || "
            + "execution(* com.liangyu.system.mapper..*.update*(..))")
    public void normalizeMapperWriteArguments(JoinPoint point)
    {
        normalizeArguments(point.getArgs());
    }

    void normalizeArguments(Object[] arguments)
    {
        if (arguments == null)
        {
            return;
        }
        for (Object argument : arguments)
        {
            if (isBusinessDomainArgument(argument))
            {
                BusinessTextNormalizer.normalizeBean(argument);
            }
        }
    }

    private boolean isBusinessDomainArgument(Object argument)
    {
        if (argument == null || argument instanceof String || argument instanceof java.util.Map<?, ?>)
        {
            return false;
        }
        if (argument instanceof java.util.Collection<?> collection)
        {
            return collection.stream().filter(java.util.Objects::nonNull).findFirst()
                    .map(this::isBusinessDomainArgument).orElse(false);
        }
        if (argument.getClass().isArray())
        {
            int length = java.lang.reflect.Array.getLength(argument);
            return length > 0 && isBusinessDomainArgument(java.lang.reflect.Array.get(argument, 0));
        }
        String packageName = argument.getClass().getPackageName();
        return packageName.startsWith("com.liangyu.system.domain")
                || packageName.startsWith("com.liangyu.common.core.domain.entity");
    }
}
