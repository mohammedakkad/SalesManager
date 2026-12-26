# A careless user of the installed Windows program: random clicks, keys and texts in the random shop (docs/kmp/random-shop.md).
# The program may not stop or hang, and afterwards the money and the stock have to add up. Needs an administrator and Python,
# and replaces the data of the program. Used by desktop-msi-smoke.ps1 in CI.
param([Parameter(Mandatory)][string]$Program, [Parameter(Mandatory)][string]$Data, [Parameter(Mandatory)][string]$Reports,
    [int]$Rounds = 3, [int]$Actions = 700)
$ErrorActionPreference = 'Stop'
if (-not $env:CI) { throw 'This replaces the data of the program. It runs on the machines of GitHub only.' }
Add-Type -AssemblyName System.Windows.Forms, System.Drawing
Add-Type -Namespace Native -Name User -MemberDefinition @'
public struct Rect { public int Left, Top, Right, Bottom; }
[DllImport("user32.dll")] public static extern bool SetCursorPos(int x, int y);
[DllImport("user32.dll")] public static extern void mouse_event(uint flags, int x, int y, int data, System.UIntPtr extra);
[DllImport("user32.dll")] public static extern void keybd_event(byte key, byte scan, uint flags, System.UIntPtr extra);
[DllImport("user32.dll")] public static extern System.IntPtr GetForegroundWindow();
[DllImport("user32.dll")] public static extern bool SetForegroundWindow(System.IntPtr window);
[DllImport("user32.dll")] public static extern bool ShowWindow(System.IntPtr window, int how);
[DllImport("user32.dll", CharSet = CharSet.Unicode)] public static extern int GetClassName(System.IntPtr window, System.Text.StringBuilder name, int size);
[DllImport("user32.dll", CharSet = CharSet.Unicode)] public static extern int GetWindowText(System.IntPtr window, System.Text.StringBuilder text, int size);
[DllImport("user32.dll")] public static extern bool GetWindowRect(System.IntPtr window, out Rect rect);
[DllImport("user32.dll")] public static extern uint GetWindowThreadProcessId(System.IntPtr window, out uint process);
'@
$tool = Join-Path $PSScriptRoot 'random-shop-app-data.py'
$texts = '1', '25', '3.5', '0', '-5', '99999999999', 'أحمد', 'شاي', '٣٫٥', "'; DROP", '😀'
$keys = '{ESC}', '{ENTER}', '{TAB}', '{BACKSPACE}', '{DOWN}', '{F2}', '^a', '{PGDN}'

function Save-Screen([string]$Name) {
    $bounds = [System.Windows.Forms.Screen]::PrimaryScreen.Bounds
    $bitmap = [System.Drawing.Bitmap]::new($bounds.Width, $bounds.Height)
    [System.Drawing.Graphics]::FromImage($bitmap).CopyFromScreen($bounds.Location, [System.Drawing.Point]::Empty, $bounds.Size)
    $bitmap.Save((Join-Path $Reports "$Name.png"))
}

# What the window shows, coarse enough that a blinking cursor is no difference.
function Get-Look($Rect) {
    $width = [Math]::Max(1, $Rect.Right - $Rect.Left); $height = [Math]::Max(1, $Rect.Bottom - $Rect.Top)
    $bitmap = [System.Drawing.Bitmap]::new($width, $height)
    $graphics = [System.Drawing.Graphics]::FromImage($bitmap)
    $graphics.CopyFromScreen($Rect.Left, $Rect.Top, 0, 0, $bitmap.Size)
    $small = [System.Drawing.Bitmap]::new($bitmap, [System.Drawing.Size]::new(32, 24))
    $look = foreach ($y in 0..23) { foreach ($x in 0..31) { $small.GetPixel($x, $y).G -shr 5 } }
    $graphics.Dispose(); $bitmap.Dispose(); $small.Dispose()
    return -join $look
}

function Invoke-Click([int]$X, [int]$Y) {
    [void][Native.User]::SetCursorPos($X, $Y)
    [Native.User]::mouse_event(2, 0, 0, 0, [UIntPtr]::Zero); [Native.User]::mouse_event(4, 0, 0, 0, [UIntPtr]::Zero)
}

$others = @{}

# The window in front, when it belongs to the program: also one of its file dialogs. Other programs come to the front too,
# as the folder of a file that was just saved: they are put aside, as a person would do.
function Get-Front($Process) {
    $seen = ''
    foreach ($try in 1..25) {
        $front = [Native.User]::GetForegroundWindow()
        $owner = [uint32]0
        [void][Native.User]::GetWindowThreadProcessId($front, [ref]$owner)
        if ($owner -eq $Process.Id) { return $front }
        if ($front -ne [IntPtr]::Zero) {
            $class = [System.Text.StringBuilder]::new(200); [void][Native.User]::GetClassName($front, $class, 200)
            $title = [System.Text.StringBuilder]::new(200); [void][Native.User]::GetWindowText($front, $title, 200)
            $seen = "$((Get-Process -Id $owner -ErrorAction SilentlyContinue).ProcessName) [$class]"
            if (-not $others[$seen]) { $others[$seen] = $true; Write-Host "Another program in front: $seen $title" }
            # Not the desktop and the taskbar. The panels of Windows, as its calendar, close with Escape only.
            if ("$class" -eq 'Windows.UI.Core.CoreWindow') { [System.Windows.Forms.SendKeys]::SendWait('{ESC}') }
            elseif ("$class" -notin 'Progman', 'WorkerW', 'Shell_TrayWnd') { [void][Native.User]::ShowWindow($front, 6) }
        }
        # Windows lets only a program that was just used take the front: Alt counts as use.
        [Native.User]::keybd_event(0x12, 0, 0, [UIntPtr]::Zero); [Native.User]::keybd_event(0x12, 0, 2, [UIntPtr]::Zero)
        $Process.Refresh()
        [void][Native.User]::SetForegroundWindow($Process.MainWindowHandle)
        if ($try -gt 8) {
            # As a person would: a click on its title.
            $rect = [Native.User+Rect]::new()
            [void][Native.User]::GetWindowRect($Process.MainWindowHandle, [ref]$rect)
            Invoke-Click ($rect.Left + 200) ($rect.Top + 14)
        }
        Start-Sleep -Milliseconds 200
    }
    Save-Screen 'behind'
    throw "The program does not come to the front. There is: $seen. The program: window $($Process.MainWindowHandle), ended $($Process.HasExited), answers $($Process.Responding)"
}

