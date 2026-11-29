param(
    [switch]$BuildOnly,
    [switch]$UseExistingDatabase,
    [ValidateRange(1, 65535)][int]$Port = 8081
)

$ErrorActionPreference = 'Stop'
if ($PSVersionTable.PSEdition -eq 'Desktop') { Add-Type -AssemblyName System.Security }

function Get-Maven {
    $installed = Get-Command mvn -ErrorAction SilentlyContinue
    if ($installed) { return $installed.Source }

    $version = '3.9.11'
    $launcher = Join-Path $toolDirectory "apache-maven-$version/bin/mvn.cmd"
    if (Test-Path -LiteralPath $launcher) { return $launcher }

    $archive = Join-Path $toolDirectory "apache-maven-$version-bin.zip"
    $url = "https://repo.maven.apache.org/maven2/org/apache/maven/apache-maven/$version/apache-maven-$version-bin.zip"
    Write-Host "Downloading Maven $version..."
    & curl.exe -fsSL --retry 2 --max-time 120 -o $archive $url
    if ($LASTEXITCODE -ne 0) { throw 'Could not download Maven.' }
    $checksum = & curl.exe -fsSL --retry 2 --max-time 30 "$url.sha512"
    if ($LASTEXITCODE -ne 0 -or (Get-FileHash -LiteralPath $archive -Algorithm SHA512).Hash -ne "$checksum".Trim()) {
        throw 'Could not verify the Maven archive.'
    }
    Expand-Archive -LiteralPath $archive -DestinationPath $toolDirectory -Force
    return $launcher
}

function Write-LocalSecret([string]$Path, [string]$Value) {
    $bytes = [Text.Encoding]::UTF8.GetBytes($Value)
    $protected = [Security.Cryptography.ProtectedData]::Protect($bytes, $null,
        [Security.Cryptography.DataProtectionScope]::CurrentUser)
    [Convert]::ToBase64String($protected) | Set-Content -LiteralPath $Path -Encoding ascii
}

function Read-LocalSecret([string]$Path) {
    $protected = [Convert]::FromBase64String((Get-Content -LiteralPath $Path -Raw).Trim())
    $plain = [Security.Cryptography.ProtectedData]::Unprotect($protected, $null,
        [Security.Cryptography.DataProtectionScope]::CurrentUser)
    return [Text.Encoding]::UTF8.GetString($plain)
}

function Test-LocalPort([int]$Number) {
    $client = [Net.Sockets.TcpClient]::new()
    try {
        $client.Connect('127.0.0.1', $Number)
        return $true
    } catch [Net.Sockets.SocketException] {
        return $false
    } finally {
        $client.Dispose()
    }
}

