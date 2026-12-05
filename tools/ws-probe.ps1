$ErrorActionPreference = 'Stop'
$ua = 'Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36'
$room = 20571

# legacy getConf works without login
$conf = Invoke-RestMethod "https://api.live.bilibili.com/room/v1/Danmu/getConf?room_id=$room&platform=pc" -Headers @{ 'User-Agent' = $ua; 'Referer' = 'https://live.bilibili.com/' }
$token = $conf.data.token
$dmHost = $conf.data.host
Write-Output "legacy token len=$($token.Length) host=$dmHost"

$json = '{"uid":0,"roomid":' + $room + ',"protover":2,"platform":"web","type":2,"key":"' + $token + '"}'
$body = [System.Text.Encoding]::UTF8.GetBytes($json)
$total = $body.Length + 16
$pkt = New-Object byte[] $total
$pkt[0] = [byte](($total -shr 24) -band 255)
$pkt[1] = [byte](($total -shr 16) -band 255)
$pkt[2] = [byte](($total -shr 8) -band 255)
$pkt[3] = [byte]($total -band 255)
$pkt[4] = 0; $pkt[5] = 16
$pkt[6] = 0; $pkt[7] = 1
$pkt[8] = 0; $pkt[9] = 0; $pkt[10] = 0; $pkt[11] = 7
$pkt[12] = 0; $pkt[13] = 0; $pkt[14] = 0; $pkt[15] = 1
[System.Array]::Copy($body, 0, $pkt, 16, $body.Length)
Write-Output "packet len=$total"

$ws = New-Object System.Net.WebSockets.ClientWebSocket
$ws.Options.SetRequestHeader('Origin', 'https://live.bilibili.com')
$ws.Options.UseDefaultCredentials = $false
$ct = [System.Threading.CancellationToken]::None
try {
    $ws.ConnectAsync([Uri]"wss://$dmHost/sub", $ct).Wait(10000) | Out-Null
    Write-Output "connected state=$($ws.State)"
} catch {
    Write-Output "connect failed: $($_.Exception.Message)"
    exit 1
}

$seg = New-Object 'System.ArraySegment[byte]' -ArgumentList @(, $pkt)
$ws.SendAsync($seg, [System.Net.WebSockets.WebSocketMessageType]::Binary, $true, $ct).Wait(5000) | Out-Null
Write-Output "auth sent"

$buf = New-Object byte[] 16384
$seg2 = New-Object 'System.ArraySegment[byte]' -ArgumentList @(, $buf)
$task = $ws.ReceiveAsync($seg2, $ct)
if ($task.Wait(8000)) {
    Write-Output "recv count=$($task.Result.Count) type=$($task.Result.MessageType)"
    $len = $task.Result.Count
    $hex = ($buf[0..([Math]::Min(31, $len - 1))] | ForEach-Object { $_.ToString('x2') }) -join ' '
    Write-Output "head: $hex"
    if ($len -gt 16) {
        $text = [System.Text.Encoding]::UTF8.GetString($buf, 16, $len - 16)
        Write-Output "body: $($text.Substring(0, [Math]::Min(200, $text.Length)))"
    }
} else {
    Write-Output "recv timeout state=$($ws.State)"
}
$ws.Dispose()
