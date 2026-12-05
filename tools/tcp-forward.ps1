$ErrorActionPreference = 'Continue'
$listenPort = 8899
$targetHost = 'broadcastlv.chat.bilibili.com'
$targetPort = 2243

$listener = [System.Net.Sockets.TcpListener]::new([System.Net.IPAddress]::Loopback, $listenPort)
$listener.Start()
Write-Output "listening on 127.0.0.1:$listenPort -> ${targetHost}:$targetPort"

while ($true) {
    $client = $listener.AcceptTcpClient()
    Write-Output "accepted client"
    $upstream = [System.Net.Sockets.TcpClient]::new()
    $upstream.Connect($targetHost, $targetPort)
    Write-Output "upstream connected"

    $cs = $client.GetStream()
    $us = $upstream.GetStream()

    $jobA = [System.Threading.Tasks.Task]::Run([Action]{
        param($src, $dst)
        try {
            $buf = New-Object byte[] 8192
            while ($true) {
                $n = $src.Read($buf, 0, $buf.Length)
                if ($n -le 0) { break }
                $dst.Write($buf, 0, $n)
                $dst.Flush()
            }
        } catch { }
        try { $dst.Close() } catch { }
    }.GetNewClosure(), $cs, $us)

    $jobB = [System.Threading.Tasks.Task]::Run([Action]{
        param($src, $dst)
        try {
            $buf = New-Object byte[] 8192
            while ($true) {
                $n = $src.Read($buf, 0, $buf.Length)
                if ($n -le 0) { break }
                $dst.Write($buf, 0, $n)
                $dst.Flush()
            }
        } catch { }
        try { $dst.Close() } catch { }
    }.GetNewClosure(), $us, $cs)

    [System.Threading.Tasks.Task]::WaitAll(@($jobA, $jobB))
    Write-Output "connection closed"
    $client.Close()
    $upstream.Close()
}
