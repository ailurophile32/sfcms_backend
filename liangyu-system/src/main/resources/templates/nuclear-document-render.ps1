$ErrorActionPreference = 'Stop'
[Console]::OutputEncoding = New-Object System.Text.UTF8Encoding
$before = @(Get-CimInstance Win32_Process | Where-Object { $_.Name -match '^(WINWORD|wps)\.exe$' } | Select-Object -ExpandProperty ProcessId)
$office = $null
$document = $null
$empty = $null
$started = @()
try {
    $office = New-Object -ComObject Word.Application
    $office.Visible = $false
    $office.DisplayAlerts = 0
    try { $office.AutomationSecurity = 3 } catch { }
    try { $office.Options.UpdateLinksAtOpen = $false } catch { }
    $empty = $office.Documents.Add()
    $started = @(Get-CimInstance Win32_Process | Where-Object {
        $_.Name -match '^(WINWORD|wps)\.exe$' -and $_.ProcessId -notin $before -and $_.CommandLine -match '(?i)/Automation|-Embedding'
    } | ForEach-Object { @{ pid = $_.ProcessId; startedAt = $_.CreationDate.ToUniversalTime().ToString('o') } })
    ConvertTo-Json -InputObject @($started) -Depth 3 | Set-Content -LiteralPath $env:SFJZ_DOCUMENT_PIDS -Encoding UTF8
    if ($started.Count -eq 0) { throw 'Cannot establish an isolated Office instance.' }
    $document = $office.Documents.Open($env:SFJZ_DOCUMENT_INPUT, $false, $true, $false)
    # WPS closes its automation instance when its final document is closed.
    # Open the real document before releasing the isolation placeholder.
    $empty.Close(0)
    [void][Runtime.InteropServices.Marshal]::FinalReleaseComObject($empty)
    $empty = $null
    $null = $document.Fields.Update()
    try { $document.Repaginate() } catch { }
    $null = $document.Fields.Update()
    try { $document.SaveAs2($env:SFJZ_DOCUMENT_WORD, 12) }
    catch { $document.SaveAs($env:SFJZ_DOCUMENT_WORD, 12) }
    if ($env:SFJZ_DOCUMENT_FORMAT -eq 'pdf') { $document.ExportAsFixedFormat($env:SFJZ_DOCUMENT_OUTPUT, 17) }
} finally {
    if ($null -ne $document) { try { $document.Close(0) } catch { }; [void][Runtime.InteropServices.Marshal]::FinalReleaseComObject($document) }
    if ($null -ne $empty) { try { $empty.Close(0) } catch { }; [void][Runtime.InteropServices.Marshal]::FinalReleaseComObject($empty) }
    if ($null -ne $office) {
        if ($started.Count -gt 0) { try { $office.Quit() } catch { } }
        [void][Runtime.InteropServices.Marshal]::FinalReleaseComObject($office)
    }
    [GC]::Collect()
    [GC]::WaitForPendingFinalizers()
}
