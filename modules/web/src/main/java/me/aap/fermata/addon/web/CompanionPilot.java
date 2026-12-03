package me.aap.fermata.addon.web;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.BatteryManager;
import android.os.Build;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.text.InputType;
import android.util.Base64;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import androidx.appcompat.app.AlertDialog;
import org.json.JSONObject;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.URI;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.atomic.AtomicBoolean;
import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import javax.net.ssl.HttpsURLConnection;
import me.aap.fermata.BuildConfig;

/** Experimental HomeCar mobile_app bridge. All transmission requires an explicit phone UI action. */
public final class CompanionPilot {
    private static final String KEY = "homecar_companion_webhook_v1";
    private static final ExecutorService IO = Executors.newSingleThreadExecutor();
    private static final AtomicBoolean BUSY = new AtomicBoolean();
    private CompanionPilot() {}

    public static void show(Activity activity, String configuredUrl) {
        if (activity.isFinishing() || activity.isDestroyed()) return;
        final String origin;
        try {
            URI u = new URI(configuredUrl);
            if (!"https".equalsIgnoreCase(u.getScheme()) || u.getHost() == null ||
                    u.getUserInfo() != null || WebBrowserAddon.isWelcome(configuredUrl))
                throw new IllegalArgumentException();
            origin = new URI("https", null, u.getHost(), u.getPort(), null, null, null).toString();
        } catch (Exception e) {
            message(activity, "Companion experimental",
                    "Save your own HTTPS Home Assistant server first. HTTP and the welcome page are not supported by this pilot.");
            return;
        }
        SharedPreferences p = prefs(activity);
        boolean registered = origin.equals(p.getString("origin", "")) && p.contains("sealed_webhook");
        String info = registered ?
                "Registered on this server. Send battery data manually or remove the local registration." :
                "Register this phone as a separate HomeCar mobile_app device. Only device metadata and battery data are sent. Use a dedicated test account. A temporary access token is required for registration and is never saved.";
        new AlertDialog.Builder(activity).setTitle("HomeCar Companion — experimental")
                .setMessage(info + "\n\nServer: " + origin)
                .setNegativeButton(android.R.string.cancel, null)
                .setNeutralButton(registered ? "Forget locally" : "Register", (d,w) -> {
                    if (registered) {
                        if (BUSY.get()) { message(activity, "Companion", "A request is running."); return; }
                        p.edit().remove("origin").remove("sealed_webhook").remove("iv").apply();
                        message(activity, "Companion", "Local credential removed. Delete the Mobile App integration in Home Assistant separately if desired.");
                    } else registerDialog(activity, origin);
                })
                .setPositiveButton(registered ? "Send battery" : "Close", (d,w) -> {
                    if (registered) run(activity, () -> syncBattery(activity.getApplicationContext(), origin));
                }).show();
    }

