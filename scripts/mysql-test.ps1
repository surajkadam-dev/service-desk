$ErrorActionPreference='Stop'
Set-Location (Split-Path $PSScriptRoot)
$root=Join-Path $PWD ('.local/mysql-'+[guid]::NewGuid().ToString('N'))
New-Item -ItemType Directory -Path $root | Out-Null
$data=Join-Path $root 'data'
$init=Join-Path $root 'init.sql'
$secret=[Convert]::ToHexString([Security.Cryptography.RandomNumberGenerator]::GetBytes(32))
$admin=[Convert]::ToHexString([Security.Cryptography.RandomNumberGenerator]::GetBytes(32))
if ([Net.NetworkInformation.IPGlobalProperties]::GetIPGlobalProperties().GetActiveTcpListeners().Port -contains 13317) {throw 'Test port busy'}
mysqld --no-defaults --initialize-insecure "--datadir=$data" --console *> "$root/init.log"
if ($LASTEXITCODE) {throw 'Isolated MySQL initialization failed'}
@"
ALTER USER 'root'@'localhost' IDENTIFIED BY '$admin';
CREATE DATABASE desk_isolated_test;
CREATE DATABASE desk_upgrade_test;
CREATE USER 'desk_test'@'127.0.0.1' IDENTIFIED BY '$secret';
GRANT ALL ON desk_isolated_test.* TO 'desk_test'@'127.0.0.1';
GRANT ALL ON desk_upgrade_test.* TO 'desk_test'@'127.0.0.1';
"@ | Set-Content $init
$process=Start-Process mysqld -WindowStyle Hidden -PassThru -ArgumentList @('--no-defaults',"--datadir=$data",'--port=13317','--bind-address=127.0.0.1','--mysqlx=OFF',"--init-file=$init","--log-error=$root/server.log")
try {
    $env:MYSQL_PWD=$admin
    for ($i=0;$i -lt 30;$i++) {
        Start-Sleep 1
        if($process.HasExited){throw 'Test server stopped'}
        mysql --no-defaults --host=127.0.0.1 --port=13317 --user=root --connect-timeout=3 -e 'select 1' *> $null
        if(!$LASTEXITCODE){break}
    }
    if($LASTEXITCODE){throw 'Test server unavailable'}
    Set-Content $init ''
    $env:DESK_UPGRADE_TEST_PASSWORD=$secret
    $env:DESK_EPHEMERAL_TEST_PASSWORD=$secret
    .\mvnw.cmd clean test *> mysql-test.log
    if($LASTEXITCODE){throw 'Check mysql-test.log'}
} finally {
    if(!$process.HasExited){mysqladmin --no-defaults --host=127.0.0.1 --port=13317 --user=root --connect-timeout=3 shutdown}
    Remove-Item Env:MYSQL_PWD,Env:DESK_EPHEMERAL_TEST_PASSWORD,Env:DESK_UPGRADE_TEST_PASSWORD -ErrorAction SilentlyContinue
    Set-Content $init ''
}
