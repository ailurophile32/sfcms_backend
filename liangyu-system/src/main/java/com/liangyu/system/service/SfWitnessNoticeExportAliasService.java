package com.liangyu.system.service;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.TypeReference;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.system.domain.SfWitnessNoticeExportAliasConfig;
import com.liangyu.system.domain.vo.SfWitnessNoticeAliasConfigPatch;
import com.liangyu.system.enums.WitnessNoticeTemplateType;
import com.liangyu.system.mapper.SfWitnessNoticeExportAliasConfigMapper;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 所有用户、厂内和供方共用三套别名；独立于通知实体、业务保存及流程办理。 */
@Service
public class SfWitnessNoticeExportAliasService
{
    private final SfWitnessNoticeExportAliasConfigMapper mapper;

    public SfWitnessNoticeExportAliasService(SfWitnessNoticeExportAliasConfigMapper mapper) { this.mapper = mapper; }

    /** aliases 只返回模板当前有效字段，数据库中的已退役键保留以便恢复。 */
    public record Config(int templateType, List<WitnessNoticeAliasFields.Field> fields, Map<String, String> aliases, int version) { }

    /** 一次 SQL 读取三种模板；打开弹窗不会初始化或修改任何配置。 */
    @Transactional(readOnly = true)
    public List<Config> configurations()
    {
        var stored = mapper.selectAll();
        return Arrays.stream(WitnessNoticeTemplateType.values()).map(type -> snapshot(type,
                stored.stream().filter(row -> row.getTemplateType() == type.getCode()).findFirst().orElse(null))).toList();
    }

    /** 下载按数据库快照取值；版本不一致时先刷新，避免与弹窗回显不同。 */
    @Transactional(readOnly = true)
    public Config configuration(WitnessNoticeTemplateType type, Integer expectedVersion)
    {
        var result = snapshot(type, mapper.selectByType(type.getCode()));
        checkVersion(result.version(), expectedVersion);
        return result;
    }

    /** 复用打印权限的专用入口调用；增量修改与审计在同一事务内保存。 */
    @Transactional
    public Config save(int templateType, SfWitnessNoticeAliasConfigPatch patch, Long userId)
    {
        var type = WitnessNoticeTemplateType.fromCode(templateType);
        if (patch == null || patch.expectedVersion() == null || patch.expectedVersion() < 0)
            throw new ServiceException("请提供有效的别名配置版本");
        if (userId == null) throw new ServiceException("请登录后保存全局别名");
        var changes = patch.set() == null ? Map.<String, String>of() : patch.set();
        var removals = patch.remove() == null ? List.<String>of() : patch.remove();
        if (removals.size() > 250) throw new ServiceException("导出别名最多支持250个字段");
        WitnessNoticeAliasFields.validate(changes, type);
        var removed = new LinkedHashMap<String, String>();
        for (String key : removals)
        {
            if (changes.containsKey(key)) throw new ServiceException("同一别名不能同时修改和清空");
            removed.put(key, "");
        }
        WitnessNoticeAliasFields.validate(removed, type);
        mapper.insertIfAbsent(templateType, userId);
        var stored = mapper.selectByType(templateType);
        if (stored == null) throw new ServiceException("别名配置不可用，请联系管理员");
        checkVersion(stored.getVersion(), patch.expectedVersion());
        var aliases = parse(stored);
        var before = new LinkedHashMap<>(aliases);
        removals.forEach(aliases::remove);
        changes.forEach((key, value) -> {
            if (value == null || value.isBlank()) aliases.remove(key);
            else aliases.put(key, value);
        });
        if (!before.equals(aliases))
        {
            if (mapper.updateAliases(templateType, JSON.toJSONString(aliases), patch.expectedVersion(), userId) != 1)
                throw new ServiceException("全局别名已被其他人修改，请重新打开弹窗后再保存");
            stored.setAliasesJson(JSON.toJSONString(aliases));
            stored.setVersion(stored.getVersion() + 1);
        }
        return snapshot(type, stored);
    }

    private static void checkVersion(int actual, Integer expected)
    {
        if (expected != null && expected != actual)
            throw new ServiceException("全局别名已被其他人修改，请重新打开弹窗后再操作");
    }

    private static Map<String, String> parse(SfWitnessNoticeExportAliasConfig stored)
    {
        return stored == null ? new LinkedHashMap<>()
                : new LinkedHashMap<>(JSON.parseObject(stored.getAliasesJson(), new TypeReference<Map<String, String>>() { }));
    }

    private static Config snapshot(WitnessNoticeTemplateType type, SfWitnessNoticeExportAliasConfig stored)
    {
        var aliases = parse(stored);
        aliases.keySet().retainAll(WitnessNoticeAliasFields.fields(type).stream().map(WitnessNoticeAliasFields.Field::key).toList());
        WitnessNoticeAliasFields.validate(aliases, type);
        return new Config(type.getCode(), WitnessNoticeAliasFields.fields(type), aliases, stored == null ? 0 : stored.getVersion());
    }
}
