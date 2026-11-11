package com.liangyu.system.integration.hrp;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.liangyu.common.exception.ServiceException;
import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.net.HttpURLConnection;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import org.springframework.stereotype.Service;

/** HRP只读生产客户端：严格分页、动态签名、有限重试，不记录请求体或原始人事响应。 */
@Service
public class HrpClient
{
    private static final int MAX_RESPONSE_BYTES = 16 * 1024 * 1024;
    private final HrpProperties properties;

    public HrpClient(HrpProperties properties) { this.properties = properties; }

    /** HRP组织编码保持字符串，不把外部ID直接转换为本地部门ID。 */
    public record Department(String code, String parentCode, String name, Integer invalid, String ancestors)
    {
        public Department { code = clean(code); parentCode = clean(parentCode); name = clean(name); ancestors = clean(ancestors); }
        /** 未携带祖级路径时仍可通过完整父子记录识别组织树。 */
        public Department(String code, String parentCode, String name, Integer invalid)
        { this(code, parentCode, name, invalid, ""); }
    }
    /** 仅保留同步所需字段，不采集照片、证件号、生日等无关个人信息；position为岗位编码，job为职务原文。 */
    public record Staff(String number, String name, String phone, String email, String departmentCode,
                        String gender, String sourceStatus, String position, String job)
    {
        public Staff
        {
            number = clean(number); name = clean(name); phone = clean(phone); email = clean(email);
            departmentCode = clean(departmentCode); gender = clean(gender); sourceStatus = clean(sourceStatus);
            position = clean(position); job = clean(job);
        }
    }
    /** HRP岗位；编码按字符串保留，所属组织编码只用于匹配本地部门。 */
    public record Position(String code, String name, String departmentCode, Integer invalid)
    {
        public Position { code = clean(code); name = clean(name); departmentCode = clean(departmentCode); }
    }

    /** 获取完整组织快照；任一页协议错误会在业务写入前终止。 */
    public List<Department> departments(HrpProperties.QueryRange range)
    {
        return fetch(properties.departmentPath(), range).stream().map(row -> new Department(
                text(row, "deptId"), text(row, "parentId"), text(row, "deptName"), invalid(row), text(row, "ancestors"))).toList();
    }

    /** 获取完整人员快照，保留工号前导零并忽略照片等扩展字段。 */
    public List<Staff> staff(HrpProperties.QueryRange range)
    {
        return fetch(properties.staffPath(), range).stream().map(row -> new Staff(text(row, "staffNo"),
                text(row, "staffName"), text(row, "phone"), text(row, "email"), text(row, "deptCode"),
                text(row, "gender"), text(row, "status"), text(row, "position"), text(row, "job"))).toList();
    }

    /** 获取完整岗位快照；任一页协议错误会在业务写入前终止。 */
    public List<Position> positions(HrpProperties.QueryRange range)
    {
        return fetch(properties.positionPath(), range).stream().map(row -> new Position(
                text(row, "postCode"), text(row, "postName"), text(row, "deptId"), invalid(row))).toList();
    }

    /** 按PDF的TreeMap key=value拼接规则计算签名，不使用示例排版多出的字符。 */
    public static String sign(Map<String, ?> parameters, String salt)
    {
        StringBuilder source = new StringBuilder();
        new TreeMap<>(parameters).forEach((key, value) -> {
            if (!"sign".equals(key)) source.append(key).append('=').append(value);
        });
        try
        {
            return HexFormat.of().formatHex(MessageDigest.getInstance("MD5")
                    .digest(source.append(salt).toString().getBytes(StandardCharsets.UTF_8)));
        }
        catch (java.security.NoSuchAlgorithmException e) { throw new IllegalStateException("MD5不可用", e); }
    }

