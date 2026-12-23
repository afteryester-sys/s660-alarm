package ru.afteryester.s660alarm;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.app.TimePickerDialog;
import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.animation.DecelerateInterpolator;
import android.widget.Button;
import android.widget.CompoundButton;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.TimePicker;
import java.util.List;

/**
 * Animated iOS-style slide-in Alarms drawer from the right edge of MainActivity (v1.7.0).
 * Supports interactive finger-tracking drag open/close, scrim tap dismiss, large bedside
 * switches, inline time editing, quick "+ Добавить", and shortcut to full Alarms settings.
 * API 19 compatible, pure Russian UI labels.
 */
public class AlarmsDrawerView extends FrameLayout {
    public interface Listener {
        void onOpenFullAlarms();
        void onAlarmsChanged();
    }

    private final View scrim;
    private final LinearLayout panel;
    private final GradientDrawable panelBg;
    private final TextView titleTv;
    private final TextView subtitleTv;
    private final View divider;
    private final Button closeBtn;
    private final Button addBtn;
    private final Button fullBtn;
    private final LinearLayout listHost;
    private final ScrollView scrollView;
    private final Listener listener;

    private boolean nightMode = false;
    private int themeAccent = 0xFFFF9F0A;
    private int drawerWidthPx = 360;
    private boolean open = false;
    private boolean animating = false;
    private boolean refreshedForDrag = false;
    private boolean dismissDragging = false;
    private float dismissDownX = 0f;
    private float dismissDownY = 0f;

    public AlarmsDrawerView(Context context, final Listener listener) {
        super(context);
        this.listener = listener;
        setVisibility(View.GONE);
        setClickable(false);

        int screenW = getResources().getDisplayMetrics().widthPixels;
        drawerWidthPx = Math.min(dp(390), Math.max(dp(300), Math.round(screenW * 0.50f)));

        // Dimmed backdrop scrim
        scrim = new View(context);
        scrim.setBackgroundColor(0xFF000000);
        scrim.setAlpha(0f);
        scrim.setOnClickListener(new OnClickListener() {
            @Override public void onClick(View v) { close(); }
        });
        addView(scrim, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));

        // Right-edge frosted glass drawer panel (intercepts right-swipe anywhere inside drawer)
        panel = new LinearLayout(context) {
            @Override public boolean onInterceptTouchEvent(MotionEvent ev) {
                int act = ev.getAction();
                if (act == MotionEvent.ACTION_DOWN) {
                    dismissDownX = ev.getRawX();
                    dismissDownY = ev.getRawY();
                    dismissDragging = false;
                } else if (act == MotionEvent.ACTION_MOVE && open) {
                    float dx = ev.getRawX() - dismissDownX;
                    float dy = Math.abs(ev.getRawY() - dismissDownY);
                    if (dx > 22f && dx > dy * 1.4f) {
                        dismissDragging = true;
                        return true;
                    }
                }
                return super.onInterceptTouchEvent(ev);
            }

            @Override public boolean onTouchEvent(MotionEvent ev) {
                return handlePanelTouch(ev);
            }
        };
        panel.setOrientation(LinearLayout.VERTICAL);
        panelBg = new GradientDrawable();
        panelBg.setColor(0xF50B101B);
        float r = dp(20);
        panelBg.setCornerRadii(new float[] { r, r, 0f, 0f, 0f, 0f, r, r });
        panelBg.setStroke(Math.max(1, dp(1)), 0x38FFFFFF);
        panel.setBackground(panelBg);
        panel.setPadding(dp(16), dp(14), dp(16), dp(14));
        panel.setClickable(true);
        panel.setTranslationX(drawerWidthPx);

        // Header
        LinearLayout header = new LinearLayout(context);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(0, 0, 0, dp(10));

        LinearLayout titleWrap = new LinearLayout(context);
        titleWrap.setOrientation(LinearLayout.VERTICAL);
        titleTv = makeText("Будильники", 20f, 0xFFF8FAFC, true);
        titleWrap.addView(titleTv);

