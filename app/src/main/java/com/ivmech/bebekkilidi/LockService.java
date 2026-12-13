package com.ivmech.bebekkilidi;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.Icon;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

public class LockService extends Service {

    public static final String ACTION_SHOW_BUBBLE = "com.ivmech.bebekkilidi.SHOW_BUBBLE";
    public static final String ACTION_LOCK = "com.ivmech.bebekkilidi.LOCK";
    public static final String ACTION_STOP = "com.ivmech.bebekkilidi.STOP";

    public static volatile boolean isRunning = false;

    private static final String CHANNEL_ID = "bebek_kilidi";
    private static final int NOTIF_ID = 42;
    public static final String PREFS = "ayarlar";
    public static final String KEY_HOLD_SEC = "hold_sec";
    public static final int DEFAULT_HOLD_SEC = 5;
    public static final int MIN_HOLD_SEC = 1;
    public static final int MAX_HOLD_SEC = 10;

    private long holdMs = DEFAULT_HOLD_SEC * 1000L;

    private WindowManager wm;
    private final Handler handler = new Handler(Looper.getMainLooper());

    private TextView bubble;
    private WindowManager.LayoutParams bubbleParams;
    private LockView lockView;

    @Override
    public void onCreate() {
        super.onCreate();
        wm = (WindowManager) getSystemService(Context.WINDOW_SERVICE);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        String action = intent != null ? intent.getAction() : ACTION_SHOW_BUBBLE;

        if (ACTION_STOP.equals(action)) {
            removeLock();
            removeBubble();
            stopForeground(STOP_FOREGROUND_REMOVE);
            stopSelf();
            return START_NOT_STICKY;
        }

        if (!goForeground() || !Settings.canDrawOverlays(this)) {
            stopSelf();
            return START_NOT_STICKY;
        }
        isRunning = true;

        if (ACTION_LOCK.equals(action)) {
            lock();
        } else if (lockView == null) {
            showBubble();
        }
        return START_STICKY;
    }

    @Override
    public void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        removeLock();
        removeBubble();
        isRunning = false;
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    // ---------------------------------------------------------------- foreground

