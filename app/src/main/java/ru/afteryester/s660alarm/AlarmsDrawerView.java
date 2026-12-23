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
    private final TextView subtitleTv;
    private final LinearLayout listHost;
    private final ScrollView scrollView;
    private final Listener listener;

    private int drawerWidthPx = 360;
    private boolean open = false;
    private boolean animating = false;
    private float dragOffsetX = 0f;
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

        // Right-edge frosted glass drawer panel
        panel = new LinearLayout(context);
        panel.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable panelBg = new GradientDrawable();
        panelBg.setColor(0xF50B101B);
        float r = dp(20);
        panelBg.setCornerRadii(new float[] { r, r, 0f, 0f, 0f, 0f, r, r });
        panelBg.setStroke(Math.max(1, dp(1)), 0x38FFFFFF);
        panel.setBackground(panelBg);
        panel.setPadding(dp(16), dp(14), dp(16), dp(14));
        panel.setClickable(true);
        panel.setTranslationX(drawerWidthPx);

        // Allow swiping right on panel header/edges to dismiss smoothly
        panel.setOnTouchListener(new OnTouchListener() {
            @Override public boolean onTouch(View v, MotionEvent ev) {
                return handlePanelTouch(ev);
            }
        });

        // Header
        LinearLayout header = new LinearLayout(context);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(0, 0, 0, dp(10));

        LinearLayout titleWrap = new LinearLayout(context);
        titleWrap.setOrientation(LinearLayout.VERTICAL);
        TextView titleTv = makeText("Будильники", 20f, 0xFFF8FAFC, true);
        titleWrap.addView(titleTv);

        subtitleTv = makeText("Все выключены", 12.5f, 0xFF93C5FD, false);
        LinearLayout.LayoutParams subLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        subLp.topMargin = dp(2);
        titleWrap.addView(subtitleTv, subLp);
        header.addView(titleWrap, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        Button closeBtn = makePillButton("×", 0xFF1C2436, 0xFFE2E8F0, 20f);
        LinearLayout.LayoutParams closeLp = new LinearLayout.LayoutParams(dp(42), dp(42));
        closeBtn.setPadding(0, 0, 0, dp(2));
        closeBtn.setOnClickListener(new OnClickListener() {
            @Override public void onClick(View v) { close(); }
        });
        header.addView(closeBtn, closeLp);
        panel.addView(header);

        // Thin divider
        View div = new View(context);
        div.setBackgroundColor(0x22FFFFFF);
        LinearLayout.LayoutParams divLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 1);
        divLp.bottomMargin = dp(10);
        panel.addView(div, divLp);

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

        int accent = Prefs.getAccentColor(context);
        Button addBtn = makePillButton("+ Добавить", accent, contrastText(accent), 14f);
        addBtn.setOnClickListener(new OnClickListener() {
            @Override public void onClick(View v) { showAddAlarmPicker(); }
        });
        LinearLayout.LayoutParams addLp = new LinearLayout.LayoutParams(0, dp(46), 1f);
        addLp.rightMargin = dp(8);
        footer.addView(addBtn, addLp);

        Button fullBtn = makePillButton("Все настройки", 0xFF1E293B, 0xFFF1F5F9, 13.5f);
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

    /** Called by MainActivity when user starts dragging left from the right edge. */
    public void beginDragOpen() {
        if (open) return;
        panel.animate().cancel();
        scrim.animate().cancel();
        animating = false;
        refresh();
        setVisibility(View.VISIBLE);
        setClickable(true);
        dragOffsetX = drawerWidthPx;
        panel.setTranslationX(drawerWidthPx);
        scrim.setAlpha(0f);
    }

    /** dx is negative while pulling left from right edge. */
    public void updateDragOpen(float dx) {
        if (open) return;
        float tx = Math.max(0f, Math.min(drawerWidthPx, drawerWidthPx + dx));
        dragOffsetX = tx;
        panel.setTranslationX(tx);
        float frac = 1f - (tx / Math.max(1f, (float) drawerWidthPx));
        scrim.setAlpha(frac * 0.62f);
    }

    public void finishDragOpen(float dx) {
        if (open) return;
        float pulled = -dx;
        if (pulled > drawerWidthPx * 0.24f) {
            open();
        } else {
            close();
        }
    }

    public void open() {
        if (getVisibility() != View.VISIBLE) {
            refresh();
            setVisibility(View.VISIBLE);
            panel.setTranslationX(drawerWidthPx);
            scrim.setAlpha(0f);
        } else {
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
                .alpha(0.62f)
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
                scrim.setAlpha((1f - tx / Math.max(1f, (float) drawerWidthPx)) * 0.62f);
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
        final int accent = Prefs.getAccentColor(ctx);

        String cd = AlarmHelper.getCountdownText(ctx);
        subtitleTv.setText("Выкл".equals(cd) ? "Все будильники выключены" : ("Следующий: " + cd));
        subtitleTv.setTextColor("Выкл".equals(cd) ? 0xFF94A3B8 : accent);

        listHost.removeAllViews();
        if (alarms.isEmpty()) {
            TextView empty = makeText("Нет будильников.\nНажмите «+ Добавить» ниже.", 14f, 0xFF94A3B8, false);
            empty.setGravity(Gravity.CENTER);
            empty.setPadding(dp(12), dp(36), dp(12), dp(36));
            listHost.addView(empty);
            return;
        }

        for (int i = 0; i < alarms.size(); i++) {
            final AlarmItem item = alarms.get(i);
            final LinearLayout card = new LinearLayout(ctx);
            card.setOrientation(LinearLayout.HORIZONTAL);
            card.setGravity(Gravity.CENTER_VERTICAL);
            final GradientDrawable bg = new GradientDrawable();
            bg.setColor(item.enabled ? 0xFF172133 : 0xFF101622);
            bg.setCornerRadius(dp(14));
            bg.setStroke(Math.max(1, dp(1)), item.enabled ? accent : 0xFF232C3F);
            card.setBackground(bg);
            card.setPadding(dp(14), dp(10), dp(10), dp(10));

            LinearLayout info = new LinearLayout(ctx);
            info.setOrientation(LinearLayout.VERTICAL);
            final TextView timeTv = makeText(item.getTimeString(), 27f, item.enabled ? 0xFFF8FAFC : 0xFF64748B, true);
            info.addView(timeTv);
            final TextView metaTv = makeText(item.label + " · " + item.getDaysSummary(), 12.5f,
                    item.enabled ? 0xFFCBD5E1 : 0xFF64748B, false);
            metaTv.setSingleLine(true);
            metaTv.setEllipsize(TextUtils.TruncateAt.END);
            info.addView(metaTv);

            info.setOnClickListener(new OnClickListener() {
                @Override public void onClick(View v) { showEditAlarmPicker(alarms, item); }
            });
            card.addView(info, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

            Switch sw = new Switch(ctx);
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
                            item.getTimeString() + " " + item.label);
                    bg.setColor(isChecked ? 0xFF172133 : 0xFF101622);
                    bg.setStroke(Math.max(1, dp(1)), isChecked ? accent : 0xFF232C3F);
                    timeTv.setTextColor(isChecked ? 0xFFF8FAFC : 0xFF64748B);
                    metaTv.setTextColor(isChecked ? 0xFFCBD5E1 : 0xFF64748B);
                    String ncd = AlarmHelper.getCountdownText(ctx);
                    subtitleTv.setText("Выкл".equals(ncd) ? "Все будильники выключены" : ("Следующий: " + ncd));
                    subtitleTv.setTextColor("Выкл".equals(ncd) ? 0xFF94A3B8 : accent);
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
        TimePickerDialog dlg = new TimePickerDialog(ctx, new TimePickerDialog.OnTimeSetListener() {
            @Override public void onTimeSet(TimePicker view, int hourOfDay, int minute) {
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
        dlg.setTitle("Время будильника");
        dlg.show();
    }

    private void showAddAlarmPicker() {
        final Context ctx = getContext();
        TimePickerDialog dlg = new TimePickerDialog(ctx, new TimePickerDialog.OnTimeSetListener() {
            @Override public void onTimeSet(TimePicker view, int hourOfDay, int minute) {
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
