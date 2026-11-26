package com.liangyu.system.domain.vo;

import java.util.List;
import java.util.Map;

/** 当前模板别名增量；未提交字段保持原值，remove 表示恢复业务原值。 */
public record SfWitnessNoticeAliasConfigPatch(Integer expectedVersion, Map<String, String> set, List<String> remove) { }
