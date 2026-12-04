<#
.SYNOPSIS
  PDF 处理端到端联调：发布方案 → 上传 PDF → 创建运行 → 轮询 → 打印分片。

.EXAMPLE
  powershell -File scripts/pdf-e2e.ps1 -PdfPath E:\tmp\single-column.pdf

.NOTES
  需要后端已启动（默认 http://127.0.0.1:8090），且数据库迁移已执行。
  方案文件默认取 deploy/processing/pdf-generic-template.json；
  重复执行会发布新的 revision，不会覆盖旧版本。
#>
param(
    [Parameter(Mandatory = $true)][string]$PdfPath,
    [string]$BaseUrl = 'http://127.0.0.1:8090/api',
    [string]$ProfileFile = '',
    [int]$TimeoutSeconds = 300
)

$ErrorActionPreference = 'Stop'

if ([string]::IsNullOrWhiteSpace($ProfileFile)) {
    $scriptDir = Split-Path -Parent $MyInvocation.MyCommand.Path
    $ProfileFile = Join-Path (Join-Path $scriptDir '..\deploy\processing') 'pdf-generic-template.json'
}

function Invoke-ApiJson {
    param(
        [string]$Method,
        [string]$Path,
        $Body
    )
    $uri = "$BaseUrl$Path"
    $curlArgs = @('-sS', '-X', $Method.ToUpperInvariant(), '-H', 'Accept: application/json')
    $bodyFile = $null
    $responseFile = Join-Path ([IO.Path]::GetTempPath()) (([guid]::NewGuid().ToString()) + '.response.json')
    if ($null -ne $Body) {
        if ($Body.ContainsKey('configuration')) {
            # Windows PowerShell ConvertTo-Json can stall on this nested JSON string;
            # escape it directly and keep the sample profile generic.
            $configuration = ConvertTo-JsonStringLiteral ([string]$Body.configuration)
            $code = ConvertTo-JsonStringLiteral ([string]$Body.code)
            $name = ConvertTo-JsonStringLiteral ([string]$Body.name)
            $json = '{"code":' + $code + ',"name":' + $name + ',"configuration":' + $configuration + '}'
        } else {
            $json = $Body | ConvertTo-Json -Depth 12 -Compress
        }
        $bodyFile = Join-Path ([IO.Path]::GetTempPath()) (([guid]::NewGuid().ToString()) + '.json')
        [IO.File]::WriteAllText($bodyFile, $json, (New-Object Text.UTF8Encoding($false)))
        $curlArgs += @('-H', 'Content-Type: application/json; charset=utf-8', "--data-binary=@$bodyFile")
    }
    $curlArgs += @('--output', $responseFile)
    try {
        & curl.exe @curlArgs $uri
        $curlExit = $LASTEXITCODE
        $response = [IO.File]::ReadAllText($responseFile, [Text.Encoding]::UTF8)
    } finally {
        if ($bodyFile -and (Test-Path $bodyFile)) {
            Remove-Item -LiteralPath $bodyFile -Force
        }
        if (Test-Path $responseFile) {
            Remove-Item -LiteralPath $responseFile -Force
        }
    }
    if ($curlExit -ne 0) {
        throw "无法连接 API：$uri（curl exit $curlExit）"
    }
    $envelope = $response | ConvertFrom-Json
    $codeProperty = $envelope.PSObject.Properties['code']
    if ($null -ne $codeProperty) {
        if ([int]$envelope.code -ne 0) {
            throw "API code $($envelope.code) $Path -> $($envelope.message)"
        }
    }
    return $envelope
}

function ConvertTo-JsonStringLiteral([string]$Value) {
    $escaped = $Value.Replace('\', '\\').Replace('"', '\"')
    $escaped = $escaped.Replace("`r", '\r').Replace("`n", '\n').Replace("`t", '\t')
    return '"' + $escaped + '"'
}

if (-not (Test-Path $PdfPath)) {
    throw "找不到 PDF：$PdfPath"
}
if (-not (Test-Path $ProfileFile)) {
    throw "找不到方案文件：$ProfileFile"
}

$health = Invoke-ApiJson -Method Get -Path '/actuator/health'
Write-Host "后端健康检查：$($health.status)"

$configuration = Get-Content -Raw -Encoding UTF8 $ProfileFile
$parsed = $configuration | ConvertFrom-Json
$code = $parsed.code
$name = $parsed.name

$profileRequest = @{ code = $code; name = $name; configuration = $configuration }
try {
    $version = Invoke-ApiJson -Method Post -Path '/processing/profiles' -Body $profileRequest
    Write-Host "已创建方案 $code v$($version.data.revision)"
} catch {
    if ($_.Exception.Message -match '40901|方案已存在') {
        $version = Invoke-ApiJson -Method Post -Path "/processing/profiles/$code/versions" -Body $profileRequest
        Write-Host "方案已存在，已发布新版本 $code v$($version.data.revision)"
    } else {
        throw
    }
}
$revision = $version.data.revision

Write-Host "上传 PDF：$PdfPath"
$uploadResponseFile = Join-Path ([IO.Path]::GetTempPath()) (([guid]::NewGuid().ToString()) + '.upload.json')
& curl.exe -sS -X POST "$BaseUrl/files" -F "file=@$PdfPath" --output $uploadResponseFile
if ($LASTEXITCODE -ne 0) {
    throw "PDF 上传失败（curl exit $LASTEXITCODE）"
}
$uploadRaw = [IO.File]::ReadAllText($uploadResponseFile, [Text.Encoding]::UTF8)
Remove-Item -LiteralPath $uploadResponseFile -Force
$upload = $uploadRaw | ConvertFrom-Json
if ($upload.code -ne 0) {
    throw "上传失败：$uploadRaw"
}
$fileId = $upload.data.file.id
Write-Host "文件 ID：$fileId（去重：$($upload.data.deduplicated)）"

$runBody = @{ profileCode = $code; revision = $revision; fileIds = @($fileId) }
$run = Invoke-ApiJson -Method Post -Path '/processing/runs' -Body $runBody
$runId = $run.data.id
Write-Host "运行 ID：$runId，轮询中…"

$deadline = (Get-Date).AddSeconds($TimeoutSeconds)
while ((Get-Date) -lt $deadline) {
    Start-Sleep -Seconds 1
    $current = Invoke-ApiJson -Method Get -Path "/processing/runs/$runId"
    $status = $current.data.status
    foreach ($item in $current.data.items) {
        Write-Host ("  文件 {0}：{1}（阶段 {2}，尝试 {3}/{4}）" -f $item.fileId, $item.status, $item.stage, $item.attempt, $item.maxAttempts)
        if ($item.failureReason) {
            Write-Host "    失败原因：$($item.failureReason)"
        }
    }
    if ($status -notin @('pending', 'running')) {
        Write-Host "运行结束：$status"
        if ($status -eq 'failed') {
            exit 1
        }
        break
    }
}

if ($status -in @('pending', 'running')) {
    throw "运行超过 $TimeoutSeconds 秒仍未结束：$runId"
}

$chunks = Invoke-ApiJson -Method Get -Path "/files/$fileId/chunks?page=1&size=5"
Write-Host "分片总数：$($chunks.data.total)"
foreach ($chunk in $chunks.data.items) {
    $preview = $chunk.text -replace "`r?`n", ' '
    if ($preview.Length -gt 120) {
        $preview = $preview.Substring(0, 120) + '…'
    }
    Write-Host ("  #{0} {1} 字：{2}" -f $chunk.index, $chunk.text.Length, $preview)
}
