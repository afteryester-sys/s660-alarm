package ru.afteryester.s660alarm;

import android.app.Activity;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.util.List;

/**
 * Built-in Watchface Store for Lenovo S660 (12 faces, categories, live previews,
 * enable/disable in carousel, instant apply).
 */
public class StoreActivity extends Activity {
    private String selectedCat = "ALL";
    private LinearLayout gridHost;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(0xFF090B10);
        root.setPadding(24, 16, 24, 16);

        // Header
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);

        TextView title = new TextView(this);
        title.setText("Стор циферблатов (12)");
        title.setTextSize(22f);
        title.setTextColor(0xFFF8FAFC);
        header.addView(title, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        Button closeBtn = pillBtn("← К часам", 0xFF1E293B, 0xFFFFFFFF);
        closeBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { finish(); }
        });
        header.addView(closeBtn);
        root.addView(header);

        // Category chips
        LinearLayout chips = new LinearLayout(this);
        chips.setOrientation(LinearLayout.HORIZONTAL);
        chips.setPadding(0, 12, 0, 12);
        String[] cats = new String[]{"ALL", "Apple", "Google", "Минимал", "Ретро", "HUD"};
        String[] labels = new String[]{"Все", "Apple", "Google", "Минимал", "Ретро", "HUD"};
        for (int i = 0; i < cats.length; i++) {
            final String cat = cats[i];
            boolean act = cat.equals(selectedCat);
            Button cb = pillBtn(labels[i], act ? 0xFFF8FAFC : 0xFF161922, act ? 0xFF090B10 : 0xFF94A3B8);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            lp.rightMargin = 8;
            cb.setTextSize(13f);
            cb.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    selectedCat = cat;
                    recreate();
                }
            });
            chips.addView(cb, lp);
        }
        root.addView(chips);

        // Scrollable 3-column grid
        ScrollView sv = new ScrollView(this);
        gridHost = new LinearLayout(this);
        gridHost.setOrientation(LinearLayout.VERTICAL);
        sv.addView(gridHost);
        root.addView(sv, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        buildGrid();
        setContentView(root);
    }

    private void buildGrid() {
        gridHost.removeAllViews();
        final SharedPreferences prefs = Prefs.get(this);
        final int activeFace = prefs.getInt(Prefs.KEY_FACE, 0);
        final List<Integer> enabled = Prefs.getEnabledFaces(this);

        LinearLayout row = null;
        int col = 0;
        for (int i = 0; i < Prefs.FACE_COUNT; i++) {
            if (!"ALL".equals(selectedCat) && !Prefs.FACE_CATEGORIES[i].equals(selectedCat)) continue;
            final int id = i;
            if (col % 3 == 0) {
                row = new LinearLayout(this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                rlp.bottomMargin = 14;
                gridHost.addView(row, rlp);
            }

            boolean isActive = (id == activeFace);
            final boolean isInCarousel = enabled.contains(id);

            LinearLayout card = new LinearLayout(this);
            card.setOrientation(LinearLayout.VERTICAL);
            GradientDrawable bg = new GradientDrawable();
            bg.setColor(0xFF141720);
            bg.setCornerRadius(14f);
            bg.setStroke(isActive ? 3 : 1, isActive ? 0xFFF8FAFC : 0xFF272C3A);
            card.setBackground(bg);
            card.setPadding(8, 8, 8, 10);

            ClockCanvasView thumb = new ClockCanvasView(this);
            thumb.isStoreThumb = true;
            thumb.forcedFaceId = id;
            card.addView(thumb, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 130));

            TextView name = new TextView(this);
            name.setText(Prefs.FACE_NAMES[id]);
            name.setTextSize(14f);
            name.setTextColor(0xFFF1F5F9);
            name.setPadding(4, 8, 4, 2);
            card.addView(name);

            TextView catTv = new TextView(this);
            catTv.setText(Prefs.FACE_CATEGORIES[id]);
            catTv.setTextSize(11f);
            catTv.setTextColor(0xFF64748B);
            catTv.setPadding(4, 0, 4, 6);
            card.addView(catTv);

            LinearLayout btns = new LinearLayout(this);
            btns.setOrientation(LinearLayout.HORIZONTAL);

            Button applyBtn = pillBtn(isActive ? "Активен" : "Выбрать",
                    isActive ? 0xFFF8FAFC : 0xFF2563EB, isActive ? 0xFF090B10 : 0xFFFFFFFF);
            applyBtn.setTextSize(12f);
            applyBtn.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    prefs.edit().putInt(Prefs.KEY_FACE, id).putBoolean(Prefs.KEY_NIGHT_MODE, false).commit();
                    if (!enabled.contains(id)) {
                        enabled.add(id);
                        Prefs.setEnabledFaces(StoreActivity.this, enabled);
                    }
                    finish();
                }
            });
            btns.addView(applyBtn, new LinearLayout.LayoutParams(0, 44, 1.1f));

            Button toggleBtn = pillBtn(isInCarousel ? "✓ В ленте" : "+ В ленту",
                    0xFF1F2432, isInCarousel ? 0xFF34D399 : 0xFF94A3B8);
            toggleBtn.setTextSize(11f);
            LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0, 44, 0.9f);
            tlp.leftMargin = 6;
            toggleBtn.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    List<Integer> cur = Prefs.getEnabledFaces(StoreActivity.this);
                    if (cur.contains(id)) {
                        if (cur.size() > 1) cur.remove(Integer.valueOf(id));
                    } else {
                        cur.add(id);
                    }
                    Prefs.setEnabledFaces(StoreActivity.this, cur);
                    buildGrid();
                }
            });
            btns.addView(toggleBtn, tlp);

            card.addView(btns);

            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
            clp.rightMargin = (col % 3 < 2) ? 12 : 0;
            row.addView(card, clp);
            col++;
        }

        // Fill remaining columns in last row for clean alignment
        while (row != null && col % 3 != 0) {
            View spacer = new View(this);
            LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(0, 1, 1f);
            slp.rightMargin = (col % 3 < 2) ? 12 : 0;
            row.addView(spacer, slp);
            col++;
        }
    }

    private Button pillBtn(String txt, int bgCol, int fgCol) {
        Button b = new Button(this);
        b.setText(txt);
        b.setTextColor(fgCol);
        b.setAllCaps(false);
        GradientDrawable d = new GradientDrawable();
        d.setColor(bgCol);
        d.setCornerRadius(10f);
        b.setBackground(d);
        b.setPadding(14, 6, 14, 6);
        return b;
    }
}
