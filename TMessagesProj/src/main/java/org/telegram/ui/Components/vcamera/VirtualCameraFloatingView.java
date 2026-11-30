package org.telegram.ui.Components.vcamera;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.drawable.GradientDrawable;
import android.view.MotionEvent;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;

import androidx.annotation.NonNull;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.R;
import org.telegram.messenger.vcamera.VirtualCameraConfig;

/**
 * Draggable edge-snapping floating camera button (VCAMPro style) that opens the
 * Virtual Camera Control Panel from chats, camera views, and active VoIP/Group calls.
 */
@SuppressLint("ViewConstructor")
public class VirtualCameraFloatingView extends FrameLayout implements VirtualCameraConfig.ConfigListener {

    private static final int BUTTON_SIZE_DP = 46;
    private static final int EDGE_MARGIN_DP = 10;

    private final Runnable onClickAction;
    private final ImageView iconView;
    private final Paint dotPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint dotBorderPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final int touchSlop;

    private float downRawX;
    private float downRawY;
    private float startTranslationX;
    private float startTranslationY;
    private boolean dragging;
    private boolean positionInitialized;

    public VirtualCameraFloatingView(@NonNull Context context, @NonNull Runnable onClickAction) {
        super(context);
        this.onClickAction = onClickAction;
        this.touchSlop = ViewConfiguration.get(context).getScaledTouchSlop();

        GradientDrawable bg = new GradientDrawable();
        bg.setShape(GradientDrawable.RECTANGLE);
        bg.setCornerRadius(AndroidUtilities.dp(11));
        bg.setColor(0xDDF4F6FB);
        bg.setStroke(AndroidUtilities.dp(1), 0x443B5284);
        setBackground(bg);
        setElevation(AndroidUtilities.dp(6));
        setClickable(true);
        setFocusable(true);
        setWillNotDraw(false);
        setContentDescription(context.getString(R.string.VCamTitle));

        iconView = new ImageView(context);
        iconView.setImageResource(R.drawable.ic_vcam_drone);
        iconView.setScaleType(ImageView.ScaleType.FIT_CENTER);
        int pad = AndroidUtilities.dp(9);
        iconView.setPadding(pad, pad, pad, pad);
        addView(iconView, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        dotBorderPaint.setColor(Color.WHITE);
        dotBorderPaint.setStyle(Paint.Style.FILL);
        dotPaint.setStyle(Paint.Style.FILL);

        setAlpha(0.86f);
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        VirtualCameraConfig.getInstance().addListener(this);
        updateVisualState();
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        VirtualCameraConfig.getInstance().removeListener(this);
    }

    @Override
    public void onVirtualCameraConfigChanged() {
        updateVisualState();
    }

    public void updateVisualState() {
        VirtualCameraConfig config = VirtualCameraConfig.getInstance();
        setVisibility(config.isFloatingButtonVisible() ? VISIBLE : GONE);
        invalidate();
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        if (!positionInitialized && getParent() instanceof ViewGroup) {
            post(this::applySavedPosition);
        }
    }

    public void applySavedPosition() {
        ViewParent p = getParent();
        if (!(p instanceof ViewGroup)) {
            return;
        }
        ViewGroup parent = (ViewGroup) p;
        int parentW = parent.getWidth();
        int parentH = parent.getHeight();
        int btnSize = getWidth() > 0 ? getWidth() : AndroidUtilities.dp(BUTTON_SIZE_DP);
        if (parentW <= btnSize || parentH <= btnSize) {
            return;
        }
        VirtualCameraConfig cfg = VirtualCameraConfig.getInstance();
        int margin = AndroidUtilities.dp(EDGE_MARGIN_DP);
        int topPad = AndroidUtilities.statusBarHeight + AndroidUtilities.dp(12);
        int bottomPad = AndroidUtilities.navigationBarHeight + AndroidUtilities.dp(16);

        float minX = margin;
        float maxX = Math.max(minX, parentW - btnSize - margin);
        float minY = topPad;
        float maxY = Math.max(minY, parentH - btnSize - bottomPad);

        float x = cfg.getFabXFraction() >= 0.5f ? maxX : minX;
        float y = minY + (maxY - minY) * cfg.getFabYFraction();
        setTranslationX(x);
        setTranslationY(Math.max(minY, Math.min(maxY, y)));
        positionInitialized = true;
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        ViewParent parent = getParent();
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                if (parent != null) {
                    parent.requestDisallowInterceptTouchEvent(true);
                }
                animate().cancel();
                setAlpha(1.0f);
                downRawX = event.getRawX();
                downRawY = event.getRawY();
                startTranslationX = getTranslationX();
                startTranslationY = getTranslationY();
                dragging = false;
                return true;

            case MotionEvent.ACTION_MOVE:
                float dx = event.getRawX() - downRawX;
                float dy = event.getRawY() - downRawY;
                if (!dragging && (Math.abs(dx) > touchSlop || Math.abs(dy) > touchSlop)) {
                    dragging = true;
                }
                if (dragging && parent instanceof ViewGroup) {
                    ViewGroup vg = (ViewGroup) parent;
                    float maxX = Math.max(0, vg.getWidth() - getWidth());
                    float maxY = Math.max(0, vg.getHeight() - getHeight());
                    setTranslationX(Math.max(0, Math.min(maxX, startTranslationX + dx)));
                    setTranslationY(Math.max(0, Math.min(maxY, startTranslationY + dy)));
                }
                return true;

            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                if (parent != null) {
                    parent.requestDisallowInterceptTouchEvent(false);
                }
                if (!dragging && event.getActionMasked() == MotionEvent.ACTION_UP) {
                    setAlpha(0.86f);
                    onClickAction.run();
                    return true;
                }
                snapToNearestEdge();
                return true;
        }
        return super.onTouchEvent(event);
    }

