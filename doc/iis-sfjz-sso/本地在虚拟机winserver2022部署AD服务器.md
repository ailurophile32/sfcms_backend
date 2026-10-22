

> 历史 AD/旧 ticket 实验资料：以下票据脚本和回调配置不适用于当前简化 SSO。当前部署以 [AUTH_USER/JWT 双通道说明](IIS-SFJZ-SSO-部署说明.md) 为准；本次不新增 AD 服务器或签名桥接。

### 详细部署流程
下面给你一套从“全新 WinServer2022 VM”到“能用域账户登录”的完整流程。按你的信息写死：

```latex
服务器固定 IP：192.168.226.131
域名：sfjz
推荐完整 AD 域名：sfjz.local
NetBIOS 域名：SFJZ
```

注意：AD 最好不要只建单标签域 `sfjz`，建议建成 `sfjz.local`，但用户登录时仍然可以用：

```latex
SFJZ\用户名
```

**一、配置服务器固定 IP**

以管理员打开 PowerShell。

先查看网卡名：

```powershell
Get-NetAdapter
```

如果网卡名是 `Ethernet`，执行：

```powershell
New-NetIPAddress -InterfaceAlias "Ethernet" -IPAddress 192.168.226.131 -PrefixLength 24 -DefaultGateway 192.168.226.2
Set-DnsClientServerAddress -InterfaceAlias "Ethernet" -ServerAddresses 192.168.226.131
```

**<font style="color:#DF2A3F;">我的是Ethernet0，命令修改后执行这一条会报错已经存在，则替代方法如下</font>**

```shell
那就把命令里的网卡名改成 `Ethernet0`：

```powershell
New-NetIPAddress -InterfaceAlias "Ethernet0" -IPAddress 192.168.226.131 -PrefixLength 24 -DefaultGateway 192.168.226.2
Set-DnsClientServerAddress -InterfaceAlias "Ethernet0" -ServerAddresses 192.168.226.131
```

如果第一条还报“已经存在 IP/网关”，改用覆盖式命令：

```powershell
netsh interface ipv4 set address name="Ethernet0" static 192.168.226.131 255.255.255.0 192.168.226.2
netsh interface ipv4 set dns name="Ethernet0" static 192.168.226.131
```

检查：

```powershell
ipconfig /all
```

确认 `Ethernet0` 下是：

```text
IPv4 地址：192.168.226.131
默认网关：192.168.226.2
DNS 服务器：192.168.226.131
```
```



如果网关不是 `192.168.226.2`，先用实际网关替换。VMware NAT 常见是 `192.168.226.2`。

检查：

```powershell
ipconfig /all
```

确认看到：

```latex
IPv4 地址：192.168.226.131
DNS 服务器：192.168.226.131
```

**二、修改服务器名称**

建议先改名，例如：

```powershell
Rename-Computer -NewName "DC01" -Restart
```

重启后，用本地管理员账户重新登录。

**三、安装 AD 域服务和 DNS**

管理员 PowerShell 执行：

```powershell
Install-WindowsFeature AD-Domain-Services,DNS -IncludeManagementTools
```

检查安装结果：

```powershell
Get-WindowsFeature AD-Domain-Services,DNS
```

`Install State` 应该是 `Installed`。

**四、提升为域控制器**

推荐创建新林 `sfjz.local`，NetBIOS 名为 `SFJZ`：

```powershell
Install-ADDSForest `
  -DomainName "sfjz.local" `
  -DomainNetbiosName "SFJZ" `
  -InstallDns `
  -SafeModeAdministratorPassword (Read-Host -AsSecureString "输入目录服务还原模式DSRM密码") `
  -Force
