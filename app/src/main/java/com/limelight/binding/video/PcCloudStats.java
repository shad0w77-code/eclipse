package com.limelight.binding.video;

/**
 * Snapshot of streaming statistics for the PC Cloud overlay, produced roughly once per second
 * by {@link MediaCodecDecoderRenderer}. Values that are unknown are negative.
 */
public class PcCloudStats {
    public float fps;
    public float targetFps;
    public int rttMs;
    public int rttVarianceMs;
    public float hostLatencyMs = -1;
    public float decodeMs;
    public float bitrateMbps = -1;
    public float targetBitrateMbps;
    public float lossPct;
    /** Frames that arrived much later than expected during this window. */
    public int stutters;
    /** Largest gap between two consecutive frame arrivals during this window. */
    public int maxFrameGapMs;
    public String resolution;
    public String codec;
}
