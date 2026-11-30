package org.telegram.messenger.vcamera;

import android.annotation.SuppressLint;
import android.content.Context;
import android.net.Uri;
import android.os.Looper;
import android.view.Surface;
import android.view.TextureView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.OptIn;
import androidx.media3.common.C;
import androidx.media3.common.MediaItem;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.Player;
import androidx.media3.common.VideoSize;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.datasource.DefaultDataSource;
import androidx.media3.datasource.DefaultHttpDataSource;
import androidx.media3.datasource.rtmp.RtmpDataSource;
import androidx.media3.exoplayer.DefaultLoadControl;
import androidx.media3.exoplayer.DefaultRenderersFactory;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.exoplayer.dash.DashMediaSource;
import androidx.media3.exoplayer.hls.HlsMediaSource;
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector;
import androidx.media3.exoplayer.rtsp.RtspMediaSource;
import androidx.media3.exoplayer.source.MediaSource;
import androidx.media3.exoplayer.source.ProgressiveMediaSource;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.FileLog;

import java.util.Objects;

/**
 * Media3 ExoPlayer engine backing Virtual Camera playback for local gallery videos
 * as well as live HLS, HTTP, RTMP, and RTSP streams, with runtime volume and
 * software/hardware decoder switching.
 */
@SuppressLint("NewApi")
@OptIn(markerClass = UnstableApi.class)
public class VirtualCameraMediaEngine implements Player.Listener {

    public interface Delegate {
        default void onVideoSizeChanged(int width, int height, int unappliedRotationDegrees) {}
        default void onRenderedFirstFrame() {}
        default void onPlayerError(String message) {}
        default void onPlaybackStateChanged(int playbackState) {}
    }

    private final Context context;
    private Delegate delegate;

    private ExoPlayer player;
    private Surface targetSurface;
    private TextureView targetTextureView;

    private Uri activeUri;
    private boolean isLiveStream;
    private boolean volumeEnabled;
    private boolean hardDecoding;
    private boolean started;
    private boolean released;

    private int reconnectAttempt;
    private Runnable pendingReconnect;

    public VirtualCameraMediaEngine(@NonNull Context context) {
        this.context = context.getApplicationContext();
    }

    public void setDelegate(@Nullable Delegate delegate) {
        this.delegate = delegate;
    }

    public void start(@NonNull Uri uri, boolean isLiveStream, boolean volumeEnabled, boolean hardDecoding) {
        runOnMain(() -> {
            if (released) {
                return;
            }
            cancelPendingReconnect();
            boolean decoderChanged = this.player != null && this.hardDecoding != hardDecoding;
            boolean sourceChanged = this.activeUri == null || !Objects.equals(this.activeUri, uri) || this.isLiveStream != isLiveStream;

            this.activeUri = uri;
            this.isLiveStream = isLiveStream;
            this.volumeEnabled = volumeEnabled;
            this.hardDecoding = hardDecoding;
            this.started = true;
            this.reconnectAttempt = 0;

            if (decoderChanged) {
                releasePlayerInternal();
            }

            if (player == null) {
                createPlayerInternal(hardDecoding, isLiveStream);
                sourceChanged = true;
            }

            attachOutputInternal();
            applyVolumeInternal();

            if (sourceChanged) {
                prepareSourceInternal(uri, isLiveStream);
            } else {
                player.setRepeatMode(isLiveStream ? Player.REPEAT_MODE_OFF : Player.REPEAT_MODE_ALL);
                player.setPlayWhenReady(true);
                if (player.getPlaybackState() == Player.STATE_IDLE) {
                    player.prepare();
                }
            }
        });
    }

    public void attachSurface(@Nullable Surface surface) {
        runOnMain(() -> {
            this.targetTextureView = null;
            this.targetSurface = surface;
            if (player != null) {
                player.setVideoSurface(surface);
            }
        });
    }

    public void attachTextureView(@Nullable TextureView textureView) {
        runOnMain(() -> {
            this.targetSurface = null;
            this.targetTextureView = textureView;
            if (player != null) {
                player.setVideoTextureView(textureView);
            }
        });
    }

    public void setVolumeEnabled(boolean enabled) {
        runOnMain(() -> {
            this.volumeEnabled = enabled;
            applyVolumeInternal();
        });
    }

    public void setHardDecoding(boolean enabled) {
        runOnMain(() -> {
            if (this.hardDecoding == enabled) {
                return;
            }
            this.hardDecoding = enabled;
            if (started && activeUri != null && !released) {
                Uri uri = activeUri;
                boolean live = isLiveStream;
                boolean vol = volumeEnabled;
                releasePlayerInternal();
                createPlayerInternal(enabled, live);
                attachOutputInternal();
                applyVolumeInternal();
                prepareSourceInternal(uri, live);
            }
        });
    }

    public void stop() {
        runOnMain(() -> {
            started = false;
            cancelPendingReconnect();
            releasePlayerInternal();
        });
    }

    public void release() {
        runOnMain(() -> {
            released = true;
            started = false;
            cancelPendingReconnect();
            releasePlayerInternal();
            targetSurface = null;
            targetTextureView = null;
            delegate = null;
        });
    }

