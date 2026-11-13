# JS 硬编码本轮整改

用户授权开始整改，并补充要求清理注释中的敏感地址/路径等信息。沿用“不修改 YAML、不构建、不按误报关闭 PDF 告警”的范围。前端当前分支既有密码表单相关修改、`src/requestErrorConfig.ts` 和 `dist.tar.gz` 全部保留；对本轮开始时已有未提交文件的内容摘要复核一致。

## 本轮实际修改

| 文件 | 修改 | 业务影响 |
| --- | --- | --- |
| `sfjzcms_ui/mock/user.ts` | 删除源码内固定演示账号/口令比较，改为开发进程环境变量；未配置不接受模拟登录；删除按移动登录类型直接成功的分支 | 仅改变遗留 mock 登录。使用它的演示客户端需配置变量；正式登录请求和后端鉴权未修改 |
| `sfjzcms_ui/config/proxy.ts` | 删除两条包含具体主机/端口的代理地址示例注释 | 可执行代码不变，继续使用现有 `API_TARGET`；本机开发回退、公开示例配置没有作为内部生产凭据删除 |
| `sfjzcms_ui/src/services/system/auth.ts` | 精简 SSO 注释中的具体认证实现细节 | 可执行代码不变；该注释对应报告 JS 硬编码第 89 条，仍待复扫确认 |
| `sfjzcms_ui/scripts/mock-user-credentials.test.ts` | 增加 mock 配置缺失、错误凭据、两种角色和移动类型绕过的回归测试 | 测试放在 scripts，避免混入 mock 路由目录；测试秘密运行时生成 |

mock 使用的配置键仅由运行 mock 的开发进程提供：

- `SFJZ_MOCK_ADMIN_USERNAME`
- `SFJZ_MOCK_ADMIN_PASSWORD`
- `SFJZ_MOCK_USER_USERNAME`
- `SFJZ_MOCK_USER_PASSWORD`

没有新增生产环境部署要求，没有将真实秘密放入浏览器运行配置或构建配置。保留原登录响应字段、角色标识和演示路由。此前已移除 `requestErrorConfig.ts` 的固定 query token 遗留代码，本轮未重复修改该文件。

## 核对范围与报告状态

只读核对覆盖 src/config/public/mock 中 512 个 JS/TS/TSX/JSON 文件（排除生成目录及测试）。查到可执行固定凭据的位置是上述遗留 mock；本轮未定位到需要迁移的生产 API 密钥、数据库密码、加密密钥或内部生产 URL。代理示例注释属于信息清理，不夸大为已消除生产凭据泄露。

PDF 142 个编号及 30 个文件保留在 `js-hardcoding-ledger.csv`。第 89 条做了注释精简，其余 141 条本轮未作针对性源码改动。类型名、界面文案、同源业务 API 路径和动态令牌不通过改名/拆字符串方式处理。没有将任何告警按误报关闭；没有 Xcheck 复扫结果，142 条均未确认关闭。

## 实际验证

```powershell
.\node_modules\.bin\jest.cmd scripts/mock-user-credentials.test.ts src/services/system/auth.sso.test.ts src/requestErrorConfig.sso.test.ts --runInBand
```

3 个测试套件、20 项测试全部通过。Jest 使用项目已有 Umi 测试初始化；没有执行 Maven、前端 build、打包或浏览器验收。

```powershell
.\node_modules\.bin\biome.cmd lint mock/user.ts config/proxy.ts src/services/system/auth.ts scripts/mock-user-credentials.test.ts --max-diagnostics=8
```

Biome 按仓库配置实际检查 2 个文件，退出成功；提示两项既有 Node 内建模块 import 风格信息，未批量格式化。另用本地 TypeScript AST 验证两份注释修改前后可执行代码一致，mock 及新增测试语法检查通过。`git diff --check` 通过，前后端 YAML 内容差异为零。

注释门禁：已检查。本轮未触及页面 DOM、样式、路由、菜单、权限、API 契约或数据库。未构建，旧 dist/部署包未更新；不能将本轮源码检查等同于线上已生效或扫描告警关闭。

建议提交说明：`清理前端地址注释并移除模拟登录固定凭据`。未提交或推送。
