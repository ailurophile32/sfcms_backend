# IIS 验证服务部署说明

## 目标

IIS 只负责一次 Windows 域账号验证，不反向代理 sfjz 整站。

访问链路：

```text
浏览器 -> sfjz /api/sso/start -> IIS /sfjz-sso/check.ashx -> sfjz /sso/callback -> sfjz 登录页
```

## 部署文件

```text
deploy-sfjz-iis-sso-ticket.ps1
iis-sfjz-sso/check.ashx
iis-sfjz-sso/web.config
```

## IIS 服务器部署

用管理员 PowerShell 在本目录执行：

```powershell
.\deploy-sfjz-iis-sso-ticket.ps1 `
  -SiteName "Default Web Site" `
  -AppName "sfjz-sso" `
  -PhysicalPath "C:\inetpub\sfjz-sso" `
  -TicketSecret "请改成一段足够长的随机字符串"
```

脚本会安装 IIS、ASP.NET 4.5、Windows Authentication，创建 `/sfjz-sso` 应用，并关闭匿名认证、开启 Windows 认证。

## sfjz 后端配置

`liangyu-admin/src/main/resources/application.yml` 中修改：

```yaml
sso:
  iis-check-url: http://IIS服务器地址/sfjz-sso/check.ashx
  ticket-secret: 请改成和部署脚本一致的随机字符串
  ticket-ttl-seconds: 60
  frontend-login-path: /user/login
```

`sso.ticket-secret` 必须和 IIS 的 `TicketSecret` 完全一致，不要使用 `token.secret`。

## 用户匹配规则

IIS 取到的账号：

```text
DOMAIN\zhangsan
zhangsan@sfjz.local
```

sfjz 后端会规范化为：

```text
zhangsan
```

然后匹配：

```text
sys_user.user_name = zhangsan
```

## 验证

1. 本地电脑使用域账号登录 Windows。
2. 浏览器打开 sfjz 首页。
3. 没有 sfjz token 时，前端进入 `/api/sso/start`。
4. IIS 完成 Windows Authentication 后带 ticket 跳回 sfjz。
5. sfjz 校验 ticket，用户存在且启用则进入主页。
6. 用户不存在、禁用、ticket 过期或签名错误时，回到 `/user/login` 并保留账号密码登录。
