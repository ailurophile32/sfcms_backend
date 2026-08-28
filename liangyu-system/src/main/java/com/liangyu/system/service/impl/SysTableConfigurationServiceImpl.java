package com.liangyu.system.service.impl;

import tools.jackson.core.JacksonException;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.common.utils.StringUtils;
import com.liangyu.system.domain.SysTableFormFieldDefault;
import com.liangyu.system.domain.dto.SysTableFormDefaultItem;
import com.liangyu.system.domain.dto.SysTableFormDefaultRequest;
import com.liangyu.system.domain.vo.SysTableColumnDefaultSummaryVo;
import com.liangyu.system.domain.vo.SysTableFormDefaultVo;
import com.liangyu.system.domain.vo.SysTableFormRuntimeConfigurationVo;
import com.liangyu.system.domain.vo.SysTableRegistrationDetailVo;
import com.liangyu.system.domain.vo.SysTableRegistrationDetailVo.FormFieldVo;
import com.liangyu.system.domain.vo.SysTableRegistrationDetailVo.FormRegionVo;
import com.liangyu.system.domain.vo.SysTableRegistrationDetailVo.ListColumnVo;
import com.liangyu.system.domain.vo.SysTableRegistrationSummaryVo;
import com.liangyu.system.mapper.SysTableFormFieldDefaultMapper;
import com.liangyu.system.registry.TableConfigurationRegistry;
import com.liangyu.system.registry.TableConfigurationRegistry.ColumnDefinition;
import com.liangyu.system.registry.TableConfigurationRegistry.FormComponent;
import com.liangyu.system.registry.TableConfigurationRegistry.FormFieldDefinition;
import com.liangyu.system.registry.TableConfigurationRegistry.FormRegionDefinition;
import com.liangyu.system.registry.TableConfigurationRegistry.FormStage;
import com.liangyu.system.registry.TableConfigurationRegistry.TableDefinition;
import com.liangyu.system.service.ISysTableColumnPreferenceService;
import com.liangyu.system.service.ISysTableConfigurationService;

/**
 * 实施人员表格深度配置应用服务实现。
 *
 * 功能职责：把后端显式注册定义转换为管理元数据，并安全管理表单字段系统默认覆盖。
 * 输入：静态注册中心、列表系统默认服务、表单默认Mapper和强类型保存请求。
 * 输出：注册摘要、单表允许范围和表单系统默认稀疏覆盖。
 * 约束：不自动发现表格，不创建业务字段，任一非法字段、阶段、区域、控件或属性整批失败。
 */
@Service
public class SysTableConfigurationServiceImpl implements ISysTableConfigurationService
{
    private static final int MAX_BATCH_SIZE = 200;

    private static final int MAX_PROPERTY_COUNT = 20;

    private static final int MAX_PLACEHOLDER_LENGTH = 128;

    private static final TypeReference<Map<String, Object>> PROPERTIES_TYPE =
            new TypeReference<>() { };

    private final ISysTableColumnPreferenceService preferenceService;

    private final SysTableFormFieldDefaultMapper formMapper;

    private final ObjectMapper objectMapper;

    /** 创建实施人员表格深度配置服务。 */
    public SysTableConfigurationServiceImpl(
            ISysTableColumnPreferenceService preferenceService,
            SysTableFormFieldDefaultMapper formMapper,
            ObjectMapper objectMapper)
    {
        this.preferenceService = preferenceService;
        this.formMapper = formMapper;
        this.objectMapper = objectMapper;
    }

