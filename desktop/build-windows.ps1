# SparkNote Desktop — Windows Build Script (NSIS Installer + Portable .exe)
$ErrorActionPreference = "Stop"
Set-Location $PSScriptRoot

Write-Host "==> Installing dependencies..." -ForegroundColor Yellow
npm install

Write-Host "==> Generating brand icon & building Renderer + Electron..." -ForegroundColor Yellow
npm run build

Write-Host "==> Packaging Windows NSIS installer & Portable .exe..." -ForegroundColor Yellow
npx electron-builder --win nsis portable

Write-Host "==> Done! Artifacts are in $PSScriptRoot\release" -ForegroundColor Green
