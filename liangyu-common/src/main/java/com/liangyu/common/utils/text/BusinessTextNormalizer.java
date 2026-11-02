package com.liangyu.common.utils.text;

import java.lang.reflect.Array;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.text.Normalizer;
import java.util.Collection;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import com.liangyu.common.annotation.BusinessText;
import com.liangyu.common.enums.BusinessTextMode;

/**
 * 业务文本统一规范化入口。
 *
 * <p>输入可以是单个字符串或业务对象；输出为英文半角符号文本，或者已原位更新的业务对象。
 * 约束：不会处理 Map、JDK 类型和 RAW 字段，也不会自动改变字母大小写。</p>
 */
public final class BusinessTextNormalizer
{
    private static final Set<String> RAW_NAMES = Set.of(
            "password", "oldPassword", "newPassword", "confirmPassword", "token", "tokenId",
            "secret", "signatureDataUrl", "email", "phonenumber", "phone", "mobile",
            "url", "uri", "path", "physicalPath", "formPath", "fileName", "sourceFileName",
            "originalName", "storageName", "previewFileName", "extension", "mimeType",
            "avatar", "filter", "orderByColumn", "isAsc", "params", "activeKey", "sourceRowKey",
            "roleKey", "dataScope", "dictType", "dictValue", "cssClass", "listClass", "isDefault",
            "status", "delFlag", "activeFlag", "userType", "sex", "loginIp", "ancestors", "component",
            "query", "routeName", "isFrame", "isCache", "menuType", "visible", "perms", "icon",
            "conflictMode", "currentNodeCode", "rollbackTargetNodeCode", "workflowStatus", "sortField",
            "sortOrder", "searchScope", "sortMode", "timeRange");

    private static final Set<String> COMPACT_NAMES = Set.of(
            "productType", "workArea", "workAreaName", "workAreaValue", "componentName", "partName",
            "witnessPoint", "witnessPointName", "witnessPointValue", "planProcess", "planProcessName",
            "planProcessValue", "processName", "processValue", "jobNo", "contractNo", "qualityPlanNo",
            "contactNo", "noticeNo", "ncrNo", "factoryNcrNo", "documentNo", "changeNo", "serialNo",
            "refDrawingNo", "drawingNo", "equipmentType");

    private BusinessTextNormalizer()
    {
    }

    /**
     * 按指定模式规范化文本。
     *
     * @param value 原始文本
     * @param mode 规范化模式
     * @return 规范化结果；输入为 null 时返回 null
     */
    public static String normalize(String value, BusinessTextMode mode)
    {
        if (value == null || mode == null || mode == BusinessTextMode.RAW)
        {
            return value;
        }
        String normalized = Normalizer.normalize(value, Normalizer.Form.NFKC)
                .replace("。", ".")
                .replace("、", ",")
                .replace("“", "\"").replace("”", "\"").replace("〝", "\"").replace("〞", "\"")
                .replace("‘", "'").replace("’", "'")
                .replace("《", "<").replace("》", ">")
                .replace("〈", "<").replace("〉", ">")
                .replace("【", "[").replace("】", "]")
                .replace("〔", "[").replace("〕", "]")
                .replace("〖", "[").replace("〗", "]")
                .replace("「", "\"").replace("」", "\"")
                .replace("『", "'").replace("』", "'")
                .replace("—", "-").replace("–", "-").replace("―", "-")
                .replace("…", "...");
        if (mode == BusinessTextMode.COMPACT)
        {
            return removeUnicodeWhitespace(normalized);
        }
        return normalized.strip();
    }

    /**
     * 根据字段注解或稳定字段名策略确定模式。
     *
     * @param field 业务字段
     * @return 字段规范化模式
     */
    public static BusinessTextMode resolveMode(Field field)
    {
        BusinessText override = field.getAnnotation(BusinessText.class);
        if (override != null)
        {
            return override.value();
        }
        return resolveMode(field.getName());
    }

    /**
     * 根据字段名确定模式，供非反射导入器复用。
     *
     * @param fieldName Java 字段名
     * @return 字段规范化模式
     */
    public static BusinessTextMode resolveMode(String fieldName)
    {
        if (fieldName == null)
        {
            return BusinessTextMode.TEXT;
        }
        String name = fieldName.trim();
        String lowerName = name.toLowerCase(Locale.ROOT);
        if (RAW_NAMES.contains(name)
                || lowerName.endsWith("json") || lowerName.endsWith("xml") || lowerName.endsWith("html")
                || lowerName.endsWith("url") || lowerName.endsWith("uri") || lowerName.endsWith("path")
                || lowerName.endsWith("filename") || lowerName.contains("password")
                || lowerName.contains("token") || lowerName.contains("secret"))
        {
            return BusinessTextMode.RAW;
        }
        if (COMPACT_NAMES.contains(name))
        {
            return BusinessTextMode.COMPACT;
        }
        return BusinessTextMode.TEXT;
    }

