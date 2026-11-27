package com.extmod;

import android.app.Activity;
import android.app.Application;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.DisplayMetrics;
import android.util.Log;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;

import java.util.WeakHashMap;

public class ExtMenu {

    static final String TAG   = "ExtMod";
    static final String PREFS = "extmod";

    // Prefs keys
    static final String K_BRIGHT       = "brightness";   // 0–200 (100=normal)
    static final String K_CONTRAST     = "contrast";     // 0–200 (100=normal)
    static final String K_SAT          = "saturation";   // 0–200 (100=normal)
    static final String K_COLOR_ON     = "color_on";     // 0/1
    static final String K_QUALITY      = "quality";      // 0=Low 1=Med 2=High
    static final String K_STRETCH_FINE = "stretch_fine"; // 50–200 (*/100 = scale)

    private Activity      mActivity;
    private View          mUnityView;      // the GL surface view
    private View          mColorOverlay;   // transparent overlay for color fx
    private LinearLayout  mPanel;
    private boolean       mVisible = false;
    private final Handler mHandler = new Handler(Looper.getMainLooper());

    // Color state
    private float mBrightness  = 1f;   // 1 = normal
    private float mContrast    = 1f;
    private float mSaturation  = 1f;
    private boolean mColorOn   = false;

    // Quality: 0=Low(0.5x) 1=Med(0.75x) 2=High(1.0x)
    private int mQuality = 2;

    // Stretch fine: multiplier stored as int*100, e.g. 125 = 1.25x
    private int mStretchFine = 100;

    // ── Installer ────────────────────────────────────────────────────
    public static class Installer implements Application.ActivityLifecycleCallbacks {
        private final WeakHashMap<Activity, ExtMenu> map = new WeakHashMap<>();

        @Override
        public void onActivityCreated(Activity a, Bundle b) {
            if (map.containsKey(a)) return;
            ExtMenu m = new ExtMenu();
            m.attach(a);
            map.put(a, m);
        }
        @Override public void onActivityStarted(Activity a) {}
        @Override public void onActivityResumed(Activity a) {}
        @Override public void onActivityPaused(Activity a) {}
        @Override public void onActivityStopped(Activity a) {}
        @Override public void onActivitySaveInstanceState(Activity a, Bundle b) {}
        @Override public void onActivityDestroyed(Activity a) { map.remove(a); }
    }

    // ── Attach ───────────────────────────────────────────────────────
    void attach(Activity a) {
        mActivity = a;
        mHandler.postDelayed(() -> {
            loadPrefs(a);
            mUnityView = findUnityView(a);
            buildOverlay(a);
        }, 1200);
    }

    // Find Unity GL surface view
    View findUnityView(Activity a) {
        ViewGroup dec = (ViewGroup) a.getWindow().getDecorView();
        return scanForUnity(dec);
    }

    View scanForUnity(ViewGroup vg) {
        for (int i = 0; i < vg.getChildCount(); i++) {
            View v = vg.getChildAt(i);
            String n = v.getClass().getSimpleName();
            if (n.contains("Unity") || n.contains("GL") || n.contains("Surface"))
                return v;
            if (v instanceof ViewGroup) {
                View r = scanForUnity((ViewGroup) v);
                if (r != null) return r;
            }
        }
        return null;
    }

