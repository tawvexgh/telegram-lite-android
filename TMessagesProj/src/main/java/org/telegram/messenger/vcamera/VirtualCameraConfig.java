package org.telegram.messenger.vcamera;

import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.provider.OpenableColumns;
import android.text.TextUtils;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.Utilities;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.Locale;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Persistent configuration and source-resolution state for the in-app Virtual Camera (VCAMPro).
 */
public class VirtualCameraConfig {

    public enum SourceMode {
        REAL_CAMERA,
        LOCAL_VIDEO,
        LIVE_STREAM
    }

    public enum StreamKind {
        NONE,
        RTSP,
        RTMP,
        HLS,
        DASH,
        HTTP_PROGRESSIVE
    }

    public interface ConfigListener {
        void onVirtualCameraConfigChanged();
    }

    private static final String PREFS_NAME = "vcamera_prefs";
    private static final String KEY_STREAM_URL = "stream_url";
    private static final String KEY_VIDEO_URI = "video_uri";
    private static final String KEY_VIDEO_PATH = "video_path";
    private static final String KEY_VIDEO_NAME = "video_name";
    private static final String KEY_VIDEO_SWITCH = "video_switch";
    private static final String KEY_LIVE_STREAM_SWITCH = "live_stream_switch";
    private static final String KEY_VOLUME_SWITCH = "volume_switch";
    private static final String KEY_HARD_DECODING = "hard_decoding";
    private static final String KEY_OPEN_REAL_SCENE = "open_real_scene";
    private static final String KEY_FAB_VISIBLE = "fab_visible";
    private static final String KEY_FAB_X = "fab_x";
    private static final String KEY_FAB_Y = "fab_y";
    private static final String KEY_TARGET_WIDTH = "target_width";
    private static final String KEY_TARGET_HEIGHT = "target_height";

    public static final String DEFAULT_SAMPLE_STREAM_URL = "";

    private static volatile VirtualCameraConfig instance;

    private final SharedPreferences prefs;
    private final CopyOnWriteArrayList<ConfigListener> listeners = new CopyOnWriteArrayList<>();

    private String streamUrl;
    private String selectedVideoUri;
    private String selectedVideoPath;
    private String selectedVideoName;
    private boolean videoSwitch;
    private boolean liveStreamingSwitch;
    private boolean volumeSwitch;
    private boolean hardDecoding;
    private boolean openRealScene;
    private boolean floatingButtonVisible;
    private float fabXFraction;
    private float fabYFraction;
    private int targetWidth;
    private int targetHeight;

    private VirtualCameraConfig(Context context) {
        this.prefs = context != null
                ? context.getApplicationContext().getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                : null;
        loadFromPrefs();
    }

    public static VirtualCameraConfig getInstance() {
        if (instance == null) {
            synchronized (VirtualCameraConfig.class) {
                if (instance == null) {
                    instance = new VirtualCameraConfig(ApplicationLoader.applicationContext);
                }
            }
        }
        return instance;
    }

    private void loadFromPrefs() {
        if (prefs == null) {
            streamUrl = DEFAULT_SAMPLE_STREAM_URL;
            floatingButtonVisible = true;
            fabXFraction = 1.0f;
            fabYFraction = 0.36f;
            return;
        }
        streamUrl = prefs.getString(KEY_STREAM_URL, DEFAULT_SAMPLE_STREAM_URL);
        selectedVideoUri = prefs.getString(KEY_VIDEO_URI, "");
        selectedVideoPath = prefs.getString(KEY_VIDEO_PATH, "");
        selectedVideoName = prefs.getString(KEY_VIDEO_NAME, "");
        videoSwitch = prefs.getBoolean(KEY_VIDEO_SWITCH, false);
        liveStreamingSwitch = prefs.getBoolean(KEY_LIVE_STREAM_SWITCH, false);
        volumeSwitch = prefs.getBoolean(KEY_VOLUME_SWITCH, false);
        hardDecoding = prefs.getBoolean(KEY_HARD_DECODING, false);
        openRealScene = prefs.getBoolean(KEY_OPEN_REAL_SCENE, false);
        floatingButtonVisible = prefs.getBoolean(KEY_FAB_VISIBLE, true);
        fabXFraction = prefs.getFloat(KEY_FAB_X, 1.0f);
        fabYFraction = prefs.getFloat(KEY_FAB_Y, 0.36f);
        targetWidth = prefs.getInt(KEY_TARGET_WIDTH, 0);
        targetHeight = prefs.getInt(KEY_TARGET_HEIGHT, 0);
    }

