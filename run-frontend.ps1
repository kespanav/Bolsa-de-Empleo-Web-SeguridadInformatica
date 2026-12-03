# Script auxiliar para ejecutar el frontend
$ErrorActionPreference = "Stop"

Set-Location "$PSScriptRoot\frontend"
Write-Host "Iniciando frontend Angular en http://localhost:4200..." -ForegroundColor Cyan
npm start
