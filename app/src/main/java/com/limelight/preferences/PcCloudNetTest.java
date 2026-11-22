package com.limelight.preferences;

import android.os.SystemClock;

import java.io.IOException;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.SocketTimeoutException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;

/**
 * PC Cloud real network test, talking to tools/host/pccloud-helper.ps1 on the PC over UDP
 * (the same transport the video stream uses). Measures round-trip latency, then asks the
 * helper to send bursts at increasing rates and checks loss and pauses at each step.
 */
public class PcCloudNetTest {
    public static final int PORT = 48100;
    public static final int[] STEPS_KBPS = {20_000, 50_000, 80_000, 120_000, 150_000};
    private static final int STEP_MS = 3000;
    private static final int PACKET_SIZE = 1200;

    public interface Listener {
        void onLatency(float avgMs, float jitterMs);
        void onStepStart(int index, int kbps);
        /** Live throughput, roughly every 100 ms. */
        void onProgress(float mbps);
        void onStepDone(int index, StepResult result);
    }

    public static class StepResult {
        public int targetKbps;
        public float achievedMbps;
        public float lossPct;
        public int maxGapMs;
        public boolean passed;
    }

    public static class Result {
        public boolean helperFound;
        public float latencyMs, jitterMs;
        /** Highest rate that passed, in kbps (0 if none). */
        public int bestPassedKbps;
    }

    private volatile boolean cancelled;

    public void cancel() {
        cancelled = true;
    }

    public Result run(String host, Listener listener) throws IOException {
        Result result = new Result();
        InetAddress addr = InetAddress.getByName(host);
        try (DatagramSocket sock = new DatagramSocket()) {
            sock.setReceiveBufferSize(8 * 1024 * 1024);
            sock.connect(addr, PORT);

            // 1) Latency: 10 pings
            float sum = 0, jitter = 0, last = -1;
            int ok = 0;
            byte[] buf = new byte[2048];
            DatagramPacket in = new DatagramPacket(buf, buf.length);
            sock.setSoTimeout(800);
            for (int i = 0; i < 10 && !cancelled; i++) {
                byte[] ping = ("PING " + i).getBytes(StandardCharsets.US_ASCII);
                long t0 = SystemClock.elapsedRealtimeNanos();
                sock.send(new DatagramPacket(ping, ping.length));
                try {
                    sock.receive(in);
                    String s = new String(buf, 0, in.getLength(), StandardCharsets.US_ASCII);
                    if (s.startsWith("PONG")) {
                        float ms = (SystemClock.elapsedRealtimeNanos() - t0) / 1e6f;
                        sum += ms;
                        if (last >= 0) jitter += Math.abs(ms - last);
                        last = ms;
                        ok++;
                    }
                } catch (SocketTimeoutException ignored) {
                }
                SystemClock.sleep(50);
            }
            if (ok == 0) {
                return result; // helper not reachable
            }
            result.helperFound = true;
            result.latencyMs = sum / ok;
            result.jitterMs = ok > 1 ? jitter / (ok - 1) : 0;
            listener.onLatency(result.latencyMs, result.jitterMs);

            // 2) Bursts at increasing rates; stop at the first failure
            sock.setSoTimeout(100);
            int nextId = 1;
            for (int i = 0; i < STEPS_KBPS.length && !cancelled; i++) {
                int kbps = STEPS_KBPS[i];
                listener.onStepStart(i, kbps);
                StepResult step = runStep(sock, nextId++, kbps, listener);
                if (!step.passed && !cancelled) {
                    // One Wi-Fi hiccup shouldn't decide the result: retry the step once
                    SystemClock.sleep(500);
                    step = runStep(sock, nextId++, kbps, listener);
                }
                listener.onStepDone(i, step);
                if (!step.passed) {
                    break;
                }
                result.bestPassedKbps = kbps;
                SystemClock.sleep(300); // let queues drain between steps
            }
        }
        return result;
    }

    private StepResult runStep(DatagramSocket sock, int id, int kbps, Listener listener) throws IOException {
        byte[] req = String.format(java.util.Locale.US, "TEST %d %d %d %d", id, kbps, STEP_MS, PACKET_SIZE)
                .getBytes(StandardCharsets.US_ASCII);
        sock.send(new DatagramPacket(req, req.length));

        byte[] buf = new byte[2048];
        DatagramPacket in = new DatagramPacket(buf, buf.length);
        long received = 0, bytes = 0, windowBytes = 0;
        int total = -1;
        long firstNs = 0, lastNs = 0, windowStart = SystemClock.elapsedRealtime();
        int maxGapMs = 0;
        long deadline = SystemClock.elapsedRealtime() + STEP_MS + 2000;

        while (SystemClock.elapsedRealtime() < deadline && !cancelled) {
            try {
                sock.receive(in);
            } catch (SocketTimeoutException e) {
                continue;
            }
            int len = in.getLength();
            if (len >= 4 && buf[0] == 'D' && buf[1] == 'O' && buf[2] == 'N' && buf[3] == 'E') {
                String[] parts = new String(buf, 0, len, StandardCharsets.US_ASCII).trim().split(" ");
                if (parts.length >= 3 && Integer.parseInt(parts[1]) == id) {
                    total = Integer.parseInt(parts[2]);
                    break;
                }
                continue;
            }
            if (len < 16 || buf[0] != 'P' || buf[1] != 'C' || buf[2] != 'C' || buf[3] != 'D') continue;
            ByteBuffer bb = ByteBuffer.wrap(buf, 4, 12).order(ByteOrder.LITTLE_ENDIAN);
            if (bb.getInt() != id) continue; // late packet from a previous step
            bb.getInt(); // seq
            total = bb.getInt();

            long now = SystemClock.elapsedRealtimeNanos();
            if (firstNs == 0) firstNs = now;
            else maxGapMs = Math.max(maxGapMs, (int) ((now - lastNs) / 1_000_000));
            lastNs = now;
            received++;
            bytes += len;
            windowBytes += len;

            long nowMs = SystemClock.elapsedRealtime();
            if (nowMs - windowStart >= 100) {
                listener.onProgress(windowBytes * 8f / (nowMs - windowStart) / 1000f);
                windowBytes = 0;
                windowStart = nowMs;
            }
        }

        StepResult r = new StepResult();
        r.targetKbps = kbps;
        float seconds = firstNs > 0 && lastNs > firstNs ? (lastNs - firstNs) / 1e9f : STEP_MS / 1000f;
        r.achievedMbps = bytes * 8f / seconds / 1e6f;
        r.lossPct = total > 0 ? Math.max(0, (1f - (float) received / total) * 100f) : 100f;
        r.maxGapMs = maxGapMs;
        // Short pauses (tens of ms) are normal for Wi-Fi and the PC's packet pacing; only a long
        // one would be visible as a stutter in a real stream
        r.passed = total > 0 && r.lossPct <= 1f && r.achievedMbps >= kbps / 1000f * 0.9f && maxGapMs < 100;
        return r;
    }
}
