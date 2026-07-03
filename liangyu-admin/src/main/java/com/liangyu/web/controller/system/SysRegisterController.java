package com.liangyu.web.controller.system;

import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import com.liangyu.common.core.controller.BaseController;
import com.liangyu.common.core.domain.AjaxResult;
import com.liangyu.common.core.domain.model.RegisterBody;

/**
 * 注册验证
 * 
 * @author liangyu
 */
@RestController
public class SysRegisterController extends BaseController
{
    @PostMapping("/register")
    public AjaxResult register(@RequestBody RegisterBody user)
    {
        return error("当前系统没有开启注册功能！");
    }
}