    /**
     * 原位规范化业务对象的 String 字段，并递归处理业务对象集合。
     *
     * @param bean 业务对象、数组或集合
     */
    public static void normalizeBean(Object bean)
    {
        Set<Object> visited = Collections.newSetFromMap(new IdentityHashMap<>());
        normalizeBean(bean, visited);
    }

    private static void normalizeBean(Object value, Set<Object> visited)
    {
        if (value == null || value instanceof String || value instanceof Map<?, ?> || isSimpleType(value.getClass())
                || !visited.add(value))
        {
            return;
        }
        if (value instanceof Collection<?> collection)
        {
            collection.forEach(item -> normalizeBean(item, visited));
            return;
        }
        if (value.getClass().isArray())
        {
            for (int index = 0; index < Array.getLength(value); index++)
            {
                normalizeBean(Array.get(value, index), visited);
            }
            return;
        }
        for (Class<?> type = value.getClass(); type != null && type != Object.class; type = type.getSuperclass())
        {
            for (Field field : type.getDeclaredFields())
            {
                if (Modifier.isStatic(field.getModifiers()) || Modifier.isFinal(field.getModifiers()))
                {
                    continue;
                }
                try
                {
                    field.setAccessible(true);
                    Object fieldValue = field.get(value);
                    if (field.getType() == String.class)
                    {
                        field.set(value, normalize((String) fieldValue, resolveMode(field)));
                    }
                    else if (fieldValue instanceof Collection<?> collection
                            && collection.stream().allMatch(item -> item == null || item instanceof String))
                    {
                        Collection<String> normalized = normalizeStringCollection(collection, resolveMode(field), field.getType());
                        // JSONArray 等具体集合是业务快照，不能用 ArrayList 替换而破坏字段类型。
                        if (field.getType().isInstance(normalized)) field.set(value, normalized);
                    }
                    else if (shouldRecurse(fieldValue))
                    {
                        normalizeBean(fieldValue, visited);
                    }
                }
                catch (IllegalAccessException e)
                {
                    throw new IllegalStateException("无法规范化业务字段：" + type.getName() + "." + field.getName(), e);
                }
            }
        }
    }

    private static boolean shouldRecurse(Object value)
    {
        if (value == null || value instanceof Map<?, ?>)
        {
            return false;
        }
        Class<?> type = value.getClass();
        return type.isArray() || value instanceof Collection<?>
                || type.getPackageName().startsWith("com.liangyu.system.domain")
                || type.getPackageName().startsWith("com.liangyu.common.core.domain.entity");
    }

    private static boolean isSimpleType(Class<?> type)
    {
        return type.isPrimitive() || type.isEnum() || Number.class.isAssignableFrom(type)
                || Boolean.class == type || Character.class == type || java.util.Date.class.isAssignableFrom(type)
                || type.getPackageName().startsWith("java.time");
    }

    private static Collection<String> normalizeStringCollection(Collection<?> values, BusinessTextMode mode,
            Class<?> declaredType)
    {
        Collection<String> normalized = Set.class.isAssignableFrom(declaredType)
                ? new LinkedHashSet<>() : new ArrayList<>();
        for (Object value : values)
        {
            normalized.add(normalize((String) value, mode));
        }
        if (List.class.isAssignableFrom(declaredType) || Set.class.isAssignableFrom(declaredType)
                || declaredType == Collection.class)
        {
            return normalized;
        }
        return new ArrayList<>(normalized);
    }

    private static String removeUnicodeWhitespace(String value)
    {
        StringBuilder result = new StringBuilder(value.length());
        value.codePoints().filter(codePoint -> !Character.isWhitespace(codePoint)
                && Character.getType(codePoint) != Character.SPACE_SEPARATOR
                && Character.getType(codePoint) != Character.LINE_SEPARATOR
                && Character.getType(codePoint) != Character.PARAGRAPH_SEPARATOR)
                .forEach(result::appendCodePoint);
        return result.toString();
    }
}
