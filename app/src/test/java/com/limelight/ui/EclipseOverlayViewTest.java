package com.limelight.ui;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.FrameLayout;

import androidx.test.core.app.ApplicationProvider;

import com.limelight.R;
import com.limelight.binding.video.PcCloudOverlay;
import com.limelight.binding.video.PcCloudStats;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = {34})
public class EclipseOverlayViewTest {
    private Context ctx;

    @Before
    public void setUp() {
        ctx = ApplicationProvider.getApplicationContext();
    }

    @Test
    public void activityGameInflatesEclipseOverlayView() {
        FrameLayout root = new FrameLayout(ctx);
        LayoutInflater.from(ctx).inflate(R.layout.activity_game, root, true);
        View overlay = root.findViewById(R.id.pcCloudOverlay);
        assertNotNull("pcCloudOverlay must exist in activity_game", overlay);
        assertTrue("pcCloudOverlay must be EclipseOverlayView", overlay instanceof EclipseOverlayView);
    }

    @Test
    public void measuresAndDrawsAllThreeLevelsSafely() {
        PcCloudOverlay controller = new PcCloudOverlay(ctx);
        EclipseOverlayView view = new EclipseOverlayView(ctx);
        view.setOverlayController(controller);

        PcCloudStats stats = new PcCloudStats();
        stats.fps = 59.8f;
        stats.targetFps = 60f;
        stats.rttMs = 3;
        stats.rttVarianceMs = 1;
        stats.hostLatencyMs = 2.4f;
        stats.decodeMs = 3.6f;
        stats.bitrateMbps = 95.4f;
        stats.targetBitrateMbps = 100f;
        stats.lossPct = 0.0f;
        stats.stutters = 0;
        stats.maxFrameGapMs = 17;
        stats.resolution = "3840x2160";
        stats.codec = "HEVC 10-bit";

        for (int i = 0; i < 6; i++) {
            stats.maxFrameGapMs = 16 + (i % 3) * 2;
            controller.recordSnapshot(stats);
        }

        int[] levels = {
                PcCloudOverlay.LEVEL_MINIMAL,
                PcCloudOverlay.LEVEL_COMPACT,
                PcCloudOverlay.LEVEL_DETAILED
        };
        int[] maxWidths = {1920, 360};
        boolean[] hdrStates = {false, true};

        for (boolean hdr : hdrStates) {
            view.setHdr(hdr);
            for (int level : levels) {
                view.updateStats(null, level);
                verifyMeasureAndDraw(view, maxWidths);

                view.updateStats(stats, level);
                verifyMeasureAndDraw(view, maxWidths);
            }
        }
    }

    private static void verifyMeasureAndDraw(EclipseOverlayView view, int[] maxWidths) {
        for (int maxW : maxWidths) {
            int wSpec = View.MeasureSpec.makeMeasureSpec(maxW, View.MeasureSpec.AT_MOST);
            int hSpec = View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.AT_MOST);
            view.measure(wSpec, hSpec);
            int mw = view.getMeasuredWidth();
            int mh = view.getMeasuredHeight();
            assertTrue("measured width must be positive", mw > 0);
            assertTrue("measured height must be positive", mh > 0);
            assertTrue("measured width must clamp to available width", mw <= maxW);

            view.layout(0, 0, mw, mh);
            Bitmap bmp = Bitmap.createBitmap(mw, mh, Bitmap.Config.ARGB_8888);
            Canvas canvas = new Canvas(bmp);
            view.draw(canvas);
            bmp.recycle();
        }
    }
}
