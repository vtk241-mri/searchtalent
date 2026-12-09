# Спільне налаштування завдань конвеєра: GitLab Runner для Windows, виконавець shell,
# оболонка Windows PowerShell 5.1. Docker не потрібен: портативні JDK 21 і Maven 3.9.9
# завантажуються один раз у $env:ST_TOOLS і далі беруться звідти.
# Шлях має бути латинським: JaCoCo у Windows не записує дані в теки з кирилицею.
$ErrorActionPreference = 'Stop'
$ProgressPreference = 'SilentlyContinue'
[Console]::OutputEncoding = [Text.Encoding]::UTF8
[Net.ServicePointManager]::SecurityProtocol = [Net.SecurityProtocolType]::Tls12

$Tools = if ($env:ST_TOOLS) { $env:ST_TOOLS } else { 'C:\gitlab-runner\tools' }
$MavenVersion = '3.9.9'
$JdkUrl = 'https://api.adoptium.net/v3/binary/latest/21/ga/windows/x64/jdk/hotspot/normal/eclipse'
$MavenUrl = "https://archive.apache.org/dist/maven/maven-3/$MavenVersion/binaries/apache-maven-$MavenVersion-bin.zip"

# Повертає теку інструмента; якщо її ще немає — завантажує й розпаковує архів.
# Розпакування йде в тимчасову теку, тож недокачаний архів не залишить «готової» теки.
function Get-PortableTool([string]$Pattern, [string]$Url) {
    $found = Get-ChildItem $Tools -Directory -Filter $Pattern -ErrorAction SilentlyContinue | Select-Object -First 1
    if ($found) { return $found.FullName }
    New-Item -ItemType Directory -Force $Tools | Out-Null
    $zip = Join-Path $Tools 'download.zip'
    $tmp = Join-Path $Tools 'extract.tmp'
    Remove-Item $zip, $tmp -Recurse -Force -ErrorAction SilentlyContinue
    Write-Host "Завантаження $Url"
    Invoke-WebRequest -Uri $Url -OutFile $zip -UseBasicParsing
    New-Item -ItemType Directory $tmp | Out-Null
    & tar.exe -xf $zip -C $tmp
    if ($LASTEXITCODE -ne 0) { Expand-Archive $zip -DestinationPath $tmp -Force }
    $inner = Get-ChildItem $tmp -Directory | Select-Object -First 1
    Move-Item $inner.FullName (Join-Path $Tools $inner.Name)
    Remove-Item $zip, $tmp -Recurse -Force
    return (Join-Path $Tools $inner.Name)
}

$env:JAVA_HOME = Get-PortableTool 'jdk-21*' $JdkUrl
$MavenHome = Get-PortableTool "apache-maven-$MavenVersion" $MavenUrl
$env:Path = "$env:JAVA_HOME\bin;$MavenHome\bin;$env:Path"
$env:MAVEN_OPTS = '-Dstdout.encoding=UTF-8 -Dfile.encoding=UTF-8'
$M2 = if ($env:ST_M2) { $env:ST_M2 } else { Join-Path $Tools 'm2' }

function Invoke-Maven {
    & mvn.cmd --batch-mode --errors --no-transfer-progress "-Dmaven.repo.local=$M2" @args
    if ($LASTEXITCODE -ne 0) { throw "Maven завершився з кодом $LASTEXITCODE" }
}