    private boolean goForeground() {
        NotificationManager nm = getSystemService(NotificationManager.class);
        if (nm.getNotificationChannel(CHANNEL_ID) == null) {
            NotificationChannel ch = new NotificationChannel(
                    CHANNEL_ID, "Bebek Kilidi", NotificationManager.IMPORTANCE_LOW);
            ch.setShowBadge(false);
            nm.createNotificationChannel(ch);
        }

        PendingIntent open = PendingIntent.getActivity(this, 0,
                new Intent(this, MainActivity.class), PendingIntent.FLAG_IMMUTABLE);
        PendingIntent lockPi = PendingIntent.getService(this, 1,
                new Intent(this, LockService.class).setAction(ACTION_LOCK), PendingIntent.FLAG_IMMUTABLE);
        PendingIntent stopPi = PendingIntent.getService(this, 2,
                new Intent(this, LockService.class).setAction(ACTION_STOP), PendingIntent.FLAG_IMMUTABLE);

        Notification n = new Notification.Builder(this, CHANNEL_ID)
                .setSmallIcon(android.R.drawable.ic_lock_idle_lock)
                .setContentTitle("Bebek Kilidi hazır")
                .setContentText("Balona dokununca ekran dokunmaya kapanır")
                .setContentIntent(open)
                .setOngoing(true)
                .addAction(new Notification.Action.Builder(
                        Icon.createWithResource(this, android.R.drawable.ic_lock_idle_lock), "Kilitle", lockPi).build())
                .addAction(new Notification.Action.Builder(
                        Icon.createWithResource(this, android.R.drawable.ic_menu_close_clear_cancel), "Kapat", stopPi).build())
                .build();

        try {
            if (Build.VERSION.SDK_INT >= 34) {
                startForeground(NOTIF_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
            } else {
                startForeground(NOTIF_ID, n);
            }
            return true;
        } catch (RuntimeException e) {
            // e.g. ForegroundServiceStartNotAllowedException when started from background
            return false;
        }
    }

    // ---------------------------------------------------------------- bubble

    private void showBubble() {
        if (bubble != null) return;
        int size = dp(56);

        bubble = new TextView(this);
        bubble.setText("🔒");
        bubble.setTextSize(TypedValue.COMPLEX_UNIT_SP, 24);
        bubble.setGravity(Gravity.CENTER);
        GradientDrawable bg = new GradientDrawable();
        bg.setShape(GradientDrawable.OVAL);
        bg.setColor(0xE62E7D32);
        bg.setStroke(dp(2), Color.WHITE);
        bubble.setBackground(bg);
        bubble.setElevation(dp(6));

        if (bubbleParams == null) {
            bubbleParams = new WindowManager.LayoutParams(
                    size, size,
                    WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
                    PixelFormat.TRANSLUCENT);
            bubbleParams.gravity = Gravity.TOP | Gravity.START;
            bubbleParams.x = dp(12);
            bubbleParams.y = getResources().getDisplayMetrics().heightPixels / 3;
        }

        final int slop = ViewConfiguration.get(this).getScaledTouchSlop();
        bubble.setOnTouchListener(new View.OnTouchListener() {
            float downRawX, downRawY;
            int startX, startY;
            boolean dragging;

            @Override
            public boolean onTouch(View v, MotionEvent e) {
                switch (e.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        downRawX = e.getRawX();
                        downRawY = e.getRawY();
                        startX = bubbleParams.x;
                        startY = bubbleParams.y;
                        dragging = false;
                        return true;
                    case MotionEvent.ACTION_MOVE:
                        float dx = e.getRawX() - downRawX;
                        float dy = e.getRawY() - downRawY;
                        if (!dragging && (Math.abs(dx) > slop || Math.abs(dy) > slop)) dragging = true;
                        if (dragging && bubble != null) {
                            bubbleParams.x = startX + (int) dx;
                            bubbleParams.y = startY + (int) dy;
                            wm.updateViewLayout(bubble, bubbleParams);
                        }
                        return true;
                    case MotionEvent.ACTION_UP:
                        if (!dragging) lock();
                        return true;
                    default:
                        return true;
                }
            }
        });

        try {
            wm.addView(bubble, bubbleParams);
        } catch (RuntimeException e) {
            bubble = null;
        }
    }

    private void removeBubble() {
        if (bubble == null) return;
        try {
            wm.removeView(bubble);
        } catch (RuntimeException ignored) {
        }
        bubble = null;
    }

    // ---------------------------------------------------------------- lock

    private void lock() {
        if (lockView != null) return;
        removeBubble();

        int sec = getSharedPreferences(PREFS, MODE_PRIVATE).getInt(KEY_HOLD_SEC, DEFAULT_HOLD_SEC);
        sec = Math.max(MIN_HOLD_SEC, Math.min(MAX_HOLD_SEC, sec));
        holdMs = sec * 1000L;

        lockView = new LockView(this);

        int flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
                | WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON;
        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                flags,
                PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.TOP | Gravity.START;
        if (Build.VERSION.SDK_INT >= 30) {
            lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS;
        } else if (Build.VERSION.SDK_INT >= 28) {
            lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
        }

        try {
            wm.addView(lockView, lp);
            lockView.showHint("Kilitli · açmak için 🔒 simgesine " + sec + " sn basılı tut", 3000);
        } catch (RuntimeException e) {
            lockView = null;
            showBubble();
        }
    }

    private void unlock() {
        removeLock();
        showBubble();
    }

    private void removeLock() {
        if (lockView == null) return;
        handler.removeCallbacksAndMessages(null);
        try {
            wm.removeView(lockView);
        } catch (RuntimeException ignored) {
        }
        lockView = null;
    }

    /**
     * Transparent full-screen view that swallows every touch.
     * Unlock: press and hold the lock icon (top-right) with ONE finger for the configured time without moving.
     * A second finger / palm anywhere, or moving away, cancels the hold.
     */
    private class LockView extends FrameLayout {
        private final TextView hint;
        private final HoldButton holdButton;
        private final Runnable fadeOut = new Runnable() {
            @Override
            public void run() {
                hint.animate().alpha(0f).setDuration(400).start();
            }
        };
        private final Runnable tick = new Runnable() {
            @Override
            public void run() {
                if (!holding) return;
                float p = (SystemClock.uptimeMillis() - holdStart) / (float) holdMs;
                if (p >= 1f) {
                    cancelHold();
                    unlock();
                    return;
                }
                holdButton.setProgress(p);
                int left = (int) Math.ceil((holdMs - (SystemClock.uptimeMillis() - holdStart)) / 1000.0);
                if (left != shownSec) {
                    shownSec = left;
                    showHint("Basılı tut… " + left, holdMs);
                }
                postOnAnimation(this);
            }
        };
        private boolean holding = false;
        private long holdStart = 0;
        private float downX, downY;
        private int shownSec = -1;

        LockView(Context c) {
            super(c);
            setBackgroundColor(Color.TRANSPARENT);

            hint = new TextView(c);
            hint.setTextColor(Color.WHITE);
            hint.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
            hint.setPadding(dp(14), dp(6), dp(14), dp(6));
            GradientDrawable bg = new GradientDrawable();
            bg.setCornerRadius(dp(16));
            bg.setColor(0x99000000);
            hint.setBackground(bg);
            hint.setAlpha(0f);
            FrameLayout.LayoutParams hp = new FrameLayout.LayoutParams(
                    LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT,
                    Gravity.TOP | Gravity.CENTER_HORIZONTAL);
            hp.topMargin = dp(48);
            hp.leftMargin = dp(16);
            hp.rightMargin = dp(16);
            addView(hint, hp);

            holdButton = new HoldButton(c);
            // Large view: small icon in the centre, big progress ring around it (visible outside the finger).
            FrameLayout.LayoutParams bp = new FrameLayout.LayoutParams(
                    dp(HoldButton.SIZE_DP), dp(HoldButton.SIZE_DP), Gravity.TOP | Gravity.END);
            bp.topMargin = dp(80);
            bp.rightMargin = 0;
            addView(holdButton, bp);
        }

        void showHint(String text, long durationMs) {
            hint.animate().cancel();
            hint.setText(text);
            hint.setAlpha(1f);
            handler.removeCallbacks(fadeOut);
            handler.postDelayed(fadeOut, durationMs);
        }

        @Override
        protected void onLayout(boolean changed, int l, int t, int r, int b) {
            super.onLayout(changed, l, t, r, b);
            if (changed && Build.VERSION.SDK_INT >= 29) {
                // Ask the system not to treat edge swipes as "back" over this window (best effort, capped by OS).
                int w = r - l, h = b - t, edge = dp(40);
                List<Rect> rects = new ArrayList<>();
                rects.add(new Rect(0, 0, edge, h));
                rects.add(new Rect(w - edge, 0, w, h));
                setSystemGestureExclusionRects(rects);
            }
        }

        @Override
        public boolean dispatchTouchEvent(MotionEvent e) {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    if (isOnButton(e.getX(), e.getY())) startHold(e.getX(), e.getY());
                    break;
                case MotionEvent.ACTION_POINTER_DOWN:
                    cancelHold(); // second finger / palm => not a deliberate adult press
                    break;
                case MotionEvent.ACTION_MOVE:
                    if (holding && Math.hypot(e.getX() - downX, e.getY() - downY) > dp(20)) cancelHold();
                    break;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    cancelHold();
                    break;
                default:
                    break;
            }
            return true; // swallow everything
        }

        private boolean isOnButton(float x, float y) {
            float cx = holdButton.getLeft() + holdButton.getWidth() / 2f;
            float cy = holdButton.getTop() + holdButton.getHeight() / 2f;
            return Math.hypot(x - cx, y - cy) <= dp(HoldButton.ICON_R_DP + 12);
        }

        private void startHold(float x, float y) {
            holding = true;
            holdStart = SystemClock.uptimeMillis();
            downX = x;
            downY = y;
            shownSec = -1;
            postOnAnimation(tick);
        }

        private void cancelHold() {
            if (!holding) return;
            holding = false;
            removeCallbacks(tick);
            holdButton.setProgress(0f);
        }
    }