    private static void registerDialog(Activity a, String origin) {
        EditText token = new EditText(a);
        token.setSingleLine(true);
        token.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        token.setHint("Home Assistant access token");
        LinearLayout body = new LinearLayout(a);
        body.setOrientation(LinearLayout.VERTICAL);
        int pad = (int)(20 * a.getResources().getDisplayMetrics().density);
        body.setPadding(pad, pad, pad, 0);
        TextView note = new TextView(a);
        note.setText("Create a temporary long-lived access token from your Home Assistant test user's profile. It is sent only to the HTTPS server shown below and not stored. Revoke it after registration.\n\n" + origin);
        body.addView(note);
        body.addView(token);
        AlertDialog dialog = new AlertDialog.Builder(a).setTitle("Register phone").setView(body)
                .setNegativeButton(android.R.string.cancel, null).setPositiveButton("Register", null).create();
        dialog.setOnShowListener(d -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String t = token.getText().toString().trim();
            if (t.isEmpty()) { token.setError("Token required"); return; }
            token.setText("");
            dialog.dismiss();
            run(a, () -> register(a.getApplicationContext(), origin, t));
        }));
        dialog.show();
    }

    private static String register(Context c, String origin, String token) throws Exception {
        SharedPreferences p = prefs(c);
        String id = p.getString("device_id", null);
        if (id == null) {
            id = UUID.randomUUID().toString();
            if (!p.edit().putString("device_id", id).commit()) throw new IOException("Unable to store device ID");
        }
        JSONObject data = new JSONObject()
                .put("device_id", id).put("app_id", c.getPackageName())
                .put("app_name", "HomeCar Companion Experimental").put("app_version", BuildConfig.VERSION_NAME)
                .put("device_name", "HomeCar " + Build.MODEL).put("manufacturer", Build.MANUFACTURER)
                .put("model", Build.MODEL).put("os_name", "Android").put("os_version", Build.VERSION.RELEASE)
                .put("supports_encryption", false);
        JSONObject result = post(origin + "/api/mobile_app/registrations", token, data, 201);
        String webhook = result.getString("webhook_id");
        if (!webhook.matches("[A-Za-z0-9_-]{8,256}")) throw new IOException("Invalid webhook");
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.ENCRYPT_MODE, key());
        cipher.updateAAD(origin.getBytes(StandardCharsets.UTF_8));
        byte[] sealed = cipher.doFinal(webhook.getBytes(StandardCharsets.UTF_8));
        if (!p.edit().putString("origin",origin)
                .putString("iv",Base64.encodeToString(cipher.getIV(),Base64.NO_WRAP))
                .putString("sealed_webhook",Base64.encodeToString(sealed,Base64.NO_WRAP)).commit())
            throw new IOException("Unable to store registration");
        return "Phone registered. " + syncBattery(c, origin);
    }

    private static String syncBattery(Context c, String origin) throws Exception {
        SharedPreferences p = prefs(c);
        if (!origin.equals(p.getString("origin",""))) throw new IOException("Registration mismatch");
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.DECRYPT_MODE,key(),new GCMParameterSpec(128, Base64.decode(p.getString("iv",""),Base64.NO_WRAP)));
        cipher.updateAAD(origin.getBytes(StandardCharsets.UTF_8));
        String webhook = new String(cipher.doFinal(Base64.decode(p.getString("sealed_webhook",""),Base64.NO_WRAP)),StandardCharsets.UTF_8);
        if (!webhook.matches("[A-Za-z0-9_-]{8,256}")) throw new IOException("Invalid webhook");
        BatteryManager bm = (BatteryManager)c.getSystemService(Context.BATTERY_SERVICE);
        if (bm == null) throw new IOException("Battery service unavailable");
        int level = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY);
        if (level < 0 || level > 100) throw new IOException("Battery value unavailable");
        // Registration is idempotent; send current state and attributes.
        JSONObject battery = new JSONObject().put("type","sensor").put("unique_id","battery_level")
                .put("name","Battery level").put("state",level).put("device_class","battery")
                .put("unit_of_measurement","%").put("state_class","measurement")
                .put("entity_category","diagnostic").put("icon","mdi:battery")
                .put("attributes",new JSONObject().put("charging",bm.isCharging()));
        JSONObject reply = post(origin + "/api/webhook/" + webhook,null,
                new JSONObject().put("type","register_sensor").put("data",battery),200,201);
        if (!reply.optBoolean("success",false)) throw new IOException("Sensor not acknowledged");
        return "Battery sent: " + level + "%";
    }

    private static SecretKey key() throws Exception {
        KeyStore store = KeyStore.getInstance("AndroidKeyStore");
        store.load(null);
        if (!store.containsAlias(KEY)) {
            KeyGenerator gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES,"AndroidKeyStore");
            gen.init(new KeyGenParameterSpec.Builder(KEY,KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build());
            gen.generateKey();
        }
        return (SecretKey)store.getKey(KEY,null);
    }

    private static JSONObject post(String url, String token, JSONObject payload, int... expected) throws Exception {
        HttpsURLConnection conn = (HttpsURLConnection)new URL(url).openConnection();
        try {
            conn.setConnectTimeout(12000);
            conn.setReadTimeout(12000);
            conn.setInstanceFollowRedirects(false);
            conn.setRequestMethod("POST");
            conn.setRequestProperty("Content-Type","application/json");
            conn.setRequestProperty("Accept","application/json");
            if (token != null) conn.setRequestProperty("Authorization","Bearer " + token);
            conn.setDoOutput(true);
            byte[] bytes = payload.toString().getBytes(StandardCharsets.UTF_8);
            conn.setFixedLengthStreamingMode(bytes.length);
            try (var output = conn.getOutputStream()) { output.write(bytes); }
            int status = conn.getResponseCode();
            boolean valid = false;
            for (int e : expected) if (status == e) valid = true;
            if (!valid) throw new HttpFailure(status);
            try (var input = conn.getInputStream(); var result = new ByteArrayOutputStream()) {
                byte[] buffer = new byte[4096];
                int n;
                while ((n = input.read(buffer)) != -1) {
                    if (result.size() + n > 65536) throw new IOException("Response too large");
                    result.write(buffer,0,n);
                }
                return new JSONObject(new String(result.toByteArray(),StandardCharsets.UTF_8));
            }
        } finally { conn.disconnect(); }
    }

    private static final class HttpFailure extends IOException {
        final int status;
        HttpFailure(int status) { this.status = status; }
    }
    private interface Task { String execute() throws Exception; }
    private static void run(Activity a, Task task) {
        if (!BUSY.compareAndSet(false,true)) { message(a,"Companion","A request is already running."); return; }
        IO.execute(() -> {
            String result;
            try { result = task.execute(); }
            catch (HttpFailure e) { result = "Request rejected (HTTP " + e.status + "). Check the server and registration."; }
            catch (Exception e) { result = "Request failed (" + e.getClass().getSimpleName() + "). Check HTTPS, permissions and server configuration."; }
            finally { BUSY.set(false); }
            String text = result;
            a.runOnUiThread(() -> message(a,"HomeCar Companion",text));
        });
    }
    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("homecar_companion_pilot",Context.MODE_PRIVATE);
    }
    private static void message(Activity a,String title,String text) {
        if (!a.isFinishing() && !a.isDestroyed())
            new AlertDialog.Builder(a).setTitle(title).setMessage(text).setPositiveButton(android.R.string.ok,null).show();
    }
}