    public void addListener(ConfigListener listener) {
        if (listener != null && !listeners.contains(listener)) {
            listeners.add(listener);
        }
    }

    public void removeListener(ConfigListener listener) {
        if (listener != null) {
            listeners.remove(listener);
        }
    }

    private void notifyChanged() {
        Runnable task = () -> {
            for (ConfigListener listener : listeners) {
                try {
                    listener.onVirtualCameraConfigChanged();
                } catch (Throwable t) {
                    FileLog.e(t);
                }
            }
        };
        if (android.os.Looper.myLooper() == android.os.Looper.getMainLooper()) {
            task.run();
        } else {
            AndroidUtilities.runOnUIThread(task);
        }
    }

    /**
     * Pure source resolution logic shared by VoIP, CameraView, and unit tests.
     */
    public static SourceMode resolveEffectiveSourceMode(
            boolean openRealScene,
            boolean liveStreamingSwitch,
            boolean videoSwitch,
            boolean hasValidStreamUrl,
            boolean hasValidLocalVideo
    ) {
        if (openRealScene) {
            return SourceMode.REAL_CAMERA;
        }
        if (liveStreamingSwitch && hasValidStreamUrl) {
            return SourceMode.LIVE_STREAM;
        }
        if (videoSwitch && hasValidLocalVideo) {
            return SourceMode.LOCAL_VIDEO;
        }
        return SourceMode.REAL_CAMERA;
    }

    public static String normalizeStreamUrl(@Nullable String rawUrl) {
        if (rawUrl == null) {
            return "";
        }
        return rawUrl.trim();
    }

    public static StreamKind classifyStreamKind(@Nullable String rawUrl) {
        String url = normalizeStreamUrl(rawUrl);
        if (url.isEmpty()) {
            return StreamKind.NONE;
        }
        String lower = url.toLowerCase(Locale.US);
        if (lower.startsWith("rtsp://") || lower.startsWith("rtsps://")) {
            return StreamKind.RTSP;
        }
        if (lower.startsWith("rtmp://") || lower.startsWith("rtmps://")) {
            return StreamKind.RTMP;
        }
        if (lower.startsWith("http://") || lower.startsWith("https://")) {
            String pathOnly = lower;
            int qIdx = pathOnly.indexOf('?');
            if (qIdx >= 0) {
                pathOnly = pathOnly.substring(0, qIdx);
            }
            if (pathOnly.endsWith(".m3u8") || lower.contains(".m3u8")) {
                return StreamKind.HLS;
            }
            if (pathOnly.endsWith(".mpd") || lower.contains(".mpd")) {
                return StreamKind.DASH;
            }
            return StreamKind.HTTP_PROGRESSIVE;
        }
        return StreamKind.NONE;
    }

    public static boolean isValidStreamUrl(@Nullable String rawUrl) {
        String url = normalizeStreamUrl(rawUrl);
        if (classifyStreamKind(url) == StreamKind.NONE) {
            return false;
        }
        int schemeEnd = url.indexOf("://");
        if (schemeEnd < 0 || schemeEnd + 3 >= url.length()) {
            return false;
        }
        String afterScheme = url.substring(schemeEnd + 3);
        return !afterScheme.isEmpty() && !afterScheme.startsWith("/") && !afterScheme.contains(" ");
    }

    public synchronized SourceMode getEffectiveSourceMode() {
        return resolveEffectiveSourceMode(
                openRealScene,
                liveStreamingSwitch,
                videoSwitch,
                hasValidStreamUrl(),
                hasValidLocalVideo()
        );
    }

