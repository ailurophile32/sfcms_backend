package com.liangyu.web.controller.common;

import com.liangyu.common.core.domain.AjaxResult;
import com.liangyu.system.utils.WorkflowOwnerWarnings;
import org.springframework.core.MethodParameter;
import org.springframework.http.MediaType;
import org.springframework.http.converter.HttpMessageConverter;
import org.springframework.http.server.ServerHttpRequest;
import org.springframework.http.server.ServerHttpResponse;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.servlet.mvc.method.annotation.ResponseBodyAdvice;

/** 台账及用户写接口保持成功语义，同时返回本次变更造成的流程阻断提示。 */
@RestControllerAdvice
public class WorkflowOwnerWarningAdvice implements ResponseBodyAdvice<Object>
{
    /** 仅扩展已有Ajax响应，不影响文件下载等其他返回类型。 */
    @Override
    public boolean supports(MethodParameter method, Class<? extends HttpMessageConverter<?>> converter)
    {
        return AjaxResult.class.isAssignableFrom(method.getParameterType());
    }

    /** 失败响应保持原错误，只有成功保存才附加当前请求收集的业务警告。 */
    @Override
    public Object beforeBodyWrite(Object body, MethodParameter method, MediaType contentType,
            Class<? extends HttpMessageConverter<?>> converter, ServerHttpRequest request, ServerHttpResponse response)
    {
        var warnings = WorkflowOwnerWarnings.read();
        if (body instanceof AjaxResult result && Integer.valueOf(200).equals(result.get("code")) && !warnings.isEmpty())
            result.put("workflowWarnings", warnings);
        return body;
    }
}
