package dev.omalauncher.craka

import android.annotation.SuppressLint
import android.content.Context
import dev.omalauncher.BuildConfig
import java.util.Locale
import android.net.Uri
import android.os.Bundle
import android.webkit.RenderProcessGoneDetail
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.ui.Alignment
import android.webkit.CookieManager
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import dev.omalauncher.R
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

private val defaultCrmUrl = BuildConfig.CRAKA_CRM_URL
private const val CRM_VAULT_ENTRY = "crm-login"

internal fun businessLabel(context: Context): String {
    val language = context.resources.configuration.locales[0].language
    val custom = if (language == "ru") BuildConfig.CRAKA_BUSINESS_RU else BuildConfig.CRAKA_BUSINESS_EN
    return custom.ifBlank { context.getString(R.string.craka_business) }
}

internal fun crmOrigin(uri: Uri): String? {
    if (!uri.isHierarchical || !uri.scheme.equals("https", ignoreCase = true) || uri.userInfo != null) return null
    val host = uri.host?.takeIf { it.isNotBlank() }?.lowercase(Locale.ROOT) ?: return null
    val port = uri.port
    if (port !in -1..65535 || port == 0) return null
    return "https://$host" + if (port == -1 || port == 443) "" else ":$port"
}

private data class CrmLogin(val user: String = "", val password: String = "", val url: String = defaultCrmUrl) {
    val origin get() = crmOrigin(Uri.parse(url))
    fun json() = JSONObject().put("user", user).put("password", password).put("url", url)
}

class CrmActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            Column(
                Modifier.fillMaxSize().background(Backdrop).safeDrawingPadding().imePadding().padding(13.dp),
                verticalArrangement = Arrangement.spacedBy(9.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                    Action(stringResource(R.string.craka_close)) { onBackPressedDispatcher.onBackPressed() }
                    CrakaText(businessLabel(this@CrmActivity), size = 22, bold = true)
                }
                CrmScreen()
            }
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
internal fun CrmScreen() {
    val context = LocalContext.current
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    val vault = remember { Vault(context) }
    var credentials by remember { mutableStateOf<CrmLogin?>(null) }
    var edit by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf<String?>(null) }
    var canBack by remember { mutableStateOf(false) }
    var currentUrl by remember { mutableStateOf(defaultCrmUrl) }
    var web by remember { mutableStateOf<WebView?>(null) }
    var generation by remember { mutableIntStateOf(0) }
    var rendererFailed by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        try {
            credentials = withContext(Dispatchers.IO) {
                val data = vault.read(CRM_VAULT_ENTRY)
                    ?: BuildConfig.CRAKA_LEGACY_SLOT.takeIf { it.isNotBlank() }?.let(vault::read)
                if (data == null) CrmLogin() else {
                    val url = data.optString("url", defaultCrmUrl)
                    if (crmOrigin(Uri.parse(url)) == null) CrmLogin() else CrmLogin(data.optString("user"), data.optString("password"), url)
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            status = resources.getString(R.string.craka_secure_error)
            credentials = CrmLogin()
        }
    }

    BackHandler(canBack && !edit) { web?.goBack() }

    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(7.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Action(stringResource(R.string.craka_refresh), Modifier.weight(1f), enabled = credentials?.origin != null) {
                status = null
                if (rendererFailed) {
                    rendererFailed = false
                    generation++
                } else {
                    web?.reload()
                }
            }
            Action(stringResource(R.string.craka_crm_login), Modifier.weight(1.65f), enabled = credentials != null) { edit = true }
            if (BuildConfig.CRAKA_SITE_URL.isNotBlank()) {
                Action(stringResource(R.string.craka_site), Modifier.weight(1f)) { context.openWeb(BuildConfig.CRAKA_SITE_URL) }
            }
        }
        status?.let { CrakaText(it, color = Pink, maxLines = 2) }
        if (crmOrigin(Uri.parse(currentUrl)) != null) {
            Action(stringResource(R.string.craka_crm_open_browser)) { context.openWeb(currentUrl) }
        }
        val login = credentials
        val origin = login?.origin
        if (login != null && origin == null) CrakaText(stringResource(R.string.craka_crm_address_required), color = Muted)
        if (login != null && origin != null && !rendererFailed) {
            key(generation) {
                AndroidView(
                    factory = { activity ->
                        WebView(activity).apply {
                            settings.javaScriptEnabled = true
                            settings.domStorageEnabled = true
                            settings.allowFileAccess = false
                            settings.allowContentAccess = false
                            settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                            CookieManager.getInstance().setAcceptThirdPartyCookies(this, false)
                            importantForAutofill = android.view.View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
                            var attempted = false
                            webViewClient = object : WebViewClient() {
                                override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                                    if (!request.isForMainFrame || crmOrigin(request.url) == origin) return false
                                    if (request.hasGesture() && request.url.scheme.equals("https", ignoreCase = true)) {
                                        context.openWeb(request.url.toString())
                                    }
                                    return true
                                }

                                override fun onPageFinished(view: WebView, url: String) {
                                    canBack = view.canGoBack()
                                    if (crmOrigin(Uri.parse(url)) != origin) return
                                    currentUrl = url
                                    scope.launch(Dispatchers.IO) { CookieManager.getInstance().flush() }
                                    if (attempted || login.user.isBlank() || login.password.isBlank()) return
                                    attempted = true
                                    val trusted = JSONObject.quote(origin)
                                    val user = JSONObject.quote(login.user)
                                    val pass = JSONObject.quote(login.password)
                                    view.evaluateJavascript("""
                                        (() => {
                                            if (location.origin !== $trusted || window !== window.top) return false;
                                            const user = document.querySelector('input[name="username"]');
                                            const pass = document.querySelector('input[type="password"][name="password"]');
                                            if (!user || !pass || !user.form || user.form !== pass.form) return false;
                                            const form = user.form;
                                            if (new URL(form.action, location.href).origin !== location.origin ||
                                                form.method.toLowerCase() !== 'post') return false;
                                            user.value = $user; pass.value = $pass;
                                            form.requestSubmit();
                                            return true;
                                        })()
                                    """.trimIndent(), null)
                                }

                                override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
                                    status = resources.getString(R.string.craka_web_fail)
                                    rendererFailed = true
                                    canBack = false
                                    return true
                                }

                                override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
                                    if (request.isForMainFrame) status = resources.getString(R.string.craka_web_fail)
                                }

                                override fun onReceivedHttpError(view: WebView, request: WebResourceRequest, errorResponse: WebResourceResponse) {
                                    if (request.isForMainFrame) status = resources.getString(R.string.craka_web_fail)
                                }
                            }
                            web = this
                            loadUrl(login.url)
                        }
                    },
                    modifier = Modifier.fillMaxSize(),
                    onReset = null,
                    onRelease = { old ->
                        if (web === old) web = null
                        old.stopLoading()
                        old.destroy()
                    },
                )
            }
        }
    }

    if (edit) {
        val existing = credentials ?: CrmLogin()
        var login by remember { mutableStateOf(existing) }
        var error by remember { mutableStateOf<String?>(null) }
        var saving by remember { mutableStateOf(false) }

        fun persist(forget: Boolean) {
            val candidate = if (forget) CrmLogin(url = existing.url) else login.copy(url = login.url.trim())
            if (candidate.origin == null || (!forget && (candidate.user.isBlank() != candidate.password.isBlank()))) {
                error = resources.getString(R.string.craka_invalid_url)
                return
            }
            saving = true
            scope.launch {
                try {
                    withContext(Dispatchers.IO) {
                        vault.write(CRM_VAULT_ENTRY, candidate.json())
                        BuildConfig.CRAKA_LEGACY_SLOT.takeIf { it.isNotBlank() }?.let(vault::delete)
                    }
                    if (forget || candidate.origin != existing.origin) {
                        web?.stopLoading()
                        CookieManager.getInstance().removeAllCookies(null)
                        web?.clearHistory()
                    }
                    currentUrl = candidate.url
                    credentials = candidate
                    status = null
                    rendererFailed = false
                    canBack = false
                    generation++
                    edit = false
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    error = resources.getString(R.string.craka_secure_error)
                } finally {
                    saving = false
                }
            }
        }

        Dialog(onDismissRequest = { if (!saving) edit = false }, properties = androidx.compose.ui.window.DialogProperties(securePolicy = androidx.compose.ui.window.SecureFlagPolicy.SecureOn)) {
            SurfaceCard(Modifier.fillMaxWidth()) {
                CrakaText(stringResource(R.string.craka_crm_login), bold = true, size = 17)
                LabeledField(R.string.craka_crm_path, login.url) {
                    val same = crmOrigin(Uri.parse(it)) == existing.origin
                    login = if (same) login.copy(url = it) else CrmLogin(url = it)
                }
                LabeledField(R.string.craka_user, login.user) { login = login.copy(user = it) }
                LabeledField(R.string.craka_password, login.password, password = true) { login = login.copy(password = it) }
                error?.let { CrakaText(it, color = Pink) }
                Action(stringResource(R.string.craka_crm_signin), Modifier.fillMaxWidth(), highlight = true, enabled = !saving) { persist(false) }
                if (existing.origin != null) {
                    Action(stringResource(R.string.craka_crm_forget), Modifier.fillMaxWidth(), enabled = !saving) { persist(true) }
                }
            }
        }
    }
}