    public synchronized boolean shouldUseVirtualCamera() {
        return getEffectiveSourceMode() != SourceMode.REAL_CAMERA;
    }

    public synchronized boolean hasValidStreamUrl() {
        return isValidStreamUrl(streamUrl);
    }

    public synchronized boolean hasValidLocalVideo() {
        if (!TextUtils.isEmpty(selectedVideoPath)) {
            File file = new File(selectedVideoPath);
            if (file.exists() && file.length() > 0) {
                return true;
            }
        }
        return !TextUtils.isEmpty(selectedVideoUri);
    }

    @Nullable
    public synchronized Uri getPlayableVideoUri() {
        if (!TextUtils.isEmpty(selectedVideoPath)) {
            File file = new File(selectedVideoPath);
            if (file.exists() && file.length() > 0) {
                return Uri.fromFile(file);
            }
        }
        if (!TextUtils.isEmpty(selectedVideoUri)) {
            return Uri.parse(selectedVideoUri);
        }
        return null;
    }

    @Nullable
    public synchronized Uri getActiveMediaUri() {
        SourceMode mode = getEffectiveSourceMode();
        if (mode == SourceMode.LIVE_STREAM && hasValidStreamUrl()) {
            return Uri.parse(streamUrl);
        }
        if (mode == SourceMode.LOCAL_VIDEO) {
            return getPlayableVideoUri();
        }
        return null;
    }

    public synchronized String getStreamUrl() {
        return streamUrl == null ? "" : streamUrl;
    }

    public synchronized boolean setStreamUrl(String rawUrl) {
        String normalized = normalizeStreamUrl(rawUrl);
        if (!isValidStreamUrl(normalized)) {
            return false;
        }
        this.streamUrl = normalized;
        if (prefs != null) {
            prefs.edit().putString(KEY_STREAM_URL, normalized).apply();
        }
        notifyChanged();
        return true;
    }

    public synchronized String getSelectedVideoName() {
        return selectedVideoName == null ? "" : selectedVideoName;
    }

    public synchronized boolean isVideoSwitchEnabled() {
        return videoSwitch;
    }

    public synchronized void setVideoSwitchEnabled(boolean enabled) {
        boolean changed = this.videoSwitch != enabled;
        this.videoSwitch = enabled;
        SharedPreferences.Editor editor = prefs != null ? prefs.edit() : null;
        if (editor != null) {
            editor.putBoolean(KEY_VIDEO_SWITCH, enabled);
        }
        if (enabled && this.liveStreamingSwitch) {
            this.liveStreamingSwitch = false;
            if (editor != null) {
                editor.putBoolean(KEY_LIVE_STREAM_SWITCH, false);
            }
            changed = true;
        }
        if (editor != null) {
            editor.apply();
        }
        if (changed) {
            notifyChanged();
        }
    }

    public synchronized boolean isLiveStreamingSwitchEnabled() {
        return liveStreamingSwitch;
    }

    public synchronized void setLiveStreamingSwitchEnabled(boolean enabled) {
        boolean changed = this.liveStreamingSwitch != enabled;
        this.liveStreamingSwitch = enabled;
        SharedPreferences.Editor editor = prefs != null ? prefs.edit() : null;
        if (editor != null) {
            editor.putBoolean(KEY_LIVE_STREAM_SWITCH, enabled);
        }
        if (enabled && this.videoSwitch) {
            this.videoSwitch = false;
            if (editor != null) {
                editor.putBoolean(KEY_VIDEO_SWITCH, false);
            }
            changed = true;
        }
        if (editor != null) {
            editor.apply();
        }
        if (changed) {
            notifyChanged();
        }
    }

    public synchronized boolean isVolumeSwitchEnabled() {
        return volumeSwitch;
    }

