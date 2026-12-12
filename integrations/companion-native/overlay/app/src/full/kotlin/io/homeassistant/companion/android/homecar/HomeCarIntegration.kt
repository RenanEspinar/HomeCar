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
import java.util.function.Consumer
import android.content.res.Configuration
import android.content.res.Resources
import io.homeassistant.companion.android.common.data.prefs.PrefsRepository
import io.homeassistant.companion.android.common.data.prefs.NightModeTheme
import io.homeassistant.companion.android.common.data.authentication.SessionState
import io.homeassistant.companion.android.R
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber
import me.aap.fermata.addon.web.input.ResumePolicy

object HomeCarIntegration {
    private const val PREFS = "homecar_native_projection"
    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private fun dependencies(context: Context): Dependencies =
        EntryPointAccessors.fromApplication(context.applicationContext, Dependencies::class.java)
    internal fun servers(context: Context): ServerManager = dependencies(context).serverManager()
    data class ResumeSnapshot(val key: String, val path: String, val scroll: Int, val at: Long)
    data class ProjectionConfig(val serverId: Int, val url: String, val script: String, val dark: Boolean,
        val resumeKey: String, val resume: ResumeSnapshot?)

    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface Dependencies {
        fun serverManager(): ServerManager
        fun prefsRepository(): PrefsRepository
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

    private val diagnosticWriter = java.util.concurrent.Executors.newSingleThreadExecutor()
    @Volatile private var lastResume: ResumeSnapshot? = null
    private fun resumeKey(serverId: Int, target: String): String = java.security.MessageDigest.getInstance("SHA-256")
        .digest("$serverId\n$target".toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it.toInt() and 0xff) }

    private fun readResume(context: Context, key: String): ResumeSnapshot? {
        val p = prefs(context)
        val candidate = lastResume ?: ResumeSnapshot(p.getString("resume_key", "").orEmpty(),
            p.getString("resume_path", "").orEmpty(), p.getInt("resume_scroll", 0), p.getLong("resume_at", 0))
        return candidate.takeIf { it.key == key && ResumePolicy.fresh(it.at, System.currentTimeMillis()) &&
            ResumePolicy.dashboardPath(it.path) }
    }

    @JvmStatic
    fun saveResume(context: Context, key: String, path: String, scroll: Int) {
        if (!ResumePolicy.dashboardPath(path)) return
        val snapshot = ResumeSnapshot(key, path, ResumePolicy.clampScroll(scroll), System.currentTimeMillis())
        lastResume = snapshot
        val app = context.applicationContext
        diagnosticWriter.execute {
            try {
                prefs(app).edit().putString("resume_key", snapshot.key).putString("resume_path", snapshot.path)
                    .putInt("resume_scroll", snapshot.scroll).putLong("resume_at", snapshot.at).commit()
            } catch (e: RuntimeException) { Timber.w("HomeCar resume storage unavailable: %s", e.javaClass.simpleName) }
        }
    }

    @JvmStatic
    fun recordProjectionStage(context: Context, stage: String) {
        val app = context.applicationContext
        val line = "${System.currentTimeMillis()} $stage"
        // Projection callbacks run on the host main thread; never perform blocking disk I/O there.
        diagnosticWriter.execute {
            try {
                val p = prefs(app)
                val previous = p.getString("startup_report", "").orEmpty()
                p.edit().putString("startup_report", (previous + "\n" + line).trim().takeLast(6000)).commit()
            } catch (e: RuntimeException) {
                Timber.w("HomeCar diagnostics unavailable: %s", e.javaClass.simpleName)
            }
        }
    }

    @JvmStatic
    fun profile(context: Context): String = prefs(context).getString("profile", "LEGACY") ?: "LEGACY"

    @JvmStatic
    fun diagnostics(context: Context): Boolean = prefs(context).getBoolean("diagnostics", false)

