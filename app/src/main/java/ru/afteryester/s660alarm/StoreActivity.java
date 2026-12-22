package ru.afteryester.s660alarm;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;

/**
 * Compatibility shim: routes directly to the new 4-tab pill-slider Menu on tab 1 ("Циферблаты").
 */
public class StoreActivity extends Activity {
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Intent i = new Intent(this, SettingsActivity.class);
        i.putExtra(SettingsActivity.EXTRA_INITIAL_TAB, 1);
        startActivity(i);
        finish();
    }
}
