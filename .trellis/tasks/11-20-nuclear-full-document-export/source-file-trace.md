# 原导入文件与整份导出调用链核对

2026-11-20，只读核对当前工作区。本文补充实施准备，不代表用户已确认字段对照或已开始业务开发。

## 已核实的调用链

| 环节 | 当前实现与证据 | 后续需要落实的行为 |
| --- | --- | --- |
| 厂内／供方详情页 | [共用页面](../../../../sfjzcms_ui/src/pages/PlanManagement/NuclearQualityPlan/index.tsx)，供方页面传入supplier；[请求入口](../../../../sfjzcms_ui/src/utils/supplierBusinessEntry.ts)选择厂内或供方URL | 复用页面和范围隔离，两种范围都支持完整Word／PDF及缺项反馈 |
| 详情页导入原件 | [importAttachment.ts](../../../../sfjzcms_ui/src/pages/PlanManagement/NuclearQualityPlan/importAttachment.ts)上传成功才替换kind=import引用，保存templateType/importedRows；index.tsx接收sanitizedSourceBase64时上传该副本，否则上传用户文件 | 以本单已保存的有效源附件为起点；导入失败不替换旧引用，不删除历史版本共用文件 |
| 供方列表导入 | [SupplierNuclearPlanImportService.java](../../../liangyu-system/src/main/java/com/liangyu/system/service/impl/SupplierNuclearPlanImportService.java)第142—147行将导入Word保存为kind=attachment，未保存templateType/importedRows | 不能仅按kind=import判断供方有没有原件；新导入需稳定源标记，历史供方附件需有依据的识别或显式关联，不能任选一个Word附件 |
| 原件清理 | [SupplierNuclearWordSource.java](../../../liangyu-system/src/main/java/com/liangyu/system/utils/SupplierNuclearWordSource.java)仅清理遗留外部样式模板指针；其余原字节保留，发现其它不允许引用则拒绝 | “原导入文件”可能是已清理副本；导出保留固定说明和正文，中核末页示例图按用户要求替换为系统工艺流程图Tab |
| 表单及附件持久化 | [Mapper](../../../liangyu-system/src/main/resources/mapper/system/SfNuclearQualityPlanMapper.xml)读取和保存sf_nuclear_quality_plan.form_json与attachment_json，详情按plan_id及未删除条件读取 | 拟复用现有两项；字段键扩展和源标记属于待确认JSON契约，不在本阶段写库。实际库列类型与历史数据覆盖情况尚未查询 |
| 后端权限 | [Controller](../../../liangyu-admin/src/main/java/com/liangyu/web/controller/plan/SfNuclearQualityPlanController.java)两个基路径共用cover-word/check和cover-word，均检查导出及详情／流程查看权限 | 继续保留范围、权限、完成状态、脏数据及下载复验边界，格式参数须白名单校验 |
| 广核文件来源 | [DocumentService.sourceBytes](../../../liangyu-system/src/main/java/com/liangyu/system/service/SfNuclearQualityPlanDocumentService.java)第297行起，广核优先直接返回classpath的cgn-quality-plan-cover.docx | 改为先找本单原导入文件；只有确无原件的手填计划才采用新完整空模板 |
| 中核文件来源 | 同上第307行起，只接受kind=import；验证templateType、上传根目录、真实路径、大小、DOCX魔数；无引用或文件丢失均阻断 | 复用路径和文件校验。区别“无原件的手填计划”与“已有源引用但原件损坏／丢失”，前者才走空模板 |
| Word生成 | [CoverWord.generate](../../../liangyu-system/src/main/java/com/liangyu/system/utils/NuclearQualityPlanCoverWord.java)先调用trimCover；第139行删除封面后全部正文元素 | 整份导出不能调用裁剪链。保留全部正文结构与固定说明，在明确槽位回填；中核工艺流程图位置由系统Tab数据生成，更新目录及页码 |
| 当前预检 | DocumentService.check/prepare验证封面与签批，下载独立再验，生成完成后才写响应 | 扩展为整份映射的缺项检查；不要仅将按钮文字改成整份导出，保留明确坐标和缺项列表 |
| PDF | 核电DocumentService目前只生成DOCX，前端[coverWord.ts](../../../../sfjzcms_ui/src/pages/PlanManagement/NuclearQualityPlan/coverWord.ts)和[service](../../../../sfjzcms_ui/src/services/quality/nuclearQualityPlan.ts)无格式选择 | 同一完整回填DOCX转换PDF。已查核电调用链未见转换组件；服务器转换环境待实施前核实，本机WPS排版验收不等于服务器已支持 |

## 需要覆盖的原件选择情形

1. 厂内详情导入的kind=import原件：验证模板及文件后复制回填。
2. 供方详情导入的kind=import原件：复用同一选择逻辑，保留供方签批来源。
3. 供方列表导入的历史kind=attachment原件：不能误判成纯手填；先解决源文件识别与关联。
4. 纯手填、确无原件：从已确认空模板生成完整正文。
5. 有源引用但物理文件丢失／格式不符：提示并阻断，不用空模板悄悄替换。
6. 旧二进制DOC：当前导出明确拒绝；完整DOCX／PDF实现不能隐去此限制。是否增加DOC转换属于后续实施能力核实，当前不承诺支持。
7. 历史版本或重新导入：使用该版本自身保存引用，不按文件名、扩展名或上传时间猜测来源，也不删除版本共用源文件。

## 本轮边界

只新增调用链证据和修正待确认文档对供方源标记的描述，没有更改上表中的业务实现。暂不启动服务、转换守护进程、构建或数据库操作。用户确认字段对照和空模板之前，导出功能继续保持未实施状态。
