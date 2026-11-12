package com.liangyu.web.controller.system;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import org.springframework.validation.annotation.Validated;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import com.liangyu.common.annotation.Log;
import com.liangyu.common.config.LiangYuConfig;
import com.liangyu.common.constant.HttpStatus;
import com.liangyu.common.core.controller.BaseController;
import com.liangyu.common.core.domain.AjaxResult;
import com.liangyu.common.core.domain.entity.SysUser;
import com.liangyu.common.core.domain.model.LoginUser;
import com.liangyu.common.enums.BusinessType;
import com.liangyu.common.utils.DateUtils;
import com.liangyu.common.utils.SecurityUtils;
import com.liangyu.common.utils.StringUtils;
import com.liangyu.common.utils.file.FileUploadUtils;
import com.liangyu.common.utils.file.SafeFilePaths;
import com.liangyu.common.utils.file.MimeTypeUtils;
import com.liangyu.framework.web.service.TokenService;
import com.liangyu.system.service.ISysUserService;
import com.liangyu.system.service.SysUserSignatureService;
import com.liangyu.system.domain.vo.SysUserSignatureRequest;

/**
 * 个人信息 业务处理
 * 
 * @author liangyu
 */
@RestController
@RequestMapping("/system/user/profile")
public class SysProfileController extends BaseController
{
    @Autowired
    private ISysUserService userService;

    @Autowired
    private TokenService tokenService;

    @Autowired
    private SysUserSignatureService userSignatureService;

    /**
     * 个人信息
     */
    @GetMapping
    public AjaxResult profile()
    {
        LoginUser loginUser = getLoginUser();
        // 登录快照仅用于确定身份，展示资料必须反映管理员已提交的最新修改。
        SysUser user = userService.selectUserById(loginUser.getUser().getUserId());
        if (user == null)
        {
            return AjaxResult.error(HttpStatus.UNAUTHORIZED, "登录状态已过期，请重新登录");
        }
        AjaxResult ajax = AjaxResult.success(user);
        ajax.put("roleGroup", userService.selectUserRoleGroup(loginUser.getUsername()));
        ajax.put("postGroup", userService.selectUserPostGroup(loginUser.getUsername()));
        return ajax;
    }

    /**
     * 修改用户
     */
    @Log(title = "个人信息", businessType = BusinessType.UPDATE)
    @PutMapping
    public AjaxResult updateProfile(@Validated @RequestBody SysUser user)
    {
        LoginUser loginUser = getLoginUser();
        SysUser currentUser = loginUser.getUser();
        currentUser.setNickName(user.getNickName());
        currentUser.setEmail(user.getEmail());
        currentUser.setPhonenumber(user.getPhonenumber());
        currentUser.setSex(user.getSex());
        if (StringUtils.isNotEmpty(user.getPhonenumber()) && !userService.checkPhoneUnique(currentUser))
        {
            return error("修改用户'" + loginUser.getUsername() + "'失败，联系方式已存在");
        }
        if (StringUtils.isNotEmpty(user.getEmail()) && !userService.checkEmailUnique(currentUser))
        {
            return error("修改用户'" + loginUser.getUsername() + "'失败，邮箱账号已存在");
        }
        if (userService.updateUserProfile(currentUser) > 0)
        {
            // 更新缓存用户信息
            tokenService.setLoginUser(loginUser);
            return success();
        }
        return error("修改个人信息异常，请联系管理员");
    }

    /**
     * 重置密码
     */
    @Log(title = "个人信息", businessType = BusinessType.UPDATE)
    @PutMapping("/updatePwd")
    public AjaxResult updatePwd(@RequestBody Map<String, String> params)
    {
        String oldPassword = params.get("oldPassword");
        String newPassword = params.get("newPassword");
        LoginUser loginUser = getLoginUser();
        Long userId = loginUser.getUserId();
        SysUser user = userService.selectUserById(userId);
        String password = user.getPassword();
        if (!SecurityUtils.matchesPassword(oldPassword, password))
        {
            return error("修改密码失败，旧密码错误");
        }
        if (SecurityUtils.matchesPassword(newPassword, password))
        {
            return error("新密码不能与旧密码相同");
        }
        newPassword = SecurityUtils.encryptPassword(newPassword);
        if (userService.resetUserPwd(userId, newPassword) > 0)
        {
            // 更新缓存用户密码&密码最后更新时间
            loginUser.getUser().setPwdUpdateDate(DateUtils.getNowDate());
            loginUser.getUser().setPassword(newPassword);
            tokenService.setLoginUser(loginUser);
            return success();
        }
        return error("修改密码异常，请联系管理员");
    }

    /**
     * 头像上传
     */
    @Log(title = "用户头像", businessType = BusinessType.UPDATE)
    @PostMapping("/avatar")
    public AjaxResult avatar(@RequestParam("avatarfile") MultipartFile file) throws Exception
    {
        if (!file.isEmpty())
        {
            LoginUser loginUser = getLoginUser();
            String avatar = FileUploadUtils.upload(LiangYuConfig.getAvatarPath(), file, MimeTypeUtils.IMAGE_EXTENSION, true);
            if (userService.updateUserAvatar(loginUser.getUserId(), avatar))
            {
                String oldAvatar = loginUser.getUser().getAvatar();
                if (StringUtils.isNotEmpty(oldAvatar))
                {
                    try
                    {
                        SafeFilePaths.deleteAvatar(oldAvatar);
                    }
                    catch (IOException | com.liangyu.common.exception.ServiceException exception)
                    {
                        // 头像已保存；旧路径异常不能回滚新头像，也不能扩大清理范围。
                        logger.warn("旧头像清理失败", exception);
                    }
                }
                AjaxResult ajax = AjaxResult.success();
                ajax.put("imgUrl", avatar);
                // 更新缓存用户头像
                loginUser.getUser().setAvatar(avatar);
                tokenService.setLoginUser(loginUser);
                return ajax;
            }
        }
        return error("上传图片异常，请联系管理员");
    }

    /**
     * 读取当前登录用户的私有电子签名；未设置或文件丢失时返回 204。
     */
    @GetMapping("/signature")
    public void signature(HttpServletResponse response) throws IOException
    {
        Path signature = userSignatureService.findCurrentUserSignature(SecurityUtils.getUserId());
        response.setHeader("Cache-Control", "no-store");
        if (signature == null)
        {
            response.setStatus(HttpServletResponse.SC_NO_CONTENT);
            return;
        }
        response.setContentType("image/png");
        response.setContentLengthLong(Files.size(signature));
        Files.copy(signature, response.getOutputStream());
    }

    /** 当前登录用户上传浏览器处理后的 PNG 签名，请求不接受任何用户身份字段。 */
    @Log(title = "个人电子签名", businessType = BusinessType.UPDATE)
    @PostMapping("/signature")
    public AjaxResult uploadSignature(@RequestParam("signatureFile") MultipartFile signatureFile)
    {
        userSignatureService.updateCurrentUserSignature(SecurityUtils.getUserId(), signatureFile);
        return success();
    }

    /** 兼容旧版前端的 Base64 签名入口，后续版本可移除。 */
    @Log(title = "个人电子签名", businessType = BusinessType.UPDATE)
    @PutMapping("/signature")
    public AjaxResult updateSignature(@RequestBody SysUserSignatureRequest request)
    {
        if (request == null)
        {
            return error("电子签名不能为空");
        }
        request.assertNoUnknownFields();
        userSignatureService.updateCurrentUserSignature(SecurityUtils.getUserId(), request.getSignatureDataUrl());
        return success();
    }
}
