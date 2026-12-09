# Етап test: mvn verify (JUnit 5 + JaCoCo + jar), підсумок тестів і частка покритих рядків.
. "$PSScriptRoot\common.ps1"
Invoke-Maven verify

$tests = 0; $failed = 0
foreach ($file in Get-ChildItem 'target\surefire-reports' -Filter 'TEST-*.xml') {
    $suite = ([xml](Get-Content $file.FullName -Raw -Encoding UTF8)).testsuite
    $tests += [int]$suite.tests
    $failed += [int]$suite.failures + [int]$suite.errors
}
Write-Host "Тестів: $tests, збоїв: $failed"

# Стовпці LINE_MISSED і LINE_COVERED звіту JaCoCo; рядок нижче розбирає регулярний вираз coverage у .gitlab-ci.yml
$rows = Import-Csv 'target\site\jacoco\jacoco.csv'
$missed = ($rows | Measure-Object -Property LINE_MISSED -Sum).Sum
$covered = ($rows | Measure-Object -Property LINE_COVERED -Sum).Sum
Write-Host ([string]::Format([Globalization.CultureInfo]::InvariantCulture,
        'Line coverage: {0:F1}%', 100.0 * $covered / ($missed + $covered)))