    private List<JSONObject> fetch(String path, HrpProperties.QueryRange range)
    {
        List<JSONObject> rows = new ArrayList<>();
        Set<String> seenPages = new HashSet<>();
        Set<String> previousKeys = new HashSet<>();
        String identityField = path.endsWith("/dept_list") ? "deptId"
                : path.endsWith("/position_list") ? "postCode" : "staffNo";
        long expectedTotal = -1;
        long snapshotCharacters = 0;
        for (int page = 1; ; page++)
        {
            JSONObject response = post(path, range, page);
            Integer code;
            try { code = response.getInteger("code"); }
            catch (RuntimeException e) { throw new ServiceException("HRP业务状态码无效"); }
            if (!Integer.valueOf(200).equals(code))
                throw new ServiceException("HRP业务调用失败，请核对签名及查询参数（code=" + code + "）");
            long total;
            try { total = new BigDecimal(String.valueOf(response.get("total"))).longValueExact(); }
            catch (RuntimeException e) { throw new ServiceException("HRP分页总数缺失或不是有效整数"); }
            if (total < 0 || total > properties.getMaxRecords() || (expectedTotal >= 0 && total != expectedTotal))
                throw new ServiceException("HRP分页总数异常或查询期间发生变化，请稍后重试");
            expectedTotal = total;
            Object data = response.get("data");
            JSONArray batch = data instanceof JSONArray a ? a : null;
            if (batch == null || batch.size() > properties.getPageSize() || rows.size() + batch.size() > total)
                throw new ServiceException("HRP分页返回结构或记录数不正确");
            if (batch.isEmpty() && rows.size() < total)
                throw new ServiceException("HRP尚未返回全部记录便出现空页，本次不执行同步");
            String pageJson = batch.toJSONString();
            snapshotCharacters += pageJson.length();
            if (snapshotCharacters > 32L * 1024 * 1024) throw new ServiceException("HRP完整快照超过允许大小");
            try
            {
                String digest = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(pageJson.getBytes(StandardCharsets.UTF_8)));
                if (!batch.isEmpty() && !seenPages.add(digest)) throw new ServiceException("HRP返回重复分页，本次不执行同步");
            }
            catch (java.security.NoSuchAlgorithmException e) { throw new IllegalStateException("SHA-256不可用", e); }
            Set<String> currentKeys = new HashSet<>();
            for (Object row : batch)
            {
                if (!(row instanceof JSONObject object)) throw new ServiceException("HRP记录不是JSON对象");
                String key = text(object, identityField);
                // 页内脏重复由记录校验报告；跨页重叠意味着分页快照不完整，写库前整体停止。
                if (!key.isBlank())
                {
                    if (previousKeys.contains(key)) throw new ServiceException("HRP分页记录重叠，本次不执行同步");
                    currentKeys.add(key);
                }
                rows.add(object);
            }
            previousKeys.addAll(currentKeys);
            if (rows.size() == total) return rows;
        }
    }

    private JSONObject post(String path, HrpProperties.QueryRange range, int page)
    {
        for (int attempt = 0; ; attempt++)
        {
            // 重试必须重新取时间戳并签名，不能重复发送失效的签名包。
            Map<String, Object> parameters = new TreeMap<>();
            parameters.put("updateStartDate", range.start().toString());
            parameters.put("updateEndDate", range.end().toString());
            parameters.put("timestamp", Long.toString(System.currentTimeMillis()));
            parameters.put("pageSize", properties.getPageSize());
            parameters.put("pageNum", page);
            parameters.put("sign", sign(parameters, properties.getSignSalt()));
            HttpURLConnection connection = null;
            try
            {
                connection = (HttpURLConnection) URI.create(properties.getBaseUrl().replaceAll("/+$", "") + path).toURL().openConnection();
                connection.setInstanceFollowRedirects(false);
                connection.setRequestMethod("POST");
                connection.setConnectTimeout(properties.getConnectTimeoutMs());
                connection.setReadTimeout(properties.getReadTimeoutMs());
                connection.setRequestProperty("Content-Type", "application/json;charset=utf-8");
                connection.setDoOutput(true);
                byte[] body = JSON.toJSONBytes(parameters);
                connection.setFixedLengthStreamingMode(body.length);
                try (var stream = connection.getOutputStream()) { stream.write(body); }
                int status = connection.getResponseCode();
                if (status == 408 || status == 429 || status >= 500) throw new IOException("temporary HTTP failure");
                if (status != 200) throw new ServiceException("HRP接口请求失败（HTTP " + status + "）");
                if (connection.getContentLengthLong() > MAX_RESPONSE_BYTES) throw new ServiceException("HRP单页响应超过允许大小");
                try (InputStream stream = connection.getInputStream())
                {
                    byte[] bytes = stream.readNBytes(MAX_RESPONSE_BYTES + 1);
                    if (bytes.length > MAX_RESPONSE_BYTES) throw new ServiceException("HRP单页响应超过允许大小");
                    JSONObject value;
                    try { value = JSON.parseObject(new String(bytes, StandardCharsets.UTF_8)); }
                    catch (RuntimeException e) { throw new ServiceException("HRP接口未返回合法JSON对象"); }
                    if (value == null) throw new ServiceException("HRP接口返回空响应");
                    return value;
                }
            }
            catch (IOException e)
            {
                if (attempt >= properties.getMaxRetries()) throw new ServiceException("HRP接口连接失败或响应超时，有限重试已结束");
            }
            finally { if (connection != null) connection.disconnect(); }
            try { Thread.sleep((long) properties.getRetryDelayMs() * (attempt + 1)); }
            catch (InterruptedException e)
            {
                Thread.currentThread().interrupt();
                throw new ServiceException("HRP查询已中断");
            }
        }
    }

    private static String text(JSONObject row, String key)
    {
        Object value = row.get(key);
        // 编码必须来自字符串，不能把数值化后已丢失前导零的工号误匹配到另一账号。
        return value instanceof String text ? text.trim() : "";
    }

    private static Integer invalid(JSONObject row)
    {
        try { return row.getInteger("isDelete"); }
        catch (RuntimeException e) { return null; }
    }

    private static String clean(String value) { return value == null ? "" : value.trim(); }
}
