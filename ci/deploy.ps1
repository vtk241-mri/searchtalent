# Етап deploy: тестове розгортання без Docker — searchtalent.jar з артефактів етапу test
# запускається у фоні на порту $env:REVIEW_PORT, далі димовий тест HTTP-запитами (вебінтерфейс і JSON API).
# Без змінної DB_URL журнал переходів зберігається в пам'яті; якщо в налаштуваннях CI/CD
# задати DB_URL, DB_USER і DB_PASSWORD, застосунок пише журнал у PostgreSQL (JdbcVacancyEventLog).
. "$PSScriptRoot\common.ps1"

$port = if ($env:REVIEW_PORT) { $env:REVIEW_PORT } else { '18080' }
$base = "http://localhost:$port"
$jar = 'target\searchtalent.jar'
if (-not (Test-Path $jar)) { throw "Немає ${jar}: артефакт завдання test не завантажено" }

# Запит від імені демо-користувача (заголовок X-User, AGENTS.md «Вебінтерфейс»); тіло — форма, лише латиниця.
function Invoke-Http([string]$Method, [string]$Path, [string]$Form = $null) {
    $params = @{ Uri = "$base$Path"; Method = $Method; UseBasicParsing = $true; TimeoutSec = 5
                 Headers = @{ 'X-User' = 'u-olena' } }
    if ($Form) { $params.Body = $Form; $params.ContentType = 'application/x-www-form-urlencoded' }
    try {
        $r = Invoke-WebRequest @params
        return [pscustomobject]@{ Code = [int]$r.StatusCode; Body = $r.Content }
    } catch [System.Net.WebException] {
        if (-not $_.Exception.Response) { throw }
        $reader = New-Object IO.StreamReader($_.Exception.Response.GetResponseStream(), [Text.Encoding]::UTF8)
        return [pscustomobject]@{ Code = [int]$_.Exception.Response.StatusCode; Body = $reader.ReadToEnd() }
    }
}

function Assert-Step([string]$Name, [bool]$Ok, $Response) {
    if (-not $Ok) { throw "Димовий тест не пройдено: $Name (HTTP $($Response.Code): $($Response.Body))" }
    Write-Host "OK  $Name  (HTTP $($Response.Code))"
}

$env:PORT = $port
$app = Start-Process -FilePath "$env:JAVA_HOME\bin\java.exe" `
    -ArgumentList '-Dstdout.encoding=UTF-8', '-jar', $jar `
    -RedirectStandardOutput 'app.log' -RedirectStandardError 'app-err.log' -NoNewWindow -PassThru
try {
    $health = $null
    for ($i = 0; $i -lt 30; $i++) {
        try { $health = Invoke-Http 'GET' '/health' } catch { $health = $null }
        if ($health -and $health.Code -eq 200) { break }
        if ($app.HasExited) { throw "Застосунок завершився з кодом $($app.ExitCode)" }
        Start-Sleep -Seconds 1
    }
    Assert-Step 'GET /health відповідає 200' ($health -and $health.Code -eq 200) $health

    $r = Invoke-Http 'GET' '/'
    Assert-Step 'Вебінтерфейс: GET / віддає сторінку' ($r.Code -eq 200 -and $r.Body -match 'SearchTalent') $r

    $r = Invoke-Http 'POST' '/api/vacancies/techno-sfera-v4/events/PUBLISH'
    Assert-Step 'Охоронна умова T2: чернетку з коротким описом не опубліковано (409)' ($r.Code -eq 409) $r

    $desc = 'Smoke test vacancy created by the deployment pipeline to check the vacancy state machine over HTTP.'
    $r = Invoke-Http 'POST' '/api/companies/techno-sfera/vacancies' ("kind=FREELANCE&title=Smoke&description=" + [uri]::EscapeDataString($desc))
    Assert-Step 'T1: компанія створює чернетку вакансії (201)' ($r.Code -eq 201 -and $r.Body -match '"id":"([^"]+)"') $r
    $id = $Matches[1]

    $r = Invoke-Http 'POST' "/api/vacancies/$id/events/PUBLISH"
    Assert-Step 'T2 PUBLISH: DRAFT -> OPEN' ($r.Code -eq 200 -and $r.Body -match '"state":"OPEN"') $r

    $r = Invoke-Http 'POST' "/api/vacancies/$id/events/RESTORE"
    Assert-Step 'Прихований шлях OPEN + RESTORE відхилено (409)' ($r.Code -eq 409) $r

    $r = Invoke-Http 'GET' "/api/vacancies/$id"
    Assert-Step 'Журнал переходів містить PUBLISH -> OPEN' ($r.Body -match 'PUBLISH -> OPEN') $r
    Write-Host "Вакансія ${id}: стан OPEN, журнал переходів записано"
} finally {
    if (-not $app.HasExited) { Stop-Process -Id $app.Id -Force }
    $app.WaitForExit()
    Write-Host '--- журнал застосунку (app.log) ---'
    Get-Content 'app.log', 'app-err.log' -Encoding UTF8 -ErrorAction SilentlyContinue
}
