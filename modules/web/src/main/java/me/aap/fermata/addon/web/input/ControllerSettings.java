package me.aap.fermata.addon.web.input;

import android.content.Context;
import android.content.Intent;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import androidx.appcompat.widget.SwitchCompat;
import android.widget.TextView;
import androidx.appcompat.app.AlertDialog;
import android.view.KeyEvent;
import me.aap.fermata.addon.web.R;
import static me.aap.fermata.addon.web.input.InputPolicy.*;

/** Phone UI. Changing a controller preference never saves or reloads the server URL. */
public final class ControllerSettings {
	private ControllerSettings() {}
	public static void show(Context ctx) {
		ControllerConfig config = new ControllerConfig(ctx);
		LinearLayout fields = column(ctx);
		ScrollView scroll = new ScrollView(ctx);
		scroll.addView(fields);
		Button profile = button(fields, "");
		Button strategy = button(fields, "");
		Button output = button(fields, "");
		String[] profiles = ctx.getResources().getStringArray(R.array.controller_profiles);
		String[] strategies = ctx.getResources().getStringArray(R.array.controller_strategies);
		Runnable refresh = () -> {
			config.read();
			profile.setText(ctx.getString(R.string.controller_profile, profiles[config.profile.ordinal()]));
			strategy.setText(ctx.getString(R.string.controller_strategy, strategies[config.strategy.ordinal()]));
			output.setText(ctx.getString(R.string.controller_output, KeyEvent.keyCodeToString(config.customKey)));
			output.setVisibility(config.strategy == Strategy.CUSTOM_KEY ? Button.VISIBLE : Button.GONE);
		};
		refresh.run();
		profile.setOnClickListener(v -> new AlertDialog.Builder(ctx).setItems(profiles, (d, i) -> {
			config.prefs.edit().putString("profile", Profile.values()[i].name()).apply();
			refresh.run();
		}).show());
		strategy.setOnClickListener(v -> new AlertDialog.Builder(ctx).setItems(strategies, (d, i) -> {
			config.prefs.edit().putString("strategy", Strategy.values()[i].name()).apply();
			refresh.run();
		}).show());
		int[] keys = {KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER,
				KeyEvent.KEYCODE_SPACE, KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_BUTTON_1};
		String[] labels = new String[keys.length];
		for (int i=0; i<keys.length; i++) labels[i] = KeyEvent.keyCodeToString(keys[i]);
		output.setOnClickListener(v -> new AlertDialog.Builder(ctx).setItems(labels, (d, i) -> {
			config.prefs.edit().putInt("output", keys[i]).apply();
			refresh.run();
		}).show());
		SwitchCompat rail = toggle(fields, R.string.controller_rail, config.prefs.getBoolean("rail",false));
		rail.setOnCheckedChangeListener((v,on) -> config.prefs.edit().putBoolean("rail",on).apply());
		button(fields, ctx.getString(R.string.controller_calibrate)).setOnClickListener(v ->
				new AlertDialog.Builder(ctx).setMessage(R.string.controller_parked)
					.setNegativeButton(android.R.string.cancel,null)
					.setPositiveButton(R.string.controller_start, (d,i) -> wizard(ctx,config, refresh)).show());
		SwitchCompat trace = toggle(fields, R.string.controller_diagnostics, config.prefs.getBoolean("diagnostics", false));
		trace.setOnCheckedChangeListener((v,on) -> {
			ControllerTrace.clear();
			config.prefs.edit().putBoolean("diagnostics",on).apply();
		});
		button(fields, ctx.getString(R.string.controller_export)).setOnClickListener(v -> {
			String report = ControllerTrace.export();
			new AlertDialog.Builder(ctx).setTitle(R.string.controller_export).setMessage(report)
					.setNegativeButton(android.R.string.cancel,null)
					.setPositiveButton(R.string.controller_share,(d,i) -> ctx.startActivity(
							Intent.createChooser(new Intent(Intent.ACTION_SEND).setType("text/plain")
									.putExtra(Intent.EXTRA_TEXT, report), ctx.getText(R.string.controller_share)))).show();
		});
		new AlertDialog.Builder(ctx).setTitle(R.string.controller_title).setView(scroll)
				.setPositiveButton(android.R.string.ok,null).show();
	}

	private static void wizard(Context ctx, ControllerConfig config, Runnable refresh) {
		CalibrationSession.begin();
		LinearLayout content = column(ctx);
		TextView status = new TextView(ctx);
		content.addView(status);
		Button skip = button(content, ctx.getString(R.string.controller_skip));
		AlertDialog dialog = new AlertDialog.Builder(ctx).setTitle(R.string.controller_calibrate)
				.setView(content).setNegativeButton(android.R.string.cancel,null)
				.setPositiveButton(R.string.controller_save,(d,i) -> {
					Calibration cal = CalibrationSession.current;
					if (cal != null && cal.confirmed) {
						config.saveCalibration(cal.learned);
						if (!cal.learned.containsValue(Command.CONFIRM) || !cal.learned.containsValue(Command.NEXT))
							config.prefs.edit().putBoolean("rail", true).apply();
						refresh.run();
					}
				}).create();
		Runnable update = () -> {
			Calibration cal = CalibrationSession.current;
			if (cal == null) { dialog.dismiss(); return; }
			status.setText(cal.prompt(ctx));
			skip.setEnabled(!cal.testing());
			dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(cal.confirmed);
		};
		skip.setOnClickListener(v -> {
			Calibration cal = CalibrationSession.current;
			if (cal != null && !cal.testing()) {
				cal.step++;
				cal.feedback = 0;
				CalibrationSession.changed();
			}
		});
		dialog.setOnDismissListener(d -> {
			CalibrationSession.forget(update);
			CalibrationSession.stop();
		});
		dialog.show();
		CalibrationSession.observe(update);
		update.run();
	}
	private static LinearLayout column(Context ctx) {
		LinearLayout result = new LinearLayout(ctx);
		result.setOrientation(LinearLayout.VERTICAL);
		int pad = Math.round(16 * ctx.getResources().getDisplayMetrics().density);
		result.setPadding(pad,pad,pad,pad);
		return result;
	}
	private static Button button(LinearLayout parent, String label) {
		Button button = new Button(parent.getContext());
		button.setText(label);
		parent.addView(button);
		return button;
	}
	private static SwitchCompat toggle(LinearLayout parent, int label, boolean checked) {
		SwitchCompat button = new SwitchCompat(parent.getContext());
		button.setText(label);
		button.setChecked(checked);
		parent.addView(button);
		return button;
	}
}