    // ── Build overlay UI ─────────────────────────────────────────────
    void buildOverlay(Activity a) {
        DisplayMetrics dm = new DisplayMetrics();
        dm = a.getResources().getDisplayMetrics();
        float dp = dm.density;

        // Color correction overlay view (draws on top of everything, transparent by default)
        mColorOverlay = new View(a) {
            @Override protected void onDraw(Canvas c) {
                // Handled via hardware layer ColorFilter, not drawing
            }
        };
        mColorOverlay.setLayerType(View.LAYER_TYPE_HARDWARE, null);
        mColorOverlay.setVisibility(View.GONE);

        // Toggle button — below stretch mod toggle (offset 140dp from top)
        Button toggle = new Button(a);
        toggle.setText("🎨");
        toggle.setTextSize(16);
        toggle.setAllCaps(false);
        toggle.setTextColor(Color.WHITE);
        bgButton(toggle, 0xCC16213E, 0xFF00B4D8);

        FrameLayout.LayoutParams tLP = new FrameLayout.LayoutParams((int)(48*dp),(int)(48*dp));
        tLP.gravity    = Gravity.TOP | Gravity.LEFT;
        tLP.topMargin  = 0;
        tLP.rightMargin = 0;
        toggle.setLayoutParams(tLP);
        toggle.post(() -> {
            ViewGroup par = (ViewGroup) toggle.getParent();
            if (par != null) {
                toggle.setX(par.getWidth() - toggle.getWidth() - (int)(8*dp));
                toggle.setY((int)(80*dp));
            }
        });

        // Panel
        mPanel = new LinearLayout(a);
        mPanel.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xEE0A0A18);
        bg.setCornerRadius(14*dp);
        mPanel.setBackground(bg);
        mPanel.setPadding((int)(12*dp),(int)(12*dp),(int)(12*dp),(int)(12*dp));

        FrameLayout.LayoutParams pLP = new FrameLayout.LayoutParams((int)(230*dp), ViewGroup.LayoutParams.WRAP_CONTENT);
        pLP.gravity    = Gravity.TOP | Gravity.LEFT;
        pLP.topMargin  = 0;
        pLP.rightMargin = 0;
        mPanel.setLayoutParams(pLP);

        // ── SECTION 1: Цветокоррекция ──────────────────────────────
        mPanel.addView(sectionTitle(a, "🎨 Цветокоррекция", dp));

        // Toggle button for color correction
        final Button[] cbColorRef = new Button[1];
        Button cbColor = new Button(a);
        cbColorRef[0] = cbColor;
        cbColor.setText(mColorOn ? "✓ Вкл" : "○ Выкл");
        cbColor.setTextSize(11);
        cbColor.setAllCaps(false);
        cbColor.setTextColor(Color.WHITE);
        bgButton(cbColor, mColorOn ? 0xFF0F3460 : 0xFF16213E, mColorOn ? 0xFF00B4D8 : 0xFF334455);
        LinearLayout.LayoutParams cbLP = new LinearLayout.LayoutParams(-2, (int)(30*dp));
        cbColor.setLayoutParams(cbLP);

        // Color sliders container (hidden until toggle on)
        LinearLayout colorSliders = new LinearLayout(a);
        colorSliders.setOrientation(LinearLayout.VERTICAL);
        colorSliders.setVisibility(mColorOn ? View.VISIBLE : View.GONE);

        colorSliders.addView(sliderRow(a, "☀ Яркость", 0, 200, (int)(mBrightness*100), dp, val -> {
            mBrightness = val / 100f;
            savePrefs(a);
            applyColorMatrix(a);
        }));
        colorSliders.addView(sliderRow(a, "◑ Контраст", 0, 200, (int)(mContrast*100), dp, val -> {
            mContrast = val / 100f;
            savePrefs(a);
            applyColorMatrix(a);
        }));
        colorSliders.addView(sliderRow(a, "🌈 Насыщ.", 0, 200, (int)(mSaturation*100), dp, val -> {
            mSaturation = val / 100f;
            savePrefs(a);
            applyColorMatrix(a);
        }));

        cbColor.setOnClickListener(v -> {
            mColorOn = !mColorOn;
            colorSliders.setVisibility(mColorOn ? View.VISIBLE : View.GONE);
            cbColor.setText(mColorOn ? "✓ Вкл" : "○ Выкл");
            bgButton(cbColor, mColorOn ? 0xFF0F3460 : 0xFF16213E, mColorOn ? 0xFF00B4D8 : 0xFF334455);
            savePrefs(a);
            applyColorMatrix(a);
        });

        mPanel.addView(cbColor);
        mPanel.addView(colorSliders);
        mPanel.addView(divider(a, dp));

        // ── SECTION 2: Качество картинки ───────────────────────────
        mPanel.addView(sectionTitle(a, "📐 Качество картинки", dp));

        LinearLayout qualRow = new LinearLayout(a);
        qualRow.setOrientation(LinearLayout.HORIZONTAL);
        qualRow.setGravity(Gravity.CENTER_VERTICAL);

