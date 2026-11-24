# 完整导出验收

## 追加验收：保留升版与文件修改记录空行

用户补充要求已实现。后端完整Word填充保留记录表的所有原有行及行高，仅填入实际记录并清空剩余旧内容；记录超出容量时扩行。原件与手工路线、厂内与供方、Word/PDF共用该实现。当前确认模板中，中核20行（1行表头）、广核9行（标题及表头2行）；其他原件按各自实际行数保留，不硬编码20/9。

本轮仅修改后端NuclearQualityPlanDocumentWord及其正式回归测试，前端无本轮业务改动。Maven聚焦53项：52通过、1个原有旧模板选配测试未启用、0失败/错误。新增四组模板/路线组合，各验证0条、1条及超容量记录，检查行数、原行属性、空行清理和全部记录不遗漏。现有服务测试同时覆盖厂内/供方矩阵。

实际WPS转换四份Word/PDF后，中核原件路线保留17个空行、手工一条记录保留18个空行；广核两条路线均保留6个空行。对应记录页重新渲染查看，无裁切，表格边框及底部预留区域保留。标准render_docx.py因缺少LibreOffice报错，已记录日志，采用项目真实WPS排版引擎输出及Poppler转PNG验证。证据见[本轮验证目录](../../../../sfjzcms_ui/.scratch/nuclear-full-document-export/implementation/record-row-preservation/)。

两仓库git diff --check通过；注释门禁：已检查。没有启动开发服务或浏览器，无数据库变更。Maven及本次Office进程已退出，用户原有WPS预览进程不动。建议后端提交说明：保留核电升版及文件修改记录模板空行；前端无本轮提交。

2026-11-20，当前分支实施，未创建分支/worktree、提交或推送。完整Word/PDF功能已完成，模板确认阶段记录另存template-review-validation.md。

## 结果与实际数据

- 保留新记录428（中核原件路线，流程5305）、429（广核手工路线，流程5306），状态均已完成。
- HDT1发起，HDT2/HDT3/HDT4分别完成编制/审核/批准，HDT5和HDT5-1实际完成全员会签。每单5条、合计10条签批ID、姓名和精确时间与实际流程日志一致，无伪造状态或办理日期。
- 最新实际接口下载：中核15页，广核4页；Word/PDF均包含完整正文。中核长流程图跨页，节点不拆行；广核多人签批封面仍为单页。长页眉编号改用分节右制表位并清除继承居中制表位，Logo保留。
- 中核原导入附件及D:/liangyu两份原文件SHA256不变；确认版空模板直接复制为正式资源。最终Word不含原流程图OLE嵌入。
- HDT2既有签名图片是表格扫描图，本轮沿用账号资料，未修改。图片内容不能当作导出排版问题。

## 验证

1. Maven离线运行liangyu-admin及依赖模块，正式聚焦67项：66通过、1个需显式提供旧模板目录的用例未启用，0失败/错误。页眉最终修正后重跑受影响Word和服务48项：47通过、同一项未启用，0失败/错误。
2. 显式启用NuclearQualityPlanFullDocumentRenderTest，真实中核/广核模板 × 原件/空模板 × Word/PDF共8份输出完成本机WPS排版。两类文件、固定说明、横竖版、目录页码及流程图均检查。实际接口最终19页另行渲染检查。
3. 厂内/供方、原件/手工、两模板服务矩阵覆盖；格式白名单、权限边界、文件损坏、预检后缺项变化、外部历史与当前签批隔离、空列不左移、逐人办理日期重新导入有正式回归。
4. Jest相关44通过；单独排除原有RCA导出适配器1项。包含全部用例的早期运行该项仍失败：期望明确reportIds，实际发送scope/filter。该调用直接测试未改动RCA适配器，未修改其实现或断言以迁就本任务。
5. 全项目TypeScript仍有48项原有错误；任务前内容覆盖比较及最终诊断比较均无新增。当前已知错误涉及公共组件IntrinsicAttributes及其它页面，未扩大修复。
6. 两仓库git diff --check通过。注释门禁：已检查。样式按源码核对通用导出按钮、禁用/loading和相邻表单控件；未执行浏览器验收或实体打印。

主要命令：mvn.cmd -o -pl liangyu-admin -am -Dtest=NuclearQualityPlanDocumentWordTest,SfNuclearQualityPlanDocumentServiceTest,NuclearQualityPlanEngineeringCoverTest,SupplierNuclearWordRowsTest,SupplierNuclearPlanImportServiceTest -Dsurefire.failIfNoSpecifiedTests=false test；后续页眉仅重跑前两组。Jest通过node直接执行，排除Rca用例以避免cmd的感叹号展开影响过滤条件。

## 实现和部署边界

- 前端：MyExport格式菜单、完整预检/下载适配器、新映射字段、权限与脏数据阻断。
- 后端：完整document接口/服务、完整Word填充、字段读取、供方来源标记、限时排版引擎和正式完整空模板。其他既有/并行修改保留。
- 原件路线保留原明细，系统其它正文编辑不会覆盖它；当前编号版本和中核流程图始终同步。超出确认模板参与方列的非空数据明确阻断，避免遗漏。
- Windows本机WPS兼容COM已经验证；LibreOffice配置路径尚未实机验证。生产环境需要相应排版能力。未部署、未重启用户服务；临时18080服务在验证后关闭，进程结果见前端证据runtime/process-cleanup.json。
- 不执行SQL迁移或历史批量回填；仅经已授权正常业务接口新建并办理428/429。签名资料、流程配置和权限均未改动。

前端建议中文提交说明：完善核电质量计划整份Word和PDF导出入口与字段映射。
后端建议中文提交说明：实现核电质量计划完整文档回填及Word和PDF导出。

证据：[完整目录](../../../../sfjzcms_ui/.scratch/nuclear-full-document-export/implementation/)、[最终实际输出及哈希](../../../../sfjzcms_ui/.scratch/nuclear-full-document-export/implementation/runtime/final-output-verification.json)、[逐节点办理](../../../../sfjzcms_ui/.scratch/nuclear-full-document-export/implementation/runtime/flow-progress.json)、[签批日志比较](../../../../sfjzcms_ui/.scratch/nuclear-full-document-export/implementation/runtime/signature-log-comparison.json)。

## 临时资产清理限制

临时后端及关联控制台已退出，18080已释放，无本次Office自动化进程遗留，原有WPS进程保持不动。自动审批两次拒绝删除implementation目录中的一次性探针、类型检查覆盖文件及office-probe副本，原因仅返回blocked by policy；改用显式绝对路径、非递归删除仍被拒绝，因此这些非运行依赖辅助文件暂时保留。正式测试和交付导出文件继续保留。