    /** 查询全部代码显式注册表格摘要。 */
    @Override
    public List<SysTableRegistrationSummaryVo> selectRegistrations()
    {
        Set<String> listConfiguredTables = new HashSet<>();
        for (SysTableColumnDefaultSummaryVo summary : safeList(
                preferenceService.selectDefaultSummaries()))
        {
            if (summary != null && TableConfigurationRegistry.isRegisteredTable(
                    summary.getTableName()))
            {
                listConfiguredTables.add(TableConfigurationRegistry
                        .requireDefinition(summary.getTableName()).tableName());
            }
        }
        Set<String> formConfiguredTables = new HashSet<>();
        for (String tableName : safeList(formMapper.selectConfiguredTableNames()))
        {
            if (TableConfigurationRegistry.isRegisteredTable(tableName))
            {
                formConfiguredTables.add(TableConfigurationRegistry
                        .requireDefinition(tableName).tableName());
            }
        }

        List<SysTableRegistrationSummaryVo> result = new ArrayList<>();
        for (String tableName : TableConfigurationRegistry.getRegisteredTableNames())
        {
            TableDefinition definition = TableConfigurationRegistry.requireDefinition(tableName);
            SysTableRegistrationSummaryVo item = new SysTableRegistrationSummaryVo();
            item.setTableName(definition.tableName());
            item.setMenuName(definition.menuName());
            item.setListColumnCount(definition.listColumnKeys().size());
            item.setListMetadataComplete(hasCompleteListMetadata(definition));
            item.setSupportsAddForm(definition.supportsFormStage(FormStage.ADD));
            item.setSupportsEditForm(definition.supportsFormStage(FormStage.EDIT));
            item.setListConfigured(listConfiguredTables.contains(tableName));
            item.setFormConfigured(formConfiguredTables.contains(tableName));
            result.add(item);
        }
        return result;
    }

    /** 查询指定代码显式注册表格的完整允许范围。 */
    @Override
    public SysTableRegistrationDetailVo selectRegistration(String tableName)
    {
        TableDefinition definition = TableConfigurationRegistry.requireDefinition(tableName);
        SysTableRegistrationDetailVo result = new SysTableRegistrationDetailVo();
        result.setTableName(definition.tableName());
        result.setMenuName(definition.menuName());
        result.setListMetadataComplete(hasCompleteListMetadata(definition));
        result.setSupportsAddForm(definition.supportsFormStage(FormStage.ADD));
        result.setSupportsEditForm(definition.supportsFormStage(FormStage.EDIT));
        result.setListColumns(toListColumns(definition));
        result.setRegions(toRegions(definition.regions()));
        result.setAddFields(toFormFields(definition, FormStage.ADD));
        result.setEditFields(toFormFields(definition, FormStage.EDIT));
        return result;
    }

    /** 查询指定表格的表单系统默认原始稀疏覆盖。 */
    @Override
    public List<SysTableFormDefaultVo> selectFormDefaults(String tableName)
    {
        TableDefinition table = requireFormConfigurableTable(tableName);
        List<SysTableFormDefaultVo> result = new ArrayList<>();
        for (SysTableFormFieldDefault item : safeList(
                formMapper.selectFormDefaults(table.tableName())))
        {
            if (isRegisteredFormDefault(table, item))
            {
                result.add(toFormDefaultVo(item));
            }
        }
        return result;
    }

    /** 查询业务页面运行时所需的注册约束和表单系统默认。 */
    @Override
    public SysTableFormRuntimeConfigurationVo selectRuntimeFormConfiguration(String tableName)
    {
        TableDefinition table = TableConfigurationRegistry.requireDefinition(tableName);
        SysTableFormRuntimeConfigurationVo result = new SysTableFormRuntimeConfigurationVo();
        result.setRegistration(selectRegistration(table.tableName()));
        result.setDefaults(table.supportsFormStage(FormStage.ADD)
                || table.supportsFormStage(FormStage.EDIT)
                        ? selectFormDefaults(table.tableName())
                        : Collections.emptyList());
        return result;
    }

    /** 事务性替换指定表格的表单系统默认稀疏覆盖。 */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void replaceFormDefaults(String tableName, String username,
            SysTableFormDefaultRequest request)
    {
        TableDefinition table = requireFormConfigurableTable(tableName);
        if (request == null || request.getFields() == null)
        {
            throw new ServiceException("表单默认设置不能为空");
        }
        if (request.getFields().size() > MAX_BATCH_SIZE)
        {
            throw new ServiceException("单次最多保存200个表单字段");
        }

        Map<String, SysTableFormDefaultItem> requestItems = new LinkedHashMap<>();
        List<SysTableFormFieldDefault> defaults = new ArrayList<>();
        for (SysTableFormDefaultItem item : request.getFields())
        {
            String columnKey = requireFormColumn(table, item);
            if (requestItems.putIfAbsent(columnKey, item) != null)
            {
                throw new ServiceException("同一请求中的表单字段标识不能重复");
            }
            SysTableFormFieldDefault value = toFormDefault(table, columnKey, username, item);
            if (!isEmptyFormDefault(value))
            {
                defaults.add(value);
            }
        }
        validateEffectiveOrders(table, FormStage.ADD, requestItems);
        validateEffectiveOrders(table, FormStage.EDIT, requestItems);

        formMapper.deleteFormDefaults(table.tableName());
        if (!defaults.isEmpty())
        {
            formMapper.upsertFormDefaults(defaults);
        }
    }