        String[] qualLabels = {"Низкое", "Среднее", "Высокое"};
        for (int i = 0; i < 3; i++) {
            final int qi = i;
            Button qb = new Button(a);
            qb.setText(qualLabels[i]);
            qb.setTextSize(10);
            qb.setAllCaps(false);
            LinearLayout.LayoutParams qLP = new LinearLayout.LayoutParams(0, (int)(34*dp), 1f);
            qLP.setMargins(2,0,2,0);
            qb.setLayoutParams(qLP);
            bgButton(qb, mQuality == i ? 0xFF0F3460 : 0xFF16213E, mQuality == i ? 0xFF00B4D8 : 0xFF334455);
            qb.setTextColor(Color.WHITE);
            qb.setOnClickListener(v -> {
                mQuality = qi;
                savePrefs(a);
                applyQuality(a);
                // refresh button colors
                for (int j = 0; j < qualRow.getChildCount(); j++) {
                    Button bb = (Button) qualRow.getChildAt(j);
                    bgButton(bb, j == qi ? 0xFF0F3460 : 0xFF16213E, j == qi ? 0xFF00B4D8 : 0xFF334455);
                }
            });
            qualRow.addView(qb);
        }
        mPanel.addView(qualRow);
        mPanel.addView(divider(a, dp));

        // ── SECTION 3: Качество растяга ────────────────────────────
        mPanel.addView(sectionTitle(a, "↔ Точность растяга", dp));
        mPanel.addView(sliderRow(a, "Масштаб X", 50, 200, mStretchFine, dp, val -> {
            mStretchFine = val;
            savePrefs(a);
            applyStretchFine(a);
        }));