    public synchronized void setVolumeSwitchEnabled(boolean enabled) {
        if (this.volumeSwitch == enabled) {
            return;
        }
        this.volumeSwitch = enabled;
        if (prefs != null) {
            prefs.edit().putBoolean(KEY_VOLUME_SWITCH, enabled).apply();
        }
        notifyChanged();
    }

    public synchronized boolean isHardDecodingEnabled() {
        return hardDecoding;
    }

    public synchronized void setHardDecodingEnabled(boolean enabled) {
        if (this.hardDecoding == enabled) {
            return;
        }
        this.hardDecoding = enabled;
        if (prefs != null) {
            prefs.edit().putBoolean(KEY_HARD_DECODING, enabled).apply();
        }
        notifyChanged();
    }

    public synchronized boolean isOpenRealSceneEnabled() {
        return openRealScene;
    }

    public synchronized void setOpenRealSceneEnabled(boolean enabled) {
        if (this.openRealScene == enabled) {
            return;
        }
        this.openRealScene = enabled;
        if (prefs != null) {
            prefs.edit().putBoolean(KEY_OPEN_REAL_SCENE, enabled).apply();
        }
        notifyChanged();
    }

    public synchronized boolean isFloatingButtonVisible() {
        return floatingButtonVisible;
    }

    public synchronized void setFloatingButtonVisible(boolean visible) {
        if (this.floatingButtonVisible == visible) {
            return;
        }
        this.floatingButtonVisible = visible;
        if (prefs != null) {
            prefs.edit().putBoolean(KEY_FAB_VISIBLE, visible).apply();
        }
        notifyChanged();
    }

    public synchronized float getFabXFraction() {
        return fabXFraction;
    }

    public synchronized float getFabYFraction() {
        return fabYFraction;
    }

    public synchronized void setFabPosition(float xFraction, float yFraction) {
        this.fabXFraction = Math.max(0f, Math.min(1f, xFraction));
        this.fabYFraction = Math.max(0f, Math.min(1f, yFraction));
        if (prefs != null) {
            prefs.edit()
                    .putFloat(KEY_FAB_X, this.fabXFraction)
                    .putFloat(KEY_FAB_Y, this.fabYFraction)
                    .apply();
        }
    }

    public synchronized int getTargetWidth() {
        return targetWidth;
    }

    public synchronized int getTargetHeight() {
        return targetHeight;
    }

    public synchronized void setTargetResolution(int width, int height) {
        int safeW = Math.max(0, width);
        int safeH = Math.max(0, height);
        if (safeW == 0 || safeH == 0) {
            safeW = 0;
            safeH = 0;
        }
        if (this.targetWidth == safeW && this.targetHeight == safeH) {
            return;
        }
        this.targetWidth = safeW;
        this.targetHeight = safeH;
        if (prefs != null) {
            prefs.edit()
                    .putInt(KEY_TARGET_WIDTH, safeW)
                    .putInt(KEY_TARGET_HEIGHT, safeH)
                    .apply();
        }
        notifyChanged();
    }

    public synchronized String getResolutionLabel() {
        if (targetWidth > 0 && targetHeight > 0) {
            return targetWidth + "x" + targetHeight;
        }
        return "Auto";
    }

    public synchronized String getStatusSummary() {
        SourceMode mode = getEffectiveSourceMode();
        if (mode == SourceMode.LIVE_STREAM) {
            return "Live: " + getStreamUrl();
        }
        if (mode == SourceMode.LOCAL_VIDEO) {
            String name = getSelectedVideoName();
            return "Video: " + (name.isEmpty() ? "Gallery Video" : name);
        }
        if (openRealScene) {
            return "Real Camera (Scene Open)";
        }
        return "Real Camera";
    }

