"""Create the full native Companion-based HomeCar checkout; never modify vendor or RC4."""
from pathlib import Path
import argparse
import json
import re
import shutil
import subprocess
from urllib.parse import urlparse

ROOT = Path(__file__).resolve().parents[2]
HERE = Path(__file__).resolve().parent
UPSTREAM = "e70fb31369d33a165907bb90a4541f75d0c0318b"
PACKAGE = "com.renanespinar.homecar.companion"
CLIENT = "https://renanespinar.github.io/HomeCar/"
CALLBACK = CLIENT + "auth-callback"
SOURCE = ROOT / "modules/web/src/main"
APP = "app/src/main/"
COMMON = "common/src/main/kotlin/io/homeassistant/companion/android/common/"

def git(cwd, *args):
    return subprocess.check_output(["git", "-C", str(cwd), *args], text=True).strip()

def replace(path, old, new):
    text = path.read_text(encoding="utf-8")
    if text.count(old) != 1:
        raise RuntimeError(f"Patch anchor mismatch in {path.name}: {old[:60]!r}")
    path.write_text(text.replace(old, new, 1), encoding="utf-8")

def note(path):
    text = path.read_text(encoding="utf-8")
    notice = "Modified for HomeCar Companion; upstream copyright and license retained."
    if path.suffix == ".xml":
        i = text.find("?>")
        marker = "<!-- " + notice + " -->\n"
        text = text[:i+2] + "\n" + marker + text[i+2:] if i >= 0 else marker + text
    elif path.suffix == ".properties":
        text = "# " + notice + "\n" + text
    else:
        text = "// " + notice + "\n" + text
    path.write_text(text, encoding="utf-8")

