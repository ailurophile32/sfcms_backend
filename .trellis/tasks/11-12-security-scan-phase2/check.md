# 第二批修复与验证记录

2026-11-12，按用户确认实施。本批完成范围不包括用户明确暂缓的档案返回链接白名单。后端 HEAD 为 `ba0e2dbdd95cbbd47d4362f59fcd9aa12af1769c`，前端 HEAD 为 `fdc02846fa1df728a98dfa0f74f221bdeae9fa87`；均未提交、未部署。

## 最终改动

| 范围 | 行为与文件 |
| --- | --- |
| 模板访问 | SafeFilePaths 与 SecurityConfig 拒绝 export-templates 公开入口；覆盖静态资源、通用下载、匿名文本预览。受权限控制的模板列表、上传、删除、导出保持可用。 |
| 专用存储 | SafeFilePaths 增加受控目录和允许缺失文件的清理解析；SysUserSignatureService、SfKnowledgeAttachmentServiceImpl、DocumentTemplateService 从 profile 或其受信父目录检查专用根、子目录和目标文件，拒绝 symlink/junction。 |
| 签名兼容 | 新目录优先，兼容同级 signatures；保存成功后才清理旧签名，非法旧路径不导致新签名丢失。 |
| 知识库清理 | 不覆盖已有随机目标文件，关闭上传流；不安全路径不删除物理文件或对应清理记录，继续处理同批其他记录；正常缺失文件仍可清理记录。 |
| 档案请求 | SfArchiveLinkClient 校验 HTTP(S) 目标、host、userinfo、fragment、端口，保留配置查询参数；不自动跟随 3xx；超时限定 1–60 秒，响应最多 1 MiB；异常日志不含原始查询或返回链接。 |
| HTTP 工具 | HttpUtils 使用 5 秒连接、10 秒读取超时及 1 MiB 响应限制，关闭流并 disconnect；默认 TLS 证书/主机名校验，非 HTTP(S) 连接拒绝；失败不返回部分响应。保留 GBK、POST body、既有 SSL 参数/文本行为及第一批日志保护。 |

生产代码共 7 个文件；新增 5 个正式测试类和 1 个测试辅助类，扩展第一批 3 个测试文件。未改变数据库结构或数据、公开 API 参数、HRP 签名、普通业务附件权限、前端页面或档案新标签页流程。没有新增依赖或修改 Maven 配置。

## 验证

运行环境：Microsoft JDK 21.0.10、Maven 3.9.15、Spring Boot 4.0.6，编译 release=21。使用宿主环境运行本机文件系统及 HTTP(S) 桩，以避免第一批已确认的沙箱 junction / Mockito 限制；没有连接业务数据库或真实外部服务。

实际成功命令：

```powershell
mvn -o -pl liangyu-admin -am '-Dtest=SafeFilePathsTest,TemporaryDownloadSecurityTest,SysUserSignatureServiceSecurityTest,SfKnowledgeAttachmentServiceImplTest,SfKnowledgeAttachmentPathSecurityTest,DocumentTemplateSecurityTest,SfArchiveLinkClientSecurityTest,ProfileResourceResolverTest,CommonControllerSecurityTest,HttpUtilsLogSecurityTest,HttpUtilsTransportSecurityTest' '-Dsurefire.failIfNoSpecifiedTests=false' test
mvn -o -pl liangyu-admin -am -DskipTests compile
git diff --check
```

依据本次 11 个 Surefire XML 汇总：

| 模块 | 测试 | 失败/错误 | 跳过 |
| --- | ---: | ---: | ---: |
| liangyu-system | 66 | 0 | 0 |
| liangyu-framework | 8 | 0 | 0 |
| liangyu-admin | 3 | 0 | 0 |
| 合计 | 77 | 0 | 0 |

测试实际创建 Windows junction，覆盖专用根和子目录读写/删除拒绝、历史签名、保存失败清理、知识库历史修订与归属、模板权限与正常导出。HTTP 桩覆盖 301/302/303/307/308 不跟随、固定长度/分块超大响应、真实读取超时、正常编码与请求体。HTTPS 桩动态生成本机证书，验证不可信证书拒绝、受信证书正常访问、错误主机名拒绝；证书和密钥仅为 JUnit 临时测试资产。

独立编译 BUILD SUCCESS；git diff --check 通过。构建仍有既有 Lombok、弃用 API 和资源编码提示，本批未做无关调整。

## 审查与限制

- BLOCKER：本批范围内未发现阻断项；两路只读复核完成，主代理点验关键证据。
- WARN：返回链接白名单按用户要求暂缓，代码仍仅保留原有 HTTP(S)+host 基础检查，不能宣称该边界已完整修复。普通业务附件授权、HRP 协议和生产代理暴露仍属后续事项。
- WARN：profile 与其父级是配置的信任锚点，部署权限需保护这些目录；不承诺防御应用账号级攻击者的全部并发文件替换。知识库路径当前固定为同级目录，不支持任意独立根配置。
- NIT：尚未单独搭建完整 SecurityConfig 过滤链测试；实际静态资源处理器和通用入口的拒绝行为已测试。原厂复扫、生产联调及浏览器验收未执行。

规范同步判断：本批不新增业务/API/数据库契约；安全实现、配置根信任条件与暂缓事项在本任务 design.md/check.md 记录，未改写无关架构规范。

## 并发修改与交付

以开始时的两仓库 HEAD 和全部已修改/未跟踪文件 SHA-256 为基线。第一批重叠的 SafeFilePaths、HttpUtils、SecurityConfig 及 3 个回归文件只作本批增量扩展；其他既有改动哈希不变，前端 dist.tar.gz 保留且哈希不变。无删除文件、数据库迁移或临时脚本遗留；仅保留正式回归测试、任务记录和 Maven 正常构建报告。

后端建议提交说明：`fix: 加固专用文件存储与外部 HTTP 调用边界`。实际提交需与第一批共享改动一起审查，当前未暂存或提交。前端本批无 diff，无提交需求。
