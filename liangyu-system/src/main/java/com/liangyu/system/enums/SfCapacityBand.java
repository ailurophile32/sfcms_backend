package com.liangyu.system.enums;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 统计分析与月报的容量分档，分档名称与纸质《质控部监造管理月报》一致。
 * 核电不看容量单独成档；常规按《LINS 2278 项目工号管理（SGP）》从工号解析容量。
 * 不在任何档内或无法解析的工号归入“容量未归档”单列，保证分档合计等于总数。
 */
public enum SfCapacityBand
{
    BAND_10_250(0, "10–250MW"),
    BAND_300_450(1, "300–450MW"),
    BAND_500_800(2, "500–800MW"),
    BAND_1000(3, "1000MW"),
    NUCLEAR(4, "核电"),
    UNARCHIVED(5, "容量未归档");

    /** SAP 中工号带的上海发电机厂工厂代码前缀，解析容量前去掉。 */
    private static final String SAP_PREFIX = "Z-1307";
    /** 单字母事业部码（B/A/X/Y/J/Z 等）后接 4 位容量，如 B1000W30C169。 */
    private static final Pattern FOUR_DIGIT = Pattern.compile("^[A-Z](\\d{4})");
    /** 双字母码（NE 调相机、AB/AN/AS 等 100MW 及以下机型）后接 3 位容量，如 NE250C30N003。 */
    private static final Pattern THREE_DIGIT = Pattern.compile("^[A-Z]{2}(\\d{3})");

    private final int code;

    private final String label;

    SfCapacityBand(int code, String label)
    {
        this.code = code;
        this.label = label;
    }

    public int getCode()
    {
        return code;
    }

    public String getLabel()
    {
        return label;
    }

    /** 核电优先成档；常规按工号容量落档，档外或解析失败归“容量未归档”。 */
    public static SfCapacityBand resolve(boolean nuclear, String jobNo)
    {
        if (nuclear) return NUCLEAR;
        Integer capacity = parseCapacity(jobNo);
        if (capacity == null) return UNARCHIVED;
        if (capacity >= 10 && capacity <= 250) return BAND_10_250;
        if (capacity >= 300 && capacity <= 450) return BAND_300_450;
        if (capacity >= 500 && capacity <= 800) return BAND_500_800;
        if (capacity == 1000) return BAND_1000;
        return UNARCHIVED;
    }

    /** 按工号编码规则取容量（MW）；不符合规则或容量为 0 时返回 null，不猜测。 */
    public static Integer parseCapacity(String jobNo)
    {
        if (jobNo == null) return null;
        String value = jobNo.trim().toUpperCase();
        if (value.startsWith(SAP_PREFIX)) value = value.substring(SAP_PREFIX.length());
        Matcher matcher = FOUR_DIGIT.matcher(value);
        if (!matcher.find())
        {
            matcher = THREE_DIGIT.matcher(value);
            if (!matcher.find()) return null;
        }
        int capacity = Integer.parseInt(matcher.group(1));
        return capacity == 0 ? null : capacity;
    }

    /** 按编码解析；未知编码返回 null，由调用方拒绝非法筛选。 */
    public static SfCapacityBand fromCode(Integer code)
    {
        if (code == null) return null;
        for (SfCapacityBand value : values())
            if (value.code == code) return value;
        return null;
    }
}
