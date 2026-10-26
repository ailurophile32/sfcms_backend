# 技术设计

## 边界与数据流

```text
sf_internal_witness_plan.job_no
  -> JobNoCapacityParser
  -> SfInternalWitnessPlan.capacityMw（非持久化）
  -> 列表 JSON / 详情 JSON / 当前视图导出
  -> 前端“容量值”列
```

容量解析由后端单点负责，前端只格式化展示，不复制业务规则。

## 解析契约

输入先执行兼容性规范化：NFKC、trim、转大写。若存在标准 SAP 前缀 `Z-1307`，先剥离前缀。

解析优先级：

1. 标准 12 位工号：
   - `^[AB][BNS]`、`^NE`、`^NF`：读取规范化工号第 3-5 位三位数字。
   - 其他标准编码：读取第 2-5 位四位数字。
2. 标准编码无法匹配时，识别原始文本末尾独立的 `数字 + MW`。
3. 其余情况返回 `null`。

规则必须严格校验标准工号结构，避免把任意字符串中的数字误判为容量。解析器不得修改传入工号。

## 接口与持久化

- `SfInternalWitnessPlan` 增加 `Integer capacityMw`，不进入 MyBatis insert/update，不增加 SQL 字段。
- Service 在返回行数据及当前视图导出前统一填充该字段。
- 现有列表接口为兼容性新增字段，不修改既有字段和响应包装。
- 当前视图导出注册 `capacityMw`，导出格式为 `<数字>MW` 或“未分类”。
- 固定完整导出继续保持既有列数和字段顺序。

## 前端

- TypeScript 类型增加 `capacityMw?: number`。
- 共享列定义在 `PLAN_INTERNAL_WITNESS_PLAN_COLUMN_DEFINITIONS` 中将 `capacityMw` 放在 `jobNo` 之后，默认显示。
- 页面继续通过共享 `columnData` 构建列表列；只增加必要的格式化渲染，不新增表单字段和搜索条件。
- `plan-internal-witness-plan` 前端注册和后端白名单同步加入 `capacityMw`。

## 兼容性与回滚

- 无数据库变更，无 SQL 回滚。
- 解析失败只影响容量展示，不影响计划查询、编辑、下达和通知流程。
- 如需回滚，删除派生字段、解析器、容量列与注册项即可，原始业务数据不受影响。

## 测试策略

- 解析器单元测试覆盖标准四位、三位、SAP、全角/大小写、历史文本和非法输入。
- 后端注册测试验证容量列已注册且辅助列仍被排除。
- 当前视图导出测试验证合法容量列可以导出。
- 前端共享列和注册测试验证容量列完整接入。
- 运行聚焦测试、前端构建和后端编译。
