package io.github.vkardin.klokko;

import android.Manifest;
import android.content.pm.PackageManager;
import android.media.audiofx.Visualizer;
import android.os.SystemClock;

/**
 * Sound-reactive levels. Uses the system audio visualizer when the microphone permission is
 * granted (it reads the playback mix, not the microphone). Otherwise produces a calm,
 * music-like motion so the screen still feels alive.
 */
final class Spectrum {
    static final int BANDS = 40;

    private final Hub hub;
    private Visualizer vis;
    final float[] bands = new float[BANDS];
    private final float[] target = new float[BANDS];
    float bass, energy;
    boolean real;
    private long lastData, lastStep;
    private long silentSince;

    Spectrum(Hub hub) { this.hub = hub; }

    boolean permitted() {
        return hub.ctx.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED;
    }

    /** Start capturing. Call only while a sound-reactive face is on screen. */
    void start() {
        if (vis != null || !permitted() || !Prefs.bool(hub.ctx, Prefs.VISUALIZER, true)) return;
        try {
            vis = new Visualizer(0);
            vis.setEnabled(false);
            int[] range = Visualizer.getCaptureSizeRange();
            vis.setCaptureSize(Math.min(range[1], 512));
            vis.setScalingMode(Visualizer.SCALING_MODE_NORMALIZED);
            vis.setDataCaptureListener(new Visualizer.OnDataCaptureListener() {
                @Override public void onWaveFormDataCapture(Visualizer v, byte[] w, int rate) {}
                @Override public void onFftDataCapture(Visualizer v, byte[] fft, int rate) { onFft(fft); }
            }, Math.min(Visualizer.getMaxCaptureRate(), 20000), false, true);
            vis.setEnabled(true);
            silentSince = SystemClock.uptimeMillis();
        } catch (Throwable e) {
            stop();
        }
    }

    void stop() {
        if (vis != null) {
            try { vis.setEnabled(false); vis.release(); } catch (Throwable ignored) {}
            vis = null;
        }
        real = false;
    }

    private void onFft(byte[] fft) {
        int n = fft.length / 2;
        float total = 0;
        float[] mags = new float[n];
        for (int i = 1; i < n; i++) {
            float re = fft[i * 2], im = fft[i * 2 + 1];
            mags[i] = (float) Math.hypot(re, im);
            total += mags[i];
        }
        long now = SystemClock.uptimeMillis();
        if (total < 1f) {
            if (now - silentSince > 4000) real = false;
            return;
        }
        silentSince = now;
        real = true;
        lastData = now;
        // log-spaced bands
        for (int b = 0; b < BANDS; b++) {
            int lo = (int) Math.max(1, Math.pow(n, (double) b / BANDS) );
            int hi = (int) Math.max(lo + 1, Math.pow(n, (double) (b + 1) / BANDS));
            float m = 0;
            for (int i = lo; i < Math.min(hi, n); i++) m = Math.max(m, mags[i]);
            float v = (float) (Math.log10(1 + m) / 2.1);
            target[b] = Math.max(0, Math.min(1, v));
        }
    }

    /** Advance smoothing; call once per drawn frame. */
    void step(boolean playing) {
        long now = SystemClock.uptimeMillis();
        float dt = lastStep == 0 ? 0.033f : Math.min(0.1f, (now - lastStep) / 1000f);
        lastStep = now;
        if (!real || now - lastData > 500) {
            simulate(now, playing);
        }
        float e = 0, b = 0;
        for (int i = 0; i < BANDS; i++) {
            float t = target[i];
            float k = t > bands[i] ? 18f : 5f;
            bands[i] += (t - bands[i]) * Math.min(1f, k * dt);
            e += bands[i];
            if (i < 6) b += bands[i];
        }
        energy = e / BANDS;
        bass += (b / 6f - bass) * Math.min(1f, 10f * dt);
    }

    private void simulate(long now, boolean playing) {
        double t = now / 1000.0;
        double beat = Math.pow(Math.max(0, Math.cos(t * Math.PI * 2 * (118 / 60.0))), 6);
        for (int i = 0; i < BANDS; i++) {
            if (!playing) { target[i] = 0.04f; continue; }
            double f = (double) i / BANDS;
            double v = 0.22 + 0.18 * Math.sin(t * (1.3 + f * 2.1) + i * 0.7)
                    + 0.12 * Math.sin(t * (2.9 - f) + i * 1.9)
                    + (1 - f) * 0.35 * beat;
            v *= 1 - f * 0.45;
            target[i] = (float) Math.max(0.03, Math.min(1, v));
        }
    }
}
