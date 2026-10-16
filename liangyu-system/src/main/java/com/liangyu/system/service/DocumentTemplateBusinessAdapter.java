package com.liangyu.system.service;

import java.util.List;
import java.util.Map;

/**
 * Word 模板导出的业务适配器。
 *
 * <p>职责：把具体业务的权限、固定目录、字段词典和已保存数据转换为通用模板服务可消费的数据。
 * 客户端业务编码只用于查找已注册适配器，不能参与文件路径或权限拼接。</p>
 */
public interface DocumentTemplateBusinessAdapter
{
    /** 返回客户端使用的稳定业务编码。 */
    String businessCode();

    /** 返回服务端固定白名单目录名。 */
    String directoryName();

    /** 返回该业务真实的导出权限串。 */
    String permission();

    /** 返回导出文件名前缀。 */
    String businessName();

    /** 返回标准标签、显式别名和值类型定义。 */
    List<FieldDefinition> fields();

    /** 返回需要按编号识别和扩展表格行的字段定义。 */
    default List<IndexedFieldDefinition> indexedFields()
    {
        return List.of();
    }

    /** 返回以“图片区 + 编号标题区”为样式锚点的动态图片组定义。 */
    default List<ImageGalleryDefinition> imageGalleries()
    {
        return List.of();
    }

    /**
     * 按当前登录用户重新加载已保存业务详情。
     *
     * @param recordId 客户端提交的业务主键文本
     * @param username 当前用户名
     * @param userId 当前用户 ID
     * @return 已保存业务数据
     */
    BusinessDocument load(String recordId, String username, Long userId);

    /** 模板字段类型。 */
    enum FieldType
    {
        TEXT,
        /** 标签和值同段时，有值在冒号后换行并缩进每个内容行；保留同一单元格中的后续模板段落。 */
        TEXT_AREA,
        /** 标签和值同段时，有值在冒号后换行并缩进每个内容行，同时清理下一个已注册字段前的模板旧正文。 */
        TEXT_BLOCK,
        /** 标签所在段落输出一张电子签名和同一流程任务的办理日期。 */
        SIGNATURE_DATE,
        IMAGES,
        /** 只参与预检识别，导出时保留模板原文和相邻固定内容。 */
        STATIC
    }

    /** 一个允许在模板中出现的字段定义。 */
    record FieldDefinition(String key, String label, List<String> aliases, FieldType type, int occurrence)
    {
        /** 默认作用于模板中的全部同名标签。 */
        public FieldDefinition(String key, String label, List<String> aliases, FieldType type)
        {
            this(key, label, aliases, type, 0);
        }

        /** 固化别名集合，避免运行期修改字段词典。 */
        public FieldDefinition
        {
            aliases = aliases == null ? List.of() : List.copyOf(aliases);
        }
    }

    /** 按“标签前缀 + 连续编号”解析的可重复字段定义。 */
    record IndexedFieldDefinition(String keyPrefix, String labelPrefix, int startIndex, FieldType type)
    {
    }

    /** 动态图片组定义；模板提供一组样式锚点，渲染器按列数复制或删除成对的图片行和标题行。 */
    record ImageGalleryDefinition(String key, String labelPrefix, int startIndex, int columns)
    {
    }

    /** 已校验、可插入 Word 的图片。 */
    record ImageValue(String name, byte[] bytes, int pictureType, int width, int height)
    {
    }

    /** 一个字段的文本值或图片集合。 */
    record FieldValue(String text, List<ImageValue> images)
    {
        /** 规范空值并固化图片顺序。 */
        public FieldValue
        {
            text = text == null ? "" : text;
            images = images == null ? List.of() : List.copyOf(images);
        }

        /** 构造纯文本字段值，空值统一输出为空白。 */
        public static FieldValue text(String value)
        {
            return new FieldValue(value, List.of());
        }

        /** 构造按原顺序写入的图片字段值。 */
        public static FieldValue images(List<ImageValue> values)
        {
            return new FieldValue("", values);
        }
    }

    /** 一次导出所需的业务编号、字段值和非阻断警告。 */
    record BusinessDocument(String businessNo, Map<String, FieldValue> values, List<String> warnings)
    {
        /** 固化字段值与警告，保证一次导出期间数据不变。 */
        public BusinessDocument
        {
            values = values == null ? Map.of() : Map.copyOf(values);
            warnings = warnings == null ? List.of() : List.copyOf(warnings);
        }
    }
}
