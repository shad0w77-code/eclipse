<#
.SYNOPSIS
  PC Cloud Helper: responde ao "teste real de streaming" do PC Cloud.

.DESCRIPTION
  Escuta em UDP (porta 48100 por padrao). O PC Cloud manda:
    PING <n>                      -> responde PONG <n> (mede latencia)
    TEST <id> <kbps> <ms> <size>  -> envia pacotes UDP de <size> bytes a <kbps> por <ms>
                                     milissegundos e termina com um pacote DONE.
  Nao tem relacao com o Apollo; so gera trafego de teste quando o PC Cloud pede.
#>
param([int]$Port = 48100)

$source = @"
using System;
using System.Diagnostics;
using System.Net;
using System.Net.Sockets;
using System.Text;
using System.Threading;

public static class PcCloudHelper {
    const int MaxKbps = 400000, MaxMs = 10000, MaxSize = 1400;

    public static void Run(int port) {
        var sock = new Socket(AddressFamily.InterNetwork, SocketType.Dgram, ProtocolType.Udp);
        sock.SendBufferSize = 8 * 1024 * 1024;
        sock.Bind(new IPEndPoint(IPAddress.Any, port));
        var buf = new byte[512];
        Console.WriteLine("PC Cloud Helper ouvindo UDP " + port);
        while (true) {
            EndPoint from = new IPEndPoint(IPAddress.Any, 0);
            int n;
            try { n = sock.ReceiveFrom(buf, ref from); } catch (SocketException) { continue; }
            var parts = Encoding.ASCII.GetString(buf, 0, n).Trim().Split(' ');
            try {
                if (parts[0] == "PING" && parts.Length >= 2) {
                    sock.SendTo(Encoding.ASCII.GetBytes("PONG " + parts[1]), from);
                } else if (parts[0] == "TEST" && parts.Length >= 5) {
                    int id = int.Parse(parts[1]);
                    int kbps = Math.Min(int.Parse(parts[2]), MaxKbps);
                    int ms = Math.Min(int.Parse(parts[3]), MaxMs);
                    int size = Math.Max(64, Math.Min(int.Parse(parts[4]), MaxSize));
                    var target = from;
                    new Thread(() => Blast(sock, target, id, kbps, ms, size)) { IsBackground = true }.Start();
                }
            } catch (Exception) { /* ignore malformed requests */ }
        }
    }

    // Paces packets so that sent bytes track elapsed time * rate (1 ms granularity)
    static void Blast(Socket sock, EndPoint to, int id, int kbps, int ms, int size) {
        var pkt = new byte[size];
        new Random(id).NextBytes(pkt);
        Encoding.ASCII.GetBytes("PCCD").CopyTo(pkt, 0);
        BitConverter.GetBytes(id).CopyTo(pkt, 4);
        double bytesPerMs = kbps / 8.0;
        long total = (long)Math.Ceiling(bytesPerMs * ms / size);
        var sw = Stopwatch.StartNew();
        long seq = 0;
        while (seq < total) {
            double due = sw.Elapsed.TotalMilliseconds * bytesPerMs / size;
            while (seq < total && seq < due) {
                BitConverter.GetBytes((int)seq).CopyTo(pkt, 8);
                BitConverter.GetBytes((int)total).CopyTo(pkt, 12);
                try { sock.SendTo(pkt, to); } catch (SocketException) { }
                seq++;
            }
            if (seq < total) Thread.Sleep(1);
        }
        var done = Encoding.ASCII.GetBytes("DONE " + id + " " + total);
        for (int i = 0; i < 5; i++) { try { sock.SendTo(done, to); } catch (SocketException) { } Thread.Sleep(20); }
    }
}
"@

Add-Type -TypeDefinition $source -Language CSharp
[PcCloudHelper]::Run($Port)