    /** 物理删除指定表格的表单系统默认覆盖。 */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public int resetFormDefaults(String tableName)
    {
        return formMapper.deleteFormDefaults(requireFormConfigurableTable(tableName).tableName());
    }

    /** 将请求项转换为完成注册校验的持久化记录。 */
    private SysTableFormFieldDefault toFormDefault(
            TableDefinition table, String columnKey, String username,
            SysTableFormDefaultItem item)
    {
        SysTableFormFieldDefault value = new SysTableFormFieldDefault();
        value.setTableName(table.tableName());
        value.setColumnKey(columnKey);
        String auditUser = StringUtils.defaultString(username);
        value.setCreateBy(auditUser);
        value.setUpdateBy(auditUser);

        if (hasStageValues(item, FormStage.ADD))
        {
            FormFieldDefinition field = TableConfigurationRegistry.requireFormField(
                    table.tableName(), FormStage.ADD, columnKey);
            String addVisible = validateFlag(item.getAddVisible(), "新增表单显隐");
            String addRequired = validateFlag(item.getAddRequired(), "新增表单附加必填");
            validateHardRequiredOverrides(field, "新增表单", addVisible, addRequired);
            value.setAddVisible(addVisible);
            value.setAddOrder(validateOrder(item.getAddOrder(), "新增表单顺序"));
            value.setAddRequired(addRequired);
            value.setAddRegionKey(validateRegion(
                    table.tableName(), FormStage.ADD, item.getAddRegionKey()));
            value.setAddComponent(validateComponent(
                    table.tableName(), FormStage.ADD, columnKey, item.getAddComponent()));
            value.setAddPropsJson(validateAndSerializeProperties(
                    table.tableName(), FormStage.ADD, field, item.getAddComponent(),
                    item.getAddProps()));
        }

        if (hasStageValues(item, FormStage.EDIT))
        {
            FormFieldDefinition field = TableConfigurationRegistry.requireFormField(
                    table.tableName(), FormStage.EDIT, columnKey);
            String editVisible = validateFlag(item.getEditVisible(), "编辑表单显隐");
            String editRequired = validateFlag(item.getEditRequired(), "编辑表单附加必填");
            validateHardRequiredOverrides(field, "编辑表单", editVisible, editRequired);
            value.setEditVisible(editVisible);
            value.setEditOrder(validateOrder(item.getEditOrder(), "编辑表单顺序"));
            value.setEditRequired(editRequired);
            value.setEditRegionKey(validateRegion(
                    table.tableName(), FormStage.EDIT, item.getEditRegionKey()));
            value.setEditComponent(validateComponent(
                    table.tableName(), FormStage.EDIT, columnKey, item.getEditComponent()));
            value.setEditPropsJson(validateAndSerializeProperties(
                    table.tableName(), FormStage.EDIT, field, item.getEditComponent(),
                    item.getEditProps()));
        }
        return value;
    }

    /** 拒绝隐藏代码硬必填字段或取消其必填约束。 */
    private void validateHardRequiredOverrides(
            FormFieldDefinition field, String stageName, String visible, String required)
    {
        if (!field.codeRequired())
        {
            return;
        }
        if ("0".equals(visible))
        {
            throw new ServiceException(stageName + "代码硬必填字段不能隐藏："
                    + field.columnKey());
        }
        if ("0".equals(required))
        {
            throw new ServiceException(stageName + "不能取消代码硬必填："
                    + field.columnKey());
        }
    }

