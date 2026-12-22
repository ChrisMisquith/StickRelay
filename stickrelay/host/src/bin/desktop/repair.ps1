# Embedded in the GUI. Parameters come from the executable path and parsed IPv4 addresses.
param([string]$Program, [string]$Pc, [string]$Phone, [bool]$Restore)
$ErrorActionPreference = 'Stop'
$env:PSModulePath = "$PSHOME\Modules"
Import-Module NetSecurity
$name = 'StickRelay-Public-Repair-5555'
$title = 'StickRelay Wi-Fi (repaired device UDP 5555)'

function OtherAddresses([ipaddress]$Address) {
    $bytes = $Address.GetAddressBytes()
    [array]::Reverse($bytes)
    $number = [BitConverter]::ToUInt32($bytes, 0)
    function FormatIp([uint32]$Value) {
        $parts = [BitConverter]::GetBytes($Value)
        [array]::Reverse($parts)
        $parts -join '.'
    }
    "0.0.0.0-$(FormatIp ($number - 1))"
    "$(FormatIp ($number + 1))-255.255.255.255"
    # Windows normalizes ::/0 to Any, which would block IPv4 too.
    '::/1'
    '8000::/1'
}

# Never edit a rule by display name. Only accept the Windows prompt's original,
# local, single-profile UDP block for the adjacent receiver executable.
$rules = @(Get-NetFirewallApplicationFilter -PolicyStore PersistentStore -Program $Program |
    Get-NetFirewallRule | Where-Object { $_.Enabled -eq 'True' -and $_.Direction -eq 'Inbound' -and
        ($_.Profile -eq 'Any' -or ([int]$_.Profile -band 4)) -and
        ($_ | Get-NetFirewallPortFilter).Protocol -in 'UDP','Any' })
$blocks = @($rules | Where-Object Action -eq Block)
if ($blocks.Count -ne 1) { exit 2 }
$block = $blocks[0]
$ports = $block | Get-NetFirewallPortFilter
$address = $block | Get-NetFirewallAddressFilter
if ($block.Name -notmatch ('^UDP Query User\{[0-9a-f-]{36}\}' + [regex]::Escape($Program) + '$') -or
    $block.Profile -ne 'Public' -or $block.PolicyStoreSourceType -ne 'Local' -or
    $ports.Protocol -ne 'UDP' -or $ports.LocalPort -ne 'Any' -or $ports.RemotePort -ne 'Any' -or
    $address.LocalAddress -ne 'Any') { exit 2 }

if ($Restore) {
    $saved = @($rules | Where-Object { $_.Name -eq $name -and $_.DisplayName -eq $title -and
        $_.Description -eq $block.Name -and $_.Action -eq 'Allow' })
    if ($saved.Count -ne 1) { exit 2 }
    # Close the exception before removing its marker, even if the IP has changed.
    $block | Set-NetFirewallRule -RemoteAddress Any
    $saved[0] | Remove-NetFirewallRule
    exit 0
}

if ($rules.Count -ne 1 -or $address.RemoteAddress -ne 'Any') { exit 2 }
$ip = Get-NetIPAddress -IPAddress $Pc -AddressFamily IPv4 -AddressState Preferred
if (@($ip).Count -ne 1 -or (Get-NetConnectionProfile -InterfaceIndex $ip.InterfaceIndex).NetworkCategory -ne 'Public' -or
    (Get-NetAdapter -InterfaceIndex $ip.InterfaceIndex).InterfaceType -ne 71) { exit 3 }
$prefix = $ip.PrefixLength
$mask = [uint32]::MaxValue -shl (32 - $prefix)
function Network([ipaddress]$Address) {
    $bytes = $Address.GetAddressBytes()
    [array]::Reverse($bytes)
    [BitConverter]::ToUInt32($bytes, 0) -band $mask
}
if ($prefix -lt 1 -or (Network $Phone) -ne (Network $Pc)) { exit 3 }

# Install the narrow allowance first. The original block wins until the last step.
$allow = New-NetFirewallRule -Name $name -DisplayName $title -Description $block.Name -Program $Program -Direction Inbound -Action Allow -Profile Public -InterfaceType Wireless -Protocol UDP -LocalPort 5555 -LocalAddress $Pc -RemoteAddress $Phone
try {
    $ranges = OtherAddresses $Phone
    $block | Set-NetFirewallRule -RemoteAddress $ranges
    $effective = Get-NetFirewallRule -PolicyStore ActiveStore -Name $block.Name | Get-NetFirewallAddressFilter
    $saved = Get-NetFirewallRule -PolicyStore ActiveStore -Name $name | Get-NetFirewallAddressFilter
    if ($ranges[0] -notin $effective.RemoteAddress -or $ranges[1] -notin $effective.RemoteAddress -or
        'Any' -in $effective.RemoteAddress -or $saved.LocalAddress -ne $Pc -or $saved.RemoteAddress -ne $Phone) {
        throw 'The firewall did not apply the requested addresses.'
    }
} catch {
    $block | Set-NetFirewallRule -RemoteAddress Any
    $allow | Remove-NetFirewallRule
    throw
}
