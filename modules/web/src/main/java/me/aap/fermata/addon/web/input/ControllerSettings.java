package me.aap.fermata.addon.web.input;

import android.content.Context;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.TextView;
import androidx.appcompat.widget.SwitchCompat;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.view.ContextThemeWrapper;
import me.aap.fermata.addon.web.R;
import static me.aap.fermata.addon.web.input.InputPolicy.*;

public final class ControllerSettings {
    private ControllerSettings() {}

    public static void show(Context context) {
        Context ctx = new ContextThemeWrapper(context, androidx.appcompat.R.style.Theme_AppCompat_Dialog_Alert);
        ControllerConfig config = new ControllerConfig(ctx);
        LinearLayout fields = column(ctx);
        RadioGroup modes = new RadioGroup(ctx);
        modes.setOrientation(RadioGroup.VERTICAL);
        Profile[] profiles = {Profile.LEGACY, Profile.BMW, Profile.MERCEDES};
        String[] labels = {ctx.getString(R.string.homecar_touch), "BMW iDrive", "Mercedes-Benz COMAND"};
        int selected = 0;
        for (int i = 0; i < profiles.length; i++) {
            RadioButton b = new RadioButton(ctx);
            b.setId(android.view.View.generateViewId());
            b.setText(labels[i]);
            b.setTextColor(Color.WHITE);
            b.setButtonTintList(ColorStateList.valueOf(0xff8ab4f8));
            b.setMinHeight(dp(ctx, 52));
            modes.addView(b);
            if (config.profile == profiles[i]) selected = i;
        }
        modes.check(modes.getChildAt(selected).getId());
        fields.addView(modes);
        TextView description = new TextView(ctx);
        description.setText(R.string.homecar_controller_help);
        description.setTextColor(0xffb8c8d8);
        description.setPadding(0, dp(ctx, 12), 0, dp(ctx, 16));
        fields.addView(description);
        Button advanced = new Button(ctx);
        advanced.setAllCaps(false);
        advanced.setText(R.string.homecar_advanced);
        advanced.setTextColor(Color.WHITE);
        advanced.setBackgroundTintList(ColorStateList.valueOf(0xff28445b));
        fields.addView(advanced);
        advanced.setOnClickListener(v -> diagnostics(ctx, config));
        ScrollView scroll = new ScrollView(ctx);
        scroll.addView(fields);
        new AlertDialog.Builder(ctx).setTitle(R.string.homecar_vehicle_control).setView(scroll)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(R.string.home_car_server_save, (d, which) -> {
                    int index = modes.indexOfChild(modes.findViewById(modes.getCheckedRadioButtonId()));
                    if (index >= 0 && index < profiles.length)
                        config.prefs.edit().putString("profile", profiles[index].name())
                                .putString("strategy", Strategy.DOM.name()).putBoolean("rail", false).apply();
                }).show();
    }

    private static void diagnostics(Context ctx, ControllerConfig config) {
        LinearLayout fields = column(ctx);
        SwitchCompat trace = new SwitchCompat(ctx);
        trace.setText(R.string.controller_diagnostics);
        trace.setTextColor(Color.WHITE);
        trace.setChecked(config.prefs.getBoolean("diagnostics", false));
        trace.setOnCheckedChangeListener((v, on) -> {
            ControllerTrace.clear();
            config.prefs.edit().putBoolean("diagnostics", on).apply();
        });
        fields.addView(trace);
        Button report = new Button(ctx);
        report.setAllCaps(false);
        report.setText(R.string.controller_export);
        report.setTextColor(Color.WHITE);
        report.setBackgroundTintList(ColorStateList.valueOf(0xff28445b));
        fields.addView(report);
        report.setOnClickListener(v -> {
            String csv = ControllerTrace.export();
            new AlertDialog.Builder(ctx).setTitle(R.string.controller_export).setMessage(csv)
                    .setNegativeButton(android.R.string.cancel, null)
                    .setPositiveButton(R.string.controller_share, (d, i) -> ctx.startActivity(
                            Intent.createChooser(new Intent(Intent.ACTION_SEND).setType("text/plain")
                                    .putExtra(Intent.EXTRA_TEXT, csv), ctx.getText(R.string.controller_share)))).show();
        });
        new AlertDialog.Builder(ctx).setTitle(R.string.homecar_advanced).setView(fields)
                .setPositiveButton(android.R.string.ok, null).show();
    }

    private static int dp(Context ctx, int n) {
        return Math.round(n * ctx.getResources().getDisplayMetrics().density);
    }

    private static LinearLayout column(Context ctx) {
        LinearLayout layout = new LinearLayout(ctx);
        layout.setOrientation(LinearLayout.VERTICAL);
        int padding = dp(ctx, 20);
        layout.setPadding(padding, dp(ctx, 12), padding, dp(ctx, 12));
        return layout;
    }
}