    /** 校验并序列化控件附加属性。 */
    private String validateAndSerializeProperties(
            String tableName, FormStage stage, FormFieldDefinition field,
            String requestedComponent, Map<String, Object> properties)
    {
        if (properties == null || properties.isEmpty())
        {
            return null;
        }
        if (properties.size() > MAX_PROPERTY_COUNT)
        {
            throw new ServiceException("单个表单控件最多保存20个附加属性");
        }
        String effectiveComponent = StringUtils.isBlank(requestedComponent)
                ? field.defaultComponent().getCode() : requestedComponent.trim();
        TableConfigurationRegistry.requireComponent(
                tableName, stage, field.columnKey(), effectiveComponent);
        Map<String, Object> normalizedProperties = new LinkedHashMap<>();
        for (Map.Entry<String, Object> property : properties.entrySet())
        {
            String propertyKey = TableConfigurationRegistry.requireProperty(
                    tableName, stage, field.columnKey(), effectiveComponent, property.getKey());
            normalizedProperties.put(propertyKey,
                    validatePropertyValue(propertyKey, property.getValue()));
        }
        try
        {
            return objectMapper.writeValueAsString(normalizedProperties);
        }
        catch (JacksonException exception)
        {
            throw new ServiceException("表单控件附加属性无法序列化");
        }
    }

    /** 校验当前注册中心允许的控件属性类型。 */
    private Object validatePropertyValue(String propertyKey, Object value)
    {
        return switch (propertyKey)
        {
            case "placeholder" -> validatePlaceholder(value);
            case "maxLength", "rows" -> validatePositiveInteger(value, propertyKey);
            case "allowClear", "showSearch", "showCount" ->
                    validateBoolean(value, propertyKey);
            default -> throw new ServiceException("未知表单控件属性：" + propertyKey);
        };
    }

    /** 校验占位文字类型和安全长度。 */
    private String validatePlaceholder(Object value)
    {
        if (!(value instanceof String text))
        {
            throw new ServiceException("表单控件属性placeholder必须为字符串");
        }
        if (text.length() > MAX_PLACEHOLDER_LENGTH)
        {
            throw new ServiceException("表单控件属性placeholder长度不能超过128个字符");
        }
        return text;
    }

    /** 校验正整数控件属性。 */
    private Integer validatePositiveInteger(Object value, String propertyKey)
    {
        if (!(value instanceof Number number))
        {
            throw new ServiceException("表单控件属性" + propertyKey + "必须为正整数");
        }
        long longValue = number.longValue();
        if (longValue <= 0 || longValue > Integer.MAX_VALUE
                || Double.compare(number.doubleValue(), longValue) != 0)
        {
            throw new ServiceException("表单控件属性" + propertyKey + "必须为正整数");
        }
        return (int) longValue;
    }

    /** 校验布尔控件属性。 */
    private Boolean validateBoolean(Object value, String propertyKey)
    {
        if (!(value instanceof Boolean booleanValue))
        {
            throw new ServiceException("表单控件属性" + propertyKey + "必须为布尔值");
        }
        return booleanValue;
    }

    /** 校验阶段内字段最终顺序仍保持唯一。 */
    private void validateEffectiveOrders(
            TableDefinition table, FormStage stage,
            Map<String, SysTableFormDefaultItem> requestItems)
    {
        if (!table.supportsFormStage(stage))
        {
            return;
        }
        Set<Integer> orders = new HashSet<>();
        for (FormFieldDefinition field : table.formFields().get(stage).values())
        {
            SysTableFormDefaultItem item = requestItems.get(field.columnKey());
            Integer requestedOrder = item == null ? null : stage == FormStage.ADD
                    ? item.getAddOrder() : item.getEditOrder();
            int effectiveOrder = requestedOrder == null ? field.order() : requestedOrder;
            if (!orders.add(effectiveOrder))
            {
                throw new ServiceException(stage.getLabel() + "表单字段顺序不能重复");
            }
        }
    }