        subtitleTv = makeText("Все выключены", 12.5f, 0xFF93C5FD, false);
        LinearLayout.LayoutParams subLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        subLp.topMargin = dp(2);
        titleWrap.addView(subtitleTv, subLp);
        header.addView(titleWrap, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        closeBtn = makePillButton("×", 0xFF1C2436, 0xFFE2E8F0, 20f);
        LinearLayout.LayoutParams closeLp = new LinearLayout.LayoutParams(dp(42), dp(42));
        closeBtn.setPadding(0, 0, 0, dp(2));
        closeBtn.setOnClickListener(new OnClickListener() {
            @Override public void onClick(View v) { close(); }
        });
        header.addView(closeBtn, closeLp);
        panel.addView(header);

        // Thin divider
        divider = new View(context);
        divider.setBackgroundColor(0x22FFFFFF);
        LinearLayout.LayoutParams divLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 1);
        divLp.bottomMargin = dp(10);
        panel.addView(divider, divLp);

        // Scrollable alarms list
        scrollView = new ScrollView(context);
        scrollView.setVerticalScrollBarEnabled(false);
        listHost = new LinearLayout(context);
        listHost.setOrientation(LinearLayout.VERTICAL);
        scrollView.addView(listHost, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
        LinearLayout.LayoutParams scLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f);
        panel.addView(scrollView, scLp);

        // Bottom actions row: "+ Добавить" + "Все настройки"
        LinearLayout footer = new LinearLayout(context);
        footer.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams footLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        footLp.topMargin = dp(10);

        themeAccent = Prefs.getAccentColor(context);
        addBtn = makePillButton("+ Добавить", themeAccent, contrastText(themeAccent), 14f);
        addBtn.setOnClickListener(new OnClickListener() {
            @Override public void onClick(View v) { showAddAlarmPicker(); }
        });
        LinearLayout.LayoutParams addLp = new LinearLayout.LayoutParams(0, dp(46), 1f);
        addLp.rightMargin = dp(8);
        footer.addView(addBtn, addLp);

        fullBtn = makePillButton("Все настройки", 0xFF1E293B, 0xFFF1F5F9, 13.5f);
        fullBtn.setOnClickListener(new OnClickListener() {
            @Override public void onClick(View v) {
                close();
                if (listener != null) listener.onOpenFullAlarms();
            }
        });
        LinearLayout.LayoutParams fullLp = new LinearLayout.LayoutParams(0, dp(46), 1f);
        footer.addView(fullBtn, fullLp);

        panel.addView(footer, footLp);

