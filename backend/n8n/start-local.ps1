$ErrorActionPreference = "Stop"

$n8nRoot = $PSScriptRoot
$backendRoot = Split-Path $n8nRoot -Parent
$envFile = Join-Path $backendRoot ".env"

if (Test-Path $envFile) {
  Get-Content $envFile | ForEach-Object {
    $line = $_.Trim()
    if (-not $line -or $line.StartsWith("#")) {
      return
    }

    $parts = $line -split "=", 2
    if ($parts.Length -ne 2) {
      return
    }

    $name = $parts[0].Trim()
    $value = $parts[1].Trim().Trim('"').Trim("'")
    if ($name) {
      [Environment]::SetEnvironmentVariable($name, $value, "Process")
    }
  }
} else {
  Write-Warning "No backend .env file found at $envFile."
}

$env:N8N_PORT = if ($env:N8N_PORT) { $env:N8N_PORT } else { "5678" }
$env:N8N_HOST = if ($env:N8N_HOST) { $env:N8N_HOST } else { "localhost" }
$env:N8N_PROTOCOL = if ($env:N8N_PROTOCOL) { $env:N8N_PROTOCOL } else { "http" }
$env:WEBHOOK_URL = if ($env:WEBHOOK_URL) { $env:WEBHOOK_URL } else { "http://localhost:$($env:N8N_PORT)/" }
$env:N8N_USER_FOLDER = if ($env:N8N_USER_FOLDER) { $env:N8N_USER_FOLDER } else { (Join-Path $n8nRoot ".n8n") }
$env:N8N_ENCRYPTION_KEY = if ($env:N8N_ENCRYPTION_KEY) { $env:N8N_ENCRYPTION_KEY } else { "codex-tour-local-ai-diary-dev-key" }
$env:N8N_RUNNERS_ENABLED = if ($env:N8N_RUNNERS_ENABLED) { $env:N8N_RUNNERS_ENABLED } else { "true" }

Set-Location $n8nRoot

if (-not (Test-Path (Join-Path $n8nRoot "node_modules"))) {
  npm install
}

Write-Host "Starting local n8n at http://localhost:$($env:N8N_PORT)"
Write-Host "Import workflow with: npm run import:ai-diary"
npm run start