    /**
     * Imports a video selected from the system gallery/document picker, caching a private copy
     * so background VoIP calls can always read it reliably without URI permission expiration.
     */
    public void importSelectedVideo(
            @NonNull Context context,
            @NonNull Uri uri,
            @Nullable Utilities.Callback2<Boolean, String> callback
    ) {
        final Context appCtx = context.getApplicationContext();
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.KITKAT) {
                appCtx.getContentResolver().takePersistableUriPermission(
                        uri,
                        Intent.FLAG_GRANT_READ_URI_PERMISSION
                );
            }
        } catch (Throwable ignored) {
        }

        final String displayName = resolveDisplayName(appCtx, uri);
        synchronized (this) {
            this.selectedVideoUri = uri.toString();
            this.selectedVideoName = displayName;
            if (prefs != null) {
                prefs.edit()
                        .putString(KEY_VIDEO_URI, this.selectedVideoUri)
                        .putString(KEY_VIDEO_NAME, this.selectedVideoName)
                        .apply();
            }
        }

        Utilities.globalQueue.postRunnable(() -> {
            File vcamDir = new File(ApplicationLoader.getFilesDirFixed(), "vcamera");
            if (!vcamDir.exists() && !vcamDir.mkdirs()) {
                AndroidUtilities.runOnUIThread(() -> {
                    notifyChanged();
                    if (callback != null) {
                        callback.run(hasValidLocalVideo(), displayName);
                    }
                });
                return;
            }
            String ext = extractExtension(displayName);
            File targetFile = new File(vcamDir, "selected_video_" + System.currentTimeMillis() + ext);
            File tmpFile = new File(vcamDir, "selected_video_tmp" + ext);
            boolean copied = false;
            try (InputStream in = appCtx.getContentResolver().openInputStream(uri)) {
                if (in != null) {
                    try (FileOutputStream out = new FileOutputStream(tmpFile)) {
                        byte[] buf = new byte[64 * 1024];
                        int read;
                        while ((read = in.read(buf)) != -1) {
                            out.write(buf, 0, read);
                        }
                        out.flush();
                    }
                    if (tmpFile.length() > 0 && tmpFile.renameTo(targetFile)) {
                        copied = true;
                    }
                }
            } catch (Throwable e) {
                FileLog.e(e);
                if (tmpFile.exists()) {
                    tmpFile.delete();
                }
            }

            final boolean finalCopied = copied;
            final String newPath = finalCopied ? targetFile.getAbsolutePath() : null;
            final String oldPath;
            synchronized (VirtualCameraConfig.this) {
                oldPath = selectedVideoPath;
                if (finalCopied && newPath != null) {
                    selectedVideoPath = newPath;
                    if (prefs != null) {
                        prefs.edit().putString(KEY_VIDEO_PATH, newPath).apply();
                    }
                }
            }
            if (finalCopied && !TextUtils.isEmpty(oldPath) && !oldPath.equals(newPath)) {
                try {
                    new File(oldPath).delete();
                } catch (Throwable ignored) {
                }
            }

            final boolean ok = finalCopied || hasValidLocalVideo();
            AndroidUtilities.runOnUIThread(() -> {
                notifyChanged();
                if (callback != null) {
                    callback.run(ok, displayName);
                }
            });
        });
    }

    private static String resolveDisplayName(Context context, Uri uri) {
        String name = null;
        if (ContentResolver.SCHEME_CONTENT.equals(uri.getScheme())) {
            try (Cursor cursor = context.getContentResolver().query(
                    uri, new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null)) {
                if (cursor != null && cursor.moveToFirst()) {
                    int idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                    if (idx >= 0) {
                        name = cursor.getString(idx);
                    }
                }
            } catch (Throwable ignored) {
            }
        }
        if (TextUtils.isEmpty(name)) {
            name = uri.getLastPathSegment();
        }
        if (TextUtils.isEmpty(name)) {
            return "gallery_video.mp4";
        }
        return name;
    }

    private static String extractExtension(String filename) {
        if (!TextUtils.isEmpty(filename)) {
            int dot = filename.lastIndexOf('.');
            if (dot >= 0 && dot < filename.length() - 1) {
                String ext = filename.substring(dot).toLowerCase(Locale.US);
                if (ext.length() <= 6 && ext.matches("\\.[a-z0-9]+")) {
                    return ext;
                }
            }
        }
        return ".mp4";
    }
}
