package com.liangyu.web.controller.common;

import com.liangyu.common.core.controller.BaseController;
import com.liangyu.common.core.domain.AjaxResult;
import com.liangyu.system.service.SfArchiveLinkClient;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 档案查看入口，沿用全局登录校验，不额外要求接口角色权限。 */
@RestController
@RequestMapping("/archive")
public class SfArchiveLinkController extends BaseController
{
    @Autowired
    private SfArchiveLinkClient archiveLinkClient;

    /** 当前登录账号由服务端取得，客户端只提交文件编号。 */
    @GetMapping("/generateLink")
    public AjaxResult generateLink(@RequestParam("msCode") String msCode)
    {
        return AjaxResult.success("操作成功", archiveLinkClient.generateLink(getUsername(), msCode));
    }
}
