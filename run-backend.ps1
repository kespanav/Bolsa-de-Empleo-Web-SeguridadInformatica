# Script auxiliar para ejecutar el backend con Java 17
$ErrorActionPreference = "Stop"

$jdkPath = Get-ChildItem "$env:USERPROFILE\.jdks" -Directory -Filter "ms-17*" -ErrorAction SilentlyContinue |
    Sort-Object Name -Descending | Select-Object -First 1 -ExpandProperty FullName
if ($jdkPath -and (Test-Path $jdkPath)) {
    $env:JAVA_HOME = $jdkPath
    $env:PATH = "$jdkPath\bin;" + $env:PATH
    Write-Host "JDK 17 configurado: $jdkPath" -ForegroundColor Green
} else {
    Write-Host "Aviso: No se detectó JDK en $jdkPath. Usando Java del sistema..." -ForegroundColor Yellow
}

Set-Location "$PSScriptRoot\backend"
Write-Host "Iniciando servidor Spring Boot en http://localhost:8080..." -ForegroundColor Cyan
.\mvnw.cmd spring-boot:run
