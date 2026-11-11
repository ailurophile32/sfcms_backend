package com.liangyu.system.integration.hrp;

import com.liangyu.common.exception.ServiceException;
import java.net.URI;
import java.time.LocalDate;
import java.time.ZoneId;
import lombok.Data;
import lombok.ToString;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/** HRP接入配置；指定一个本地公司，部门按持久HRP编码自动新增或原位更新。 */
@Data
@ToString(exclude = "signSalt")
@Component
@ConfigurationProperties(prefix = "integration.hrp")
public class HrpProperties
{
    public static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");
    private boolean enabled;
    private boolean writeEnabled;
    private String baseUrl = "http://10.16.88.20:84/prod-api-other/hrp_api";
    private String channel = "";
    private String signSalt = "";
    private String startDate = "";
    private String endDate = "";
    private int pageSize = 100;
    private int maxRecords = 100000;
    private int connectTimeoutMs = 5000;
    private int readTimeoutMs = 30000;
    private int maxRetries = 2;
    private int retryDelayMs = 250;
    private Long companyId;
    private String companyCode = "";

    /** 冻结一次分页查询的日期，避免跨午夜时不同页使用不同截止日。 */
    public record QueryRange(LocalDate start, LocalDate end) {}

    /** 人员接口使用申请到的渠道，不沿用其他系统的测试渠道。 */
    public String staffPath()
    {
        return endpoint("staff_list", "人员");
    }

    /** 组织与人员共用同一个授权渠道，避免两个接口意外使用不同授权范围。 */
    public String departmentPath()
    {
        return endpoint("dept_list", "组织");
    }

    /** 岗位接口与组织、人员共用同一授权渠道。 */
    public String positionPath()
    {
        return endpoint("position_list", "岗位");
    }

    /** 校验查询所需配置；缺少必填项时不发请求，也不影响其他CMS功能启动。 */
    public QueryRange queryRange()
    {
        if (!enabled) throw new ServiceException("HRP集成尚未启用");
        try
        {
            URI uri = URI.create(baseUrl);
            if (!("http".equals(uri.getScheme()) || "https".equals(uri.getScheme()))
                    || uri.getHost() == null || uri.getUserInfo() != null
                    || uri.getQuery() != null || uri.getFragment() != null)
                throw new IllegalArgumentException();
        }
        catch (RuntimeException e) { throw new ServiceException("HRP基础地址配置无效"); }
        staffPath();
        departmentPath();
        positionPath();
        if (signSalt == null || signSalt.isBlank()) throw new ServiceException("请配置HRP签名盐");
        if (pageSize < 1 || pageSize > 1000 || maxRecords < pageSize || maxRecords > 1000000
                || connectTimeoutMs < 1000 || connectTimeoutMs > 60000
                || readTimeoutMs < 1000 || readTimeoutMs > 60000
                || maxRetries < 0 || maxRetries > 3 || retryDelayMs < 0 || retryDelayMs > 5000)
            throw new ServiceException("HRP分页、超时或重试配置超出允许范围");
        try
        {
            LocalDate start = LocalDate.parse(startDate);
            LocalDate end = "today".equals(endDate) ? LocalDate.now(ZONE) : LocalDate.parse(endDate);
            if (start.isAfter(end)) throw new IllegalArgumentException();
            return new QueryRange(start, end);
        }
        catch (RuntimeException e) { throw new ServiceException("请配置HRP全量起始日期及合法截止日期（yyyy-MM-dd）"); }
    }

    /** 本地公司必须明确，外部根编码可自动识别；不再要求逐部门配置本地主键。 */
    public void validateOrganization()
    {
        if (companyId == null || companyId <= 0)
            throw new ServiceException("请配置有效的本地公司ID（company-id）");
        if (companyCode != null && !companyCode.isEmpty() && (!companyCode.equals(companyCode.trim())
                || companyCode.length() > 64 || companyCode.chars().anyMatch(Character::isISOControl)))
            throw new ServiceException("HRP公司根编码（company-code）最长64字符，暂不确定可留空自动识别");
    }

    // 渠道只能占用一个原始路径段，防止把完整URL、编码后的斜杠或查询参数误当成授权渠道。
    private String endpoint(String resource, String kind)
    {
        if (channel == null || channel.isBlank() || !channel.equals(channel.trim())
                || channel.contains("/") || channel.contains("\\") || channel.contains("%")
                || channel.contains("?") || channel.contains("#"))
            throw new ServiceException("请配置申请获得的HRP渠道名（channel），只填写渠道名，不含斜杠或URL参数");
        String path = "/" + channel + "/" + resource;
        checkPath(path, kind);
        return path;
    }

    private static void checkPath(String path, String kind)
    {
        try
        {
            URI uri = URI.create(path);
            if (!path.startsWith("/") || uri.isAbsolute() || uri.getRawAuthority() != null
                    || uri.getPath().contains("..") || uri.getQuery() != null || uri.getFragment() != null
                    || path.contains("\\")) throw new IllegalArgumentException();
        }
        catch (RuntimeException e) { throw new ServiceException("请配置HRP" + kind + "接口的确定相对路径"); }
    }
}