function Initialize-LocalDatabase {
    $bin = 'C:/Program Files/MySQL/MySQL Server 8.0/bin'
    if ($env:STUDYCIRCLE_SPRING_MYSQL_BIN) { $bin = $env:STUDYCIRCLE_SPRING_MYSQL_BIN }
    $server = Join-Path $bin 'mysqld.exe'
    $client = Join-Path $bin 'mysql.exe'
    if (-not (Test-Path -LiteralPath $server)) {
        throw 'Install MySQL 8.0 or set STUDYCIRCLE_SPRING_MYSQL_BIN to its bin directory.'
    }
    $dbPort = 33317
    $runtime = Join-Path $PSScriptRoot '.local'
    $data = Join-Path $runtime 'mysql'
    $initial = Join-Path $runtime 'initial-root.dpapi'
    $root = Join-Path $runtime 'root.dpapi'
    $app = Join-Path $runtime 'app.dpapi'
    $ready = Join-Path $runtime 'database-ready'
    $pidFile = Join-Path $runtime 'mysqld.pid'
    $errorLog = Join-Path $runtime 'mysql.log'
    New-Item -ItemType Directory -Force -Path $runtime | Out-Null
    $setupLock = [IO.File]::Open((Join-Path $runtime 'setup.lock'), 'OpenOrCreate', 'ReadWrite', 'None')

    try {
        if (-not (Test-Path -LiteralPath $data)) {
            if (Test-LocalPort $dbPort) { throw "Local MySQL port $dbPort is already in use." }
            Write-Host 'Initializing the Spring Boot project MySQL instance...'
            $initialization = & $server --no-defaults --initialize "--datadir=$data" --console 2>&1
            $exitCode = $LASTEXITCODE
            $password = $initialization | ForEach-Object { "$_" } |
                Select-String 'temporary password is generated for root@localhost:\s+(.+)$'
            if ($exitCode -ne 0 -or -not $password) { throw 'MySQL initialization failed.' }
            Write-LocalSecret $initial $password.Matches[0].Groups[1].Value.Trim()
        }

        if (-not (Test-LocalPort $dbPort)) {
            $mysql = Start-Process -FilePath $server -WindowStyle Hidden -PassThru -ArgumentList @(
                '--no-defaults', "--datadir=""$data""", "--port=$dbPort", '--bind-address=127.0.0.1',
                '--mysqlx=OFF', '--secure-file-priv=NULL', "--pid-file=""$pidFile""", "--log-error=""$errorLog"""
            )
            $deadline = [DateTime]::UtcNow.AddSeconds(40)
            while (-not (Test-LocalPort $dbPort)) {
                if ($mysql.HasExited -or [DateTime]::UtcNow -gt $deadline) {
                    throw "Local MySQL did not start. Check $errorLog."
                }
                Start-Sleep -Milliseconds 300
            }
        }

        if (-not (Test-Path -LiteralPath $ready)) {
            if (-not (Test-Path -LiteralPath $root)) {
                Write-LocalSecret $root ([Guid]::NewGuid().ToString('N') + 'Sa7!')
            }
            if (-not (Test-Path -LiteralPath $app)) {
                Write-LocalSecret $app ([Guid]::NewGuid().ToString('N') + 'Sa7!')
            }
            $rootPassword = Read-LocalSecret $root
            $appPassword = Read-LocalSecret $app
            $clientArgs = @('--no-defaults', '--protocol=TCP', '--host=127.0.0.1', "--port=$dbPort", '--user=root', '--batch')
            $previous = $env:MYSQL_PWD
            try {
                $env:MYSQL_PWD = $rootPassword
                & $client @clientArgs --execute 'SELECT 1' 2>$null | Out-Null
                if ($LASTEXITCODE -ne 0) {
                    $env:MYSQL_PWD = Read-LocalSecret $initial
                    "ALTER USER USER() IDENTIFIED BY '$rootPassword';" | & $client @clientArgs --connect-expired-password
                    if ($LASTEXITCODE -ne 0) { throw 'Could not secure the local MySQL administrator.' }
                    $env:MYSQL_PWD = $rootPassword
                }
                @"
CREATE DATABASE IF NOT EXISTS studycircle_spring CHARACTER SET utf8mb4;
CREATE USER IF NOT EXISTS 'studycircle_spring_app'@'127.0.0.1' IDENTIFIED BY '$appPassword';
GRANT SELECT, INSERT, UPDATE, DELETE, CREATE, REFERENCES ON studycircle_spring.* TO 'studycircle_spring_app'@'127.0.0.1';
"@ | & $client @clientArgs
                if ($LASTEXITCODE -ne 0) { throw 'Could not create the Spring Boot database and application user.' }
                New-Item -ItemType File -Path $ready | Out-Null
            } finally {
                $env:MYSQL_PWD = $previous
            }
        }

        $env:STUDYCIRCLE_SPRING_DB_URL = "jdbc:mysql://127.0.0.1:$dbPort/studycircle_spring?connectTimeout=5000&socketTimeout=10000"
        $env:STUDYCIRCLE_SPRING_DB_USER = 'studycircle_spring_app'
        $env:STUDYCIRCLE_SPRING_DB_PASSWORD = Read-LocalSecret $app
    } finally {
        $setupLock.Dispose()
    }
}

$toolDirectory = Join-Path $PSScriptRoot '.tools'
New-Item -ItemType Directory -Force -Path $toolDirectory | Out-Null
$maven = Get-Maven
Push-Location $PSScriptRoot
try {
    & $maven -B -ntp '-Dmaven.repo.local=.tools/repository' package
    if ($LASTEXITCODE -ne 0) { throw 'Maven could not build StudyCircle.' }
    if ($BuildOnly) { return }
    if (Test-LocalPort $Port) { throw "Web port $Port is already in use. Choose another with -Port." }
    if (-not $UseExistingDatabase) { Initialize-LocalDatabase }
    if (-not $env:STUDYCIRCLE_SPRING_DB_PASSWORD) { throw 'Set STUDYCIRCLE_SPRING_DB_PASSWORD before starting.' }
    Write-Host "Open http://127.0.0.1:$Port when Spring Boot finishes starting."
    & java -jar 'target/studycircle-1.0.0.jar' "--server.port=$Port"
    if ($LASTEXITCODE -ne 0) { throw "StudyCircle exited with code $LASTEXITCODE." }
} finally {
    Pop-Location
}