    private void snapToNearestEdge() {
        ViewParent p = getParent();
        if (!(p instanceof ViewGroup)) {
            setAlpha(0.86f);
            return;
        }
        ViewGroup parent = (ViewGroup) p;
        int parentW = parent.getWidth();
        int parentH = parent.getHeight();
        int btnSize = getWidth() > 0 ? getWidth() : AndroidUtilities.dp(BUTTON_SIZE_DP);
        int margin = AndroidUtilities.dp(EDGE_MARGIN_DP);
        int topPad = AndroidUtilities.statusBarHeight + AndroidUtilities.dp(12);
        int bottomPad = AndroidUtilities.navigationBarHeight + AndroidUtilities.dp(16);

        float minX = margin;
        float maxX = Math.max(minX, parentW - btnSize - margin);
        float minY = topPad;
        float maxY = Math.max(minY, parentH - btnSize - bottomPad);

        float centerX = getTranslationX() + btnSize * 0.5f;
        boolean snapRight = centerX >= parentW * 0.5f;
        float targetX = snapRight ? maxX : minX;
        float targetY = Math.max(minY, Math.min(maxY, getTranslationY()));

        float yFraction = maxY > minY ? (targetY - minY) / (maxY - minY) : 0.36f;
        VirtualCameraConfig.getInstance().setFabPosition(snapRight ? 1.0f : 0.0f, yFraction);

        animate()
                .translationX(targetX)
                .translationY(targetY)
                .alpha(0.86f)
                .setDuration(200)
                .setInterpolator(new DecelerateInterpolator())
                .start();
    }

    @Override
    protected void dispatchDraw(@NonNull Canvas canvas) {
        super.dispatchDraw(canvas);
        boolean active = VirtualCameraConfig.getInstance().shouldUseVirtualCamera();
        dotPaint.setColor(active ? 0xFF2ECC71 : 0xFF9AA5B8);
        float cx = getWidth() - AndroidUtilities.dp(8);
        float cy = AndroidUtilities.dp(8);
        canvas.drawCircle(cx, cy, AndroidUtilities.dp(4.5f), dotBorderPaint);
        canvas.drawCircle(cx, cy, AndroidUtilities.dp(3.2f), dotPaint);
    }

    public static LayoutParams createDefaultLayoutParams() {
        int size = AndroidUtilities.dp(BUTTON_SIZE_DP);
        return new LayoutParams(size, size);
    }
}
