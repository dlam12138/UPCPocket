package com.upcpocket.app.weizhen

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.net.http.SslError
import android.os.Message
import android.os.SystemClock
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.webkit.JsPromptResult
import android.webkit.JsResult
import android.webkit.RenderProcessGoneDetail
import android.webkit.SslErrorHandler
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import androidx.annotation.MainThread
import com.upcpocket.app.account.api.SchoolAccountReference
import com.upcpocket.app.weizhen.WeizhenCatalogNavigation.Failure
import com.upcpocket.app.weizhen.WeizhenCatalogNavigation.Page
import com.upcpocket.app.weizhen.WeizhenCatalogNavigation.Step
import java.io.ByteArrayInputStream
import kotlin.coroutines.resume
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.job
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject

/** The course catalog, AI course and knowledge graph are read from visible official pages. */
@MainThread
internal class WeizhenCourseSync(
    private val context: Context,
    private val repository: WeizhenTodoRepository,
    private val owner: SchoolAccountReference,
    private val profile: WeizhenBrowserProfile,
    private val activePage: () -> Boolean,
    private val onClose: ((Boolean) -> Unit) -> Unit,
) {
    val browserView = WeizhenBrowserFrame(context)
    private val phase = MutableStateFlow<WeizhenSyncPhase>(WeizhenSyncPhase.OpeningDirectory)
    val state = phase.asStateFlow()

    private val catalogReady = Channel<Unit>(Channel.CONFLATED)
    private val courseReady = Channel<Unit>(Channel.CONFLATED)
    private var course: WebView? = null
    private var expectedKind: String? = null
    private var acceptingCourse = false
    private var catalogFailure: Failure? = null
    private var courseFailed = false
    private var closed = false
    private var finalMessage = "本次未完成同步，可重试。"
    private var running: Job? = null
    private var confirmation: CompletableDeferred<Boolean>? = null
    private var approved = false
    private var directoryAttempt = 0
    private var navigation = WeizhenCatalogNavigation(SystemClock.elapsedRealtime())
    private var signingIn = false

    private lateinit var siteScript: String
    private lateinit var graphScript: String
    private val catalog = browser(forCourse = false).apply {
        webChromeClient = object : WebChromeClient() {
            // The default JavaScript dialogs bypass the login window's FLAG_SECURE.
            override fun onJsAlert(view: WebView, url: String?, message: String?, result: JsResult): Boolean {
                result.confirm()
                return true
            }

            override fun onJsConfirm(view: WebView, url: String?, message: String?, result: JsResult): Boolean {
                result.cancel()
                reportUnsupportedLoginDialog(view)
                return true
            }

            override fun onJsPrompt(
                view: WebView, url: String?, message: String?, defaultValue: String?, result: JsPromptResult,
            ): Boolean {
                result.cancel()
                reportUnsupportedLoginDialog(view)
                return true
            }

            override fun onJsBeforeUnload(view: WebView, url: String?, message: String?, result: JsResult): Boolean {
                result.confirm()
                return true
            }

            private fun reportUnsupportedLoginDialog(view: WebView) {
                val current = phase.value
                if (isRunning() && view === this@apply &&
                    (current == WeizhenSyncPhase.Login || current == WeizhenSyncPhase.SignInLanding)
                ) {
                    if (catalogFailure == null) catalogFailure = Failure.PAGE_LOAD
                    catalogReady.trySend(Unit)
                }
            }

            override fun onCreateWindow(
                view: WebView?, isDialog: Boolean, isUserGesture: Boolean, resultMsg: Message?,
            ): Boolean {
                if (!isRunning() || !approved || view !== this@apply || !acceptingCourse || isDialog ||
                    course != null || !atCatalog(url)
                ) return false
                val message = resultMsg ?: return false
                val transport = message.obj as? WebView.WebViewTransport ?: return false
                acceptingCourse = false
                settings.javaScriptCanOpenWindowsAutomatically = false
                val child = try {
                    browser(forCourse = true)
                } catch (_: Exception) {
                    courseFailed = true
                    courseReady.trySend(Unit)
                    return false
                }
                course = child
                browserView.addView(child, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
                transport.webView = child
                message.sendToTarget()
                return true
            }
        }
    }

    init {
        browserView.addView(catalog, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
    }

    suspend fun run() {
        if (closed || running != null) return
        running = currentCoroutineContext().job
        try {
            if (!isRunning()) {
                finish(ACCOUNT_CHANGED)
                return
            }
            withContext(Dispatchers.IO) {
                siteScript = script("weizhen-course-sync.js")
                graphScript = script("weizhen-visible-knowledge.js")
            }
            if (!isRunning()) {
                finish(ACCOUNT_CHANGED)
                return
            }
            openDirectory()
            syncCourses()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            finish("本次未完成同步，可重试。")
        } finally {
            running = null
            close()
        }
    }

    fun continueAfterLogin() {
        if (isRunning() && (phase.value == WeizhenSyncPhase.Login ||
                phase.value == WeizhenSyncPhase.SignInLanding ||
                phase.value == WeizhenSyncPhase.ReturningToDirectory)
        ) openDirectory()
    }

    fun confirmAccount(confirmed: Boolean) {
        if (isRunning() && phase.value == WeizhenSyncPhase.ConfirmAccount) {
            confirmation?.complete(confirmed)
        }
    }

    fun stop() {
        if (closed) return
        finish("已停止同步，可重新同步课程。")
        close()
    }

    private fun close() {
        if (closed) return
        publish(WeizhenSyncPhase.ClosingBrowser)
        closed = true
        browserView.showLogin(false)
        running?.cancel()
        closeCourse()
        destroyBrowser(catalog)
        onClose { cleared ->
            phase.value = WeizhenSyncPhase.Finished(
                if (cleared) finalMessage else "未能清理本次网页登录资料，请重试。",
            )
        }
    }

    private fun publish(next: WeizhenSyncPhase) {
        if (closed) return
        browserView.showLogin(next.showsBrowser)
        phase.value = next
    }

    private fun finish(message: String) {
        finalMessage = message
    }

    private fun isRunning(): Boolean =
        !closed && running?.isActive == true && activePage() && repository.isCurrent(owner)

    private fun canUpgradeSchoolSignIn(): Boolean = signingIn && !approved && catalogFailure == null &&
        when (phase.value) {
            WeizhenSyncPhase.OpeningDirectory, WeizhenSyncPhase.Login,
            WeizhenSyncPhase.SignInLanding, WeizhenSyncPhase.ReturningToDirectory -> true
            else -> false
        }

    private fun script(name: String) = context.assets.open(name).bufferedReader(Charsets.UTF_8).use { it.readText() }

    private fun openDirectory() {
        directoryAttempt++
        catalogFailure = null
        signingIn = false
        navigation = WeizhenCatalogNavigation(SystemClock.elapsedRealtime())
        publish(WeizhenSyncPhase.OpeningDirectory)
        catalog.loadUrl(WeizhenCatalogNavigation.CATALOG)
        catalogReady.trySend(Unit)
    }

    private suspend fun syncCourses() {
        if (!waitCatalogReady() || !requestAccountConfirmation()) return
        publish(WeizhenSyncPhase.Reading(processed = 0, total = 0, read = 0))
        val list = readCatalog()
        if (list == null) {
            finish(failureMessage("本次未读到稳定的课程目录，可重新同步。"))
            return
        }
        if (list.entries.isEmpty()) {
            finish("当前目录未看到可读取的 AI 智课或图谱课" + list.unreadSummary(0))
            return
        }

        val occurrences = list.entries.groupingBy { it }.eachCount()
        val selected = list.entries.take(MAX_COURSES)
        val results = linkedMapOf<String, ObservedCourseSummary>()
        val seen = hashSetOf<String>()
        publish(WeizhenSyncPhase.Reading(0, selected.size, 0))
        for ((index, entry) in selected.withIndex()) {
            if (!canReadCatalog()) {
                finish(failureMessage("官网页面已切换，请重新同步。"))
                return
            }
            if (occurrences[entry] == 1) {
                val row = readCourse(entry)
                if (row != null) {
                    if (seen.add(row.courseId)) results[row.courseId] = row
                    else results.remove(row.courseId)
                }
            }
            publish(WeizhenSyncPhase.Reading(index + 1, selected.size, results.size))
        }
        if (!canReadCatalog()) {
            finish(failureMessage("官网页面已切换，请重新同步。"))
            return
        }
        if (results.isEmpty()) {
            finish("本次未读到可核对的课程进度" + list.unreadSummary(selected.size))
            return
        }

        publish(WeizhenSyncPhase.Saving)
        if (!repository.saveObservations(owner, results.values.toList())) {
            finish(failureMessage("本次无法保存课程进度，请重试。"))
            return
        }
        val skipped = selected.size - results.size
        finish(buildString {
            append("已读取 ${results.size} 门课程")
            if (skipped > 0) append(" · 跳过 $skipped 门")
            append(list.unreadSummary(selected.size))
        })
    }

    private fun canReadCatalog(): Boolean = isRunning() && approved &&
        catalogFailure == null && !signingIn && atCatalog(catalog.url)

    private fun failureMessage(fallback: String): String =
        if (!repository.isCurrent(owner)) ACCOUNT_CHANGED else catalogFailure?.message ?: fallback

    private suspend fun requestAccountConfirmation(): Boolean {
        val answer = CompletableDeferred<Boolean>()
        confirmation = answer
        publish(WeizhenSyncPhase.ConfirmAccount)
        val accepted = try {
            answer.await()
        } finally {
            confirmation = null
        }
        if (!accepted) {
            finish(failureMessage("已取消账号确认。"))
            return false
        }
        val ready = catalogReadiness()?.optBoolean("ready") == true
        if (!ready || !isRunning() || catalogFailure != null || signingIn || !atCatalog(catalog.url)) {
            finish(failureMessage("未能确认本次账号，请重新同步。"))
            return false
        }
        approved = true
        return true
    }

    private fun browser(forCourse: Boolean): WebView = WebView(context).apply {
        try {
            profile.configure(this)
        } catch (failure: Exception) {
            destroy()
            throw failure
        }
        importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
        settings.javaScriptEnabled = true
        settings.domStorageEnabled = true
        settings.useWideViewPort = true
        settings.loadWithOverviewMode = true
        settings.allowFileAccess = false
        settings.allowContentAccess = false
        settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
        settings.setSupportMultipleWindows(false)
        settings.javaScriptCanOpenWindowsAutomatically = false
        webViewClient = object : WebViewClient() {
            private fun isCurrent(view: WebView) = isRunning() &&
                view === (if (forCourse) course else catalog)

            private fun permitted(uri: Uri) = if (forCourse) allowedCourse(uri, expectedKind)
                else WeizhenCatalogNavigation.allowed(uri)

            private fun wake() = (if (forCourse) courseReady else catalogReady).trySend(Unit)

            private fun failed(failure: Failure) {
                if (forCourse) courseFailed = true
                else {
                    if (catalogFailure == null) catalogFailure = failure
                    confirmation?.complete(false)
                }
                wake()
            }

            private fun blockNavigation(uri: Uri): Boolean {
                if (!permitted(uri)) {
                    failed(WeizhenCatalogNavigation.blocked(uri))
                    return true
                }
                if (!forCourse && WeizhenCatalogNavigation.page(uri) == Page.SIGN_IN) {
                    signingIn = true
                    approved = false
                    confirmation?.complete(false)
                }
                return false
            }

            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                if (!request.isForMainFrame) return !WeizhenCatalogNavigation.allowedResource(request.url)
                if (!isCurrent(view)) return true
                val uri = request.url
                if (!forCourse && canUpgradeSchoolSignIn()) {
                    val upgraded = WeizhenCatalogNavigation.upgradeSchoolSignInGet(uri, request.method)
                    if (upgraded != null) {
                        view.loadUrl(upgraded.toString())
                        return true
                    }
                }
                return blockNavigation(uri)
            }

            // Also enforce the allowlist for main-frame form submissions, which do not
            // reach shouldOverrideUrlLoading. Only state-independent checks run off main.
            override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? {
                val url = request.url
                val allowed = if (request.isForMainFrame) {
                    if (forCourse) allowedCourse(url, "AI智课") || allowedCourse(url, "图谱")
                    else WeizhenCatalogNavigation.allowed(url)
                } else WeizhenCatalogNavigation.allowedResource(url)
                return if (allowed) null else WebResourceResponse(
                    "text/plain", "UTF-8", 403, "Blocked", emptyMap(), ByteArrayInputStream(ByteArray(0)),
                )
            }

            override fun onPageStarted(view: WebView, url: String, icon: Bitmap?) {
                if (!isCurrent(view) || (forCourse && url == "about:blank")) return
                if (blockNavigation(Uri.parse(url))) view.stopLoading() else wake()
            }

            override fun onPageCommitVisible(view: WebView, url: String) {
                if (isCurrent(view) && permitted(Uri.parse(url))) wake()
            }

            override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
                if (request.isForMainFrame && isCurrent(view)) failed(Failure.PAGE_LOAD)
            }

            override fun onReceivedHttpError(view: WebView, request: WebResourceRequest, response: WebResourceResponse) {
                if (request.isForMainFrame && isCurrent(view)) failed(Failure.PAGE_LOAD)
            }

            override fun onReceivedSslError(view: WebView, handler: SslErrorHandler, error: SslError) {
                handler.cancel()
                if (isCurrent(view) && error.url == view.url) failed(Failure.PAGE_LOAD)
            }

            override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
                if (isCurrent(view)) {
                    finish("官网页面已关闭，可重新同步。")
                    close()
                }
                return true
            }
        }
    }

    private suspend fun waitCatalogReady(): Boolean {
        while (isRunning() && catalogFailure == null) {
            val attempt = directoryAttempt
            val response = catalogReadiness()
            if (attempt != directoryAttempt) continue
            if (catalogFailure != null || !isRunning()) break
            val page = WeizhenCatalogNavigation.page(
                Uri.parse(catalog.url.orEmpty()),
                requiresSignIn = response?.optBoolean("needsLogin") == true,
            )
            if (page == Page.SIGN_IN) signingIn = true
            if (page == Page.CATALOG && response?.optBoolean("ready") == true) {
                signingIn = false
                return true
            }
            when (navigation.next(page, SystemClock.elapsedRealtime(), signingIn)) {
                Step.WAIT -> publish(WeizhenSyncPhase.OpeningDirectory)
                Step.SIGN_IN -> publish(WeizhenSyncPhase.Login)
                Step.RETURNING_FROM_SIGN_IN -> publish(
                    if (page == Page.OTHER) WeizhenSyncPhase.SignInLanding
                    else WeizhenSyncPhase.ReturningToDirectory,
                )
                Step.REOPEN_CATALOG -> {
                    publish(WeizhenSyncPhase.ReturningToDirectory)
                    catalog.loadUrl(WeizhenCatalogNavigation.CATALOG)
                }
                Step.TIMEOUT -> {
                    finish(if (page == Page.SIGN_IN) "登录等待已超时，可重新同步。"
                        else "未能进入课程目录，可重新同步。")
                    return false
                }
            }
            withTimeoutOrNull(850L) { catalogReady.receive() }
        }
        finish(failureMessage("无法打开惟真学堂课程目录。"))
        return false
    }

    private suspend fun catalogReadiness(): JSONObject? = withTimeoutOrNull(2_000L) {
        if (!isRunning() || !atCatalog(catalog.url)) null else eval(catalog, "catalogReady").obj()
    }

    private suspend fun readCatalog(): CourseList? = withTimeoutOrNull(5_000L) {
        var previous: CourseList? = null
        while (canReadCatalog()) {
            val response = eval(catalog, "catalog").obj()
            if (response?.optBoolean("needsLogin") == true) {
                signingIn = true
                return@withTimeoutOrNull null
            }
            val observed = response?.let(::courseList)
            if (observed != null && observed == previous && canReadCatalog()) return@withTimeoutOrNull observed
            previous = observed
            delay(STABLE_READ_MS)
        }
        null
    }

    private suspend fun readCourse(entry: Entry): ObservedCourseSummary? {
        if (!canReadCatalog()) return null
        expectedKind = entry.kind
        acceptingCourse = true
        courseFailed = false
        courseReady.tryReceive()
        catalog.settings.setSupportMultipleWindows(true)
        catalog.settings.javaScriptCanOpenWindowsAutomatically = true
        try {
            return withTimeoutOrNull(11_000L) {
                if (eval(catalog, "open", entry) != "true") return@withTimeoutOrNull null
                var previous: ResourceResult? = null
                var studyRequested = false
                while (canReadCatalog() && !courseFailed) {
                    val child = course
                    val uri = Uri.parse(child?.url.orEmpty())
                    if (child != null && allowedCourse(uri, entry.kind)) {
                        val aiPage = AI_PATH.matchEntire(uri.encodedPath.orEmpty())?.groupValues?.get(2)
                        if (aiPage == "course-home") {
                            previous = null
                            if (!studyRequested) studyRequested = eval(child, "study") == "true"
                        } else {
                            val graph = entry.kind == "图谱"
                            val reply = if (graph) evalRaw(child, graphScript).obj() else eval(child, "resources").obj()
                            val observed = if (uri == Uri.parse(child.url.orEmpty())) {
                                parseResult(uri, entry.kind, reply)
                            } else null
                            if (observed != null && observed == previous) {
                                val title = if (entry.title.contains(entry.term)) entry.title else "${entry.title} · ${entry.term}"
                                return@withTimeoutOrNull ObservedCourseSummary(
                                    observed.id, title.take(MAX_TITLE_LENGTH), observed.pending, observed.total.takeUnless { graph },
                                )
                            }
                            previous = observed
                            if (observed != null) {
                                delay(STABLE_READ_MS)
                                continue
                            }
                        }
                    } else {
                        previous = null
                    }
                    withTimeoutOrNull(350L) { courseReady.receive() }
                }
                null
            }
        } finally {
            closeCourse()
        }
    }

    private fun closeCourse() {
        acceptingCourse = false
        if (!closed) {
            catalog.settings.javaScriptCanOpenWindowsAutomatically = false
            catalog.settings.setSupportMultipleWindows(false)
        }
        val view = course
        course = null
        expectedKind = null
        view?.let(::destroyBrowser)
    }

    private fun destroyBrowser(view: WebView) {
        browserView.removeView(view)
        runCatching { view.stopLoading() }
        runCatching { view.destroy() }
    }

    private suspend fun eval(view: WebView, action: String, entry: Entry? = null): String {
        val arguments = JSONObject().put("action", action)
        if (entry != null) arguments.put("title", entry.title).put("term", entry.term).put("kind", entry.kind)
        return evalRaw(view, "$siteScript($arguments)")
    }

    private suspend fun evalRaw(view: WebView, javascript: String): String {
        currentCoroutineContext().ensureActive()
        if (!isRunning()) return ""
        return suspendCancellableCoroutine { continuation ->
            view.evaluateJavascript(javascript) { if (continuation.isActive) continuation.resume(it.orEmpty()) }
        }
    }

    private data class Entry(val title: String, val term: String, val kind: String)

    private data class CourseList(val total: Int, val entries: List<Entry>) {
        fun unreadSummary(selected: Int): String {
            val unread = total - selected
            return if (unread == 0) "" else " · 另有 $unread 门未读取"
        }
    }

    private data class ResourceResult(val id: String, val total: Int, val pending: Int)

    private fun String.obj() = runCatching { JSONObject(this) }.getOrNull()

    private fun courseList(json: JSONObject): CourseList? {
        val total = json.optInt("total")
        val rows = json.optJSONArray("rows") ?: return null
        if (total !in 1..1_000 || rows.length() > total) return null
        val missingType = json.optInt("missingType", -1)
        val otherType = json.optInt("otherType", -1)
        val missingFields = json.optInt("missingFields", -1)
        if (missingType !in 0..total || otherType !in 0..total || missingFields !in 0..total ||
            missingType + otherType + missingFields != total - rows.length()
        ) return null
        val entries = (0 until rows.length()).map { i ->
            val row = rows.optJSONObject(i) ?: return null
            val name = row.optString("title").takeIf { it.length in 1..MAX_TITLE_LENGTH } ?: return null
            val term = row.optString("term").takeIf { it.length in 1..64 } ?: return null
            val kind = row.optString("kind").takeIf { it == "AI智课" || it == "图谱" } ?: return null
            Entry(name, term, kind)
        }
        return CourseList(total, entries)
    }

    private fun parseResult(uri: Uri, kind: String, data: JSONObject?): ResourceResult? {
        if (data == null || !allowedCourse(uri, kind)) return null
        val id: String
        val total: Int
        if (kind == "图谱") {
            if (!data.optBoolean("ok")) return null
            id = "graph:" + uri.pathSegments[2]
            total = data.optInt("visible", -1)
        } else {
            val path = AI_PATH.matchEntire(uri.encodedPath.orEmpty()) ?: return null
            if (path.groupValues[2] != "study" || data.optString("courseId") != path.groupValues[1]) return null
            id = "ai:" + path.groupValues[1]
            total = data.optInt("total", -1)
        }
        val pending = data.optInt("pending", -1)
        if (total !in 1..2_000 || pending !in 0..total) return null
        return ResourceResult(id, total, pending)
    }

    private companion object {
        const val GRAPH = "ai-smart-course-student-pro.zhihuishu.com"
        const val ACCOUNT_CHANGED = "学校账号已更改，请重新进入待办页。"
        const val MAX_COURSES = 80
        const val STABLE_READ_MS = 300L
        val AI_PATH = Regex("/stu-hike/agent-course-full/([A-Za-z0-9_-]{1,80})/stu/(course-home|study)/?")
        val GRAPH_PATH = Regex("/singleCourse/knowledgeStudy/[0-9]{1,24}/[0-9]{1,24}/?")

        fun atCatalog(url: String?) = WeizhenCatalogNavigation.page(Uri.parse(url.orEmpty())) == Page.CATALOG

        fun allowedCourse(uri: Uri, kind: String?) = uri.scheme == "https" && when (kind) {
            "AI智课" -> uri.encodedAuthority == WeizhenCatalogNavigation.HUB && AI_PATH.matches(uri.encodedPath.orEmpty())
            "图谱" -> uri.encodedAuthority == GRAPH && GRAPH_PATH.matches(uri.encodedPath.orEmpty())
            else -> false
        }
    }
}
