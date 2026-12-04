package io.homeassistant.companion.android.homecar

import android.annotation.SuppressLint
import android.content.Context
import android.net.Uri
import android.webkit.WebView
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import io.homeassistant.companion.android.common.data.authentication.SessionState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONObject
import timber.log.Timber

/**
 * Only the registered server's top-level HTTPS document can request short-lived
 * native access tokens. No generic JavascriptInterface or refresh token exposure.
 * The reply proxy targets the requesting document rather than a later navigation.
 */
class ProjectionAuthBridge(
    context: Context,
    private val config: HomeCarIntegration.ProjectionConfig,
    private val origin: String,
) {
    private val app = context.applicationContext
    private val scope = CoroutineScope(Dispatchers.Main.immediate + SupervisorJob())
    private val mutex = Mutex()
    private var closed = false

    private fun sameOrigin(uri: Uri): Boolean {
        val expected = Uri.parse(origin)
        return uri.scheme == "https" && uri.userInfo == null &&
            uri.host?.equals(expected.host, ignoreCase = true) == true &&
            (if (uri.port == -1) 443 else uri.port) == (if (expected.port == -1) 443 else expected.port)
    }

    @SuppressLint("RequiresFeature")
    fun attach(view: WebView): Boolean {
        if (closed || !sameOrigin(Uri.parse(config.url)) ||
            !WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER) ||
            !WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)
        ) return false
        val origins = setOf(origin)
        WebViewCompat.addWebMessageListener(view, "homeCarNativeAuth", origins) { _, message, source, main, reply ->
            if (closed || !main || !sameOrigin(source)) return@addWebMessageListener
            val raw = message.data ?: return@addWebMessageListener
            if (raw.length > 2048) return@addWebMessageListener
            val envelope = try { JSONObject(raw) } catch (_: Exception) { return@addWebMessageListener }
            val payload = envelope.optJSONObject("payload") ?: return@addWebMessageListener
            // Refuse projection-triggered revocation of the phone's session.
            if (envelope.optString("type") == "revokeExternalAuth" &&
                payload.optString("callback") == "externalAuthRevokeToken"
            ) {
                reply.postMessage("""{"kind":"revoke","ok":false}""")
                return@addWebMessageListener
            }
            if (envelope.optString("type") != "getExternalAuth" ||
                payload.optString("callback") != "externalAuthSetToken"
            ) return@addWebMessageListener
            val force = payload.optBoolean("force", false)
            scope.launch {
                val result = mutex.withLock {
                    withContext(Dispatchers.IO) { retrieve(force) }
                }
                if (!closed) {
                    try {
                        val response = JSONObject().put("kind", "auth").put("ok", result != null)
                        if (result != null) response.put("token", JSONObject(result))
                        reply.postMessage(response.toString())
                    } catch (_: Exception) {
                        Timber.w("HomeCar auth reply unavailable")
                    }
                }
            }
        }
        WebViewCompat.addDocumentStartJavaScript(view, SCRIPT, origins)
        return true
    }

    private suspend fun retrieve(force: Boolean): String? {
        return try {
            val manager = HomeCarIntegration.servers(app)
            val server = manager.getServer() ?: return null
            if (server.id != config.serverId || !server.connection.isRegistered ||
                !server.connection.isFrontendUrl(config.url)
            ) return null
            val auth = manager.authenticationRepository(config.serverId)
            if (auth.isLockEnabledRaw() || auth.getSessionState() != SessionState.CONNECTED) return null
            val raw = JSONObject(auth.retrieveExternalAuthentication(force))
            // Enforce the response contract at the native boundary, even if
            // upstream changes its external-auth response in the future.
            val token = raw.optString("access_token", "")
            val expires = raw.optLong("expires_in", -1L)
            if (token.isBlank() || expires <= 0L) return null
            // A refresh can suspend; re-check the selected server and lock.
            val current = manager.getServer() ?: return null
            if (current.id != config.serverId || !current.connection.isRegistered ||
                !current.connection.isFrontendUrl(config.url) ||
                auth.isLockEnabledRaw() || auth.getSessionState() != SessionState.CONNECTED
            ) return null
            JSONObject().put("access_token", token).put("expires_in", expires).toString()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Timber.w("HomeCar native auth failed: %s", e.javaClass.simpleName)
            null
        }
    }

    fun close() {
        closed = true
        scope.cancel()
    }

    private companion object {
        val SCRIPT = """
            (() => {
                if (window.top !== window || !window.homeCarNativeAuth) return;
                const bridge = window.homeCarNativeAuth;
                bridge.onmessage = event => {
                    let result;
                    try { result = JSON.parse(event.data); } catch (_) { return; }
                    if (result.kind === "auth" && typeof window.externalAuthSetToken === "function") {
                        if (result.ok) window.externalAuthSetToken(true, result.token);
                        else window.externalAuthSetToken(false);
                    } else if (result.kind === "revoke" && typeof window.externalAuthRevokeToken === "function") {
                        window.externalAuthRevokeToken(false);
                    }
                };
                // ExternalMessaging.attach() awaits config/get before requesting a token.
                // Advertise only the capabilities implemented in this projection.
                const bus = (msg) => {
                    if (!msg || !Number.isSafeInteger(msg.id)) return;
                    if (msg.type === "config/get") {
                        const response = {
                            id: msg.id, type: "result", success: true,
                            result: {hasSplashscreen:false, hasSettingsScreen:false, hasSidebar:false}
                        };
                        queueMicrotask(() => {
                            if (typeof window.externalBus === "function") window.externalBus(response);
                        });
                    } else if (["entity/add_to/get_actions", "matter/share_device", "webrtc/stream/start"].includes(msg.type)) {
                        const response = {id:msg.id,type:"result",success:false,
                            error:{code:"unsupported",message:"Not supported in HomeCar projection"}};
                        queueMicrotask(() => {
                            if (typeof window.externalBus === "function") window.externalBus(response);
                        });
                    }
                };
                const send = (raw) => {
                    try {
                        const msg = JSON.parse(raw);
                        if (msg.type === "getExternalAuth" || msg.type === "revokeExternalAuth")
                            bridge.postMessage(JSON.stringify(msg));
                        else if (msg.type === "externalBus") bus(msg.payload);
                    } catch (_) {}
                };
                window.externalAppV2 = { postMessage: send };
                window.externalApp = {
                    getExternalAuth: raw => send(JSON.stringify({type:"getExternalAuth", payload:JSON.parse(raw)})),
                    revokeExternalAuth: raw => send(JSON.stringify({type:"revokeExternalAuth", payload:JSON.parse(raw)})),
                    externalBus: raw => { try { bus(JSON.parse(raw)); } catch (_) {} }
                };
            })();
        """.trimIndent()
    }
}
