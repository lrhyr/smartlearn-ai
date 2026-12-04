# 智学伴 一键启动脚本
$ErrorActionPreference = "Stop"
Set-Location $PSScriptRoot

Write-Host "正在编译 ..." -ForegroundColor Cyan
javac -encoding UTF-8 -d classes src\chapter9\*.java
if ($LASTEXITCODE -ne 0) { Write-Host "编译失败" -ForegroundColor Red; pause; exit 1 }

Write-Host "启动服务：http://127.0.0.1:8099/login" -ForegroundColor Green
Write-Host "演示账号：admin / 123456" -ForegroundColor Yellow
Start-Process "http://127.0.0.1:8099/login"
java -cp classes "-Dport=8099" chapter9.App