New-NetFirewallRule -DisplayName 'Random clicks' -Direction Outbound -Program $Program -Action Block | Out-Null
try {
    foreach ($round in 1..$Rounds) {
        $random = [Random]::new($round)
        if (Test-Path $Data) { Remove-Item $Data -Recurse -Force }
        python $tool make (Join-Path $Reports 'data')
        if ($LASTEXITCODE -ne 0) { throw 'No data' }
        New-Item -ItemType Directory $Data | Out-Null
        Copy-Item (Join-Path $Reports 'data/shop.db') (Join-Path $Data 'salesmanager.db')
        Copy-Item (Join-Path $Reports 'data/settings.preferences_pb') $Data

        Start-Process $Program
        $process = $null
        foreach ($second in 1..60) {
            Start-Sleep 1
            $process = Get-Process SalesManager -ErrorAction SilentlyContinue | Where-Object { $_.MainWindowHandle -ne 0 } | Select-Object -First 1
            if ($process) { break }
        }
        if (-not $process) { throw 'The window did not open' }
        Start-Sleep 8
        [void](Get-Front $process)
        Save-Screen "round-$round-start"

        $done = 0
        $looks = [System.Collections.Generic.HashSet[string]]::new()
        while ($done -lt $Actions -and -not $process.HasExited) {
            $front = Get-Front $process
            $rect = [Native.User+Rect]::new()
            [void][Native.User]::GetWindowRect($front, [ref]$rect)
            $what = $random.Next(100)
            if ($what -lt 70) {
                # Not the title bar with its X, and not the taskbar that covers the lower end of the window.
                $free = [System.Windows.Forms.Screen]::PrimaryScreen.WorkingArea
                $x = $random.Next($rect.Left + 10, [Math]::Max($rect.Left + 11, [Math]::Min($rect.Right, $free.Right) - 10))
                $y = $random.Next($rect.Top + 40, [Math]::Max($rect.Top + 41, [Math]::Min($rect.Bottom, $free.Bottom) - 10))
                Invoke-Click $x $y
            }
            elseif ($what -lt 80) { [Native.User]::mouse_event(0x800, 0, 0, 120 * $random.Next(-4, 5), [UIntPtr]::Zero) }
            elseif ($what -lt 90) { [System.Windows.Forms.SendKeys]::SendWait($texts[$random.Next($texts.Count)]) }
            else { [System.Windows.Forms.SendKeys]::SendWait($keys[$random.Next($keys.Count)]) }
            Start-Sleep -Milliseconds $random.Next(30, 110)
            $done++
            if ($done % 10 -eq 0) { [void]$looks.Add((Get-Look $rect)) }
            if ($done % 50 -eq 0) {
                $waited = 0
                while (-not $process.HasExited -and -not $process.Responding) {
                    if (++$waited -gt 30) { Save-Screen "round-$round-hanging"; throw "Round ${round}: the program hangs after $done actions" }
                    Start-Sleep 1
                    $process.Refresh()
                }
            }
        }
        Save-Screen "round-$round-end"
        $log = Get-ChildItem (Join-Path $Data 'logs') -Filter *.log | ForEach-Object { Get-Content $_.FullName }
        if ($process.HasExited) { $log | Select-Object -Last 80; throw "Round ${round}: the program stopped after $done actions" }

        # A dialog keeps the window from closing.
        foreach ($try in 1..4) { [void](Get-Front $process); [System.Windows.Forms.SendKeys]::SendWait('{ESC}'); Start-Sleep -Milliseconds 300 }
        [void]$process.CloseMainWindow()
        if (-not $process.WaitForExit(40000)) { Save-Screen "round-$round-open"; throw "Round ${round}: the program did not close" }
        $log = Get-ChildItem (Join-Path $Data 'logs') -Filter *.log | ForEach-Object { Get-Content $_.FullName }
        $log | Set-Content (Join-Path $Reports "round-$round.log")
        if ($log -match 'Uncaught exception|Stopped by an error') { $log; throw "Round ${round}: an error in the log" }
        # Clicks that never arrive would break nothing either.
        if ($looks.Count -lt 8) { throw "Round ${round}: $done actions, and the window showed only $($looks.Count) different pictures" }
        Write-Host "OK: round $round, $done actions, $($looks.Count) different pictures"
        python $tool check (Join-Path $Data 'salesmanager.db')
        if ($LASTEXITCODE -ne 0) { throw "Round ${round}: the books do not add up" }
    }
}
finally {
    Remove-NetFirewallRule -DisplayName 'Random clicks'
    Get-Process SalesManager -ErrorAction SilentlyContinue | Stop-Process -Force
}
