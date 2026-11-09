package com.liangyu.system.service.impl;

import java.math.BigInteger;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.liangyu.common.constant.UserConstants;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.common.utils.StringUtils;
import com.liangyu.common.utils.SecurityUtils;
import com.liangyu.system.domain.SfDictData;
import com.liangyu.system.domain.SfDictType;
import com.liangyu.system.enums.BusinessYesNo;
import com.liangyu.system.mapper.SfDictDataMapper;
import com.liangyu.system.mapper.SfDictTypeMapper;
import com.liangyu.system.service.ISfDictDataService;
import com.liangyu.system.utils.OptionSearchUtils;
import com.liangyu.system.utils.SfImportDictResolver;

/**
 * 业务字典数据 Service 实现。
 */
@Service
public class SfDictDataServiceImpl implements ISfDictDataService
{
    @Autowired
    private SfDictDataMapper dictDataMapper;

    @Autowired
    private SfDictTypeMapper dictTypeMapper;

    @Override
    public List<SfDictData> selectDictDataList(SfDictData dictData)
    {
        return dictDataMapper.selectDictDataList(dictData);
    }

    @Override
    public java.util.Map<String, Object> selectDictDataDefaults(Long dictId)
    {
        if (dictId == null || dictId <= 0) throw new ServiceException("字典编号必须为正整数");
        return dictDataMapper.selectDictDataDefaults(dictId);
    }

    @Override
    public List<SfDictData> selectDictDataByType(Long menuId, String dictType)
    {
        return dictDataMapper.selectDictDataByType(menuId, dictType);
    }

    /** 远程字典保持候选查询统一分页口径，避免业务页借参数重新退化为全量加载。 */
    @Override
    public List<SfDictData> selectRemoteDictOptions(Long menuId, String dictType, String keyword,
            int pageNum, int pageSize, Long selectedValue)
    {
        int safePageSize = OptionSearchUtils.normalizePageSize(pageSize);
        int safePageNum = OptionSearchUtils.normalizePageNum(pageNum);
        String normalizedKeyword = StringUtils.trimToNull(OptionSearchUtils.normalizeFilter(keyword));
        return dictDataMapper.selectRemoteDictOptions(menuId, dictType, normalizedKeyword, selectedValue,
                (safePageNum - 1) * safePageSize, safePageSize);
    }

    @Override
    public List<SfDictData> selectDictDataByDictType(String dictType)
    {
        return dictDataMapper.selectDictDataByDictType(dictType);
    }

    @Override
    public SfDictData selectDictDataById(Long dictCode)
    {
        return dictDataMapper.selectDictDataById(dictCode);
    }

    /** 新增字典项，并在同一事务中同步所属字典的审计信息。 */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public int insertDictData(SfDictData dictData)
    {
        dictData.setIsDefault(normalizeDefaultFlag(dictData.getIsDefault()));
        assertUniqueImportLabel(dictData.getDictId(), dictData.getDictCode(), dictData.getDictLabel(),
            dictData.getStatus() == null ? UserConstants.DICT_NORMAL : dictData.getStatus());
        int rows = dictDataMapper.insertDictData(dictData);
        if (rows > 0)
        {
            touchDictTypes(dictData.getCreateBy(), dictData.getDictId());
        }
        return rows;
    }

    /**
     * 批量补齐已确认的导入名称；与手工维护锁定同一字典类型，锁后只读取一次当前项。
     * 已存在的启用项直接复用，停用或歧义项仍由公共名称解析器拒绝；返回值仅包含本次新增项。
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public List<SfDictData> createMissingImportItems(String dictType, List<String> labels, String operator)
    {
        String fieldName = SfImportDictResolver.importFieldName(dictType);
        if (fieldName == null) throw new ServiceException("未配置导入字典类型");
        SfDictType type = dictTypeMapper.selectDictTypeByTypeForUpdate(dictType);
        if (type == null || !UserConstants.DICT_NORMAL.equals(type.getStatus()))
            throw new ServiceException(fieldName + "字典类型已停用或不存在");
        SfDictData query = new SfDictData();
        query.setDictId(type.getDictId());
        List<SfDictData> existing = dictDataMapper.selectDictDataList(query);
        List<SfDictData> candidates = SfImportDictResolver.indexCandidates(existing, fieldName);
        BigInteger nextValue = existing.stream().map(SfDictData::getDictValue).filter(Objects::nonNull)
            .map(String::trim).filter(value -> value.matches("[0-9]+"))
            .map(BigInteger::new).max(BigInteger::compareTo).orElse(BigInteger.ZERO)
            .max("agreement_status".equals(dictType) ? BigInteger.valueOf(6) : BigInteger.ZERO);
        long nextSort = existing.stream().map(SfDictData::getDictSort).filter(Objects::nonNull)
            .mapToLong(Long::longValue).max().orElse(0);
        Set<String> seen = new HashSet<>();
        List<SfDictData> created = new ArrayList<>();
        for (String input : labels)
        {
            String label = SfImportDictResolver.normalizeLabel(input, fieldName);
            if (StringUtils.isBlank(label)) throw new ServiceException(fieldName + "不能为空");
            if (!seen.add(label) || SfImportDictResolver.findActiveItemByLabel(label, candidates, fieldName) != null)
                continue;
            nextValue = nextValue.add(BigInteger.ONE);
            if (nextValue.toString().length() > 100)
                throw new ServiceException("存储值超出100位，无法自动生成");
            SfDictData data = new SfDictData();
            data.setDictId(type.getDictId());
            data.setDictLabel(label);
            data.setDictValue(nextValue.toString());
            data.setDictSort(++nextSort);
            data.setStatus(UserConstants.DICT_NORMAL);
            data.setIsDefault(0);
            data.setCreateBy(operator);
            if (dictDataMapper.insertDictData(data) != 1)
                throw new ServiceException("新增" + fieldName + "[" + label + "]失败");
            created.add(data);
        }
        if (!created.isEmpty()) touchDictTypes(operator, type.getDictId());
        return created;
    }

    /** 编辑字典项；所属字典发生变化时，同时更新原字典和目标字典。 */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public int updateDictData(SfDictData dictData)
    {
        dictData.setIsDefault(normalizeDefaultFlag(dictData.getIsDefault()));
        SfDictData oldData = selectDictDataById(dictData.getDictCode());
        if (oldData != null
                && StringUtils.isNotEmpty(dictData.getDictValue())
                && !StringUtils.equals(oldData.getDictValue(), dictData.getDictValue()))
        {
            assertDictDataUnused(oldData, "修改存储值");
        }
        Long targetDictId = dictData.getDictId() == null && oldData != null
            ? oldData.getDictId() : dictData.getDictId();
        String targetLabel = dictData.getDictLabel() == null && oldData != null
            ? oldData.getDictLabel() : dictData.getDictLabel();
        String targetStatus = dictData.getStatus() == null && oldData != null
            ? oldData.getStatus() : dictData.getStatus();
        assertUniqueImportLabel(targetDictId, dictData.getDictCode(), targetLabel, targetStatus);
        int rows = dictDataMapper.updateDictData(dictData);
        if (rows > 0)
        {
            touchDictTypes(dictData.getUpdateBy(), oldData == null ? null : oldData.getDictId(),
                    dictData.getDictId());
        }
        return rows;
    }

