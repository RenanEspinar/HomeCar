package io.homeassistant.companion.android.homecar

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.app.AlertDialog
import android.view.ContextThemeWrapper
import android.widget.ScrollView
import android.widget.Toast
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import timber.log.Timber
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import io.homeassistant.companion.android.common.data.servers.ServerManager
import java.util.function.Consumer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import me.aap.fermata.addon.web.input.HomeCarProjectionService

/**
 * Phone-only configuration for the optional parked projection experiment.
 * The Companion database remains the authority for registered server origins.
 * Never copies OAuth tokens into the experimental renderer.
 */
object HomeCarIntegration {
    private const val PREFS = "homecar_native_projection"
    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private fun servers(context: Context): ServerManager =
        EntryPointAccessors.fromApplication(
            context.applicationContext,
            Dependencies::class.java,
        ).serverManager()

    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface Dependencies {
        fun serverManager(): ServerManager
    }

    private fun validatedUrl(raw: String): String? {
        val uri = Uri.parse(raw.trim())
        if (uri.scheme != "https" || uri.host.isNullOrBlank() || uri.userInfo != null ||
            uri.query != null || uri.fragment != null
        ) return null
        return uri.toString()
    }

    @JvmStatic
    fun profile(context: Context): String = prefs(context).getString("profile", "LEGACY") ?: "LEGACY"

    @JvmStatic
    fun diagnostics(context: Context): Boolean = prefs(context).getBoolean("diagnostics", false)

    @JvmStatic
    fun resolve(context: Context, callback: Consumer<String?>): Job = CoroutineScope(Dispatchers.Main.immediate).launch {
        val p = prefs(context)
        val result = try {
            val server = servers(context).getServer()
            val raw = validatedUrl(p.getString("url", "").orEmpty())
            if (server == null || !server.connection.isRegistered || !p.getBoolean("enabled", false)) null
            else raw?.takeIf { server.connection.isFrontendUrl(it) }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
        callback.accept(result)
    }

    suspend fun show(activity: FragmentActivity) {
        try {
            showInternal(activity)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Timber.e("HomeCar settings failed: %s", e.javaClass.simpleName)
            if (!activity.isFinishing && !activity.isDestroyed) {
                Toast.makeText(activity, "HomeCar settings error: " + e.javaClass.simpleName, Toast.LENGTH_LONG).show()
            }
        }
    }

    private suspend fun showInternal(activity: FragmentActivity) {
        val server = servers(activity).getServer()
        if (activity.isFinishing || activity.isDestroyed || !activity.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) return
        val dialogContext = ContextThemeWrapper(activity, android.R.style.Theme_DeviceDefault_Dialog_Alert)
        if (server == null || !server.connection.isRegistered) {
            AlertDialog.Builder(dialogContext).setTitle("HomeCar")
                .setMessage("Register a Home Assistant server in Companion first.")
                .setPositiveButton(android.R.string.ok, null).show()
            return
        }
        val p = prefs(activity)
        val layout = LinearLayout(dialogContext).apply {
            orientation = LinearLayout.VERTICAL
            val pad = (20 * resources.displayMetrics.density).toInt()
            setPadding(pad, pad / 2, pad, 0)
        }
        val url = EditText(dialogContext).apply {
            setSingleLine(true)
            inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_URI
            hint = "HTTPS dashboard URL"
            setText(p.getString("url", server.connection.externalUrl))
        }
        layout.addView(url)
        val modes = RadioGroup(dialogContext).apply { orientation = RadioGroup.VERTICAL }
        val ids = listOf("LEGACY", "BMW", "MERCEDES")
        listOf("Touchscreen", "BMW iDrive", "Mercedes-Benz COMAND").forEachIndexed { i, label ->
            val button = RadioButton(dialogContext).apply {
                id = android.view.View.generateViewId()
                text = label
            }
            modes.addView(button)
            if (ids[i] == profile(activity)) modes.check(button.id)
        }
        if (modes.checkedRadioButtonId == -1) modes.check(modes.getChildAt(0).id)
        layout.addView(modes)
        val enable = CheckBox(dialogContext).apply {
            text = "Enable experimental dashboard service (parked lab testing only)"
            isChecked = p.getBoolean("enabled", false)
        }
        layout.addView(enable)
        val trace = CheckBox(dialogContext).apply {
            text = "Record controller event diagnostics in memory"
            isChecked = diagnostics(activity)
        }
        layout.addView(trace)

        val dialog = AlertDialog.Builder(dialogContext)
            .setTitle("HomeCar vehicle controls")
            .setMessage("The official Android Auto controls remain available. The experimental dashboard requires HTTPS on your registered server and may require a separate web login. Do not use it while driving; driving-state enforcement and OEM compatibility are not verified.")
            .setView(ScrollView(dialogContext).apply { addView(layout) })
            .setNegativeButton(android.R.string.cancel, null)
            .setNeutralButton("Share diagnostics") { _, _ ->
                try {
                    activity.startActivity(Intent.createChooser(
                        Intent(Intent.ACTION_SEND).setType("text/plain")
                            .putExtra(Intent.EXTRA_TEXT, me.aap.fermata.addon.web.input.HomeCarDiagnostics.export()),
                        "HomeCar controller diagnostics",
                    ))
                } catch (e: Exception) {
                    Timber.e("HomeCar diagnostics share failed: %s", e.javaClass.simpleName)
                    Toast.makeText(activity, "Unable to share diagnostics", Toast.LENGTH_SHORT).show()
                }
            }
            .setPositiveButton("Save", null)
            .create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val safe = validatedUrl(url.text.toString())
                if (enable.isChecked && (safe == null || !server.connection.isFrontendUrl(safe))) {
                    url.error = "Use an HTTPS URL on this registered server, without query parameters or credentials."
                    return@setOnClickListener
                }
                val selected = (0 until modes.childCount).firstOrNull { modes.getChildAt(it).id == modes.checkedRadioButtonId } ?: 0
                val component = ComponentName(activity, HomeCarProjectionService::class.java)
                try {
                    // Commit before publishing the component state; failure disables it.
                    check(p.edit().putString("url", safe.orEmpty())
                        .putString("profile", ids.getOrElse(selected) { "LEGACY" })
                        .putBoolean("enabled", enable.isChecked)
                        .putBoolean("diagnostics", trace.isChecked).commit())
                    activity.packageManager.setComponentEnabledSetting(
                        component,
                        if (enable.isChecked) PackageManager.COMPONENT_ENABLED_STATE_ENABLED
                        else PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                        PackageManager.DONT_KILL_APP,
                    )
                    if (!trace.isChecked) me.aap.fermata.addon.web.input.HomeCarDiagnostics.clear()
                    dialog.dismiss()
                } catch (e: Exception) {
                    Timber.e("HomeCar settings save failed: %s", e.javaClass.simpleName)
                    p.edit().putBoolean("enabled", false).apply()
                    enable.error = "Unable to save projection settings"
                }
            }
        }
        dialog.show()
    }
}