    @JvmStatic
    fun resolve(context: Context, callback: Consumer<ProjectionConfig?>): Job = CoroutineScope(Dispatchers.Main.immediate).launch {
        val app = context.applicationContext
        val result = withContext(Dispatchers.IO) {
            try {
                val manager = servers(app)
                val server = manager.getServer() ?: run { recordProjectionStage(app, "No selected server"); return@withContext null }
                if (!server.connection.isRegistered) { recordProjectionStage(app, "Server not registered"); return@withContext null }
                val auth = manager.authenticationRepository(server.id)
                // Do not silently bypass Companion's biometric/app lock.
                if (auth.isLockEnabledRaw() || auth.getSessionState() != SessionState.CONNECTED) { recordProjectionStage(app, "Session or lock policy rejected projection"); return@withContext null }
                val p = prefs(app)
                val saved = validatedUrl(p.getString("url", "").orEmpty())
                val active = validatedUrl(manager.connectionStateProvider(server.id).getExternalUrl()?.toString().orEmpty())
                    ?: validatedUrl(server.connection.externalUrl)
                val path = p.getString("dashboard_path", "/").orEmpty().ifBlank { "/" }
                val target = if (p.contains("dashboard_path") || saved == null ||
                    !server.connection.isFrontendUrl(saved)) {
                    active?.let { base ->
                        Uri.parse(base).buildUpon().encodedPath(path.takeIf(::validPath) ?: "/")
                            .clearQuery().fragment(null).build().toString()
                    }
                } else saved
                if (target == null || !server.connection.isFrontendUrl(target)) { recordProjectionStage(app, "No permitted HTTPS frontend URL"); return@withContext null }
                recordProjectionStage(app, "HTTPS frontend resolved")
                val script = app.resources.openRawResource(R.raw.homecar_controller).bufferedReader(Charsets.UTF_8).use { it.readText() }
                val dark = when (dependencies(app).prefsRepository().getCurrentNightModeTheme()) {
                    NightModeTheme.DARK -> true
                    NightModeTheme.LIGHT -> false
                    else -> Resources.getSystem().configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
                }
                val key = resumeKey(server.id, target)
                ProjectionConfig(server.id, target, script, dark, key, readResume(app, key))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                recordProjectionStage(app, "Preparation failed: ${e.javaClass.simpleName}")
                Timber.e("HomeCar projection preparation failed: %s", e.javaClass.simpleName)
                null
            }
        }
        callback.accept(result)
    }

    fun addPreferences(context: Context, group: PreferenceGroup) {
        val p = prefs(context)
        val controller = ListPreference(context).apply {
            key = "homecar_controller_profile"
            title = "HomeCar+ controller"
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
            title = "HomeCar+ dashboard path"
            dialogTitle = "Dashboard path"
            order = -99
            isPersistent = false
            text = p.getString("dashboard_path", "/")
            dialogMessage = "Use / to open your Home Assistant default dashboard, or enter a custom dashboard path."
            summaryProvider = androidx.preference.Preference.SummaryProvider<EditTextPreference> { preference ->
                val path = preference.text.orEmpty()
                if (path.isBlank() || path == "/") "Home Assistant default dashboard" else path
            }
            setOnPreferenceChangeListener { _, v ->
                val path = v.toString().trim().ifBlank { "/" }
                validPath(path) && p.edit().putString("dashboard_path", path).remove("url").commit()
            }
        }
        group.addPreference(controller)
        group.addPreference(dashboard)
        group.addPreference(androidx.preference.Preference(context).apply {
            key = "homecar_startup_report"
            title = "HomeCar+ copy startup diagnostics"
            summary = "Copies recent projection stages without URLs or tokens"
            order = -98
            isPersistent = false
            setOnPreferenceClickListener {
                val report = p.getString("startup_report", "").orEmpty().ifBlank { "No projection diagnostics recorded." }
                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                clipboard.setPrimaryClip(android.content.ClipData.newPlainText("HomeCar+ diagnostics", report))
                android.widget.Toast.makeText(context, "Diagnostics copied", android.widget.Toast.LENGTH_SHORT).show()
                true
            }
        })
    }
}
