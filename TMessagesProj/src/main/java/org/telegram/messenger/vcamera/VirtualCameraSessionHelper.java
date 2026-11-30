package org.telegram.messenger.vcamera;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.SurfaceTexture;
import android.net.Uri;
import android.view.Surface;
import android.view.TextureView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.Utilities;

import java.io.File;
import java.io.FileOutputStream;

/**
 * Shared virtual media feeder used by {@code CameraView} and {@code InstantCameraView}
 * to drive their OpenGL input {@link SurfaceTexture} and capture virtual snapshots.
 */
public class VirtualCameraSessionHelper {

    public interface SizeCallback {
        void onSizeChanged(int width, int height, int rotation);
    }

    private final Context context;
    private VirtualCameraMediaEngine mediaEngine;
    private Surface surface;
    private SurfaceTexture boundSurfaceTexture;

    public VirtualCameraSessionHelper(@NonNull Context context) {
        this.context = context.getApplicationContext();
    }

    public boolean startOrReload(
            @NonNull SurfaceTexture surfaceTexture,
            @Nullable SizeCallback sizeCallback,
            @Nullable Runnable onFirstFrame
    ) {
        VirtualCameraConfig config = VirtualCameraConfig.getInstance();
        VirtualCameraConfig.SourceMode mode = config.getEffectiveSourceMode();
        Uri uri = config.getActiveMediaUri();
        if (mode == VirtualCameraConfig.SourceMode.REAL_CAMERA || uri == null) {
            stop();
            return false;
        }

        if (boundSurfaceTexture != surfaceTexture || surface == null) {
            releaseSurfaceOnly();
            boundSurfaceTexture = surfaceTexture;
            surface = new Surface(surfaceTexture);
        }

        if (mediaEngine == null) {
            mediaEngine = new VirtualCameraMediaEngine(context);
            mediaEngine.setDelegate(new VirtualCameraMediaEngine.Delegate() {
                @Override
                public void onVideoSizeChanged(int width, int height, int unappliedRotationDegrees) {
                    if (sizeCallback != null) {
                        sizeCallback.onSizeChanged(width, height, unappliedRotationDegrees);
                    }
                }

                @Override
                public void onRenderedFirstFrame() {
                    if (onFirstFrame != null) {
                        onFirstFrame.run();
                    }
                }
            });
        }

        mediaEngine.attachSurface(surface);
        mediaEngine.start(
                uri,
                mode == VirtualCameraConfig.SourceMode.LIVE_STREAM,
                config.isVolumeSwitchEnabled(),
                config.isHardDecodingEnabled()
        );
        return true;
    }

    public void stop() {
        if (mediaEngine != null) {
            mediaEngine.release();
            mediaEngine = null;
        }
        releaseSurfaceOnly();
    }

    private void releaseSurfaceOnly() {
        if (surface != null) {
            try {
                surface.release();
            } catch (Throwable ignored) {
            }
            surface = null;
        }
        boundSurfaceTexture = null;
    }

    public static boolean captureTextureViewSnapshot(
            @Nullable TextureView textureView,
            @NonNull File outputFile,
            @Nullable Utilities.Callback<Integer> callback
    ) {
        if (textureView == null || !textureView.isAvailable()) {
            return false;
        }
        final Bitmap bitmap;
        try {
            bitmap = textureView.getBitmap();
        } catch (Throwable e) {
            FileLog.e(e);
            return false;
        }
        if (bitmap == null) {
            return false;
        }
        Utilities.globalQueue.postRunnable(() -> {
            boolean saved = false;
            try (FileOutputStream out = new FileOutputStream(outputFile)) {
                saved = bitmap.compress(Bitmap.CompressFormat.JPEG, 92, out);
                out.flush();
            } catch (Throwable e) {
                FileLog.e(e);
            } finally {
                bitmap.recycle();
            }
            final boolean ok = saved;
            AndroidUtilities.runOnUIThread(() -> {
                if (callback != null && ok) {
                    callback.run(0);
                }
            });
        });
        return true;
    }
}