```

执行后会自动重启。

DSRM 密码注意：我输入的是<font style="color:#DF2A3F;">caoyang@123</font>

+ 不是域管理员密码
+ 是 AD 故障恢复用密码
+ 要单独保存好

**五、用域管理员登录**

重启后，登录界面选择 `其他用户`，输入：

```latex
SFJZ\Administrator
```

密码用原来本地 Administrator 密码，提升为域控后它会变成域管理员账户。

也可以用：

```latex
Administrator@sfjz.local
```

**六、确认 AD 和 DNS 正常**

管理员 PowerShell 执行：

```powershell
dcdiag
```

再执行：

```powershell
nslookup sfjz.local
nslookup dc01.sfjz.local
nltest /dsgetdc:sfjz.local
```

如果都能返回 `192.168.226.131` 或 `DC01`，说明域控正常。

`服务器: Unknown / Address: ::1` 的意思是：当前 DNS 查询用的是本机 IPv6 回环地址 `::1`，但这个 DNS 服务器地址没有反向解析名称，所以显示 `Unknown`。这不影响 AD 使用  

**七、新建域用户**

打开：

```latex
服务器管理器 -> 工具 -> Active Directory 用户和计算机
```

展开：

```latex
sfjz.local -> Users
```

右键 `Users`：

```latex
新建 -> 用户
```

示例：

```latex
姓：zhang
名：san
用户登录名：zhangsan
```



设置密码，建议取消：

```latex
用户下次登录时须更改密码
```

如果是测试环境，可以勾选：

```latex
密码永不过期
```

创建完成后，用户登录格式是：

```latex
SFJZ\zhangsan
```

或：

```latex
zhangsan@sfjz.local
```

![](https://cdn.nlark.com/yuque/0/2026/png/27876445/1782957689366-7bbd4d8b-022d-439d-8fee-25cd57983ca1.png)

![密码是123456@ZS](https://cdn.nlark.com/yuque/0/2026/png/27876445/1782957727562-5f8520e1-62c0-4ebc-a464-3cee65bb46ae.png)

**八、允许域用户远程登录服务器**

如果要让 `zhangsan` 可以远程桌面登录这台域控，执行：

```powershell
Add-LocalGroupMember -Group "Remote Desktop Users" -Member "SFJZ\zhangsan"
```

开启远程桌面和防火墙：

```powershell
Set-ItemProperty "HKLM:\System\CurrentControlSet\Control\Terminal Server" -Name fDenyTSConnections -Value 0
Enable-NetFirewallRule -DisplayGroup "Remote Desktop"
```

注意：域控上没有普通本地用户组概念，普通域用户登录域控本身不是常规做法。更推荐后面再建一台成员服务器，让普通域用户登录成员服务器。

**九、让其他 Windows 电脑加入域**

客户端电脑 DNS 必须指向域控：

```latex
首选 DNS：192.168.226.131
```

![](https://cdn.nlark.com/yuque/0/2026/png/27876445/1782959478267-51abfc69-edab-4a8a-9b1b-26e650eecc19.png)![](https://cdn.nlark.com/yuque/0/2026/png/27876445/1782959576118-f670b4af-8c1a-41bc-992a-d2d1296018a7.png)

客户端加域 PowerShell：

```powershell
Add-Computer -DomainName "sfjz.local" -Credential "SFJZ\Administrator" -Restart
```

![密码是admin的管理员密码](https://cdn.nlark.com/yuque/0/2026/png/27876445/1782958174306-24746181-f325-4b92-8318-a0a3923c467d.png)

重启后用域用户登录：

```latex
SFJZ\zhangsan
```

**十、常用检查命令**

查看当前登录用户：

```powershell
whoami
```

刷新组策略：

```powershell
gpupdate /force
```

检查域控：

```powershell
nltest /dsgetdc:sfjz.local
```

检查域信任：

```powershell
nltest /sc_verify:sfjz.local
```

跳过：OU、组策略、权限分层设计。先把域控、DNS、用户、登录跑通；后面需要再加。



### 客户端登录方法
![](https://cdn.nlark.com/yuque/0/2026/png/27876445/1782960603175-528de712-c724-4f20-9610-abbcfd9f8ea0.png)![](https://cdn.nlark.com/yuque/0/2026/png/27876445/1782961055335-60899b32-36f4-4182-a839-fce33b12f278.png)

客户端用 `zhangsan` 登录域时，需要先联系 AD/DNS。你的 AD 在 VM 里，VM 关着，客户端就找不到域控。

最稳流程：

**<font style="color:#DF2A3F;">方案一：先用客户端本地账号登录，再启动 AD VM【默认这种方法】</font>**

客户端登录界面输入本地账号：

```latex
.\Administrator
```

或：

```latex
客户端电脑名\本地管理员用户名
```

登录后启动 AD 服务器 VM，等 2-5 分钟。

在客户端测试：

```powershell
ping 192.168.226.131
nslookup sfjz.local 192.168.226.131
nltest /dsgetdc:sfjz.local
```

确认正常后，锁屏或切换用户：

```latex
Win + L
```

再登录：

```latex
SFJZ\zhangsan
```

或：

```latex
zhangsan@sfjz.local
```

**方案二：让客户端缓存域账号登录**

先在 AD VM 开启时，用 `SFJZ\zhangsan` 成功登录客户端一次。以后 AD VM 关闭时，Windows 通常也能用缓存凭据登录。

确认客户端允许缓存登录：

```powershell
secpol.msc
```

进入：

```latex
本地策略 -> 安全选项 -> 交互式登录: 可缓存的以前登录次数
```

设置成：

```latex
10
```

不要是 `0`。

注意：缓存登录只能进系统，进系统后如果 AD VM 还是关闭，域策略、共享盘、域认证服务还是不可用。

**方案三：让 AD VM 随宿主机自动启动**

如果你的 VM 跑在 Hyper-V 上，在宿主机执行：

```powershell
Set-VM -Name "DC01" -AutomaticStartAction Start -AutomaticStartDelay 30
```

如果是 VMware Workstation，建议先用本地账号登录客户端，再手动启动 VM。Workstation 普通 GUI VM 不适合当必须先于登录启动的域控。

**建议你现在这样做**

1. 客户端保留一个本地管理员账号，专门用于 AD VM 没启动时登录。
2. AD VM 开机后，再用 `SFJZ\zhangsan` 登录。
3. `zhangsan` 至少成功登录客户端一次，留下缓存凭据。
4. 长期用的话，AD 域控最好放到独立主机、NAS、服务器或一直开着的 VM，不要放在必须靠域账号登录才能启动的同一台客户端上。

跳过：复杂高可用域控。你现在先保证“本地账号能启动 VM，域账号能登录客户端”就够了。





### 增加授权sso
[IIS-SFJZ-SSO-部署说明.md](https://www.yuque.com/attachments/yuque/0/2026/md/27876445/1782982044476-02a09f9e-2ff6-4d98-b148-43c5991fc5da.md)

![](https://cdn.nlark.com/yuque/0/2026/png/27876445/1782985043536-477dd6f1-e755-4ecf-adca-afd24517df46.png)![](https://cdn.nlark.com/yuque/0/2026/png/27876445/1782985055907-6f17c1e4-2c42-4280-9dda-7933849b68fd.png)

```shell
cd C:\inetpub\sfjz-sso
.\deploy-sfjz-iis-sso-ticket.ps1 `
  -SiteName "Default Web Site" `
  -AppName "sfjz-sso" `
  -PhysicalPath "C:\inetpub\sfjz-sso" `
  -TicketSecret "sfjzcms20260702"
