package org.telegram.messenger.vcamera;

import android.content.Context;
import android.net.Uri;
import android.view.Surface;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.voip.VoIPService;
import org.webrtc.CapturerObserver;
import org.webrtc.SurfaceTextureHelper;
import org.webrtc.VideoCapturer;

import java.util.concurrent.atomic.AtomicBoolean;

/**
 * WebRTC {@link VideoCapturer} that feeds decoded frames from {@link VirtualCameraMediaEngine}
 * (selected gallery video or live HLS/HTTP/RTMP/RTSP stream) directly into Telegram VoIP calls.
 */
public class VirtualCameraCapturer implements VideoCapturer {

    private static final int DEFAULT_WIDTH = 720;
    private static final int DEFAULT_HEIGHT = 1280;

    private final Context context;
    private final AtomicBoolean firstFrameSent = new AtomicBoolean(false);
    private final AtomicBoolean disposed = new AtomicBoolean(false);

    private SurfaceTextureHelper surfaceTextureHelper;
    private CapturerObserver capturerObserver;
    private Surface surface;
    private VirtualCameraMediaEngine mediaEngine;

    private volatile boolean capturing;
    private int lastVideoWidth;
    private int lastVideoHeight;
    private int lastRotation;

    public VirtualCameraCapturer(Context context) {
        this.context = context.getApplicationContext();
    }

    @Override
    public void initialize(SurfaceTextureHelper surfaceTextureHelper, Context applicationContext, CapturerObserver capturerObserver) {
        this.surfaceTextureHelper = surfaceTextureHelper;
        this.capturerObserver = capturerObserver;
    }

    @Override
    public void startCapture(int width, int height, int framerate) {
        if (disposed.get() || surfaceTextureHelper == null || capturerObserver == null) {
            return;
        }
        capturing = true;
        firstFrameSent.set(false);

        VirtualCameraConfig config = VirtualCameraConfig.getInstance();
        int initialW = config.getTargetWidth() > 0 ? config.getTargetWidth() : (width > 0 ? width : DEFAULT_WIDTH);
        int initialH = config.getTargetHeight() > 0 ? config.getTargetHeight() : (height > 0 ? height : DEFAULT_HEIGHT);
        applyTextureDimensions(initialW, initialH, 0);

        if (surface == null) {
            surface = new Surface(surfaceTextureHelper.getSurfaceTexture());
        }

        try {
            surfaceTextureHelper.stopListening();
        } catch (Throwable ignored) {
        }

        surfaceTextureHelper.startListening(frame -> {
            if (!capturing || disposed.get() || capturerObserver == null) {
                return;
            }
            if (firstFrameSent.compareAndSet(false, true)) {
                AndroidUtilities.runOnUIThread(() -> {
                    if (VoIPService.getSharedInstance() != null) {
                        VoIPService.getSharedInstance().onCameraFirstFrameAvailable();
                    }
                });
            }
            capturerObserver.onFrameCaptured(frame);
        });

        try {
            capturerObserver.onCapturerStarted(true);
        } catch (Throwable t) {
            FileLog.e(t);
        }

        startOrReloadPlayback();
    }

    public void reloadSource() {
        if (!capturing || disposed.get()) {
            return;
        }
        startOrReloadPlayback();
    }

    private void startOrReloadPlayback() {
        VirtualCameraConfig config = VirtualCameraConfig.getInstance();
        VirtualCameraConfig.SourceMode mode = config.getEffectiveSourceMode();
        Uri uri = config.getActiveMediaUri();
        if (uri == null || mode == VirtualCameraConfig.SourceMode.REAL_CAMERA) {
            return;
        }

        if (config.getTargetWidth() > 0 && config.getTargetHeight() > 0) {
            applyTextureDimensions(config.getTargetWidth(), config.getTargetHeight(), 0);
        } else if (lastVideoWidth > 0 && lastVideoHeight > 0) {
            applyTextureDimensions(lastVideoWidth, lastVideoHeight, lastRotation);
        }

        if (mediaEngine == null) {
            mediaEngine = new VirtualCameraMediaEngine(context);
            mediaEngine.setDelegate(new VirtualCameraMediaEngine.Delegate() {
                @Override
                public void onVideoSizeChanged(int width, int height, int unappliedRotationDegrees) {
                    if (disposed.get() || !capturing || surfaceTextureHelper == null) {
                        return;
                    }
                    lastVideoWidth = width;
                    lastVideoHeight = height;
                    lastRotation = unappliedRotationDegrees;
                    VirtualCameraConfig cfg = VirtualCameraConfig.getInstance();
                    int outW = cfg.getTargetWidth() > 0 ? cfg.getTargetWidth() : width;
                    int outH = cfg.getTargetHeight() > 0 ? cfg.getTargetHeight() : height;
                    int rot = (cfg.getTargetWidth() > 0 && cfg.getTargetHeight() > 0) ? 0 : unappliedRotationDegrees;
                    applyTextureDimensions(outW, outH, rot);
                }

                @Override
                public void onRenderedFirstFrame() {
                    if (firstFrameSent.compareAndSet(false, true)) {
                        AndroidUtilities.runOnUIThread(() -> {
                            if (VoIPService.getSharedInstance() != null) {
                                VoIPService.getSharedInstance().onCameraFirstFrameAvailable();
                            }
                        });
                    }
                }
            });
        }

        if (surface != null) {
            mediaEngine.attachSurface(surface);
        }
        mediaEngine.start(
                uri,
                mode == VirtualCameraConfig.SourceMode.LIVE_STREAM,
                config.isVolumeSwitchEnabled(),
                config.isHardDecodingEnabled()
        );
    }

    private void applyTextureDimensions(int width, int height, int rotation) {
        if (surfaceTextureHelper == null) {
            return;
        }
        int safeW = Math.max(2, width - (width % 2));
        int safeH = Math.max(2, height - (height % 2));
        try {
            surfaceTextureHelper.setTextureSize(safeW, safeH);
            surfaceTextureHelper.setFrameRotation(rotation);
        } catch (Throwable e) {
            FileLog.e(e);
        }
    }

    @Override
    public void stopCapture() {
        capturing = false;
        if (mediaEngine != null) {
            mediaEngine.stop();
        }
        if (surfaceTextureHelper != null) {
            try {
                surfaceTextureHelper.stopListening();
            } catch (Throwable e) {
                FileLog.e(e);
            }
        }
        if (capturerObserver != null) {
            try {
                capturerObserver.onCapturerStopped();
            } catch (Throwable e) {
                FileLog.e(e);
            }
        }
    }

    @Override
    public void changeCaptureFormat(int width, int height, int framerate) {
        VirtualCameraConfig cfg = VirtualCameraConfig.getInstance();
        if (cfg.getTargetWidth() > 0 && cfg.getTargetHeight() > 0) {
            applyTextureDimensions(cfg.getTargetWidth(), cfg.getTargetHeight(), 0);
        }
    }

    @Override
    public void dispose() {
        disposed.set(true);
        capturing = false;
        if (mediaEngine != null) {
            mediaEngine.release();
            mediaEngine = null;
        }
        if (surface != null) {
            try {
                surface.release();
            } catch (Throwable ignored) {
            }
            surface = null;
        }
    }

    @Override
    public boolean isScreencast() {
        return false;
    }
}
