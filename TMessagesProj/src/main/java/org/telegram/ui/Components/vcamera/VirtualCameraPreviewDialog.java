package org.telegram.ui.Components.vcamera;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.TextureView;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.annotation.NonNull;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.R;
import org.telegram.messenger.vcamera.VirtualCameraConfig;
import org.telegram.messenger.vcamera.VirtualCameraMediaEngine;
import org.telegram.ui.Components.LayoutHelper;

/**
 * In-window overlay preview player for "View Video" and "View Live Stream".
 */
@SuppressLint("ViewConstructor")
public class VirtualCameraPreviewDialog extends FrameLayout {

    private final VirtualCameraMediaEngine mediaEngine;
    private final TextureView textureView;
    private final FrameLayout videoContainer;
    private final ProgressBar progressBar;
    private final TextView statusTextView;
    private final Runnable onDismissCallback;
    private boolean dismissed;

    public VirtualCameraPreviewDialog(
            @NonNull Context context,
            @NonNull String title,
            @NonNull Uri uri,
            boolean isLiveStream,
            @NonNull Runnable onDismissCallback
    ) {
        super(context);
        this.onDismissCallback = onDismissCallback;
        this.mediaEngine = new VirtualCameraMediaEngine(context);

        setBackgroundColor(0x99000000);
        setClickable(true);
        setFocusable(true);
        setOnClickListener(v -> dismiss());

        LinearLayout card = new LinearLayout(context);
        card.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable cardBg = new GradientDrawable();
        cardBg.setCornerRadius(AndroidUtilities.dp(14));
        cardBg.setColor(0xFF141820);
        card.setBackground(cardBg);
        card.setElevation(AndroidUtilities.dp(12));
        card.setClickable(true);
        card.setPadding(AndroidUtilities.dp(12), AndroidUtilities.dp(12), AndroidUtilities.dp(12), AndroidUtilities.dp(12));

        LinearLayout header = new LinearLayout(context);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);

        TextView titleView = new TextView(context);
        titleView.setText(title);
        titleView.setTextColor(Color.WHITE);
        titleView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 16);
        titleView.setTypeface(AndroidUtilities.bold());
        titleView.setSingleLine(true);
        titleView.setEllipsize(TextUtils.TruncateAt.END);
        header.addView(titleView, LayoutHelper.createLinear(0, LayoutHelper.WRAP_CONTENT, 1f));

        TextView closeBtn = new TextView(context);
        closeBtn.setText(context.getString(R.string.VCamClose));
        closeBtn.setTextColor(Color.WHITE);
        closeBtn.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13);
        closeBtn.setTypeface(AndroidUtilities.bold());
        closeBtn.setPadding(AndroidUtilities.dp(12), AndroidUtilities.dp(6), AndroidUtilities.dp(12), AndroidUtilities.dp(6));
        GradientDrawable closeBg = new GradientDrawable();
        closeBg.setCornerRadius(AndroidUtilities.dp(8));
        closeBg.setColor(0xFF3B5284);
        closeBtn.setBackground(closeBg);
        closeBtn.setOnClickListener(v -> dismiss());
        header.addView(closeBtn, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT));

        card.addView(header, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, 10));

        videoContainer = new FrameLayout(context);
        videoContainer.setBackgroundColor(Color.BLACK);

        textureView = new TextureView(context);
        videoContainer.addView(textureView, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT, Gravity.CENTER));

        progressBar = new ProgressBar(context);
        videoContainer.addView(progressBar, LayoutHelper.createFrame(38, 38, Gravity.CENTER));

        statusTextView = new TextView(context);
        statusTextView.setTextColor(0xFFFF8A80);
        statusTextView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12);
        statusTextView.setGravity(Gravity.CENTER);
        statusTextView.setVisibility(GONE);
        statusTextView.setPadding(AndroidUtilities.dp(12), AndroidUtilities.dp(8), AndroidUtilities.dp(12), AndroidUtilities.dp(8));
        videoContainer.addView(statusTextView, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, Gravity.CENTER));

        int maxVideoHeight = (int) (AndroidUtilities.displaySize.y * 0.56f);
        card.addView(videoContainer, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.max(AndroidUtilities.dp(240), maxVideoHeight)));

        int cardWidth = Math.min(AndroidUtilities.displaySize.x - AndroidUtilities.dp(36), AndroidUtilities.dp(380));
        addView(card, new LayoutParams(cardWidth, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER));

        mediaEngine.setDelegate(new VirtualCameraMediaEngine.Delegate() {
            @Override
            public void onVideoSizeChanged(int width, int height, int unappliedRotationDegrees) {
                updateTextureAspect(width, height, unappliedRotationDegrees);
            }

            @Override
            public void onRenderedFirstFrame() {
                progressBar.setVisibility(GONE);
                statusTextView.setVisibility(GONE);
            }

            @Override
            public void onPlayerError(String message) {
                progressBar.setVisibility(GONE);
                statusTextView.setText(message);
                statusTextView.setVisibility(VISIBLE);
            }
        });

        VirtualCameraConfig cfg = VirtualCameraConfig.getInstance();
        mediaEngine.attachTextureView(textureView);
        mediaEngine.start(uri, isLiveStream, cfg.isVolumeSwitchEnabled(), cfg.isHardDecodingEnabled());
    }

    private void updateTextureAspect(int width, int height, int rotation) {
        if (width <= 0 || height <= 0 || videoContainer.getWidth() <= 0 || videoContainer.getHeight() <= 0) {
            return;
        }
        int effW = (rotation == 90 || rotation == 270) ? height : width;
        int effH = (rotation == 90 || rotation == 270) ? width : height;
        int boxW = videoContainer.getWidth();
        int boxH = videoContainer.getHeight();
        float scale = Math.min((float) boxW / effW, (float) boxH / effH);
        int targetW = Math.max(1, Math.round(effW * scale));
        int targetH = Math.max(1, Math.round(effH * scale));
        ViewGroup.LayoutParams lp = textureView.getLayoutParams();
        if (lp.width != targetW || lp.height != targetH) {
            lp.width = targetW;
            lp.height = targetH;
            textureView.setLayoutParams(lp);
        }
    }

    @Override
    public boolean onInterceptTouchEvent(MotionEvent ev) {
        if (getParent() != null && ev.getActionMasked() == MotionEvent.ACTION_DOWN) {
            getParent().requestDisallowInterceptTouchEvent(true);
        }
        return super.onInterceptTouchEvent(ev);
    }

    public void dismiss() {
        if (dismissed) {
            return;
        }
        dismissed = true;
        mediaEngine.release();
        if (getParent() instanceof ViewGroup) {
            ((ViewGroup) getParent()).removeView(this);
        }
        onDismissCallback.run();
    }
}
