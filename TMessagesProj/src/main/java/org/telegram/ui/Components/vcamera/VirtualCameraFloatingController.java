package org.telegram.ui.Components.vcamera;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.view.ViewGroup;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.R;
import org.telegram.messenger.vcamera.VirtualCameraConfig;
import org.telegram.ui.LaunchActivity;

import java.lang.ref.WeakReference;

/**
 * Coordinates the draggable VCAMPro floating icon, modal Control Panel, and
 * gallery video picker lifecycle across {@link LaunchActivity}, {@code VoIPFragment},
 * and {@code GroupCallActivity}.
 */
public final class VirtualCameraFloatingController {

    public static final int REQUEST_CODE_PICK_VIDEO = 9481;

    private static WeakReference<LaunchActivity> launchActivityRef = new WeakReference<>(null);
    private static WeakReference<ViewGroup> launchContainerRef = new WeakReference<>(null);
    private static WeakReference<VirtualCameraFloatingView> launchFabRef = new WeakReference<>(null);

    private static WeakReference<ViewGroup> voipContainerRef = new WeakReference<>(null);
    private static WeakReference<VirtualCameraFloatingView> voipFabRef = new WeakReference<>(null);

    private static WeakReference<ViewGroup> groupCallContainerRef = new WeakReference<>(null);
    private static WeakReference<VirtualCameraFloatingView> groupCallFabRef = new WeakReference<>(null);

    private static WeakReference<VirtualCameraControlDialog> activeDialogRef = new WeakReference<>(null);

    private static boolean resultObserverRegistered;
    private static final NotificationCenter.NotificationCenterDelegate resultObserver = (id, account, args) -> {
        if (id == NotificationCenter.onActivityResultReceived && args != null && args.length >= 3) {
            int reqCode = (Integer) args[0];
            int resCode = (Integer) args[1];
            Intent data = (Intent) args[2];
            onActivityResult(reqCode, resCode, data);
        }
    };

    private VirtualCameraFloatingController() {
    }

    public static void attachLaunchActivity(@NonNull LaunchActivity activity) {
        ensureObserverRegistered();
        ViewGroup container = activity.getMainContainerFrameLayout();
        launchActivityRef = new WeakReference<>(activity);
        launchContainerRef = new WeakReference<>(container);
        if (container == null) {
            return;
        }
        VirtualCameraFloatingView old = launchFabRef.get();
        if (old != null && old.getParent() == container) {
            old.updateVisualState();
            old.bringToFront();
            return;
        }
        removeFromParent(old);
        VirtualCameraFloatingView fab = new VirtualCameraFloatingView(activity, () -> showControlPanel(activity, container));
        container.addView(fab, VirtualCameraFloatingView.createDefaultLayoutParams());
        launchFabRef = new WeakReference<>(fab);
    }

    public static void attachVoipContainer(@NonNull Activity activity, @NonNull ViewGroup voipWindowView) {
        ensureObserverRegistered();
        voipContainerRef = new WeakReference<>(voipWindowView);
        VirtualCameraFloatingView old = voipFabRef.get();
        removeFromParent(old);
        VirtualCameraFloatingView fab = new VirtualCameraFloatingView(activity, () -> showControlPanel(activity, voipWindowView));
        voipWindowView.addView(fab, VirtualCameraFloatingView.createDefaultLayoutParams());
        voipFabRef = new WeakReference<>(fab);
    }

    public static void detachVoipContainer() {
        VirtualCameraControlDialog dialog = activeDialogRef.get();
        if (dialog != null && dialog.getParent() == voipContainerRef.get()) {
            dialog.dismiss();
        }
        removeFromParent(voipFabRef.get());
        voipFabRef = new WeakReference<>(null);
        voipContainerRef = new WeakReference<>(null);
    }

    public static void attachGroupCallContainer(@NonNull Activity activity, @NonNull ViewGroup container) {
        ensureObserverRegistered();
        groupCallContainerRef = new WeakReference<>(container);
        VirtualCameraFloatingView old = groupCallFabRef.get();
        removeFromParent(old);
        VirtualCameraFloatingView fab = new VirtualCameraFloatingView(activity, () -> showControlPanel(activity, container));
        container.addView(fab, VirtualCameraFloatingView.createDefaultLayoutParams());
        groupCallFabRef = new WeakReference<>(fab);
    }

    public static void detachGroupCallContainer() {
        VirtualCameraControlDialog dialog = activeDialogRef.get();
        if (dialog != null && dialog.getParent() == groupCallContainerRef.get()) {
            dialog.dismiss();
        }
        removeFromParent(groupCallFabRef.get());
        groupCallFabRef = new WeakReference<>(null);
        groupCallContainerRef = new WeakReference<>(null);
    }

