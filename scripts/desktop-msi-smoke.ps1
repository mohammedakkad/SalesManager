# Installs the MSI for the current user, starts the application, and removes it again. Used by CI on Windows.
# With -Signed the installer and the program must carry a signature that Windows accepts, with a time stamp.
# With -RandomClicks it is also used at random for some minutes (desktop-random-clicks.ps1).
param([Parameter(Mandatory)][string]$Msi, [Parameter(Mandatory)][string]$Reports, [switch]$Signed, [switch]$RandomClicks)
$ErrorActionPreference = 'Stop'
$name = 'مدير المبيعات'
$program = Join-Path $env:LOCALAPPDATA 'SalesManager\SalesManager.exe'
$data = Join-Path $env:APPDATA 'SalesManager'
$shortcuts = @(
    (Join-Path ([Environment]::GetFolderPath('Programs')) "$name.lnk"),
    (Join-Path ([Environment]::GetFolderPath('Desktop')) "$name.lnk"))
New-Item -ItemType Directory -Force $Reports | Out-Null

function Invoke-Msi([string]$Action, [string]$Log) {
    $process = Start-Process msiexec.exe -Wait -PassThru -ArgumentList $Action, "`"$Msi`"", '/qn', '/norestart', '/l*v', "`"$(Join-Path $Reports $Log)`""
    if ($process.ExitCode -ne 0) { throw "msiexec $Action ended with $($process.ExitCode)" }
}
function Get-Installed {
    Get-ItemProperty 'HKCU:\Software\Microsoft\Windows\CurrentVersion\Uninstall\*', 'HKLM:\Software\Microsoft\Windows\CurrentVersion\Uninstall\*' -ErrorAction SilentlyContinue |
        Where-Object { $_.PSObject.Properties['DisplayName'] -and $_.DisplayName -eq $name }
}
function Assert([bool]$Condition, [string]$What) { if (-not $Condition) { throw "Failed: $What" }; Write-Host "OK: $What" }

function Assert-Signature([string]$File) {
    $signature = Get-AuthenticodeSignature -LiteralPath $File
    Assert ($signature.Status -eq 'Valid') "$(Split-Path $File -Leaf) is signed by $($signature.SignerCertificate.Subject) ($($signature.StatusMessage))"
    Assert ($null -ne $signature.TimeStamperCertificate) "$(Split-Path $File -Leaf) has a time stamp"
}

if ($Signed) { Assert-Signature $Msi }
Invoke-Msi '/i' 'install.log'
Assert (Test-Path $program) "installed at $program"
if ($Signed) { Assert-Signature $program }
Assert ($null -ne (Get-Installed)) 'listed in Windows with its Arabic name'
foreach ($shortcut in $shortcuts) { Assert (Test-Path -LiteralPath $shortcut) "shortcut $shortcut" }
$size = (Get-ChildItem (Split-Path $program) -Recurse -File | Measure-Object Length -Sum).Sum
Write-Host ("MSI {0:N1} MB, installed {1:N1} MB" -f ((Get-Item $Msi).Length / 1MB), ($size / 1MB))

Start-Process $program
$log = Join-Path $data 'logs\salesmanager-0.log'
$window = $null
foreach ($second in 1..60) {
    Start-Sleep 1
    $window = Get-Process SalesManager -ErrorAction SilentlyContinue | Where-Object { $_.MainWindowHandle -ne 0 } | Select-Object -First 1
    if ($window -and (Test-Path (Join-Path $data 'salesmanager.db'))) { break }
}
Start-Sleep 5
Add-Type -AssemblyName System.Windows.Forms, System.Drawing
$bounds = [System.Windows.Forms.Screen]::PrimaryScreen.Bounds
$bitmap = [System.Drawing.Bitmap]::new($bounds.Width, $bounds.Height)
[System.Drawing.Graphics]::FromImage($bitmap).CopyFromScreen($bounds.Location, [System.Drawing.Point]::Empty, $bounds.Size)
$bitmap.Save((Join-Path $Reports 'window.png'))
if (Test-Path $log) { Copy-Item $log $Reports; Get-Content $log }
Assert ($null -ne $window) 'the window opened'
Assert (Test-Path (Join-Path $data 'salesmanager.db')) 'the database was created with the bundled runtime'
$window.Refresh()
Assert (-not $window.HasExited) 'still running'
Assert ($window.MainWindowTitle -eq $name) 'the window has its Arabic title'

# A normal close, as with the X of the window.
Assert ($window.CloseMainWindow()) 'asked to close'
Assert ($window.WaitForExit(30000)) 'closed by itself'
$lines = Get-Content $log
Assert ([bool]($lines -match 'INFO Ended')) 'the log says that it ended normally'
Assert (-not ($lines -match 'SEVERE')) 'no error in the log'

if ($RandomClicks) { & (Join-Path $PSScriptRoot 'desktop-random-clicks.ps1') -Program $program -Data $data -Reports $Reports }

Invoke-Msi '/x' 'uninstall.log'
Assert (-not (Test-Path $program)) 'the program was removed'
foreach ($shortcut in $shortcuts) { Assert (-not (Test-Path -LiteralPath $shortcut)) "removed $shortcut" }
Assert ($null -eq (Get-Installed)) 'no longer listed in Windows'
Assert (Test-Path (Join-Path $data 'salesmanager.db')) "the merchant's data was kept"