    /** 校验并返回请求中的已注册表单字段标识。 */
    private String requireFormColumn(TableDefinition table, SysTableFormDefaultItem item)
    {
        if (item == null || StringUtils.isBlank(item.getColumnKey()))
        {
            throw new ServiceException("表单字段标识不能为空");
        }
        String columnKey = item.getColumnKey().trim();
        if (columnKey.length() > 128)
        {
            throw new ServiceException("表单字段标识长度不能超过128个字符");
        }
        boolean registered = table.formFields().values().stream()
                .anyMatch(fields -> fields.containsKey(columnKey));
        if (!registered)
        {
            throw new ServiceException("表单字段未在表格代码注册中心登记："
                    + table.tableName() + "." + columnKey);
        }
        return columnKey;
    }

    /** 校验表格至少开放一个表单配置阶段。 */
    private TableDefinition requireFormConfigurableTable(String tableName)
    {
        TableDefinition table = TableConfigurationRegistry.requireDefinition(tableName);
        if (!table.supportsFormStage(FormStage.ADD)
                && !table.supportsFormStage(FormStage.EDIT))
        {
            throw new ServiceException("表格未开放表单配置：" + table.tableName());
        }
        return table;
    }

    /** 判断请求是否包含指定阶段的任一配置属性。 */
    private boolean hasStageValues(SysTableFormDefaultItem item, FormStage stage)
    {
        if (stage == FormStage.ADD)
        {
            return item.getAddVisible() != null || item.getAddOrder() != null
                    || item.getAddRequired() != null || StringUtils.isNotBlank(item.getAddRegionKey())
                    || StringUtils.isNotBlank(item.getAddComponent())
                    || item.getAddProps() != null && !item.getAddProps().isEmpty();
        }
        return item.getEditVisible() != null || item.getEditOrder() != null
                || item.getEditRequired() != null || StringUtils.isNotBlank(item.getEditRegionKey())
                || StringUtils.isNotBlank(item.getEditComponent())
                || item.getEditProps() != null && !item.getEditProps().isEmpty();
    }

    /** 校验1、0、NULL三态标识。 */
    private String validateFlag(String value, String fieldName)
    {
        if (value != null && !"1".equals(value) && !"0".equals(value))
        {
            throw new ServiceException(fieldName + "只能使用1、0或空值");
        }
        return value;
    }

    /** 校验阶段顺序为非负整数。 */
    private Integer validateOrder(Integer value, String fieldName)
    {
        if (value != null && value < 0)
        {
            throw new ServiceException(fieldName + "必须为非负整数");
        }
        return value;
    }

    /** 校验并规范化阶段区域标识。 */
    private String validateRegion(String tableName, FormStage stage, String regionKey)
    {
        if (StringUtils.isBlank(regionKey))
        {
            return null;
        }
        return TableConfigurationRegistry.requireRegion(tableName, stage, regionKey).regionKey();
    }

    /** 校验并规范化阶段控件标识。 */
    private String validateComponent(
            String tableName, FormStage stage, String columnKey, String component)
    {
        if (StringUtils.isBlank(component))
        {
            return null;
        }
        return TableConfigurationRegistry.requireComponent(
                tableName, stage, columnKey, component).getCode();
    }

    /** 判断记录是否包含任一实际系统覆盖。 */
    private boolean isEmptyFormDefault(SysTableFormFieldDefault value)
    {
        return value.getAddVisible() == null && value.getAddOrder() == null
                && value.getAddRequired() == null && value.getAddRegionKey() == null
                && value.getAddComponent() == null && value.getAddPropsJson() == null
                && value.getEditVisible() == null && value.getEditOrder() == null
                && value.getEditRequired() == null && value.getEditRegionKey() == null
                && value.getEditComponent() == null && value.getEditPropsJson() == null;
    }

    /** 判断数据库历史覆盖是否仍属于当前代码注册表单字段。 */
    private boolean isRegisteredFormDefault(
            TableDefinition table, SysTableFormFieldDefault value)
    {
        return value != null && table.tableName().equals(value.getTableName())
                && table.formFields().values().stream()
                        .anyMatch(fields -> fields.containsKey(value.getColumnKey()));
    }

