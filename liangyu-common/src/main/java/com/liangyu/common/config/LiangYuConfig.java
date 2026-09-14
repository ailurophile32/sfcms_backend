package com.liangyu.common.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * 读取项目相关配置
 * 
 * @author liangyu
 */
@Component
@ConfigurationProperties(prefix = "liangyu")
@Data
public class LiangYuConfig
{
    /** 项目名称 */
    private String name;

    /** 版本 */
    private String version;

    /** 版权年份 */
    private String copyrightYear;

    /** 上传路径 */
    private static String profile;

    /** 知识库私有附件路径，不得位于 profile 静态资源目录内 */
    private static String knowledgeBasePrivatePath;

    /** 获取地址开关 */
    private static boolean addressEnabled;

    /** 验证码类型 */
    private static String captchaType;


    public static String getProfile()
    {
        return profile;
    }

    public void setProfile(String profile)
    {
        LiangYuConfig.profile = profile;
    }

    public static String getKnowledgeBasePrivatePath()
    {
        return knowledgeBasePrivatePath;
    }

    public void setKnowledgeBasePrivatePath(String knowledgeBasePrivatePath)
    {
        LiangYuConfig.knowledgeBasePrivatePath = knowledgeBasePrivatePath;
    }

    public static boolean isAddressEnabled()
    {
        return addressEnabled;
    }

    public void setAddressEnabled(boolean addressEnabled)
    {
        LiangYuConfig.addressEnabled = addressEnabled;
    }

    public static String getCaptchaType() {
        return captchaType;
    }

    public void setCaptchaType(String captchaType) {
        LiangYuConfig.captchaType = captchaType;
    }

    /**
     * 获取导入上传路径
     */
    public static String getImportPath()
    {
        return getProfile() + "/import";
    }

    /**
     * 获取头像上传路径
     */
    public static String getAvatarPath()
    {
        return getProfile() + "/avatar";
    }

    /**
     * 获取下载路径
     */
    public static String getDownloadPath()
    {
        return getProfile() + "/download/";
    }

    /**
     * 获取上传路径
     */
    public static String getUploadPath()
    {
        return getProfile() + "/upload";
    }

    /**
     * 获取资料归档专属上传路径
     */
    public static String getDocumentArchivePath()
    {
        return getProfile() + "/documentArchive";
    }
}
