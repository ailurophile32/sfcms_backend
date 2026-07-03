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