    /** 将持久化记录转换为安全表单默认响应。 */
    private SysTableFormDefaultVo toFormDefaultVo(SysTableFormFieldDefault source)
    {
        SysTableFormDefaultVo target = new SysTableFormDefaultVo();
        target.setColumnKey(source.getColumnKey());
        target.setAddVisible(source.getAddVisible());
        target.setAddOrder(source.getAddOrder());
        target.setAddRequired(source.getAddRequired());
        target.setAddRegionKey(source.getAddRegionKey());
        target.setAddComponent(source.getAddComponent());
        target.setAddProps(parseProperties(source.getAddPropsJson()));
        target.setEditVisible(source.getEditVisible());
        target.setEditOrder(source.getEditOrder());
        target.setEditRequired(source.getEditRequired());
        target.setEditRegionKey(source.getEditRegionKey());
        target.setEditComponent(source.getEditComponent());
        target.setEditProps(parseProperties(source.getEditPropsJson()));
        return target;
    }

    /** 安全反序列化由本服务写入的JSON属性。 */
    private Map<String, Object> parseProperties(String json)
    {
        if (StringUtils.isBlank(json))
        {
            return null;
        }
        try
        {
            return objectMapper.readValue(json, PROPERTIES_TYPE);
        }
        catch (JacksonException exception)
        {
            throw new ServiceException("表单控件附加属性配置无法解析");
        }
    }

    /** 判断列表白名单是否全部具备代码默认元数据。 */
    private boolean hasCompleteListMetadata(TableDefinition definition)
    {
        return definition.listColumns().size() == definition.listColumnKeys().size();
    }

    /** 保持注册顺序转换列表字段；缺失完整元数据时只返回稳定标识。 */
    private List<ListColumnVo> toListColumns(TableDefinition definition)
    {
        List<ListColumnVo> result = new ArrayList<>();
        for (String columnKey : definition.listColumnKeys())
        {
            ListColumnVo item = new ListColumnVo();
            item.setColumnKey(columnKey);
            ColumnDefinition column = definition.listColumns().get(columnKey);
            if (column != null)
            {
                item.setCodeDisplayName(column.codeDisplayName());
                item.setDefaultWidth(column.defaultWidth());
                item.setDefaultVisible(column.defaultVisible());
                item.setDefaultOrder(column.defaultOrder());
                item.setDefaultPosition(column.defaultPosition().name().toLowerCase());
                item.setUserCustomizable(column.userCustomizable());
            }
            result.add(item);
        }
        return result;
    }

    /** 转换代码注册表单区域。 */
    private List<FormRegionVo> toRegions(List<FormRegionDefinition> regions)
    {
        List<FormRegionVo> result = new ArrayList<>();
        for (FormRegionDefinition region : regions)
        {
            FormRegionVo item = new FormRegionVo();
            item.setRegionKey(region.regionKey());
            item.setRegionName(region.regionName());
            item.setOrder(region.order());
            item.setSupportedStages(region.supportedStages().stream()
                    .map(Enum::name).toList());
            result.add(item);
        }
        return result;
    }

    /** 转换指定阶段的代码注册表单字段。 */
    private List<FormFieldVo> toFormFields(TableDefinition definition, FormStage stage)
    {
        Map<String, FormFieldDefinition> fields = definition.formFields()
                .getOrDefault(stage, Collections.emptyMap());
        List<FormFieldVo> result = new ArrayList<>();
        for (FormFieldDefinition field : fields.values())
        {
            FormFieldVo item = new FormFieldVo();
            item.setColumnKey(field.columnKey());
            item.setDisplayName(field.displayName());
            item.setVisible(field.visible());
            item.setOrder(field.order());
            item.setCodeRequired(field.codeRequired());
            item.setReadOnly(field.readOnly());
            item.setRegionKey(field.regionKey());
            item.setDefaultComponent(field.defaultComponent().getCode());
            item.setAllowedComponents(field.allowedComponents().stream()
                    .map(FormComponent::getCode).toList());
            Map<String, List<String>> allowedProperties = new LinkedHashMap<>();
            field.allowedProperties().forEach((component, properties) ->
                    allowedProperties.put(component.getCode(), List.copyOf(properties)));
            item.setAllowedProperties(allowedProperties);
            result.add(item);
        }
        return result;
    }

    /** 防止模拟Mapper或非标准实现返回null破坏只读查询。 */
    private <T> List<T> safeList(List<T> values)
    {
        return values == null ? Collections.emptyList() : values;
    }
}