    /** 校验引用后批量删除字典项，并按所属字典去重同步审计信息。 */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public int deleteDictDataByIds(Long[] dictCodes)
    {
        if (dictCodes == null || dictCodes.length == 0)
        {
            throw new ServiceException("请选择字典项");
        }
        Set<Long> dictIds = new TreeSet<>();
        for (Long dictCode : dictCodes)
        {
            SfDictData data = selectDictDataById(dictCode);
            assertDictDataUnused(data, "删除");
            if (data != null && data.getDictId() != null)
            {
                dictIds.add(data.getDictId());
            }
        }
        int rows = dictDataMapper.deleteDictDataByIds(dictCodes);
        if (rows > 0 && !dictIds.isEmpty())
        {
            touchDictTypes(SecurityUtils.getUsername(), dictIds.toArray(new Long[0]));
        }
        return rows;
    }

    /** 只触碰审计列；固定主表更新顺序，且主表更新失败时回滚字典项写入。 */
    private void touchDictTypes(String operator, Long... dictIds)
    {
        Set<Long> uniqueIds = new TreeSet<>();
        for (Long dictId : dictIds)
        {
            if (dictId != null) uniqueIds.add(dictId);
        }
        for (Long dictId : uniqueIds)
        {
            if (dictTypeMapper.updateDictTypeAudit(dictId, operator) != 1)
            {
                throw new ServiceException("更新所属字典信息失败，请刷新后重试");
            }
        }
    }

    @Override
    public boolean checkDictDataUnique(SfDictData dictData)
    {
        Long dictCode = StringUtils.isNull(dictData.getDictCode()) ? -1L : dictData.getDictCode();
        SfDictData info = dictDataMapper.checkDictDataUnique(dictData);
        if (StringUtils.isNotNull(info) && info.getDictCode().longValue() != dictCode.longValue())
        {
            return UserConstants.NOT_UNIQUE;
        }
        return UserConstants.UNIQUE;
    }

    private void assertDictDataUnused(SfDictData dictData, String action)
    {
        if (dictData == null || dictData.getDictCode() == null)
        {
            return;
        }
        if (dictDataMapper.countDictDataUsage(dictData.getDictCode()) > 0)
        {
            throw new ServiceException(String.format("%1$s已被使用，无法%2$s", dictData.getDictLabel(), action));
        }
    }

    /** 导入与手工维护共用启用项名称口径；类型行锁防止并发写入同名项。 */
    private void assertUniqueImportLabel(Long dictId, Long currentCode, String label, String status)
    {
        if (dictId == null || !UserConstants.DICT_NORMAL.equals(status) || StringUtils.isBlank(label)) return;
        SfDictType type = dictTypeMapper.selectDictTypeById(dictId);
        if (type == null || SfImportDictResolver.importFieldName(type.getDictType()) == null) return;
        SfDictType locked = dictTypeMapper.selectDictTypeByIdForUpdate(dictId);
        if (locked == null) throw new ServiceException("所属字典已删除，请刷新后重试");
        String fieldName = SfImportDictResolver.importFieldName(locked.getDictType());
        String normalized = SfImportDictResolver.normalizeLabel(label, fieldName);
        SfDictData query = new SfDictData();
        query.setDictId(dictId);
        List<SfDictData> existing = dictDataMapper.selectDictDataList(query);
        if (existing == null) return;
        for (SfDictData item : existing)
        {
            if (!UserConstants.DICT_NORMAL.equals(item.getStatus())
                || java.util.Objects.equals(currentCode, item.getDictCode())) continue;
            if (normalized.equals(SfImportDictResolver.normalizeLabel(item.getDictLabel(), fieldName)))
                throw new ServiceException(fieldName + "[" + normalized + "]已存在启用字典项，请维护唯一显示名称");
        }
    }

    private Integer normalizeDefaultFlag(Object value)
    {
        Integer code = BusinessYesNo.parseCode(value);
        if (code != null)
        {
            return code;
        }
        if (value == null || StringUtils.isBlank(String.valueOf(value)))
        {
            return BusinessYesNo.NO.getCode();
        }
        throw new ServiceException("是否默认只能为0或1");
    }
}
