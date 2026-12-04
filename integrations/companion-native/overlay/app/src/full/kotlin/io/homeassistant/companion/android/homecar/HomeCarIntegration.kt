package io.homeassistant.companion.android.homecar

import android.content.Context
import android.net.Uri
import androidx.preference.EditTextPreference
import androidx.preference.ListPreference
import androidx.preference.PreferenceGroup
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import io.homeassistant.companion.android.common.data.servers.ServerManager
import java.util.function.BiConsumer
import io.homeassistant.companion.android.R
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber

object HomeCarIntegration {
    private const val PREFS = "homecar_native_projection"
    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private fun servers(context: Context): ServerManager =
        EntryPointAccessors.fromApplication(context.applicationContext, Dependencies::class.java).serverManager()

    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface Dependencies {
        fun serverManager(): ServerManager
    }

    private fun validatedUrl(raw: String): String? {
        val uri = Uri.parse(raw.trim())
        if (uri.scheme != "https" || uri.host.isNullOrBlank() || uri.userInfo != null ||
            uri.query != null || uri.fragment != null) return null
        return uri.toString()
    }

    private fun validPath(raw: String): Boolean =
        raw.startsWith("/") && !raw.startsWith("//") && !raw.contains('\\') &&
            !raw.contains('?') && !raw.contains('#') && raw.none { it.isWhitespace() || it.isISOControl() }

    @JvmStatic
    fun profile(context: Context): String = prefs(context).getString("profile", "LEGACY") ?: "LEGACY"

    @JvmStatic
    fun diagnostics(context: Context): Boolean = prefs(context).getBoolean("diagnostics", false)

    @JvmStatic
    fun resolve(context: Context, callback: BiConsumer<String?, String?>): Job = CoroutineScope(Dispatchers.Main.immediate).launch {
        val app = context.applicationContext
        val result = withContext(Dispatchers.IO) {
            try {
            val manager = servers(app)
            val server = manager.getServer()
            if (server == null || !server.connection.isRegistered) null
            else {
                val p = prefs(app)
                val saved = validatedUrl(p.getString("url", "").orEmpty())
                val active = validatedUrl(manager.connectionStateProvider().getExternalUrl()?.toString().orEmpty())
                    ?: validatedUrl(server.connection.externalUrl)
                val path = p.getString("dashboard_path", "/lovelace").orEmpty()
                val target = if (p.contains("dashboard_path") || saved == null ||
                    !server.connection.isFrontendUrl(saved)) {
                    active?.let { base ->
                        val uri = Uri.parse(base)
                        uri.buildUpon().encodedPath(path.takeIf(::validPath) ?: "/lovelace")
                            .clearQuery().fragment(null).build().toString()
                    }
                } else saved
                target?.takeIf { server.connection.isFrontendUrl(it) }
            }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Timber.e("HomeCar server resolution failed: %s", e.javaClass.simpleName)
                null
            }
        }
        val script = if (result == null) null else withContext(Dispatchers.IO) {
            try {
                app.resources.openRawResource(R.raw.homecar_controller).bufferedReader(Charsets.UTF_8).use { it.readText() }
            } catch (e: Exception) {
                Timber.e("HomeCar controller resource failed: %s", e.javaClass.simpleName)
                null
            }
        }
        callback.accept(result, script)
    }

    fun addPreferences(context: Context, group: PreferenceGroup) {
        val p = prefs(context)
        val controller = ListPreference(context).apply {
            key = "homecar_controller_profile"
            title = "HomeCar controller"
            order = -100
            isPersistent = false
            entries = arrayOf("Touchscreen", "BMW iDrive", "Mercedes-Benz COMAND")
            entryValues = arrayOf("LEGACY", "BMW", "MERCEDES")
            value = profile(context).takeIf { it in listOf("LEGACY", "BMW", "MERCEDES") } ?: "LEGACY"
            summaryProvider = ListPreference.SimpleSummaryProvider.getInstance()
            setOnPreferenceChangeListener { _, v -> p.edit().putString("profile", v.toString()).commit() }
        }
        val dashboard = EditTextPreference(context).apply {
            key = "homecar_dashboard_path"
            title = "HomeCar dashboard path"
            dialogTitle = "Dashboard path"
            order = -99
            isPersistent = false
            text = p.getString("dashboard_path", "/lovelace")
            summaryProvider = EditTextPreference.SimpleSummaryProvider.getInstance()
            setOnPreferenceChangeListener { _, v ->
                val path = v.toString().trim()
                validPath(path) && p.edit().putString("dashboard_path", path).remove("url").commit()
            }
        }
        group.addPreference(controller)
        group.addPreference(dashboard)
    }
}
