# Етап build: компіляція без тестів (-V друкує версії Maven і Java).
. "$PSScriptRoot\common.ps1"
Invoke-Maven -V -DskipTests compile
