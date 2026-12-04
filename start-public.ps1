# 一键把「智学伴」发布到公网（Cloudflare 临时隧道）
# 用法：右键 -> 使用 PowerShell 运行；窗口别关，关了公网就断

$ErrorActionPreference = "Stop"
Set-Location $PSScriptRoot

function Test-Port($port) {
    try {
        $c = New-Object Net.Sockets.TcpClient
        $c.Connect("127.0.0.1", $port)
        $c.Close()
        return $true
    } catch { return $false }
}

# 1. 本地服务没起就先起来
if (-not (Test-Port 8099)) {
    Write-Host "启动本地服务 ..." -ForegroundColor Cyan
    Start-Process -FilePath "java" -ArgumentList @("-cp", "classes", "-Dport=8099", "chapter9.App") `
        -WorkingDirectory $PSScriptRoot -WindowStyle Hidden
    Start-Sleep -Seconds 3
    if (-not (Test-Port 8099)) { Write-Host "本地服务启动失败，请先运行 run.ps1 检查" -ForegroundColor Red; pause; exit 1 }
}
Write-Host "本地服务已就绪：http://127.0.0.1:8099" -ForegroundColor Green

# 2. 找到 cloudflared
$candidates = @(
    (Join-Path (Split-Path $PSScriptRoot -Parent) "tools\cloudflared.exe"),
    "C:\Users\1\Documents\deepseek-harness\default-workspace\tools\cloudflared.exe"
)
$exe = $candidates | Where-Object { Test-Path $_ } | Select-Object -First 1
if (-not $exe) {
    Write-Host "找不到 cloudflared.exe，请把它放到 tools 目录" -ForegroundColor Red
    pause; exit 1
}

# 3. 创建隧道（Cloudflare 对临时隧道有频率限制，失败会自动重试）
$log = Join-Path $env:TEMP "cloudflared-smartlearn.log"
$url = $null
$proc = $null

for ($attempt = 1; $attempt -le 6; $attempt++) {
    Remove-Item $log -Force -ErrorAction SilentlyContinue
    $proc = Start-Process -FilePath $exe `
        -ArgumentList @("tunnel", "--url", "http://127.0.0.1:8099", "--no-autoupdate") `
        -RedirectStandardError $log -PassThru -WindowStyle Hidden

    for ($i = 0; $i -lt 40; $i++) {
        Start-Sleep -Milliseconds 500
        if (Test-Path $log) {
            $m = Select-String -Path $log -Pattern "https://[a-z0-9-]+\.trycloudflare\.com" -AllMatches -ErrorAction SilentlyContinue
            if ($m) { $url = $m.Matches[0].Value; break }
            if (Select-String -Path $log -Pattern "429" -Quiet -ErrorAction SilentlyContinue) { break }
        }
    }

    if ($url) { break }

    Get-Process cloudflared -ErrorAction SilentlyContinue | Stop-Process -Force -ErrorAction SilentlyContinue
    $wait = 45 * $attempt
    Write-Host "第 $attempt 次创建失败（可能触发频率限制），$wait 秒后重试 ..." -ForegroundColor Yellow
    Start-Sleep -Seconds $wait
}

Write-Host ""
if ($url) {
    Write-Host "  公网地址： $url" -ForegroundColor Green
    Write-Host "  演示账号： admin / 123456" -ForegroundColor Yellow
    Write-Host ""
    Write-Host "（地址是临时的，关掉这个窗口或重启脚本后会变）" -ForegroundColor DarkGray
    Set-Content (Join-Path $PSScriptRoot "LAST_URL.txt") $url -Encoding UTF8
    Start-Process $url
} else {
    Write-Host "隧道创建多次失败，请稍后再试。日志：$log" -ForegroundColor Red
}

Write-Host ""
Write-Host "按 Ctrl+C 或关闭窗口即停止公网访问；本地服务不受影响。" -ForegroundColor DarkGray
if ($proc) { Wait-Process -Id $proc.Id -ErrorAction SilentlyContinue }
