package com.lhacenmed.sona.feature.tageditor.artist

import android.annotation.SuppressLint
import android.content.Context
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlin.coroutines.resume
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull

/** How often a page still loading is read for its pictures. */
private val ReadEvery = 300.milliseconds

/** How long a page that has loaded may hold no picture before it is shown: it is asking something of the user, or has none. */
private val ShownAfter = 3.seconds

/** How long a page may take to load, and the browser to answer a script, before it has failed. */
private val LoadTimeout = 30.seconds
private val AnswerTimeout = 5.seconds

internal enum class ResultsState { LOADING, MORE, FAILED, ENDED }

/**
 * Google Images' results for [query], read from its pages in a browser, one after another: the first is opened, and the rest
 * are read from within it, which draws nothing. It goes on for as long as Google has any.
 */
@Stable
internal class ImageResults(private val context: Context, private val query: String) {

    var images: List<FoundImage> by mutableStateOf(emptyList())
        private set

    var state: ResultsState by mutableStateOf(ResultsState.LOADING)
        private set

    /** The browser the results are read in, which has to be on screen to load - a new one for each page opened. */
    var browser: WebView? by mutableStateOf(null)
        private set

    /** Whether the page waits for the user: Google can ask for consent, or whether a person is asking. */
    var isAsking: Boolean by mutableStateOf(false)
        private set

    private var start = 0

    /** Whether [browser] failed to load its page, or Android ended it to have its memory back. */
    private var isBroken = true

    /** Has the page that failed read again, by whoever reads with [readNext]. */
    fun retry() {
        state = ResultsState.LOADING
    }

    /** Adds the next page's pictures. One with nothing new is the last: past its end, Google has none, or the same again. */
    suspend fun readNext() {
        state = ResultsState.LOADING
        val path = GoogleImages.pathOf(query, start)
        val found = if (isBroken) open(path) else fetch(path)
        isAsking = false
        if (found == null) {
            // Opened the next time, where Google can ask what it may have refused the page for.
            isBroken = true
            state = ResultsState.FAILED
            return
        }
        val all = (images + found).distinctBy { it.url }
        state = if (all.size == images.size) ResultsState.ENDED else ResultsState.MORE
        images = all
        start += GoogleImages.PAGE_STEP
    }

    /** The pictures of the page at [path], opened in a new [browser] - once the user has answered, where it asks. */
    private suspend fun open(path: String): List<FoundImage>? {
        isBroken = false
        // A device can be without a web view, or be updating it.
        val page = runCatching { newBrowser() }.getOrNull() ?: return null
        browser = page
        page.loadUrl(GoogleImages.SITE + path)
        var waited = 0.milliseconds
        while (!isBroken) {
            delay(ReadEvery)
            GoogleImages.picturesIn(page.answerTo(GoogleImages.SCRIPT))?.takeIf { it.isNotEmpty() }?.let { return it }
            if (isAsking) continue
            waited += ReadEvery
            if (page.progress < 100) {
                if (waited >= LoadTimeout) return null
            } else if (waited >= ShownAfter) {
                isAsking = true
            }
        }
        return null
    }

    /** The pictures of the page at [path], read from within the one open. */
    private suspend fun fetch(path: String): List<FoundImage>? {
        val page = browser ?: return null
        page.answerTo(GoogleImages.fetchScript(path))
        return withTimeoutOrNull(LoadTimeout) {
            var answer = "null"
            while (answer == "null" && !isBroken) {
                delay(ReadEvery)
                answer = page.answerTo(GoogleImages.FETCHED)
            }
            GoogleImages.picturesIn(answer)
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun newBrowser() = WebView(context).apply {
        settings.javaScriptEnabled = true
        settings.domStorageEnabled = true
        webViewClient = object : WebViewClient() {
            override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
                if (request.isForMainFrame && view == browser) isBroken = true
            }

            // Left unanswered, Android ends the app along with it.
            override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
                if (view == browser) {
                    isBroken = true
                    browser = null
                }
                return true
            }
        }
    }
}

/** What [script] gives, as JSON - "null" where the page does not answer. */
private suspend fun WebView.answerTo(script: String): String = withTimeoutOrNull(AnswerTimeout) {
    suspendCancellableCoroutine { continuation -> evaluateJavascript(script) { continuation.resume(it ?: "null") } }
} ?: "null"
