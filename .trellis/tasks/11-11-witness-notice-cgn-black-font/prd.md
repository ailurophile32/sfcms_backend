# 广核见证通知单导出字体统一为黑色

需求与业务结论唯一来源：[前端主 PRD](../../../../sfjzcms_ui/.scratch/witness-notice-cgn-black-font/PRD.md)。

## 后端实现

- 仅在广核 XLS 写出前，将字体表中全部有效字体设为黑色，跳过 HSSF 保留索引 4；不修改模板文件和非颜色属性。
- 聚焦测试实际生成 XLS，验证手选与自动识别、业务值、字体/富文本、单元格样式、合并/尺寸/打印配置及原件不变。
- 无数据库、接口或依赖变更；不启动服务，不改已有进程；验证结束检查本轮 Maven 及测试子进程退出。

## 交付

2026-11-11 已完成；三项定向回归通过。命令、覆盖项、未验证项和进程记录见 [主任务验证记录](../../../../sfjzcms_ui/.scratch/witness-notice-cgn-black-font/VALIDATION.md)。

后续按用户要求补充中核/常规 DOC 黑字与去高亮，7 项标准 Maven 定向编译/测试通过，359/360 实际下载重新核对通过；最新证据见 [颜色验证](../../../../sfjzcms_ui/.scratch/witness-notice-cgn-black-font/COLOR-VALIDATION.md)。