    public static void showControlPanel(@Nullable Activity activity) {
        Activity resolvedActivity = activity != null ? activity : launchActivityRef.get();
        if (resolvedActivity == null) {
            return;
        }
        ViewGroup host = resolvePreferredHost();
        if (host != null) {
            showControlPanel(resolvedActivity, host);
        }
    }

    public static void showControlPanel(@NonNull Activity activity, @NonNull ViewGroup host) {
        VirtualCameraControlDialog existing = activeDialogRef.get();
        if (existing != null) {
            existing.dismiss();
            activeDialogRef = new WeakReference<>(null);
        }
        VirtualCameraControlDialog dialog = new VirtualCameraControlDialog(activity, host, () -> {
            activeDialogRef = new WeakReference<>(null);
        });
        host.addView(dialog, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        dialog.bringToFront();
        activeDialogRef = new WeakReference<>(dialog);
    }

    public static boolean onBackPressed() {
        VirtualCameraControlDialog dialog = activeDialogRef.get();
        if (dialog != null && dialog.getParent() != null) {
            return dialog.onBackPressed();
        }
        return false;
    }

    public static void launchVideoPicker(@NonNull Activity activity) {
        try {
            Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            intent.addCategory(Intent.CATEGORY_OPENABLE);
            intent.setType("video/*");
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
            activity.startActivityForResult(intent, REQUEST_CODE_PICK_VIDEO);
        } catch (Throwable e) {
            try {
                Intent fallback = new Intent(Intent.ACTION_GET_CONTENT);
                fallback.setType("video/*");
                fallback.addCategory(Intent.CATEGORY_OPENABLE);
                activity.startActivityForResult(fallback, REQUEST_CODE_PICK_VIDEO);
            } catch (Throwable ignored) {
                Toast.makeText(activity, activity.getString(R.string.VCamToastVideoSelectFailed), Toast.LENGTH_SHORT).show();
            }
        }
    }

    public static void onDestroy() {
        VirtualCameraControlDialog dialog = activeDialogRef.get();
        if (dialog != null) {
            dialog.dismiss();
            activeDialogRef = new WeakReference<>(null);
        }
        removeFromParent(launchFabRef.get());
        removeFromParent(voipFabRef.get());
        removeFromParent(groupCallFabRef.get());
        launchFabRef = new WeakReference<>(null);
        launchContainerRef = new WeakReference<>(null);
        launchActivityRef = new WeakReference<>(null);
        if (resultObserverRegistered) {
            NotificationCenter.getGlobalInstance().removeObserver(resultObserver, NotificationCenter.onActivityResultReceived);
            resultObserverRegistered = false;
        }
    }

    private static void onActivityResult(int requestCode, int resultCode, @Nullable Intent data) {
        if (requestCode != REQUEST_CODE_PICK_VIDEO || resultCode != Activity.RESULT_OK || data == null) {
            return;
        }
        Uri uri = data.getData();
        Activity activity = launchActivityRef.get();
        if (uri == null || activity == null) {
            return;
        }
        VirtualCameraConfig.getInstance().importSelectedVideo(activity, uri, (ok, displayName) -> {
            AndroidUtilities.runOnUIThread(() -> {
                if (ok) {
                    Toast.makeText(
                            activity,
                            activity.getString(R.string.VCamToastVideoSelected, displayName),
                            Toast.LENGTH_SHORT
                    ).show();
                } else {
                    Toast.makeText(
                            activity,
                            activity.getString(R.string.VCamToastVideoSelectFailed),
                            Toast.LENGTH_SHORT
                    ).show();
                }
            });
        });
    }

    private static void ensureObserverRegistered() {
        if (!resultObserverRegistered) {
            NotificationCenter.getGlobalInstance().addObserver(resultObserver, NotificationCenter.onActivityResultReceived);
            resultObserverRegistered = true;
        }
    }

    @Nullable
    private static ViewGroup resolvePreferredHost() {
        ViewGroup voip = voipContainerRef.get();
        if (voip != null && voip.isAttachedToWindow()) {
            return voip;
        }
        ViewGroup group = groupCallContainerRef.get();
        if (group != null && group.isAttachedToWindow()) {
            return group;
        }
        ViewGroup launch = launchContainerRef.get();
        if (launch != null && launch.isAttachedToWindow()) {
            return launch;
        }
        return null;
    }

    private static void removeFromParent(@Nullable VirtualCameraFloatingView view) {
        if (view != null && view.getParent() instanceof ViewGroup) {
            ((ViewGroup) view.getParent()).removeView(view);
        }
    }
}
