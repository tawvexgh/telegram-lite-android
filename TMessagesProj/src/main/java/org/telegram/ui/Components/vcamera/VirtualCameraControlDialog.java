package org.telegram.ui.Components.vcamera;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.content.res.ColorStateList;
import android.net.Uri;
import android.text.InputType;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.R;
import org.telegram.messenger.vcamera.VirtualCameraConfig;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.voip.VoIPWindowView;

/**
 * In-window modal VCAMPro Control Panel faithfully matching the reference controls:
 * URL field + Save HLS/HTTP/RTMP/RTSP, Select Video, View Video, View Live Stream,
 * and the 5 switches (Video Switch, Live Streaming Switch, Volume Switch,
 * Soft/Hard Decoding, Open The Real Scene), plus resolution & floating-icon toggles.
 */
@SuppressLint("ViewConstructor")
public class VirtualCameraControlDialog extends FrameLayout implements VirtualCameraConfig.ConfigListener {

    private static final int COLOR_BUTTON = 0xFF3B5284;
    private static final int COLOR_BUTTON_PRESSED = 0xFF2B3E68;
    private static final int COLOR_CARD_BG = 0xFFEEF1F7;
    private static final int COLOR_TEXT_PRIMARY = 0xFF263040;
    private static final int COLOR_TEXT_SECONDARY = 0xFF5D6A80;

    private final Activity activity;
    private final ViewGroup hostContainer;
    private final Runnable onDismissCallback;

    private final EditText urlEditText;
    private final TextView statusBadge;
    private final PillSwitch videoSwitchView;
    private final PillSwitch liveSwitchView;
    private final PillSwitch volumeSwitchView;
    private final PillSwitch decodingSwitchView;
    private final TextView decodingLabelView;
    private final PillSwitch realSceneSwitchView;
    private final TextView resolutionButton;

    private VirtualCameraPreviewDialog activePreview;
    private boolean dismissed;
    private boolean clearedVoipAltFocusableIm;

