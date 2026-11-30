package org.telegram.messenger.vcamera;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;
import org.telegram.messenger.vcamera.VirtualCameraConfig.SourceMode;
import org.telegram.messenger.vcamera.VirtualCameraConfig.StreamKind;

/**
 * Pure JVM unit tests for {@link VirtualCameraConfig} source resolution and stream URL validation.
 */
public class VirtualCameraConfigTest {

    @Test
    public void resolveEffectiveSourceMode_openRealSceneAlwaysWins() {
        assertEquals(
                SourceMode.REAL_CAMERA,
                VirtualCameraConfig.resolveEffectiveSourceMode(true, true, true, true, true)
        );
        assertEquals(
                SourceMode.REAL_CAMERA,
                VirtualCameraConfig.resolveEffectiveSourceMode(true, false, true, false, true)
        );
    }

    @Test
    public void resolveEffectiveSourceMode_liveStreamTakesPrecedenceWhenValid() {
        assertEquals(
                SourceMode.LIVE_STREAM,
                VirtualCameraConfig.resolveEffectiveSourceMode(false, true, true, true, true)
        );
        assertEquals(
                SourceMode.LIVE_STREAM,
                VirtualCameraConfig.resolveEffectiveSourceMode(false, true, false, true, false)
        );
    }

    @Test
    public void resolveEffectiveSourceMode_fallsBackWhenInvalidMedia() {
        assertEquals(
                SourceMode.LOCAL_VIDEO,
                VirtualCameraConfig.resolveEffectiveSourceMode(false, true, true, false, true)
        );
        assertEquals(
                SourceMode.REAL_CAMERA,
                VirtualCameraConfig.resolveEffectiveSourceMode(false, true, false, false, true)
        );
        assertEquals(
                SourceMode.REAL_CAMERA,
                VirtualCameraConfig.resolveEffectiveSourceMode(false, false, true, false, false)
        );
        assertEquals(
                SourceMode.REAL_CAMERA,
                VirtualCameraConfig.resolveEffectiveSourceMode(false, false, false, true, true)
        );
    }

    @Test
    public void resolveEffectiveSourceMode_localVideoWhenEnabledAndAvailable() {
        assertEquals(
                SourceMode.LOCAL_VIDEO,
                VirtualCameraConfig.resolveEffectiveSourceMode(false, false, true, false, true)
        );
    }

    @Test
    public void normalizeStreamUrl_handlesNullAndWhitespace() {
        assertEquals("", VirtualCameraConfig.normalizeStreamUrl(null));
        assertEquals("", VirtualCameraConfig.normalizeStreamUrl("   \t\n "));
        assertEquals(
                "rtmp://192.168.1.10/live/stream",
                VirtualCameraConfig.normalizeStreamUrl("  rtmp://192.168.1.10/live/stream  ")
        );
    }

    @Test
    public void classifyStreamKind_detectsSupportedSchemesAndFormats() {
        assertEquals(StreamKind.NONE, VirtualCameraConfig.classifyStreamKind(null));
        assertEquals(StreamKind.NONE, VirtualCameraConfig.classifyStreamKind(""));
        assertEquals(StreamKind.NONE, VirtualCameraConfig.classifyStreamKind("ftp://example.com/live"));
        assertEquals(StreamKind.RTSP, VirtualCameraConfig.classifyStreamKind("rtsp://192.168.1.20:554/stream"));
        assertEquals(StreamKind.RTSP, VirtualCameraConfig.classifyStreamKind("RTSPS://cam.example.com/1"));
        assertEquals(StreamKind.RTMP, VirtualCameraConfig.classifyStreamKind("rtmp://127.0.0.1/live/key"));
        assertEquals(StreamKind.RTMP, VirtualCameraConfig.classifyStreamKind("rtmps://live.example.com/app/key"));
        assertEquals(
                StreamKind.HLS,
                VirtualCameraConfig.classifyStreamKind("https://cdn.example.com/live/master.m3u8?token=xyz")
        );
        assertEquals(
                StreamKind.DASH,
                VirtualCameraConfig.classifyStreamKind("https://cdn.example.com/live/manifest.mpd?id=1")
        );
        assertEquals(
                StreamKind.HTTP_PROGRESSIVE,
                VirtualCameraConfig.classifyStreamKind("http://192.168.1.50/cam/feed.mp4")
        );
    }

    @Test
    public void isValidStreamUrl_validatesHostAndScheme() {
        assertTrue(VirtualCameraConfig.isValidStreamUrl("rtsp://192.168.1.10:8554/live"));
        assertTrue(VirtualCameraConfig.isValidStreamUrl("  rtmp://10.0.0.2/live/obs  "));
        assertTrue(VirtualCameraConfig.isValidStreamUrl("https://example.com/stream/index.m3u8"));
        assertTrue(VirtualCameraConfig.isValidStreamUrl("http://192.168.0.100:8080/video"));

        assertFalse(VirtualCameraConfig.isValidStreamUrl(null));
        assertFalse(VirtualCameraConfig.isValidStreamUrl(""));
        assertFalse(VirtualCameraConfig.isValidStreamUrl("   "));
        assertFalse(VirtualCameraConfig.isValidStreamUrl("file:///sdcard/video.mp4"));
        assertFalse(VirtualCameraConfig.isValidStreamUrl("rtmp://"));
        assertFalse(VirtualCameraConfig.isValidStreamUrl("https://"));
        assertFalse(VirtualCameraConfig.isValidStreamUrl("http:///missing-host"));
        assertFalse(VirtualCameraConfig.isValidStreamUrl("rtsp://192.168.1.10/my stream"));
    }
}