        // Reset button
        Button reset = new Button(a);
        reset.setText("↺ Сброс всего");
        reset.setTextSize(11);
        reset.setAllCaps(false);
        reset.setTextColor(Color.WHITE);
        bgButton(reset, 0xFF1A0A0A, 0xFFE94560);
        LinearLayout.LayoutParams rLP = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, (int)(36*dp));
        rLP.topMargin = (int)(8*dp);
        reset.setLayoutParams(rLP);
        reset.setOnClickListener(v -> resetAll(a));
        mPanel.addView(reset);

        mPanel.setVisibility(View.GONE);
        DragHelper.attach(mPanel);

        // Overlay
        FrameLayout overlay = new FrameLayout(a);
        overlay.setTag("extmod_overlay");
        overlay.setLayoutParams(new FrameLayout.LayoutParams(-1,-1));
        overlay.addView(mColorOverlay, new FrameLayout.LayoutParams(-1,-1));
        overlay.addView(toggle);
        overlay.addView(mPanel);

        toggle.setOnClickListener(v -> {
            mVisible = !mVisible;
            mPanel.setVisibility(mVisible ? View.VISIBLE : View.GONE);
        });
        DragHelper.attach(toggle);

        ViewGroup dec = (ViewGroup) a.getWindow().getDecorView();
        dec.addView(overlay);

        // Apply saved state
        if (mColorOn)  applyColorMatrix(a);
        applyQuality(a);
        if (mStretchFine != 100) applyStretchFine(a);

        Log.d(TAG, "ExtMenu overlay attached");
    }

    // ── Color matrix application ─────────────────────────────────────
    // Applied as screen brightness + hardware layer color filter on a full-screen overlay
    void applyColorMatrix(Activity a) {
        if (!mColorOn) {
            // Reset screen brightness to system default
            setScreenBrightness(a, -1f);
            if (mColorOverlay != null) mColorOverlay.setVisibility(View.GONE);
            return;
        }

        // Brightness via WindowManager screen brightness (0.0–1.0, -1=system)
        // Map mBrightness 0–2 → 0.05–1.0
        float screenBright = Math.max(0.05f, Math.min(1.0f, mBrightness * 0.5f));
        setScreenBrightness(a, screenBright);

        // Contrast + Saturation via ColorMatrix on overlay hardware layer
        // Build combined ColorMatrix
        ColorMatrix cm = new ColorMatrix();

        // Saturation
        ColorMatrix sat = new ColorMatrix();
        sat.setSaturation(mSaturation);
        cm.postConcat(sat);

        // Contrast: scale around 0.5
        float c = mContrast;
        float t = (1f - c) * 0.5f;
        ColorMatrix con = new ColorMatrix(new float[]{
            c, 0, 0, 0, t*255,
            0, c, 0, 0, t*255,
            0, 0, c, 0, t*255,
            0, 0, 0, 1, 0
        });
        cm.postConcat(con);

        Paint p = new Paint();
        p.setColorFilter(new ColorMatrixColorFilter(cm));

        if (mColorOverlay != null) {
            mColorOverlay.setLayerType(View.LAYER_TYPE_HARDWARE, p);
            mColorOverlay.setVisibility(View.VISIBLE);
            mColorOverlay.invalidate();
        }
    }

    void setScreenBrightness(Activity a, float val) {
        Window w = a.getWindow();
        WindowManager.LayoutParams lp = w.getAttributes();
        lp.screenBrightness = val;
        w.setAttributes(lp);
    }

    // ── Quality: scale Unity view ────────────────────────────────────
    // Low=0.5x, Medium=0.75x, High=1.0x — scales view down for pixelation, layout fills space
    void applyQuality(Activity a) {
        if (mUnityView == null) mUnityView = findUnityView(a);
        if (mUnityView == null) {
            // Try via UnitySendMessage QualitySettings
            try {
                Class<?> up = Class.forName("com.unity3d.player.UnityPlayer");
                java.lang.reflect.Method m = up.getMethod("UnitySendMessage", String.class, String.class, String.class);
                String level = mQuality == 0 ? "0" : mQuality == 1 ? "2" : "5";
                m.invoke(null, "GameManager", "SetQualityLevel", level);
            } catch (Exception ignored) {}
            return;
        }

        float scale = mQuality == 0 ? 0.5f : mQuality == 1 ? 0.75f : 1.0f;

        DisplayMetrics dm = new DisplayMetrics();
        dm = a.getResources().getDisplayMetrics();
        int screenW = dm.widthPixels;
        int screenH = dm.heightPixels;

        // Scale view smaller (pixelated look) then stretch layout to fill screen
        ViewGroup.LayoutParams lp = mUnityView.getLayoutParams();
        if (lp == null) lp = new ViewGroup.LayoutParams(screenW, screenH);

        int newW = (int)(screenW * scale);
        int newH = (int)(screenH * scale);
        lp.width  = newW;
        lp.height = newH;
        mUnityView.setLayoutParams(lp);

        // Scale back up via view scale to fill screen
        // scaleX = screenW / newW, scaleY = screenH / newH
        float sx = (float)screenW / newW;
        float sy = (float)screenH / newH;
        mUnityView.setScaleX(sx);
        mUnityView.setScaleY(sy);
        mUnityView.setPivotX(0);
        mUnityView.setPivotY(0);
        mUnityView.requestLayout();
    }

    // ── Stretch fine: float precision ────────────────────────────────
    // Applies scaleX = mStretchFine/100f to Unity view
    // Works alongside existing stretch mod (this overrides X scale with finer control)
    void applyStretchFine(Activity a) {
        if (mUnityView == null) mUnityView = findUnityView(a);
        if (mUnityView == null) return;
        float scale = mStretchFine / 100f;
        // Don't override Y (height) — only horizontal stretch
        mUnityView.setScaleX(scale);
        mUnityView.requestLayout();
    }

    // ── Reset all ────────────────────────────────────────────────────
    void resetAll(Activity a) {
        mBrightness = 1f; mContrast = 1f; mSaturation = 1f;
        mColorOn = false; mQuality = 2; mStretchFine = 100;
        savePrefs(a);
        setScreenBrightness(a, -1f);
        if (mColorOverlay != null) mColorOverlay.setVisibility(View.GONE);

        if (mUnityView != null) {
            mUnityView.setScaleX(1f);
            mUnityView.setScaleY(1f);
            DisplayMetrics dm = a.getResources().getDisplayMetrics();
            ViewGroup.LayoutParams lp = mUnityView.getLayoutParams();
            if (lp != null) {
                lp.width  = dm.widthPixels;
                lp.height = dm.heightPixels;
                mUnityView.setLayoutParams(lp);
            }
            mUnityView.requestLayout();
        }
        // Rebuild panel to reflect reset state
        if (mPanel != null && mPanel.getParent() instanceof ViewGroup) {
            ViewGroup root = (ViewGroup) ((ViewGroup) mPanel.getParent().getParent());
            mHandler.post(() -> {
                // Panel UI rebuild not trivial — just log, user can re-open
                Log.d(TAG, "Reset applied");
            });
        }
    }

    // ── Prefs ─────────────────────────────────────────────────────────
    void loadPrefs(Activity a) {
        SharedPreferences p = a.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        mBrightness  = p.getInt(K_BRIGHT, 100) / 100f;
        mContrast    = p.getInt(K_CONTRAST, 100) / 100f;
        mSaturation  = p.getInt(K_SAT, 100) / 100f;
        mColorOn     = p.getInt(K_COLOR_ON, 0) == 1;
        mQuality     = p.getInt(K_QUALITY, 2);
        mStretchFine = p.getInt(K_STRETCH_FINE, 100);
    }

    void savePrefs(Activity a) {
        a.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putInt(K_BRIGHT,       (int)(mBrightness*100))
            .putInt(K_CONTRAST,     (int)(mContrast*100))
            .putInt(K_SAT,          (int)(mSaturation*100))
            .putInt(K_COLOR_ON,     mColorOn ? 1 : 0)
            .putInt(K_QUALITY,      mQuality)
            .putInt(K_STRETCH_FINE, mStretchFine)
            .apply();
    }

    // ── UI helpers ───────────────────────────────────────────────────
    interface OnVal { void onChange(int val); }

    LinearLayout sliderRow(Activity a, String label, int min, int max, int initVal, float dp, OnVal cb) {
        LinearLayout col = new LinearLayout(a);
        col.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1,-2);
        lp.topMargin = (int)(4*dp);
        col.setLayoutParams(lp);

        LinearLayout row = new LinearLayout(a);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);

        TextView lv = new TextView(a);
        lv.setText(label);
        lv.setTextColor(0xFFAAAAAA);
        lv.setTextSize(10);
        LinearLayout.LayoutParams lvLP = new LinearLayout.LayoutParams(0,-2,1f);
        lv.setLayoutParams(lvLP);

        TextView valTv = new TextView(a);
        valTv.setText(String.valueOf(initVal));
        valTv.setTextColor(0xFF00B4D8);
        valTv.setTextSize(10);
        valTv.setGravity(Gravity.END);
        LinearLayout.LayoutParams vLP = new LinearLayout.LayoutParams((int)(36*dp),-2);
        valTv.setLayoutParams(vLP);

        row.addView(lv);
        row.addView(valTv);
        col.addView(row);

        SeekBar sb = new SeekBar(a);
        sb.setMax(max - min);
        sb.setProgress(initVal - min);
        sb.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar s, int p, boolean u) {
                int v = p + min;
                valTv.setText(String.valueOf(v));
                cb.onChange(v);
            }
            public void onStartTrackingTouch(SeekBar s) {}
            public void onStopTrackingTouch(SeekBar s) {}
        });
        col.addView(sb);
        return col;
    }

    TextView sectionTitle(Activity a, String text, float dp) {
        TextView tv = new TextView(a);
        tv.setText(text);
        tv.setTextColor(0xFF00B4D8);
        tv.setTextSize(12);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1,-2);
        lp.topMargin = (int)(6*dp);
        lp.bottomMargin = (int)(2*dp);
        tv.setLayoutParams(lp);
        return tv;
    }

    View divider(Activity a, float dp) {
        View v = new View(a);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, 1);
        lp.topMargin = lp.bottomMargin = (int)(6*dp);
        v.setLayoutParams(lp);
        v.setBackgroundColor(0x3300B4D8);
        return v;
    }

    void bgButton(Button b, int fill, int stroke) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(fill);
        d.setStroke(2, stroke);
        d.setCornerRadius(8);
        b.setBackground(d);
    }
}
