<#
  iUEP database setup and checks.

    db.ps1 ensure   Used by start.bat. Like check, but on a local server first creates the
                    database and app user if they are missing. Never changes an existing password.
    db.ps1 check    Read-only: verifies that the database server is running and the database
                    is initialised. Exit code 1 means the application must not be started.
    db.ps1 setup    Creates what is missing (database and app user), sets the app user's
                    password to DB_PASSWORD, then checks.

  The database server itself is not started or stopped here (XAMPP: use its Control Panel).

  Settings come from the environment or the .env file in the project root:
    DB_HOST (127.0.0.1)  DB_PORT (3306)  DB_NAME (iuep)  DB_USER (iuep)  DB_PASSWORD (none)
    DB_ADMIN_USER (root) DB_ADMIN_PASSWORD (empty, the XAMPP default)
    DB_BIN  folder containing mysql.exe if it is not found automatically
    DB_URL  full JDBC URL; when set, the check is skipped and the app checks on its own

  The application creates and upgrades the tables itself on startup.
#>
param(
    [Parameter(Mandatory = $true)][ValidateSet('check', 'ensure', 'setup')][string]$Action
)

$ErrorActionPreference = 'Stop'
$Root = Split-Path -Parent $PSScriptRoot
$SetupCommand = 'powershell -ExecutionPolicy Bypass -File scripts\db.ps1 setup'

# -- Settings --
$envFile = Join-Path $Root '.env'
if (Test-Path $envFile) {
    foreach ($line in Get-Content $envFile) {
        if ($line -match '^\s*(DB_[A-Z_]+)\s*=(.*)$' -and -not [Environment]::GetEnvironmentVariable($Matches[1])) {
            [Environment]::SetEnvironmentVariable($Matches[1], $Matches[2])
        }
    }
}
function Get-Setting([string]$Name, [string]$Default) {
    $value = [Environment]::GetEnvironmentVariable($Name)
    if ($value) { return $value }
    return $Default
}
$DbHost    = Get-Setting 'DB_HOST' '127.0.0.1'
$DbPort    = [int](Get-Setting 'DB_PORT' '3306')
$DbName    = Get-Setting 'DB_NAME' 'iuep'
$DbUser    = Get-Setting 'DB_USER' 'iuep'
$DbPass    = Get-Setting 'DB_PASSWORD' ''
$AdminUser = Get-Setting 'DB_ADMIN_USER' 'root'
$AdminPass = Get-Setting 'DB_ADMIN_PASSWORD' ''
$IsLocal   = @('127.0.0.1', 'localhost', '::1') -contains $DbHost

function Write-Step([string]$Message) { Write-Host "[DB] $Message" }
function Stop-WithError([string[]]$Lines) {
    Write-Host ''
    Write-Host "[DB ERROR] $($Lines[0])" -ForegroundColor Red
    $Lines | Select-Object -Skip 1 | Where-Object { $_ } | ForEach-Object { Write-Host "           $_" }
    exit 1
}

# -- Locating the client program --
function Find-Client {
    $folders = @()
    if ($env:DB_BIN) { $folders += $env:DB_BIN }
    foreach ($drive in (Get-PSDrive -PSProvider FileSystem)) { $folders += Join-Path $drive.Root 'xampp\mysql\bin' }
    foreach ($pattern in "$env:ProgramFiles\MariaDB *\bin", "$env:ProgramFiles\MySQL\MySQL Server *\bin") {
        $folders += Get-Item $pattern -ErrorAction SilentlyContinue | Sort-Object FullName -Descending |
            ForEach-Object { $_.FullName }
    }
    foreach ($name in 'mysql.exe', 'mariadb.exe') {
        $command = Get-Command $name -ErrorAction SilentlyContinue
        if ($command) { $folders += Split-Path -Parent $command.Source }
    }
    foreach ($folder in $folders) {
        if (-not $folder -or -not (Test-Path -LiteralPath $folder -ErrorAction SilentlyContinue)) { continue }
        foreach ($name in 'mysql.exe', 'mariadb.exe') {
            $path = Join-Path $folder $name
            if (Test-Path -LiteralPath $path) { return $path }
        }
    }
    return $null
}

# Runs SQL (sent on stdin) and returns @{ Ok; Output }. The password goes through the environment
# so it never appears on a command line.
function Invoke-Sql([string]$User, [string]$Password, [string]$Sql, [string]$Database) {
    $clientArgs = @('--no-defaults', '--protocol=TCP', "--host=$DbHost", "--port=$DbPort", "--user=$User",
        '--connect-timeout=5', '--batch', '--skip-column-names')
    if ($Database) { $clientArgs += "--database=$Database" }
    $previous = $env:MYSQL_PWD
    $env:MYSQL_PWD = $Password
    $ErrorActionPreference = 'Continue'
    try {
        $output = $Sql | & $script:Client @clientArgs 2>&1 | ForEach-Object { "$_" }
        return @{ Ok = ($LASTEXITCODE -eq 0); Output = @($output) }
    } finally {
        $env:MYSQL_PWD = $previous
    }
}

function Test-Port {
    $tcp = New-Object System.Net.Sockets.TcpClient
    try {
        $pending = $tcp.BeginConnect($DbHost, $DbPort, $null, $null)
        if (-not $pending.AsyncWaitHandle.WaitOne(1500)) { return $false }
        $tcp.EndConnect($pending)
        return $true
    } catch {
        return $false
    } finally {
        $tcp.Close()
    }
}

function Get-DamageHint([string]$Detail) {
    if ($Detail -match 'marked as crashed|Incorrect key file|is corrupt|must be zerofilled') {
        return 'A server table is damaged. See "XAMPP table damage" in README.md.'
    }
    return $null
}

