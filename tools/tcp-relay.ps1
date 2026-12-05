Add-Type -TypeDefinition @"
using System;
using System.Net;
using System.Net.Sockets;
using System.Threading;

public class TcpRelay
{
    public static void Run(string listenHost, int listenPort, string targetHost, int targetPort)
    {
        var listener = new TcpListener(IPAddress.Parse(listenHost), listenPort);
        listener.Start();
        Console.WriteLine("relay listening " + listenPort + " -> " + targetHost + ":" + targetPort);
        while (true)
        {
            var client = listener.AcceptTcpClient();
            Console.WriteLine("accepted");
            var t = new Thread(() => Handle(client, targetHost, targetPort));
            t.IsBackground = true;
            t.Start();
        }
    }

    static void Handle(TcpClient client, string targetHost, int targetPort)
    {
        try
        {
            var upstream = new TcpClient();
            upstream.Connect(targetHost, targetPort);
            Console.WriteLine("upstream connected");
            var cs = client.GetStream();
            var us = upstream.GetStream();
            var t1 = new Thread(() => Pump(cs, us));
            var t2 = new Thread(() => Pump(us, cs));
            t1.IsBackground = true; t2.IsBackground = true;
            t1.Start(); t2.Start();
            t1.Join();
            t2.Join();
            client.Close();
            upstream.Close();
            Console.WriteLine("closed");
        }
        catch (Exception e)
        {
            Console.WriteLine("err " + e.Message);
        }
    }

    static void Pump(NetworkStream src, NetworkStream dst)
    {
        var buf = new byte[8192];
        try
        {
            while (true)
            {
                int n = src.Read(buf, 0, buf.Length);
                if (n <= 0) break;
                dst.Write(buf, 0, n);
                dst.Flush();
            }
        }
        catch { }
        try { dst.Close(); } catch { }
    }
}
"@

[TcpRelay]::Run('127.0.0.1', 8899, 'broadcastlv.chat.bilibili.com', 2243)
