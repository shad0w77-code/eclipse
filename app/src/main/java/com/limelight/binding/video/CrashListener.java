package com.limelight.binding.video;

public interface CrashListener {
    void notifyCrash(Exception e);

    /**
     * PC Cloud (adapted from NyxPlay, GPL-3.0): called when the decoder could not be recovered
     * and has stopped rendering, for example because its Surface became invalid. The stream
     * cannot continue without video. May be called from a non-UI thread.
     */
    default void notifyDecoderUnrecoverable() {}
}
