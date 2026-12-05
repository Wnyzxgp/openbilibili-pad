$ErrorActionPreference = 'Stop'
$room = 20571
$ua = 'Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 Chrome/131.0.0.0 Safari/537.36'

$conf = Invoke-RestMethod "https://api.live.bilibili.com/room/v1/Danmu/getConf?room_id=$room&platform=pc" -Headers @{ 'User-Agent' = $ua; 'Referer' = 'https://live.bilibili.com/' }
$token = $conf.data.token
$dmHost = $conf.data.host
Write-Output "token len=$($token.Length) host=$dmHost"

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

$client = New-Object System.Net.Sockets.TcpClient
$client.Connect($dmHost, 7824)
Write-Output "tcp7824 connected"
$ssl = New-Object System.Net.Security.SslStream($client.GetStream(), $false, ({ $true } -as [System.Net.Security.RemoteCertificateValidationCallback]))
$ssl.AuthenticateAsClient($dmHost)
Write-Output "tls ok proto=$($ssl.SslProtocol) cipher=$($ssl.CipherAlgorithm)"
$ssl.Write($pkt, 0, $pkt.Length)
$ssl.Flush()
Write-Output "auth sent"

$client.ReceiveTimeout = 8000
$buf = New-Object byte[] 4096
try {
    $read = $ssl.Read($buf, 0, $buf.Length)
    Write-Output "recv bytes=$read"
    if ($read -ge 16) {
        $hex = ($buf[0..15] | ForEach-Object { $_.ToString('x2') }) -join ' '
        Write-Output "head: $hex"
        if ($read -gt 16) {
            $text = [System.Text.Encoding]::UTF8.GetString($buf, 16, [Math]::Min(200, $read - 16))
            Write-Output "body: $text"
        }
    }
} catch {
    Write-Output "recv error: $($_.Exception.Message)"
}
$client.Close()