    /** Semi-transparent lock icon; while held, a large progress ring is drawn around it. */
    private class HoldButton extends View {
        static final int SIZE_DP = 160;   // view size (ring lives inside it)
        static final int ICON_R_DP = 28;  // icon disc radius
        static final int RING_R_DP = 66;  // ring radius, well outside a fingertip

        private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint shadow = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint track = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF arc = new RectF();
        private float progress = 0f;

        HoldButton(Context c) {
            super(c);
            fill.setColor(0x80000000);
            shadow.setStyle(Paint.Style.STROKE);
            shadow.setStrokeWidth(dp(14));
            shadow.setColor(0x66000000);
            track.setStyle(Paint.Style.STROKE);
            track.setStrokeWidth(dp(10));
            track.setColor(0x55FFFFFF);
            ring.setStyle(Paint.Style.STROKE);
            ring.setStrokeWidth(dp(10));
            ring.setStrokeCap(Paint.Cap.ROUND);
            ring.setColor(0xFF66BB6A);
            text.setTextAlign(Paint.Align.CENTER);
            text.setTextSize(dp(24));
        }

        void setProgress(float p) {
            progress = p;
            invalidate();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float cx = getWidth() / 2f, cy = getHeight() / 2f;
            if (progress > 0f) {
                float rr = dp(RING_R_DP);
                arc.set(cx - rr, cy - rr, cx + rr, cy + rr);
                canvas.drawCircle(cx, cy, rr, shadow);
                canvas.drawCircle(cx, cy, rr, track);
                canvas.drawArc(arc, -90f, 360f * progress, false, ring);
            }
            fill.setAlpha(progress > 0f ? 0xB0 : 0x80);
            canvas.drawCircle(cx, cy, dp(ICON_R_DP), fill);
            Paint.FontMetrics fm = text.getFontMetrics();
            canvas.drawText("🔒", cx, cy - (fm.ascent + fm.descent) / 2f, text);
        }
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }
}
