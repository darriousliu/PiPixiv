package com.mrl.pixiv.report

import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.lifecycle.viewModelScope
import com.mrl.pixiv.common.data.setting.UserPreference.BypassSetting
import com.mrl.pixiv.common.network.ApiClient
import com.mrl.pixiv.common.network.RoutedHttpClient
import com.mrl.pixiv.common.router.ReportType
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.encodedPath
import io.ktor.http.headersOf
import io.ktor.serialization.kotlinx.json.json
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.koin.core.qualifier.named
import org.koin.dsl.module
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.seconds

class ReportSubmissionTest {
    @Test
    fun failedRequestKeepsDraftAndRetryWaitsForSuccess() = runBlocking {
        val requests = Channel<CompletableDeferred<HttpStatusCode>>(Channel.UNLIMITED)
        val posts = AtomicInteger()
        val headers = headersOf(HttpHeaders.ContentType, "application/json")
        val client = HttpClient(MockEngine) {
            engine {
                addHandler { request ->
                    when (request.url.encodedPath) {
                        "/v1/user/report/topic-list" -> respond(
                            """{"topic_list":[{"topic_id":7,"topic_title":"垃圾信息"}]}""", headers = headers,
                        )
                        "/v2/user/report" -> {
                            posts.incrementAndGet()
                            val reply = CompletableDeferred<HttpStatusCode>()
                            requests.send(reply)
                            respond("{}", reply.await(), headers)
                        }
                        else -> error("Unexpected request: ${request.url}")
                    }
                }
            }
            install(ContentNegotiation) { json() }
        }
        startKoin {
            modules(module {
                single(named<ApiClient>()) {
                    RoutedHttpClient({ BypassSetting.Direct }, { client }, HttpClient::close)
                }
            })
        }
        val model = ReportCommentViewModel(123, ReportType.USER)
        try {
            withTimeout(10.seconds) {
                model.uiState.first { it.topicList.isNotEmpty() }
                model.selectTopic(7)
                model.reportContent.setTextAndPlaceCursorAtEnd("重复发布相同内容")

                model.submitReport()
                model.submitReport()
                val first = requests.receive()
                assertEquals(ReportSubmission.Submitting, model.uiState.value.submission)
                first.complete(HttpStatusCode.Forbidden)
                val failed = model.uiState.first { it.submission == ReportSubmission.Failed }
                assertEquals(7, failed.selectedTopicId)
                assertEquals("重复发布相同内容", model.reportContent.text.toString())

                model.submitReport()
                val retry = requests.receive()
                assertEquals(ReportSubmission.Submitting, model.uiState.value.submission)
                retry.complete(HttpStatusCode.OK)
                model.uiState.first { it.submission == ReportSubmission.Succeeded }
                assertEquals(2, posts.get())
            }
        } finally {
            model.viewModelScope.coroutineContext[Job]?.cancelAndJoin()
            stopKoin()
            client.close()
        }
    }
}