        LayoutParams panelLp = new LayoutParams(drawerWidthPx, LayoutParams.MATCH_PARENT);
        panelLp.gravity = Gravity.RIGHT;
        addView(panel, panelLp);
    }

    public boolean isOpen() {
        return open;
    }

    public int getDrawerWidth() {
        return drawerWidthPx;
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        if (w > 0) {
            int nw = Math.min(dp(390), Math.max(dp(300), Math.round(w * 0.50f)));
            if (nw != drawerWidthPx) {
                drawerWidthPx = nw;
                LayoutParams lp = (LayoutParams) panel.getLayoutParams();
                lp.width = nw;
                panel.setLayoutParams(lp);
                if (!open && !animating) {
                    panel.setTranslationX(nw);
                }
            }
        }
    }

    /** Applies Day or calm bedside-crimson Night theme + dynamic accent color. */
    public void applyTheme(boolean night, int accent) {
        this.nightMode = night;
        this.themeAccent = night ? 0xFF991B1B : accent;
        panelBg.setColor(night ? 0xF5110404 : 0xF50B101B);
        panelBg.setStroke(Math.max(1, dp(1)), night ? 0x44991B1B : 0x38FFFFFF);
        titleTv.setTextColor(night ? 0xFFDC6868 : 0xFFF8FAFC);
        divider.setBackgroundColor(night ? 0x33991B1B : 0x22FFFFFF);
        updatePillBg(closeBtn, night ? 0xFF240808 : 0xFF1C2436, night ? 0xFFDC6868 : 0xFFE2E8F0);
        updatePillBg(addBtn, night ? 0xFF7F1D1D : accent, night ? 0xFFFECACA : contrastText(accent));
        updatePillBg(fullBtn, night ? 0xFF1D0707 : 0xFF1E293B, night ? 0xFFD97777 : 0xFFF1F5F9);
    }

    private void updatePillBg(Button b, int bgCol, int fgCol) {
        GradientDrawable d = (GradientDrawable) b.getBackground();
        d.setColor(bgCol);
        b.setTextColor(fgCol);
    }

    /** Called by MainActivity when user starts dragging left from the right edge. */
    public void beginDragOpen() {
        if (open) return;
        panel.animate().cancel();
        scrim.animate().cancel();
        animating = false;
        refresh();
        refreshedForDrag = true;
        setVisibility(View.VISIBLE);
        setClickable(true);
        panel.setTranslationX(drawerWidthPx);
        scrim.setAlpha(0f);
    }

    /** dx is negative while pulling left from right edge. */
    public void updateDragOpen(float dx) {
        if (open) return;
        float tx = Math.max(0f, Math.min(drawerWidthPx, drawerWidthPx + dx));
        panel.setTranslationX(tx);
        float frac = 1f - (tx / Math.max(1f, (float) drawerWidthPx));
        scrim.setAlpha(frac * (nightMode ? 0.72f : 0.62f));
    }

    public void finishDragOpen(float dx) {
        if (open) return;
        float pulled = -dx;
        if (pulled > drawerWidthPx * 0.24f) {
            open();
        } else {
            refreshedForDrag = false;
            close();
        }
    }

    public void open() {
        boolean needRefresh = !refreshedForDrag;
        refreshedForDrag = false;
        if (getVisibility() != View.VISIBLE) {
            if (needRefresh) refresh();
            setVisibility(View.VISIBLE);
            panel.setTranslationX(drawerWidthPx);
            scrim.setAlpha(0f);
        } else if (needRefresh) {
            refresh();
        }
        setClickable(true);
        open = true;
        animating = true;
        panel.animate().cancel();
        scrim.animate().cancel();
        panel.animate()
                .translationX(0f)
                .setDuration(260L)
                .setInterpolator(new DecelerateInterpolator(2.2f))
                .setListener(new AnimatorListenerAdapter() {
                    @Override public void onAnimationEnd(Animator animation) {
                        animating = false;
                    }
                })
                .start();
        scrim.animate()
                .alpha(nightMode ? 0.72f : 0.62f)
                .setDuration(260L)
                .setInterpolator(new DecelerateInterpolator())
                .start();
    }

    public void close() {
        if (getVisibility() != View.VISIBLE) {
            open = false;
            return;
        }
        open = false;
        animating = true;
        setClickable(false);
        panel.animate().cancel();
        scrim.animate().cancel();
        panel.animate()
                .translationX(drawerWidthPx)
                .setDuration(220L)
                .setInterpolator(new DecelerateInterpolator(2.0f))
                .setListener(new AnimatorListenerAdapter() {
                    @Override public void onAnimationEnd(Animator animation) {
                        animating = false;
                        if (!open) {
                            setVisibility(View.GONE);
                        }
                    }
                })
                .start();
        scrim.animate()
                .alpha(0f)
                .setDuration(220L)
                .start();
    }

    private boolean handlePanelTouch(MotionEvent ev) {
        int act = ev.getAction();
        if (act == MotionEvent.ACTION_DOWN) {
            dismissDownX = ev.getRawX();
            dismissDownY = ev.getRawY();
            dismissDragging = false;
            return true;
        } else if (act == MotionEvent.ACTION_MOVE) {
            float dx = ev.getRawX() - dismissDownX;
            float dy = Math.abs(ev.getRawY() - dismissDownY);
            if (!dismissDragging && dx > 22f && dx > dy * 1.4f) {
                dismissDragging = true;
            }
            if (dismissDragging && open) {
                float tx = Math.max(0f, Math.min(drawerWidthPx, dx));
                panel.setTranslationX(tx);
                scrim.setAlpha((1f - tx / Math.max(1f, (float) drawerWidthPx)) * (nightMode ? 0.72f : 0.62f));
            }
            return true;
        } else if (act == MotionEvent.ACTION_UP || act == MotionEvent.ACTION_CANCEL) {
            if (dismissDragging) {
                float dx = ev.getRawX() - dismissDownX;
                dismissDragging = false;
                if (dx > drawerWidthPx * 0.25f) close();
                else open();
            }
            return true;
        }
        return false;
    }

    public void refresh() {
        final Context ctx = getContext();
        final List<AlarmItem> alarms = Prefs.getAlarms(ctx);
        final boolean nm = nightMode;
        final int accent = nm ? 0xFFB91C1C : Prefs.getAccentColor(ctx);
        final int cardOnBg = nm ? 0xFF1D0707 : 0xFF172133;
        final int cardOffBg = nm ? 0xFF120404 : 0xFF101622;
        final int cardOffBd = nm ? 0xFF2F0D0D : 0xFF232C3F;
        final int timeOnCol = nm ? 0xFFE57373 : 0xFFF8FAFC;
        final int metaOnCol = nm ? 0xFFB55D5D : 0xFFCBD5E1;
        final int offCol = nm ? 0xFF6E2D2D : 0xFF64748B;

        String cd = AlarmHelper.getCountdownText(ctx);
        subtitleTv.setText("Выкл".equals(cd) ? "Все будильники выключены" : ("Следующий: " + cd));
        subtitleTv.setTextColor("Выкл".equals(cd) ? (nm ? 0xFF7F3A3A : 0xFF94A3B8) : accent);

        listHost.removeAllViews();
        if (alarms.isEmpty()) {
            TextView empty = makeText("Нет будильников.\nНажмите «+ Добавить» ниже.", 14f, nm ? 0xFF9E4B4B : 0xFF94A3B8, false);
            empty.setGravity(Gravity.CENTER);
            empty.setPadding(dp(12), dp(36), dp(12), dp(36));
            listHost.addView(empty);
            return;
        }

        for (int i = 0; i < alarms.size(); i++) {
            final AlarmItem item = alarms.get(i);
            final String lbl = (item.label != null && item.label.length() > 0) ? item.label : "Будильник";
            final LinearLayout card = new LinearLayout(ctx);
            card.setOrientation(LinearLayout.HORIZONTAL);
            card.setGravity(Gravity.CENTER_VERTICAL);
            final GradientDrawable bg = new GradientDrawable();
            bg.setColor(item.enabled ? cardOnBg : cardOffBg);
            bg.setCornerRadius(dp(14));
            bg.setStroke(Math.max(1, dp(1)), item.enabled ? accent : cardOffBd);
            card.setBackground(bg);
            card.setPadding(dp(14), dp(10), dp(10), dp(10));

            LinearLayout info = new LinearLayout(ctx);
            info.setOrientation(LinearLayout.VERTICAL);
            final TextView timeTv = makeText(item.getTimeString(), 27f, item.enabled ? timeOnCol : offCol, true);
            info.addView(timeTv);
            final TextView metaTv = makeText(lbl + " · " + item.getDaysSummary(), 12.5f,
                    item.enabled ? metaOnCol : offCol, false);
            metaTv.setSingleLine(true);
            metaTv.setEllipsize(TextUtils.TruncateAt.END);
            info.addView(metaTv);

            info.setOnClickListener(new OnClickListener() {
                @Override public void onClick(View v) { showEditAlarmPicker(alarms, item); }
            });
            card.addView(info, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

            Switch sw = new Switch(ctx);
            sw.setTextOn("ВКЛ");
            sw.setTextOff("ВЫКЛ");
            sw.setSwitchMinWidth(dp(56));
            sw.setChecked(item.enabled);
            sw.setPadding(dp(8), dp(6), dp(4), dp(6));
            sw.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
                @Override public void onCheckedChanged(CompoundButton buttonView, boolean isChecked) {
                    item.enabled = isChecked;
                    Prefs.setAlarmsInternal(ctx, alarms);
                    AlarmHelper.scheduleAlarm(ctx);
                    Prefs.markConfigDirty(ctx);
                    ClockLogger.log(ctx, "alarm", "info",
                            isChecked ? "Будильник включён" : "Будильник выключен",
                            item.getTimeString() + " " + lbl);
                    bg.setColor(isChecked ? cardOnBg : cardOffBg);
                    bg.setStroke(Math.max(1, dp(1)), isChecked ? accent : cardOffBd);
                    timeTv.setTextColor(isChecked ? timeOnCol : offCol);
                    metaTv.setTextColor(isChecked ? metaOnCol : offCol);
                    String ncd = AlarmHelper.getCountdownText(ctx);
                    subtitleTv.setText("Выкл".equals(ncd) ? "Все будильники выключены" : ("Следующий: " + ncd));
                    subtitleTv.setTextColor("Выкл".equals(ncd) ? (nm ? 0xFF7F3A3A : 0xFF94A3B8) : accent);
                    if (listener != null) listener.onAlarmsChanged();
                }
            });
            card.addView(sw);

            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            clp.bottomMargin = dp(9);
            listHost.addView(card, clp);
        }
    }

    private void showEditAlarmPicker(final List<AlarmItem> alarms, final AlarmItem item) {
        final Context ctx = getContext();
        final boolean[] done = new boolean[1];
        final boolean[] cancelled = new boolean[1];
        TimePickerDialog dlg = new TimePickerDialog(ctx, new TimePickerDialog.OnTimeSetListener() {
            @Override public void onTimeSet(TimePicker view, int hourOfDay, int minute) {
                // Guard against Android 4.4.2 KitKat TimePickerDialog onStop() double-fire & cancel-fire
                if (done[0] || cancelled[0]) return;
                done[0] = true;
                item.hour = hourOfDay;
                item.minute = minute;
                item.enabled = true;
                Prefs.setAlarmsInternal(ctx, alarms);
                AlarmHelper.scheduleAlarm(ctx);
                Prefs.markConfigDirty(ctx);
                ClockLogger.log(ctx, "alarm", "info", "Будильник изменён", item.getTimeString() + " " + item.label);
                refresh();
                if (listener != null) listener.onAlarmsChanged();
            }
        }, item.hour, item.minute, true);
        dlg.setButton(android.content.DialogInterface.BUTTON_NEGATIVE, "Отмена",
                new android.content.DialogInterface.OnClickListener() {
                    @Override public void onClick(android.content.DialogInterface d, int w) { cancelled[0] = true; }
                });
        dlg.setOnCancelListener(new android.content.DialogInterface.OnCancelListener() {
            @Override public void onCancel(android.content.DialogInterface d) { cancelled[0] = true; }
        });
        dlg.setTitle("Время будильника");
        dlg.show();
    }

    private void showAddAlarmPicker() {
        final Context ctx = getContext();
        final boolean[] done = new boolean[1];
        final boolean[] cancelled = new boolean[1];
        TimePickerDialog dlg = new TimePickerDialog(ctx, new TimePickerDialog.OnTimeSetListener() {
            @Override public void onTimeSet(TimePicker view, int hourOfDay, int minute) {
                // Guard against Android 4.4.2 KitKat TimePickerDialog onStop() creating duplicate/ghost alarms
                if (done[0] || cancelled[0]) return;
                done[0] = true;
                List<AlarmItem> alarms = Prefs.getAlarms(ctx);
                AlarmItem created = new AlarmItem();
                created.hour = hourOfDay;
                created.minute = minute;
                created.enabled = true;
                created.label = "Будильник";
                alarms.add(created);
                Prefs.setAlarmsInternal(ctx, alarms);
                AlarmHelper.scheduleAlarm(ctx);
                Prefs.markConfigDirty(ctx);
                ClockLogger.log(ctx, "alarm", "ok", "Добавлен будильник", created.getTimeString());
                refresh();
                scrollView.post(new Runnable() {
                    @Override public void run() { scrollView.fullScroll(ScrollView.FOCUS_DOWN); }
                });
                if (listener != null) listener.onAlarmsChanged();
            }
        }, 7, 30, true);
        dlg.setButton(android.content.DialogInterface.BUTTON_NEGATIVE, "Отмена",
                new android.content.DialogInterface.OnClickListener() {
                    @Override public void onClick(android.content.DialogInterface d, int w) { cancelled[0] = true; }
                });
        dlg.setOnCancelListener(new android.content.DialogInterface.OnCancelListener() {
            @Override public void onCancel(android.content.DialogInterface d) { cancelled[0] = true; }
        });
        dlg.setTitle("Новый будильник");
        dlg.show();
    }

    private TextView makeText(String s, float sp, int col, boolean bold) {
        TextView tv = new TextView(getContext());
        tv.setText(s);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        tv.setTextColor(col);
        if (bold) tv.setTypeface(null, android.graphics.Typeface.BOLD);
        return tv;
    }

    private Button makePillButton(String text, int bgCol, int fgCol, float sp) {
        Button b = new Button(getContext());
        b.setText(text);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        b.setTextColor(fgCol);
        b.setAllCaps(false);
        b.setSingleLine(true);
        GradientDrawable d = new GradientDrawable();
        d.setColor(bgCol);
        d.setCornerRadius(dp(23));
        b.setBackground(d);
        b.setPadding(dp(12), dp(4), dp(12), dp(4));
        return b;
    }

    private int contrastText(int bg) {
        int r = (bg >> 16) & 0xFF;
        int g = (bg >> 8) & 0xFF;
        int b = bg & 0xFF;
        double luma = 0.299 * r + 0.587 * g + 0.114 * b;
        return luma > 155 ? 0xFF0A0E17 : 0xFFFFFFFF;
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }
}