def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--destination", type=Path, default=ROOT/"build"/"native-companion-plus-beta5")
    parser.add_argument("--firebase-config", type=Path)
    parser.add_argument("--push-url")
    parser.add_argument("--rate-limit-url")
    args = parser.parse_args()
    own_push = all((args.firebase_config, args.push_url, args.rate_limit_url))
    if any((args.firebase_config, args.push_url, args.rate_limit_url)) and not own_push:
        parser.error("Provide all three Firebase/relay inputs or none.")
    if own_push:
        for endpoint in (args.push_url, args.rate_limit_url):
            u = urlparse(endpoint)
            if u.scheme != "https" or not u.hostname or u.username or u.password or u.query or u.fragment:
                parser.error("Push endpoints must be clean HTTPS URLs.")
            if u.hostname == "home-assistant.io" or u.hostname.endswith(".home-assistant.io"):
                parser.error("Do not use the upstream push infrastructure.")
    vendor = ROOT/"vendor"/"home-assistant-android"
    if git(vendor,"rev-parse","HEAD") != UPSTREAM:
        raise RuntimeError("Initialize the pinned Companion submodule, not an arbitrary upstream version.")
    dest = args.destination.resolve()
    if dest.exists():
        raise RuntimeError(f"Destination already exists: {dest}; choose a new empty directory.")
    dest.parent.mkdir(parents=True,exist_ok=True)
    subprocess.run(["git","clone","--no-hardlinks",str(vendor),str(dest)],check=True)
    git(dest,"checkout","-b","homecar-native-plus-beta5",UPSTREAM)
    touched = []
    def patch(rel,old,new):
        p=dest/rel
        replace(p,old,new)
        if p not in touched: touched.append(p)

    patch("build-logic/convention/src/main/kotlin/AndroidApplicationConventionPlugin.kt",
          "applicationId = APPLICATION_ID", f'applicationId = "{PACKAGE}"')
    patch("app/build.gradle.kts", '    useLibrary("android.car")',
          '    useLibrary("android.car")\n\n    defaultConfig {\n        versionName = "2.0.0-beta.5"\n        versionCode = 288\n    }')
    patch("app/build.gradle.kts", '    "fullImplementation"(libs.car.projected)',
          '    "fullImplementation"(libs.car.projected)\n    "fullImplementation"(files("libs/homecar-aauto.aar"))')
    patch(COMMON+"data/integration/impl/IntegrationRepositoryImpl.kt",
          'private const val APP_ID = "io.homeassistant.companion.android"',
          f'private const val APP_ID = "{PACKAGE}"')
    patch(COMMON+"data/integration/impl/IntegrationRepositoryImpl.kt",
          'private const val APP_NAME = "Home Assistant"',
          'private const val APP_NAME = "HomeCar+"')
    patch(COMMON+"data/authentication/impl/AuthenticationService.kt",
          'const val CLIENT_ID = "https://home-assistant.io/android"',f'const val CLIENT_ID = "{CLIENT}"')
    vm=APP+"kotlin/io/homeassistant/companion/android/onboarding/connection/ConnectionViewModel.kt"
    patch(vm,'private const val AUTH_CALLBACK_SCHEME = "homeassistant"',
          'private const val AUTH_CALLBACK_SCHEME = "https"')
    patch(vm,'private const val AUTH_CALLBACK_HOST = "auth-callback"',
          'private const val AUTH_CALLBACK_HOST = "renanespinar.github.io"')
    patch(vm,'private const val AUTH_CALLBACK = "$AUTH_CALLBACK_SCHEME://$AUTH_CALLBACK_HOST"',
          f'private const val AUTH_CALLBACK = "{CALLBACK}"')
    patch(vm,'url.scheme == AUTH_CALLBACK_SCHEME && url.host == AUTH_CALLBACK_HOST',
          'url.scheme == AUTH_CALLBACK_SCHEME && url.host == AUTH_CALLBACK_HOST && url.encodedPath == "/HomeCar/auth-callback" && (url.port == -1 || url.port == 443)')
    patch(vm,'    private val webViewClient = SuspendLazy {',
          '    private val homeCarOAuthState = java.util.UUID.randomUUID().toString()\n'
          '    private var homeCarOAuthConsumed = false\n'
          '    private val webViewClient = SuspendLazy {')
    patch(vm,'                    .addEncodedQueryParameter("redirect_uri", AUTH_CALLBACK)',
          '                    .addEncodedQueryParameter("redirect_uri", AUTH_CALLBACK)\n'
          '                    .addQueryParameter("state", homeCarOAuthState)')
    patch(vm,'            if (!code.isNullOrBlank()) {',
          '            if (!homeCarOAuthConsumed && url.getQueryParameter("state") == homeCarOAuthState && !code.isNullOrBlank()) {\n'
          '                homeCarOAuthConsumed = true')
    patch(vm,'                false // Not intercepted: Auth code missing',
          '                true // Reject incomplete, replayed or mismatched callbacks without navigating.')
    patch(vm,'        } else if (url.host != rawHttpUrl?.host) {',
          '        } else if (url.host == AUTH_CALLBACK_HOST && url.encodedPath?.startsWith("/HomeCar/auth-callback") == true) {\n'
          '            true // Never forward malformed HomeCar callbacks to external browsers.\n'
          '        } else if (url.host != rawHttpUrl?.host) {')
    # Share the phone's process-wide timer counter across both surfaces.
    timers = "private val webViewTimersManager = WebViewTimersManager()"
    patch(APP+"kotlin/io/homeassistant/companion/android/util/compose/webview/HAWebView.kt",
          timers, timers + '''

internal object HomeCarTimers {
    @JvmStatic
    fun start(view: WebView) = webViewTimersManager.onWebViewStarted(view)

    @JvmStatic
    fun stop(view: WebView) = webViewTimersManager.onWebViewStopped(view)
}''')
    client=APP+"kotlin/io/homeassistant/companion/android/util/HAWebViewClient.kt"
    patch(client,'        return request?.url?.let { onUrlIntercepted?.invoke(it, isTLSClientAuthNeeded) } ?: false',
          '''        val uri = request?.url
        if (uri?.host == "renanespinar.github.io" && uri.encodedPath?.startsWith("/HomeCar/auth-callback") == true) {
            if (request?.isForMainFrame == true) onUrlIntercepted?.invoke(uri, isTLSClientAuthNeeded)
            return true
        }
        return request?.url?.let { onUrlIntercepted?.invoke(it, isTLSClientAuthNeeded) } ?: false''')
    patch(client,'    override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {',
          '''    override fun shouldInterceptRequest(view: WebView?, request: WebResourceRequest?): WebResourceResponse? {
        val uri = request?.url
        if (uri?.host == "renanespinar.github.io" && uri.encodedPath?.startsWith("/HomeCar/auth-callback") == true) {
            // Defense in depth: never fetch our OAuth callback from the public web.
            return WebResourceResponse("text/plain", "UTF-8", 403, "Blocked", emptyMap(),
                java.io.ByteArrayInputStream(ByteArray(0)))
        }
        return super.shouldInterceptRequest(view, request)
    }

    override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {''')
    patch(APP+"AndroidManifest.xml",'android:label="@string/app_name"','android:label="@string/homecar_app_name"')
    patch(APP+"AndroidManifest.xml",'android:icon="@mipmap/ic_launcher"','android:icon="@drawable/homecar_launcher"')
    patch(APP+"AndroidManifest.xml",'android:roundIcon="@mipmap/ic_launcher_round"','android:roundIcon="@drawable/homecar_launcher"')
    settings=APP+"kotlin/io/homeassistant/companion/android/settings/SettingsFragment.kt"
    patch(settings,'        setPreferencesFromResource(R.xml.preferences, rootKey)',
          '''        setPreferencesFromResource(R.xml.preferences, rootKey)
        if (BuildConfig.FLAVOR == "full") {
            preferenceScreen?.let {
                io.homeassistant.companion.android.homecar.HomeCarIntegration.addPreferences(requireContext(), it)
            }
        }''')
    patch(settings, '(BuildConfig.FLAVOR == "full" || isAutomotive)', 'isAutomotive')
    # The projection SDK synchronously probes and creates its private cache directory during service
    # creation. Upstream StrictMode already supports narrow, logged exceptions for
    # third-party SDK disk I/O. Keep all other FailFast checks active.
    rules=APP+"kotlin/io/homeassistant/companion/android/util/IgnoreViolationRules.kt"
    patch(rules, '    IgnoreAndroidAutoServiceConnectionDiskRead,',
          '    IgnoreAndroidAutoServiceConnectionDiskRead,\n    IgnoreHomeCarProjectionSdkDiskReadWrite,')
    p=dest/rules
    with p.open("a",encoding="utf-8") as f:
        f.write("""

/** Logged exception for SDK-owned disk I/O during projection initialization. */
private data object IgnoreHomeCarProjectionSdkDiskReadWrite : IgnoreViolationRule {
    @RequiresApi(Build.VERSION_CODES.P)
    override fun shouldIgnore(violation: Violation): Boolean {
        if (violation !is DiskReadViolation && violation !is DiskWriteViolation) return false
        val stack = violation.stackTrace
        val serviceCache = stack.any {
            it.className == "com.google.android.gms.car.DynamicApiFactory" &&
                it.methodName == "getCarApiClassLoader"
        } && stack.any {
            it.className == "com.google.android.gms.car.DynamicApiFactory" &&
                it.methodName == "newCarActivityServiceProxy"
        }
        if (serviceCache) return true
        // Only SDK-owned calls above our projection activity frame; do not
        // exempt disk I/O originating in our own activity or phone code.
        val projection = stack.indexOfFirst {
            it.className == "me.aap.fermata.addon.web.input.HomeCarProjectionActivity"
        }
        if (projection < 0) return false
        val sdkFrames = stack.take(projection)
        return sdkFrames.any {
            it.className == "com.google.android.apps.auto.sdk.CarActivity"
        } && sdkFrames.any {
            it.className == "com.google.android.gearhead.appdecor.CarUiEntry" ||
                it.className == "com.google.android.apps.auto.sdk.CarUiController"
        }
    }
}
""")
    full="app/src/full/AndroidManifest.xml"
    manifest = dest/full
    content = manifest.read_text(encoding="utf-8")
    content, removed = re.subn(r'        <service\s+android:name="\.vehicle\.HaCarAppService"[^>]*>.*?</service>\s*', '\n        ', content, flags=re.S)
    if removed != 1:
        raise RuntimeError("Expected exactly one Companion car service")
    manifest.write_text(content, encoding="utf-8")
    touched.append(manifest)
    patch(full,'android:value="1"/>\n        <meta-data\n            android:name="com.google.android.gms.car.application"',
          'android:value="5"/>\n        <meta-data\n            android:name="com.google.android.gms.car.application"')
    patch(full,'        <meta-data android:name="io.sentry.auto-init" android:value="false" />',
          '''        <meta-data android:name="io.sentry.auto-init" android:value="false" />
        <service android:name="me.aap.fermata.addon.web.input.HomeCarProjectionService"
            android:intentMatchingFlags="enforceIntentFilter|allowNullAction"
            android:label="@string/homecar_projection_name"
            android:icon="@drawable/homecar_launcher"
            android:enabled="true" android:exported="true"
            tools:ignore="ExportedService,NewApi">
            <intent-filter>
                <action android:name="android.intent.action.MAIN" />
                <category android:name="com.google.android.gms.car.category.CATEGORY_PROJECTION" />
                <category android:name="com.google.android.gms.car.category.CATEGORY_PROJECTION_OEM" />
            </intent-filter>
        </service>''')
    descriptor = dest/APP/"res/xml/automotive_app_desc.xml"
    shutil.copyfile(ROOT/"fermata/src/auto/res/xml/automotive_app_desc.xml", descriptor)
    # Use local persistent websocket delivery by default until the owner provisions a relay.
    if not own_push:
        ws=APP+"kotlin/io/homeassistant/companion/android/websocket/WebsocketManager.kt"
        p=dest/ws
        text=p.read_text(encoding="utf-8")
        pattern=r'private val DEFAULT_WEBSOCKET_SETTING = if \(BuildConfig\.FLAVOR ==\s*"full"\s*\) \{\s*WebsocketSetting\.NEVER\s*\} else \{\s*WebsocketSetting\.ALWAYS\s*\}'
        text,n=re.subn(pattern,"private val DEFAULT_WEBSOCKET_SETTING = WebsocketSetting.ALWAYS",text)
        if n!=1: raise RuntimeError("WebSocket default patch mismatch")
        p.write_text(text,encoding="utf-8");touched.append(p)
        module="app/src/full/kotlin/io/homeassistant/companion/android/FullApplicationModule.kt"
        p=dest/module
        text=p.read_text(encoding="utf-8")
        start=text.index("        return MessagingTokenProvider {")
        end=text.index("\n    }",start)
        text=text[:start]+'        return MessagingTokenProvider { MessagingToken("") }'+text[end:]
        for line in ("import com.google.firebase.messaging.FirebaseMessaging\n","import kotlinx.coroutines.tasks.await\n","import timber.log.Timber\n"):
            text=text.replace(line,"")
        p.write_text(text,encoding="utf-8");touched.append(p)
        patch(full,'android:name=".notifications.FirebaseCloudMessagingService"\n            android:exported="false"',
              'android:name=".notifications.FirebaseCloudMessagingService"\n            android:enabled="false"\n            android:exported="false"')
        patch(full,'        <meta-data android:name="io.sentry.auto-init" android:value="false" />',
              '''        <meta-data android:name="io.sentry.auto-init" android:value="false" />
        <meta-data android:name="firebase_messaging_auto_init_enabled" android:value="false" />
        <meta-data android:name="firebase_analytics_collection_enabled" android:value="false" />
        <provider android:name="com.google.firebase.provider.FirebaseInitProvider" tools:node="remove" />''')
        config=json.loads((dest/".github/mock-google-services.json").read_text(encoding="utf-8"))
        for client in config["client"]:
            item=client["client_info"]["android_client_info"]
            item["package_name"]=item["package_name"].replace("io.homeassistant.companion.android",PACKAGE)
        for module_name in ("app", "wear", "automotive"):
            (dest/module_name/"google-services.json").write_text(json.dumps(config,indent=2),encoding="utf-8")
    else:
        config=json.loads(args.firebase_config.read_text(encoding="utf-8"))
        names={c["client_info"]["android_client_info"]["package_name"] for c in config.get("client",[])}
        if PACKAGE+".debug" not in names:
            raise RuntimeError("Firebase configuration must include the independent debug application ID.")
        shutil.copyfile(args.firebase_config,dest/"app/google-services.json")
        # Other upstream modules are configured by Gradle but are not distributed here.
        mock=json.loads((dest/".github/mock-google-services.json").read_text(encoding="utf-8"))
        for client in mock["client"]:
            item=client["client_info"]["android_client_info"]
            item["package_name"]=item["package_name"].replace("io.homeassistant.companion.android",PACKAGE)
        for module_name in ("wear", "automotive"):
            (dest/module_name/"google-services.json").write_text(json.dumps(mock,indent=2),encoding="utf-8")
    # Keep debug signing/package identity, but exclude LeakCanary from all distributed APKs.
    gradle_props = dest/"gradle.properties"
    with gradle_props.open("a", encoding="utf-8") as f:
        f.write("\n# HomeCar+ beta: no memory-debug launcher in distributed builds.\nnoLeakCanary=true\n")
    if gradle_props not in touched: touched.append(gradle_props)
    push=args.push_url or "https://homecar.invalid/push-disabled"
    rate=args.rate_limit_url or "https://homecar.invalid/rate-limit-disabled"
    patch("gradle.properties","homeAssistantAndroidPushUrl=https://mobile-apps.home-assistant.io/api/sendPush/android/v1",
          "homeAssistantAndroidPushUrl="+push)
    patch("gradle.properties","homeAssistantAndroidRateLimitUrl=https://mobile-apps.home-assistant.io/api/checkRateLimits",
          "homeAssistantAndroidRateLimitUrl="+rate)
    # Rebrand app_name where the upstream resources define it; retain other attribution text.
    for p in (dest/"common/src/main/res").glob("values*/strings.xml"):
        text=p.read_text(encoding="utf-8")
        result,n=re.subn(r'(<string name="app_name"[^>]*>)[^<]*(</string>)',r'\g<1>HomeCar+\g<2>',text)
        if n:
            p.write_text(result,encoding="utf-8")
            touched.append(p)
    for path in touched:
        note(path)
    shutil.copytree(HERE/"overlay",dest,dirs_exist_ok=True)
    java_dir=dest/"app/src/full/java/me/aap/fermata/addon/web/input"
    shutil.copyfile(SOURCE/"java/me/aap/fermata/addon/web/input/PressTracker.java",java_dir/"PressTracker.java")
    # Compile only the phone app; Automotive reuses full Kotlin sources and is out of scope.
    # Use a module-local copy of the projection code and exclude it from Automotive source reuse.
    # No upstream checkout files are overwritten in place.
    raw=dest/APP/"res/raw"
    raw.mkdir(parents=True,exist_ok=True)
    shutil.copyfile(SOURCE/"res/raw/homecar_controller.js",raw/"homecar_controller.js")
    drawable=dest/APP/"res/drawable"
    drawable.mkdir(parents=True,exist_ok=True)
    # HomeCar+ launcher and native splash vectors are supplied by the overlay.
    if not (drawable/"homecar_launcher.xml").is_file():
        raise RuntimeError("Missing HomeCar+ launcher artwork")
    libs=dest/"app/libs";libs.mkdir(parents=True,exist_ok=True)
    shutil.copyfile(ROOT/"fermata/lib/auto/aauto.aar",libs/"homecar-aauto.aar")
    notices=dest/APP/"assets/homecar-licenses";notices.mkdir(parents=True,exist_ok=True)
    shutil.copyfile(ROOT/"LICENSE",notices/"HomeCar-GPL-3.0.txt")
    shutil.copyfile(dest/"LICENSE.md",notices/"Companion-Apache-2.0.txt")
    (notices/"NOTICE.txt").write_text(
        "HomeCar+ is derived from Fermata (GPL-3.0) and Home Assistant Companion (Apache-2.0). "
        "Original notices and upstream dependency licenses remain in the source. "
        "Unofficial fork; no endorsement by the Home Assistant project. "
        "Source: https://github.com/RenanEspinar/HomeCar and https://github.com/home-assistant/android\n",
        encoding="utf-8")
    print("Prepared native full Companion checkout:",dest)
    print("Own FCM relay:",own_push)
    print("No APK has been built; do not distribute until validation and license review.")

if __name__=="__main__":
    main()
