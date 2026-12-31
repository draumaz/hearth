package xyz.draumaz.hearth.ui.home

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test
import java.io.IOException

class CameraFeedTest {
    @Test fun firstStillThenLiveThenPollingOnEnd() = runBlocking {
        var count = 0
        val frames = cameraFeed(flowOf("live"), true) { "still${++count}" }.take(3).toList()
        assertEquals(listOf(
            CameraFrame("still1", FeedMode.Still),
            CameraFrame("live", FeedMode.Live),
            CameraFrame("still2", FeedMode.Refreshing),
        ), frames)
    }

    @Test fun missingSnapshotDoesNotPreventStreaming() = runBlocking {
        val first = cameraFeed(flowOf("live"), true) { null }.first()
        assertEquals(CameraFrame("live", FeedMode.Live), first)
    }

    @Test fun unsupportedStreamReportsMissingPicture() = runBlocking {
        val first = cameraFeed(flow<String> { throw IOException() }, false) { null }.first()
        assertEquals(FeedMode.Refreshing, first.mode)
        assertNull(first.image)
    }

    @Test fun closingDoesNotStartPolling() {
        assertThrows(CancellationException::class.java) {
            runBlocking {
                cameraFeed(flow<String> { throw CancellationException() }, false) { error("Unexpected poll") }.first()
            }
        }
    }
}