    private void createPlayerInternal(boolean useHardDecoding, boolean live) {
        DefaultRenderersFactory renderersFactory = new DefaultRenderersFactory(context);
        if (useHardDecoding) {
            renderersFactory.setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_ON);
            renderersFactory.setMediaCodecSelector(MediaCodecSelector.DEFAULT);
        } else {
            renderersFactory.setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_PREFER);
            renderersFactory.setMediaCodecSelector(MediaCodecSelector.PREFER_SOFTWARE);
        }

        DefaultLoadControl.Builder loadBuilder = new DefaultLoadControl.Builder();
        if (live) {
            loadBuilder.setBufferDurationsMs(500, 2500, 250, 500);
        } else {
            loadBuilder.setBufferDurationsMs(1000, 5000, 300, 500);
        }

        player = new ExoPlayer.Builder(context)
                .setRenderersFactory(renderersFactory)
                .setLoadControl(loadBuilder.build())
                .setLooper(Looper.getMainLooper())
                .build();
        player.setVideoScalingMode(C.VIDEO_SCALING_MODE_SCALE_TO_FIT);
        player.addListener(this);
    }

    private void attachOutputInternal() {
        if (player == null) {
            return;
        }
        if (targetTextureView != null) {
            player.setVideoTextureView(targetTextureView);
        } else if (targetSurface != null) {
            player.setVideoSurface(targetSurface);
        } else {
            player.clearVideoSurface();
        }
    }

    private void applyVolumeInternal() {
        if (player != null) {
            player.setVolume(volumeEnabled ? 1.0f : 0.0f);
        }
    }

    private void prepareSourceInternal(@NonNull Uri uri, boolean live) {
        if (player == null) {
            return;
        }
        try {
            MediaSource mediaSource = buildMediaSource(uri);
            player.setRepeatMode(live ? Player.REPEAT_MODE_OFF : Player.REPEAT_MODE_ALL);
            player.setMediaSource(mediaSource);
            player.prepare();
            player.setPlayWhenReady(true);
        } catch (Throwable e) {
            FileLog.e(e);
            if (delegate != null) {
                delegate.onPlayerError(e.getMessage() != null ? e.getMessage() : "Playback error");
            }
        }
    }

    private MediaSource buildMediaSource(@NonNull Uri uri) {
        String urlStr = uri.toString();
        MediaItem mediaItem = MediaItem.fromUri(uri);
        VirtualCameraConfig.StreamKind kind = VirtualCameraConfig.classifyStreamKind(urlStr);

        DefaultHttpDataSource.Factory httpFactory = new DefaultHttpDataSource.Factory()
                .setUserAgent("VCAMPro/1.0")
                .setConnectTimeoutMs(8000)
                .setReadTimeoutMs(8000)
                .setAllowCrossProtocolRedirects(true);

        switch (kind) {
            case RTSP:
                return new RtspMediaSource.Factory()
                        .setForceUseRtpTcp(false)
                        .setTimeoutMs(8000)
                        .createMediaSource(mediaItem);
            case RTMP:
                return new ProgressiveMediaSource.Factory(new RtmpDataSource.Factory())
                        .createMediaSource(mediaItem);
            case HLS:
                return new HlsMediaSource.Factory(httpFactory)
                        .createMediaSource(mediaItem);
            case DASH:
                return new DashMediaSource.Factory(httpFactory)
                        .createMediaSource(mediaItem);
            case HTTP_PROGRESSIVE:
                return new ProgressiveMediaSource.Factory(httpFactory)
                        .createMediaSource(mediaItem);
            case NONE:
            default:
                DefaultDataSource.Factory localFactory = new DefaultDataSource.Factory(context, httpFactory);
                return new ProgressiveMediaSource.Factory(localFactory)
                        .createMediaSource(mediaItem);
        }
    }

    private void releasePlayerInternal() {
        if (player != null) {
            try {
                player.removeListener(this);
                player.clearVideoSurface();
                player.stop();
                player.release();
            } catch (Throwable e) {
                FileLog.e(e);
            }
            player = null;
        }
    }

    private void scheduleReconnect() {
        if (!started || !isLiveStream || activeUri == null || released) {
            return;
        }
        cancelPendingReconnect();
        reconnectAttempt = Math.min(reconnectAttempt + 1, 4);
        long delayMs = 800L * reconnectAttempt;
        pendingReconnect = () -> {
            pendingReconnect = null;
            if (started && isLiveStream && activeUri != null && !released) {
                if (player == null) {
                    createPlayerInternal(hardDecoding, true);
                    attachOutputInternal();
                    applyVolumeInternal();
                }
                prepareSourceInternal(activeUri, true);
            }
        };
        AndroidUtilities.runOnUIThread(pendingReconnect, delayMs);
    }

    private void cancelPendingReconnect() {
        if (pendingReconnect != null) {
            AndroidUtilities.cancelRunOnUIThread(pendingReconnect);
            pendingReconnect = null;
        }
    }

    private static void runOnMain(Runnable runnable) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            runnable.run();
        } else {
            AndroidUtilities.runOnUIThread(runnable);
        }
    }

    @Override
    public void onVideoSizeChanged(@NonNull VideoSize videoSize) {
        if (!Objects.equals(videoSize, VideoSize.UNKNOWN) && videoSize.width > 0 && videoSize.height > 0) {
            if (delegate != null) {
                delegate.onVideoSizeChanged(videoSize.width, videoSize.height, videoSize.unappliedRotationDegrees);
            }
        }
    }

    @Override
    public void onRenderedFirstFrame() {
        reconnectAttempt = 0;
        if (delegate != null) {
            delegate.onRenderedFirstFrame();
        }
    }

    @Override
    public void onPlaybackStateChanged(int playbackState) {
        if (delegate != null) {
            delegate.onPlaybackStateChanged(playbackState);
        }
        if (playbackState == Player.STATE_ENDED && isLiveStream && started && !released) {
            scheduleReconnect();
        }
    }

    @Override
    public void onPlayerError(@NonNull PlaybackException error) {
        FileLog.e("VirtualCameraMediaEngine error: " + error.getMessage(), error);
        if (delegate != null) {
            delegate.onPlayerError(error.getMessage() != null ? error.getMessage() : "Stream playback error");
        }
        if (isLiveStream && started && !released) {
            scheduleReconnect();
        }
    }
}