# Fails unless the settings are usable and a server answers; also locates the client.
function Assert-Server {
    foreach ($pair in @(@('DB_NAME', $DbName), @('DB_USER', $DbUser))) {
        if ($pair[1] -notmatch '^[A-Za-z0-9_]+$') {
            Stop-WithError "$($pair[0]) may only contain letters, digits and underscores."
        }
    }
    if (-not (Test-Port)) {
        if (-not $IsLocal) {
            Stop-WithError "Cannot reach the database server at ${DbHost}:$DbPort.", 'Check DB_HOST / DB_PORT in .env.'
        }
        Stop-WithError "The database server is not running (nothing is listening on port $DbPort).",
            'Start MySQL in the XAMPP Control Panel, then try again.',
            'If XAMPP shows it stopping right away, see "XAMPP table damage" in README.md.'
    }
    $script:Client = Find-Client
}

function Assert-Client {
    if (-not $script:Client) {
        Stop-WithError 'The mysql / mariadb command line client was not found.',
            'Set DB_BIN=<folder with mysql.exe> in .env.'
    }
}

# -- creating the database and app user --
# Only adds what is missing, unless -ResetPassword also sets an existing app user's password.
function New-Database([switch]$ResetPassword) {
    $secret = $DbPass.Replace('\', '\\').Replace("'", "''")
    $userHosts = if ($IsLocal) { 'localhost', '127.0.0.1' } else { , '%' }
    # "mvnw test" creates and drops its test databases itself; it only needs the permission.
    $grants = @($DbName)
    if ($IsLocal) { $grants += "${DbName}_test", "${DbName}_upgrade_test" }

    $sql = @("CREATE DATABASE IF NOT EXISTS ``$DbName`` CHARACTER SET utf8mb4 COLLATE utf8mb4_bin;")
    foreach ($userHost in $userHosts) {
        $sql += "CREATE USER IF NOT EXISTS '$DbUser'@'$userHost' IDENTIFIED BY '$secret';"
        # The admin account's password is never touched.
        if ($ResetPassword -and $DbUser -ne $AdminUser) {
            $sql += "ALTER USER '$DbUser'@'$userHost' IDENTIFIED BY '$secret';"
        }
        foreach ($name in $grants) {
            # "_" is a wildcard in GRANT, so escape it.
            $pattern = $name.Replace('_', '\_')
            $sql += "GRANT ALL PRIVILEGES ON ``$pattern``.* TO '$DbUser'@'$userHost';"
        }
    }
    $result = Invoke-Sql $AdminUser $AdminPass ($sql -join "`n")
    if (-not $result.Ok) {
        $detail = $result.Output -join ' '
        $hint = Get-DamageHint $detail
        if (-not $hint) { $hint = 'Set DB_ADMIN_USER / DB_ADMIN_PASSWORD in .env to an account that may create databases.' }
        Stop-WithError "Could not create the database as '$AdminUser'.", $detail, $hint
    }
}

# -- check: read-only unless -CreateIfMissing --
function Invoke-Check([switch]$CreateIfMissing) {
    if ($env:DB_URL) {
        Write-Step 'DB_URL is set; skipping local checks (the application verifies the database itself).'
        return
    }
    Assert-Server
    if (-not $script:Client -and -not $IsLocal) {
        Write-Step 'No mysql client found; leaving the checks for the remote server to the application.'
        return
    }
    Assert-Client

    $login = Invoke-Sql $DbUser $DbPass 'SELECT VERSION();' $DbName
    # 1044 / 1045 = access denied, 1049 = unknown database. A remote server is never changed here.
    if (-not $login.Ok -and $CreateIfMissing -and $IsLocal -and
            ($login.Output -join ' ') -match 'ERROR (1044|1045|1049)\b') {
        Write-Step "Cannot open '$DbName' as '$DbUser' yet; creating whatever is missing..."
        New-Database
        $login = Invoke-Sql $DbUser $DbPass 'SELECT VERSION();' $DbName
    }
    if (-not $login.Ok) {
        $detail = $login.Output -join ' '
        $damage = Get-DamageHint $detail
        if ($damage) { Stop-WithError 'The database server reports an error.', $detail, $damage }
        $advice = if ($CreateIfMissing -and $IsLocal) {
            'Check the DB_* values in .env. To reset the app user''s password to DB_PASSWORD, run:',
            "  $SetupCommand"
        } else {
            'First time on this computer? Run this once, then start again:',
            "  $SetupCommand",
            'If it was already set up, check the DB_* values in .env.'
        }
        Stop-WithError (@("The database is not initialised: cannot open '$DbName' as '$DbUser'.", $detail) + $advice)
    }

    $version = $login.Output[-1]
    $minimum = if ($version -match 'MariaDB') { [version]'10.4' } else { [version]'8.0' }
    if (-not ($version -match '^(\d+\.\d+)') -or [version]$Matches[1] -lt $minimum) {
        Stop-WithError "Unsupported database server version '$version' (need MariaDB 10.4+ or MySQL 8.0+)."
    }

    Write-Step "Ready: $version, database '$DbName' on ${DbHost}:$DbPort"
}

# -- setup --
function Invoke-Setup {
    if ($env:DB_URL) {
        Stop-WithError 'DB_URL is set, so setup does not know what to create.',
            'Create that database yourself, or remove DB_URL and use the DB_* settings.'
    }
    Assert-Server
    Assert-Client

    Write-Step "Creating database '$DbName' and user '$DbUser'..."
    New-Database -ResetPassword
    Invoke-Check
    Write-Step 'Setup complete. Run start.bat to launch iUEP.'
}

switch ($Action) {
    'check'  { Invoke-Check }
    'ensure' { Invoke-Check -CreateIfMissing }
    'setup'  { Invoke-Setup }
}
exit 0
