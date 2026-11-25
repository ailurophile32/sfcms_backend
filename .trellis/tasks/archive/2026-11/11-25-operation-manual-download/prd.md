# 操作手册迁移后端鉴权下载

## Goal

主需求与验收结论维护在 [前端主任务](../../../../../../sfjzcms_ui/.scratch/operation-manual-download/PRD.md)，迁移执行见 [Issue 02](../../../../../../sfjzcms_ui/.scratch/operation-manual-download/issues/02-backend-download.md)。用户已明确授权迁移至后端 doc，通过登录态下载。

## Requirements

- 后端原件保存于根 doc，Maven 仅打包手册本身，关闭二进制过滤；不公开映射文档目录。
- CommonController 提供固定文件下载，复用认证、错误处理和附件响应头；不改库、无路径入参、不新增菜单权限。
- 前端复用鉴权下载工具并删除原静态文件。

## Acceptance Criteria

- [x] 匿名请求被拒绝；登录用户获取与原件一致的 PDF 和中文下载文件名（MockMvc）。
- [x] 客户端文件名/删除参数不能改变固定手册的读取。
- [x] 定向测试通过，后端 JAR 正确收录；前端构建不再携带手册。

## Notes

- 不新建分支、worktree、PR，不推送；不启动新服务，不重启或终止用户现有进程。
- 采用现有 CommonController 和公共下载工具完成最小修改，无新增依赖。
- 前端 44 项测试、后端 5 项测试及两端构建通过；类型检查与前基线一致。未执行浏览器验收、真实 HTTP 性能采样或线上部署，详细证据与限制见主任务 Issue 02。
