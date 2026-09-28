package com.liangyu.system.domain.vo;

import com.liangyu.common.constant.HttpStatus;
import com.liangyu.common.exception.ServiceException;
import java.util.List;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 当前登录用户维护个人电子签名的严格请求。
 *
 * 只接收 Canvas 生成的 PNG Data URL，用户身份始终由登录态确定。
 */
@Data
@EqualsAndHashCode(callSuper = false)
public class SysUserSignatureRequest extends StrictJsonRequest
{
    private static final long serialVersionUID = 1L;

    private String signatureDataUrl;

    /** 拒绝 userId、姓名等任何未声明字段，避免形成代签入口。 */
    public void assertNoUnknownFields()
    {
        List<String> fields = unknownFieldPaths("");
        if (!fields.isEmpty())
        {
            throw new ServiceException("存在不支持的请求字段：" + String.join("、", fields),
                    HttpStatus.BAD_REQUEST);
        }
    }
}
