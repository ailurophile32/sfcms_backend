<#
启动统计浏览器隔离后端。先执行统计JUnit回归以生成目标类及classpath报告。
只用H2内存库，监听127.0.0.1:18791；不读取application.yml，不连接业务数据库。
#>
param([string]$JavaHome = $env:JAVA_HOME)
$ErrorActionPreference = 'Stop'
$backendRoot = Split-Path $PSScriptRoot -Parent
$adminReport = Join-Path $backendRoot 'liangyu-admin/target/surefire-reports/TEST-com.liangyu.web.controller.plan.SfWitnessStatisticsControllerTest.xml'
$systemReport = Join-Path $backendRoot 'liangyu-system/target/surefire-reports/TEST-com.liangyu.system.service.SfWitnessStatisticsServiceTest.xml'
if (!(Test-Path -LiteralPath $adminReport) -or !(Test-Path -LiteralPath $systemReport)) { throw '请先运行统计相关 Maven 测试。' }
[xml]$admin = Get-Content -LiteralPath $adminReport -Raw
[xml]$system = Get-Content -LiteralPath $systemReport -Raw
$adminClasspath = ($admin.testsuite.properties.property | Where-Object name -eq 'java.class.path').value
$systemClasspath = ($system.testsuite.properties.property | Where-Object name -eq 'java.class.path').value
$h2Path = $systemClasspath.Split([IO.Path]::PathSeparator) | Where-Object { $_ -match '[\\/]h2-[^\\/]+\.jar$' } | Select-Object -First 1
if (!$h2Path) { throw '系统测试classpath没有H2驱动，请先完成统计聚合回归。' }
$java = Join-Path $JavaHome 'bin/java.exe'
if (!(Test-Path -LiteralPath $java)) { throw '请通过 -JavaHome 指定 JDK 21。' }
$fixtureLogging = Join-Path $backendRoot 'liangyu-admin/target/statistics-fixture-logback.xml'
'<configuration><appender name="console" class="ch.qos.logback.core.ConsoleAppender"><encoder><pattern>%level %logger - %msg%n</pattern></encoder></appender><root level="WARN"><appender-ref ref="console"/></root></configuration>' | Set-Content -LiteralPath $fixtureLogging -Encoding utf8
& $java "-Dlogback.configurationFile=$fixtureLogging" '-cp' ($adminClasspath + [IO.Path]::PathSeparator + $h2Path) 'com.liangyu.web.controller.plan.StatisticsBrowserFixture'
exit $LASTEXITCODE