    public VirtualCameraControlDialog(
            @NonNull Activity activity,
            @NonNull ViewGroup hostContainer,
            @NonNull Runnable onDismissCallback
    ) {
        super(activity);
        this.activity = activity;
        this.hostContainer = hostContainer;
        this.onDismissCallback = onDismissCallback;

        temporarilyAllowImeOnVoipWindow(true);

        setBackgroundColor(0x66000000);
        setClickable(true);
        setFocusable(true);
        setFocusableInTouchMode(true);
        setOnClickListener(v -> dismiss());

        ScrollView scrollView = new ScrollView(activity);
        scrollView.setFillViewport(false);
        scrollView.setVerticalScrollBarEnabled(false);

        LinearLayout card = new LinearLayout(activity);
        card.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable cardBg = new GradientDrawable();
        cardBg.setCornerRadius(AndroidUtilities.dp(18));
        cardBg.setColor(COLOR_CARD_BG);
        card.setBackground(cardBg);
        card.setElevation(AndroidUtilities.dp(12));
        card.setClickable(true);
        card.setPadding(AndroidUtilities.dp(18), AndroidUtilities.dp(16), AndroidUtilities.dp(18), AndroidUtilities.dp(16));

        TextView urlLabel = new TextView(activity);
        urlLabel.setText(activity.getString(R.string.VCamStreamUrlLabel));
        urlLabel.setTextColor(COLOR_TEXT_SECONDARY);
        urlLabel.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13);
        urlLabel.setTypeface(AndroidUtilities.bold());
        card.addView(urlLabel, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, 4));

        urlEditText = new EditText(activity);
        urlEditText.setText(VirtualCameraConfig.getInstance().getStreamUrl());
        urlEditText.setHint(activity.getString(R.string.VCamStreamUrlHint));
        urlEditText.setTextColor(COLOR_TEXT_PRIMARY);
        urlEditText.setHintTextColor(0xFF93A0B4);
        urlEditText.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14);
        urlEditText.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        urlEditText.setImeOptions(EditorInfo.IME_ACTION_DONE);
        urlEditText.setMaxLines(4);
        urlEditText.setBackgroundTintList(ColorStateList.valueOf(0xFF8C98AB));
        card.addView(urlEditText, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, 6));

        statusBadge = new TextView(activity);
        statusBadge.setTextColor(COLOR_BUTTON);
        statusBadge.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12);
        statusBadge.setSingleLine(true);
        statusBadge.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        statusBadge.setPadding(0, AndroidUtilities.dp(2), 0, AndroidUtilities.dp(10));
        card.addView(statusBadge, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

        card.addView(buildActionButton(activity, R.string.VCamBtnSaveStream, v -> onSaveStreamUrl()),
                LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 44, 0, 0, 0, 10));

        card.addView(buildActionButton(activity, R.string.VCamBtnSelectVideo, v -> onSelectVideo()),
                LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 44, 0, 0, 0, 10));

        card.addView(buildActionButton(activity, R.string.VCamBtnViewVideo, v -> onViewVideo()),
                LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 44, 0, 0, 0, 10));

        card.addView(buildActionButton(activity, R.string.VCamBtnViewStream, v -> onViewLiveStream()),
                LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 44, 0, 0, 0, 16));

        SwitchRow videoRow = buildSwitchRow(activity, activity.getString(R.string.VCamSwitchVideo), this::onToggleVideoSwitch);
        videoSwitchView = videoRow.toggle;
        card.addView(videoRow.row, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, 6));

        SwitchRow liveRow = buildSwitchRow(activity, activity.getString(R.string.VCamSwitchLiveStream), this::onToggleLiveStreamSwitch);
        liveSwitchView = liveRow.toggle;
        card.addView(liveRow.row, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, 6));

        SwitchRow volRow = buildSwitchRow(activity, activity.getString(R.string.VCamSwitchVolume), this::onToggleVolumeSwitch);
        volumeSwitchView = volRow.toggle;
        card.addView(volRow.row, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, 6));

        SwitchRow decRow = buildSwitchRow(activity, activity.getString(R.string.VCamSwitchSoftDecoding), this::onToggleDecodingSwitch);
        decodingSwitchView = decRow.toggle;
        decodingLabelView = decRow.label;
        card.addView(decRow.row, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, 6));

        SwitchRow realRow = buildSwitchRow(activity, activity.getString(R.string.VCamSwitchRealScene), this::onToggleRealSceneSwitch);
        realSceneSwitchView = realRow.toggle;
        card.addView(realRow.row, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, 12));

        LinearLayout footerRow = new LinearLayout(activity);
        footerRow.setOrientation(LinearLayout.HORIZONTAL);
        footerRow.setGravity(Gravity.CENTER_VERTICAL);

        resolutionButton = buildUtilityChip(activity, "", v -> showResolutionPicker());
        footerRow.addView(resolutionButton, LayoutHelper.createLinear(0, LayoutHelper.WRAP_CONTENT, 1f, 0, 0, 8, 0));

        TextView hideIconBtn = buildUtilityChip(activity, activity.getString(R.string.VCamFloatingToggleHide), v -> {
            VirtualCameraConfig.getInstance().setFloatingButtonVisible(false);
            showToast(activity.getString(R.string.VCamFloatingToggleHide));
            dismiss();
        });
        footerRow.addView(hideIconBtn, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT));

        card.addView(footerRow, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

        int cardWidth = Math.min(AndroidUtilities.displaySize.x - AndroidUtilities.dp(32), AndroidUtilities.dp(360));
        scrollView.addView(card, new FrameLayout.LayoutParams(cardWidth, ViewGroup.LayoutParams.WRAP_CONTENT));

        FrameLayout.LayoutParams scrollLp = new FrameLayout.LayoutParams(cardWidth, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER);
        scrollLp.topMargin = AndroidUtilities.statusBarHeight + AndroidUtilities.dp(12);
        scrollLp.bottomMargin = AndroidUtilities.navigationBarHeight + AndroidUtilities.dp(12);
        addView(scrollView, scrollLp);

        syncUiFromConfig();
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        VirtualCameraConfig.getInstance().addListener(this);
        syncUiFromConfig();
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        VirtualCameraConfig.getInstance().removeListener(this);
        temporarilyAllowImeOnVoipWindow(false);
    }

    @Override
    public void onVirtualCameraConfigChanged() {
        syncUiFromConfig();
    }

    private void syncUiFromConfig() {
        VirtualCameraConfig cfg = VirtualCameraConfig.getInstance();
        statusBadge.setText(cfg.getStatusSummary());
        videoSwitchView.setChecked(cfg.isVideoSwitchEnabled(), false);
        liveSwitchView.setChecked(cfg.isLiveStreamingSwitchEnabled(), false);
        volumeSwitchView.setChecked(cfg.isVolumeSwitchEnabled(), false);
        boolean hard = cfg.isHardDecodingEnabled();
        decodingSwitchView.setChecked(hard, false);
        decodingLabelView.setText(activity.getString(hard ? R.string.VCamSwitchHardDecoding : R.string.VCamSwitchSoftDecoding));
        realSceneSwitchView.setChecked(cfg.isOpenRealSceneEnabled(), false);
        resolutionButton.setText(activity.getString(R.string.VCamResolutionLabel, cfg.getResolutionLabel()));
    }

    private void onSaveStreamUrl() {
        String raw = urlEditText.getText() != null ? urlEditText.getText().toString() : "";
        if (VirtualCameraConfig.getInstance().setStreamUrl(raw)) {
            AndroidUtilities.hideKeyboard(urlEditText);
            showToast(activity.getString(R.string.VCamToastStreamSaved));
        } else {
            showToast(activity.getString(R.string.VCamToastStreamInvalid));
        }
    }

    private void onSelectVideo() {
        AndroidUtilities.hideKeyboard(urlEditText);
        VirtualCameraFloatingController.launchVideoPicker(activity);
    }

    private void onViewVideo() {
        AndroidUtilities.hideKeyboard(urlEditText);
        VirtualCameraConfig cfg = VirtualCameraConfig.getInstance();
        Uri uri = cfg.getPlayableVideoUri();
        if (uri == null) {
            showToast(activity.getString(R.string.VCamToastNoVideoSelected));
            return;
        }
        String name = cfg.getSelectedVideoName();
        String title = TextUtils.isEmpty(name)
                ? activity.getString(R.string.VCamPreviewTitleVideo)
                : activity.getString(R.string.VCamPreviewTitleVideo) + " — " + name;
        openPreview(title, uri, false);
    }

    private void onViewLiveStream() {
        AndroidUtilities.hideKeyboard(urlEditText);
        String typed = urlEditText.getText() != null ? urlEditText.getText().toString().trim() : "";
        VirtualCameraConfig cfg = VirtualCameraConfig.getInstance();
        if (!TextUtils.isEmpty(typed) && !typed.equals(cfg.getStreamUrl())) {
            if (!cfg.setStreamUrl(typed)) {
                showToast(activity.getString(R.string.VCamToastStreamInvalid));
                return;
            }
        }
        if (!cfg.hasValidStreamUrl()) {
            showToast(activity.getString(R.string.VCamToastNoStreamUrl));
            return;
        }
        openPreview(activity.getString(R.string.VCamPreviewTitleStream), Uri.parse(cfg.getStreamUrl()), true);
    }

    private void openPreview(@NonNull String title, @NonNull Uri uri, boolean isLive) {
        if (activePreview != null) {
            activePreview.dismiss();
            activePreview = null;
        }
        activePreview = new VirtualCameraPreviewDialog(activity, title, uri, isLive, () -> activePreview = null);
        addView(activePreview, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    }

    private void onToggleVideoSwitch(boolean checked) {
        VirtualCameraConfig cfg = VirtualCameraConfig.getInstance();
        if (checked && !cfg.hasValidLocalVideo()) {
            videoSwitchView.setChecked(false, false);
            showToast(activity.getString(R.string.VCamToastNoVideoSelected));
            return;
        }
        cfg.setVideoSwitchEnabled(checked);
        showToast(activity.getString(checked ? R.string.VCamToastVideoOpen : R.string.VCamToastVideoClose));
    }

    private void onToggleLiveStreamSwitch(boolean checked) {
        VirtualCameraConfig cfg = VirtualCameraConfig.getInstance();
        if (checked) {
            String typed = urlEditText.getText() != null ? urlEditText.getText().toString().trim() : "";
            if (!TextUtils.isEmpty(typed) && !typed.equals(cfg.getStreamUrl())) {
                cfg.setStreamUrl(typed);
            }
            if (!cfg.hasValidStreamUrl()) {
                liveSwitchView.setChecked(false, false);
                showToast(activity.getString(R.string.VCamToastNoStreamUrl));
                return;
            }
        }
        cfg.setLiveStreamingSwitchEnabled(checked);
        showToast(activity.getString(checked ? R.string.VCamToastLiveOpen : R.string.VCamToastLiveClose));
    }

    private void onToggleVolumeSwitch(boolean checked) {
        VirtualCameraConfig.getInstance().setVolumeSwitchEnabled(checked);
        showToast(activity.getString(checked ? R.string.VCamToastVolumeOpen : R.string.VCamToastVolumeClose));
    }

    private void onToggleDecodingSwitch(boolean checked) {
        VirtualCameraConfig.getInstance().setHardDecodingEnabled(checked);
        showToast(activity.getString(checked ? R.string.VCamToastHardDecodingOpen : R.string.VCamToastSoftDecodingOpen));
    }

    private void onToggleRealSceneSwitch(boolean checked) {
        VirtualCameraConfig.getInstance().setOpenRealSceneEnabled(checked);
        showToast(activity.getString(checked ? R.string.VCamToastRealSceneOpen : R.string.VCamToastRealSceneClose));
    }

    private void showResolutionPicker() {
        final String[] labels = new String[]{
                "Auto (Source Size)",
                "720 x 1280 (Portrait HD)",
                "1280 x 720 (Landscape HD)",
                "768 x 1024 (3:4 OBS)",
                "1080 x 1920 (Full HD)"
        };
        final int[][] dims = new int[][]{
                {0, 0},
                {720, 1280},
                {1280, 720},
                {768, 1024},
                {1080, 1920}
        };
        AlertDialog.Builder builder = new AlertDialog.Builder(activity);
        builder.setTitle("Virtual Camera Resolution");
        builder.setItems(labels, (dialog, which) -> {
            if (which >= 0 && which < dims.length) {
                VirtualCameraConfig.getInstance().setTargetResolution(dims[which][0], dims[which][1]);
            }
        });
        AlertDialog dialog = builder.create();
        try {
            if (hostContainer instanceof VoIPWindowView && dialog.getWindow() != null) {
                dialog.getWindow().setType(WindowManager.LayoutParams.TYPE_APPLICATION_PANEL);
            }
        } catch (Throwable ignored) {
        }
        dialog.show();
    }

    private void showToast(@NonNull String message) {
        Toast.makeText(activity, message, Toast.LENGTH_SHORT).show();
    }

    private static TextView buildActionButton(Context ctx, int textRes, OnClickListener listener) {
        TextView btn = new TextView(ctx);
        btn.setText(ctx.getString(textRes));
        btn.setTextColor(Color.WHITE);
        btn.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14);
        btn.setTypeface(AndroidUtilities.bold());
        btn.setGravity(Gravity.CENTER);
        btn.setSingleLine(true);

        GradientDrawable normal = new GradientDrawable();
        normal.setCornerRadius(AndroidUtilities.dp(8));
        normal.setColor(COLOR_BUTTON);
        RippleDrawable ripple = new RippleDrawable(ColorStateList.valueOf(COLOR_BUTTON_PRESSED), normal, null);
        btn.setBackground(ripple);
        btn.setOnClickListener(listener);
        return btn;
    }

    private static TextView buildUtilityChip(Context ctx, String text, OnClickListener listener) {
        TextView chip = new TextView(ctx);
        chip.setText(text);
        chip.setTextColor(COLOR_TEXT_SECONDARY);
        chip.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12);
        chip.setGravity(Gravity.CENTER);
        chip.setSingleLine(true);
        chip.setEllipsize(TextUtils.TruncateAt.END);
        chip.setPadding(AndroidUtilities.dp(10), AndroidUtilities.dp(6), AndroidUtilities.dp(10), AndroidUtilities.dp(6));
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(AndroidUtilities.dp(8));
        bg.setColor(0xFFE0E6F0);
        chip.setBackground(bg);
        chip.setOnClickListener(listener);
        return chip;
    }

    private static SwitchRow buildSwitchRow(Context ctx, String title, PillSwitch.OnCheckedChangeListener listener) {
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, AndroidUtilities.dp(6), 0, AndroidUtilities.dp(6));

        TextView label = new TextView(ctx);
        label.setText(title);
        label.setTextColor(COLOR_TEXT_PRIMARY);
        label.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15);
        row.addView(label, LayoutHelper.createLinear(0, LayoutHelper.WRAP_CONTENT, 1f, 0, 0, 12, 0));

        PillSwitch toggle = new PillSwitch(ctx);
        toggle.setOnCheckedChangeListener(listener);
        row.addView(toggle, new LinearLayout.LayoutParams(AndroidUtilities.dp(48), AndroidUtilities.dp(28)));

        row.setOnClickListener(v -> toggle.toggle());
        return new SwitchRow(row, label, toggle);
    }

    private static final class SwitchRow {
        final LinearLayout row;
        final TextView label;
        final PillSwitch toggle;

        SwitchRow(LinearLayout row, TextView label, PillSwitch toggle) {
            this.row = row;
            this.label = label;
            this.toggle = toggle;
        }
    }

    /**
     * Compact custom pill toggle matching VCAMPro's blue ON / outlined gray-dot OFF switch.
     */
    private static final class PillSwitch extends View {

        interface OnCheckedChangeListener {
            void onCheckedChanged(boolean checked);
        }

        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF trackRect = new RectF();
        private boolean checked;
        private OnCheckedChangeListener listener;

        PillSwitch(Context context) {
            super(context);
            setClickable(true);
            setOnClickListener(v -> toggle());
        }

        void setOnCheckedChangeListener(OnCheckedChangeListener listener) {
            this.listener = listener;
        }

        void setChecked(boolean value, boolean notify) {
            if (this.checked != value) {
                this.checked = value;
                invalidate();
            }
            if (notify && listener != null) {
                listener.onCheckedChanged(this.checked);
            }
        }

        void toggle() {
            setChecked(!checked, true);
        }

        @Override
        protected void onDraw(@NonNull Canvas canvas) {
            float w = getWidth();
            float h = getHeight();
            float stroke = AndroidUtilities.dpf2(1.8f);
            float pad = stroke * 0.5f;
            trackRect.set(pad, pad, w - pad, h - pad);
            float r = h * 0.5f;

            if (checked) {
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(COLOR_BUTTON);
                canvas.drawRoundRect(trackRect, r, r, paint);

                float thumbR = (h - AndroidUtilities.dp(6)) * 0.5f;
                float cx = w - AndroidUtilities.dp(3) - thumbR;
                float cy = h * 0.5f;
                paint.setColor(Color.WHITE);
                canvas.drawCircle(cx, cy, thumbR, paint);
            } else {
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(0xFFF6F7FA);
                canvas.drawRoundRect(trackRect, r, r, paint);

                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(stroke);
                paint.setColor(0xFF7B8393);
                canvas.drawRoundRect(trackRect, r, r, paint);

                paint.setStyle(Paint.Style.FILL);
                paint.setColor(0xFF6B7383);
                float thumbR = AndroidUtilities.dpf2(6.5f);
                float cx = AndroidUtilities.dp(7) + thumbR;
                float cy = h * 0.5f;
                canvas.drawCircle(cx, cy, thumbR, paint);
            }
        }
    }

    private void temporarilyAllowImeOnVoipWindow(boolean allow) {
        if (!(hostContainer instanceof VoIPWindowView) || !hostContainer.isAttachedToWindow()) {
            return;
        }
        try {
            ViewGroup.LayoutParams rawLp = hostContainer.getLayoutParams();
            if (!(rawLp instanceof WindowManager.LayoutParams)) {
                return;
            }
            WindowManager.LayoutParams lp = (WindowManager.LayoutParams) rawLp;
            WindowManager wm = (WindowManager) activity.getSystemService(Context.WINDOW_SERVICE);
            if (wm == null) {
                return;
            }
            if (allow) {
                if ((lp.flags & WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM) != 0) {
                    lp.flags &= ~WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM;
                    clearedVoipAltFocusableIm = true;
                    wm.updateViewLayout(hostContainer, lp);
                }
            } else if (clearedVoipAltFocusableIm) {
                lp.flags |= WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM;
                clearedVoipAltFocusableIm = false;
                wm.updateViewLayout(hostContainer, lp);
            }
        } catch (Throwable ignored) {
        }
    }

    @Override
    public boolean onInterceptTouchEvent(MotionEvent ev) {
        if (getParent() != null && ev.getActionMasked() == MotionEvent.ACTION_DOWN) {
            getParent().requestDisallowInterceptTouchEvent(true);
        }
        return super.onInterceptTouchEvent(ev);
    }

    public boolean onBackPressed() {
        if (activePreview != null) {
            activePreview.dismiss();
            return true;
        }
        dismiss();
        return true;
    }

    public void dismiss() {
        if (dismissed) {
            return;
        }
        dismissed = true;
        AndroidUtilities.hideKeyboard(urlEditText);
        if (activePreview != null) {
            activePreview.dismiss();
            activePreview = null;
        }
        temporarilyAllowImeOnVoipWindow(false);
        if (getParent() instanceof ViewGroup) {
            ((ViewGroup) getParent()).removeView(this);
        }
        onDismissCallback.run();
    }
}