```

```shell
param(
    [string]$SiteName = "Default Web Site",
    [string]$AppName = "sfjz-sso",
    [string]$PhysicalPath = "C:\inetpub\sfjz-sso",
    [string]$TicketSecret = "change-this-sso-ticket-secret"
)

$ErrorActionPreference = "Stop"

function Require-Admin {
    $id = [Security.Principal.WindowsIdentity]::GetCurrent()
    $principal = [Security.Principal.WindowsPrincipal]::new($id)
    if (-not $principal.IsInRole([Security.Principal.WindowsBuiltInRole]::Administrator)) {
        throw "Run PowerShell as Administrator."
    }
}

function Install-IisFeatures {
    Install-WindowsFeature `
        Web-Server, `
        Web-Mgmt-Console, `
        Web-Windows-Auth, `
        Web-Asp-Net45, `
        Web-Net-Ext45, `
        Web-ISAPI-Ext, `
        Web-ISAPI-Filter | Out-Null
}

function Deploy-Files {
    $folderSource = Join-Path $PSScriptRoot "iis-sfjz-sso"
    $flatSource = $PSScriptRoot
    if ((Test-Path (Join-Path $folderSource "check.ashx")) -and (Test-Path (Join-Path $folderSource "web.config"))) {
        $source = $folderSource
    } elseif ((Test-Path (Join-Path $flatSource "check.ashx")) -and (Test-Path (Join-Path $flatSource "web.config"))) {
        $source = $flatSource
    } else {
        throw "Missing IIS SSO files. Put iis-sfjz-sso\check.ashx and web.config next to this script, or put check.ashx and web.config directly next to this script."
    }

    New-Item -ItemType Directory -Force -Path $PhysicalPath | Out-Null
    Copy-IfDifferent -Source (Join-Path $source "check.ashx") -Destination (Join-Path $PhysicalPath "check.ashx")
    Copy-IfDifferent -Source (Join-Path $source "web.config") -Destination (Join-Path $PhysicalPath "web.config")

    [xml]$config = Get-Content -LiteralPath (Join-Path $PhysicalPath "web.config")
    $config.configuration.appSettings.add | Where-Object { $_.key -eq "TicketSecret" } | ForEach-Object {
        $_.value = $TicketSecret
    }
    $config.Save((Join-Path $PhysicalPath "web.config"))
}

function Copy-IfDifferent {
    param(
        [Parameter(Mandatory = $true)]
        [string]$Source,

        [Parameter(Mandatory = $true)]
        [string]$Destination
    )

    $sourcePath = [System.IO.Path]::GetFullPath($Source)
    $destinationPath = [System.IO.Path]::GetFullPath($Destination)
    if ([string]::Equals($sourcePath, $destinationPath, [System.StringComparison]::OrdinalIgnoreCase)) {
        return
    }

    Copy-Item -LiteralPath $Source -Destination $Destination -Force
}

function Configure-IisApp {
    Import-Module WebAdministration

    if (-not (Test-Path "IIS:\Sites\$SiteName")) {
        throw "IIS site not found: $SiteName"
    }

    if (-not (Test-Path "IIS:\Sites\$SiteName\$AppName")) {
        New-WebApplication -Site $SiteName -Name $AppName -PhysicalPath $PhysicalPath | Out-Null
    } else {
        Set-ItemProperty "IIS:\Sites\$SiteName\$AppName" -Name physicalPath -Value $PhysicalPath
    }

    Set-WebConfigurationProperty -Location "$SiteName/$AppName" `
        -Filter "system.webServer/security/authentication/anonymousAuthentication" `
        -Name enabled `
        -Value False

    Set-WebConfigurationProperty -Location "$SiteName/$AppName" `
        -Filter "system.webServer/security/authentication/windowsAuthentication" `
        -Name enabled `
        -Value True
}

Require-Admin
Install-IisFeatures
Deploy-Files
Configure-IisApp

Write-Host "Done."
Write-Host "IIS check URL: /$AppName/check.ashx"
Write-Host "Use the same TicketSecret in sfjz application.yml: sso.ticket-secret"

```

```shell
<?xml version="1.0" encoding="utf-8"?>
<configuration>
  <appSettings>
    <add key="TicketSecret" value="sfjzcms20260702" />
  </appSettings>
  <system.web>
    <authorization>
      <deny users="?" />
    </authorization>
  </system.web>
  <system.webServer>
    <security>
      <authentication>
        <anonymousAuthentication enabled="false" />
        <windowsAuthentication enabled="true" />
      </authentication>
    </security>
  </system.webServer>
</configuration>

```

```shell
<%@ WebHandler Language="C#" Class="SfjzSsoCheck" %>

using System;
using System.Security.Cryptography;
using System.Text;
using System.Web;
using System.Web.Configuration;

public class SfjzSsoCheck : IHttpHandler
{
    public void ProcessRequest(HttpContext context)
    {
        string returnUrl = context.Request.QueryString["returnUrl"];
        if (String.IsNullOrWhiteSpace(returnUrl))
        {
            context.Response.StatusCode = 400;
            context.Response.Write("missing returnUrl");
            return;
        }

        string user = "";
        if (context.User != null && context.User.Identity != null)
        {
            user = context.User.Identity.Name;
        }
        if (String.IsNullOrWhiteSpace(user))
        {
            user = context.Request.ServerVariables["LOGON_USER"];
        }
        if (String.IsNullOrWhiteSpace(user))
        {
            context.Response.StatusCode = 401;
            context.Response.Write("missing Windows user");
            return;
        }

        string secret = WebConfigurationManager.AppSettings["TicketSecret"];
        if (String.IsNullOrWhiteSpace(secret))
        {
            context.Response.StatusCode = 500;
            context.Response.Write("missing TicketSecret");
            return;
        }

        string payload = Base64Url(Encoding.UTF8.GetBytes(user + "|" + UnixSeconds()));
        string ticket = payload + "." + Sign(payload, secret);
        string separator = returnUrl.Contains("?") ? "&" : "?";
        context.Response.Redirect(returnUrl + separator + "ticket=" + HttpUtility.UrlEncode(ticket), false);
        context.ApplicationInstance.CompleteRequest();
    }

    public bool IsReusable
    {
        get { return false; }
    }

    private static long UnixSeconds()
    {
        return (long)(DateTime.UtcNow - new DateTime(1970, 1, 1)).TotalSeconds;
    }

    private static string Sign(string payload, string secret)
    {
        using (var hmac = new HMACSHA256(Encoding.UTF8.GetBytes(secret)))
        {
            return Base64Url(hmac.ComputeHash(Encoding.UTF8.GetBytes(payload)));
        }
    }

    private static string Base64Url(byte[] bytes)
    {
        return Convert.ToBase64String(bytes).TrimEnd('=').Replace('+', '-').Replace('/', '_');
    }
}

```



[http://192.168.226.131/sfjz-sso/check.ashx?returnUrl=http%3A%2F%2Flocalhost%3A8080%2Fsso%2Fcallback%3Fredirect%3D%252F](http://192.168.226.131/sfjz-sso/check.ashx?returnUrl=http%3A%2F%2Flocalhost%3A8080%2Fsso%2Fcallback%3Fredirect%3D%252F)

如果遇到报错执行如下，解锁IIS配置节

```shell
& "$env:windir\system32\inetsrv\appcmd.exe" unlock config /section:system.webServer/security/authentication/anonymousAuthentication
& "$env:windir\system32\inetsrv\appcmd.exe" unlock config /section:system.webServer/security/authentication/windowsAuthentication

Import-Module WebAdministration

Set-WebConfigurationProperty -Filter "/system.webServer/security/authentication/anonymousAuthentication" -PSPath "IIS:\Sites\sfjz" -Name enabled -Value $false
Set-WebConfigurationProperty -Filter "/system.webServer/security/authentication/windowsAuthentication" -PSPath "IIS:\Sites\sfjz" -Name enabled -Value $true

iisreset
```



### 不要弹窗，自动带域账户进行验证，改域名登录
清除票据klist purge

<font style="color:#DF2A3F;">生产环境可以由网关配置统一域名</font>

```shell
192.168.226.131 sfjz-server

```

![](https://cdn.nlark.com/yuque/0/2026/png/27876445/1782988439694-d2e4bf37-4059-445e-adf9-e7d584795dc0.png)![](https://cdn.nlark.com/yuque/0/2026/png/27876445/1783041495389-259223f3-0957-47e7-a972-6e159e06a4bf.png)



