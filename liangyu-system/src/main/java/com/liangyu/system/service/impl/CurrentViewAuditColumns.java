package com.liangyu.system.service.impl;

import java.util.Date;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import com.liangyu.common.core.domain.BaseEntity;
import com.liangyu.common.core.domain.entity.SysUser;
import com.liangyu.common.utils.DateUtils;
import com.liangyu.common.utils.StringUtils;
import com.liangyu.common.utils.poi.CurrentViewExcelExporter.Column;
import com.liangyu.system.mapper.SysUserMapper;
import com.liangyu.system.registry.TableConfigurationRegistry;

/** 为当前视图补齐已注册的审计列；保留业务取值规则，不改变固定台账导出。 */
final class CurrentViewAuditColumns
{
    private CurrentViewAuditColumns()
    {
    }

    /** 只补菜单白名单中缺失的列；人员查询缓存仅在本次导出内复用。 */
    static <T extends BaseEntity> void register(String tableName, Map<String, Column<T>> columns,
            SysUserMapper users)
    {
        Map<String, Optional<SysUser>> cache = new HashMap<>();
        add(tableName, columns, "createBy", "创建人", 130,
            row -> displayName(row.getCreateUserId(), row.getCreateBy(), users, cache));
        add(tableName, columns, "createTime", "创建时间", 180,
            row -> dateTime(row.getCreateTime()));
        add(tableName, columns, "updateBy", "更新人", 130,
            row -> displayName(row.getUpdateUserId(), row.getUpdateBy(), users, cache));
        add(tableName, columns, "updateTime", "更新时间", 180,
            row -> dateTime(row.getUpdateTime()));
    }

    private static <T> void add(String tableName, Map<String, Column<T>> columns, String key,
            String title, int width, Function<T, Object> extractor)
    {
        if (TableConfigurationRegistry.isRegisteredColumn(tableName, key))
        {
            columns.putIfAbsent(key, new Column<>(key, title, width, extractor));
        }
    }

    /** 优先用稳定用户 ID 查询昵称，历史记录按账号查询；无法解析时回退原账号。 */
    private static String displayName(Long userId, String account, SysUserMapper users,
            Map<String, Optional<SysUser>> cache)
    {
        if (userId == null && StringUtils.isBlank(account))
        {
            return "";
        }
        String key = userId == null ? "account:" + account : "id:" + userId;
        SysUser user = cache.computeIfAbsent(key, ignored -> Optional.ofNullable(userId == null
            ? users.selectUserByUserName(account) : users.selectUserById(userId))).orElse(null);
        return user == null ? StringUtils.defaultString(account)
            : StringUtils.defaultIfBlank(user.getNickName(), StringUtils.defaultIfBlank(user.getUserName(), account));
    }

    private static String dateTime(Date value)
    {
        return value == null ? "" : DateUtils.parseDateToStr("yyyy-MM-dd HH:mm:ss", value);
    }
}
