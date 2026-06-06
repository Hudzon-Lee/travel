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
}

$env:N8N_USER_FOLDER = if ($env:N8N_USER_FOLDER) { $env:N8N_USER_FOLDER } else { (Join-Path $n8nRoot ".n8n") }
$env:N8N_ENCRYPTION_KEY = if ($env:N8N_ENCRYPTION_KEY) { $env:N8N_ENCRYPTION_KEY } else { "codex-tour-local-ai-diary-dev-key" }
$env:N8N_RUNNERS_ENABLED = if ($env:N8N_RUNNERS_ENABLED) { $env:N8N_RUNNERS_ENABLED } else { "true" }

Set-Location $n8nRoot

if (-not (Test-Path (Join-Path $n8nRoot "node_modules"))) {
  npm install
}

.\node_modules\.bin\n8n.cmd import:workflow --input workflows\ai-diary.workflow.json
.\node_modules\.bin\n8n.cmd update:workflow --all --active=true
