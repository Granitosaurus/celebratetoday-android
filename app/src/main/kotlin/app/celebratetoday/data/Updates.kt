package app.celebratetoday.data

import android.content.Context
import androidx.glance.appwidget.updateAll
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import app.celebratetoday.R
import app.celebratetoday.core.CelebrateTodayApi
import app.celebratetoday.core.TodayResult
import app.celebratetoday.core.browseExpired
import app.celebratetoday.core.UrlConnectionHttp
import app.celebratetoday.core.untilNextDay
import app.celebratetoday.widget.TodayWidget
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.concurrent.TimeUnit

fun api(context: Context) = CelebrateTodayApi(
    UrlConnectionHttp(userAgent = "CelebrateToday-Android"),
    baseUrl = context.getString(R.string.base_url),
)

/**
 * Fetch today (in the phone's time zone) into the [Store]: the subscribed calendars when the
 * phone is linked, the Official calendar otherwise. A revoked token unlinks the phone and
 * falls back to Official.
 */
suspend fun refreshToday(context: Context): TodayResult = withContext(Dispatchers.IO) {
    val store = Store(context)
    val api = api(context)
    val zone = ZoneId.systemDefault()
    val cached = store.state.first()
    var token = store.token()
    val etag = cached.etag.takeIf { cached.today?.isFor(LocalDate.now(zone)) == true }
    var result = api.today(zone.id, token, etag)
    if (result == TodayResult.Unauthorized) {
        store.unlink(onlyIf = token)
        token = null
        result = api.today(zone.id, null)
    }
    val now = System.currentTimeMillis()
    when (result) {
        is TodayResult.Fresh -> store.saveToday(result.body, result.etag, token, now)
        TodayResult.NotModified -> store.markFresh(token, now)
        is TodayResult.Failed -> store.saveError(result.message)
        TodayResult.Unauthorized -> Unit
    }
    result
}

/** Fetch the day the widget is paged to (if any) into the [Store]. */
suspend fun refreshBrowsed(context: Context) = withContext(Dispatchers.IO) {
    val store = Store(context)
    val state = store.state.first()
    val date = state.browseDate ?: return@withContext
    val zone = ZoneId.systemDefault()
    // Back to today once it is today (midnight passed), or after an hour of nobody paging.
    if (date.isEqual(LocalDate.now(zone)) || browseExpired(state.browsedAt, System.currentTimeMillis())) {
        store.stopBrowsing()
        return@withContext
    }
    var token = store.token()
    val api = api(context)
    var result = api.today(zone.id, token, date = date.toString())
    if (result == TodayResult.Unauthorized) {
        store.unlink(onlyIf = token)
        token = null
        result = api.today(zone.id, null, date = date.toString())
    }
    when (result) {
        is TodayResult.Fresh ->
            if (result.today.localDate == date) store.saveBrowse(result.body, date, token)
            else store.saveBrowseError("The server ignored the date.", date, token)
        is TodayResult.Failed -> store.saveBrowseError(result.message, date, token)
        else -> Unit
    }
}

/** Fetches the paged-to day in the background: the tap that paged there can't wait for it. */
class BrowseWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        refreshBrowsed(applicationContext)
        TodayWidget().updateAll(applicationContext)
        return Result.success()
    }
}

class RefreshWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val result = refreshToday(applicationContext)
        refreshBrowsed(applicationContext)
        TodayWidget().updateAll(applicationContext)
        Updates.scheduleMidnight(applicationContext, fromMidnightRun = inputData.getBoolean(MIDNIGHT, false))
        return if (result is TodayResult.Failed && runAttemptCount < 3) Result.retry() else Result.success()
    }

    companion object {
        const val MIDNIGHT = "midnight"
    }
}

/** When the widget refreshes: about every 30 minutes, just after midnight, and on request. */
object Updates {
    private const val PERIODIC = "today-periodic"
    private const val AT_MIDNIGHT = "today-midnight"
    private const val NOW = "today-now"
    private const val BROWSE = "today-browse"

    private val online = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

    fun start(context: Context) {
        val work = WorkManager.getInstance(context)
        val periodic = PeriodicWorkRequestBuilder<RefreshWorker>(30, TimeUnit.MINUTES)
            .setConstraints(online)
            .build()
        work.enqueueUniquePeriodicWork(PERIODIC, ExistingPeriodicWorkPolicy.KEEP, periodic)
        scheduleMidnight(context, fromMidnightRun = false)
    }

    fun stop(context: Context) {
        val work = WorkManager.getInstance(context)
        listOf(PERIODIC, AT_MIDNIGHT, NOW, BROWSE).forEach(work::cancelUniqueWork)
    }

    /** Fetch the day the widget was just paged to; replaces an earlier fetch still queued. */
    fun refreshBrowsedNow(context: Context) {
        val request = OneTimeWorkRequestBuilder<BrowseWorker>().setConstraints(online).build()
        WorkManager.getInstance(context).enqueueUniqueWork(BROWSE, ExistingWorkPolicy.REPLACE, request)
    }

    fun refreshNow(context: Context) {
        val request = OneTimeWorkRequestBuilder<RefreshWorker>().setConstraints(online).build()
        WorkManager.getInstance(context).enqueueUniqueWork(NOW, ExistingWorkPolicy.REPLACE, request)
    }

    /**
     * The run a minute after the next midnight. The midnight run queues the next one behind
     * itself (replacing a running job would cancel it); every other run only makes sure one
     * is queued.
     */
    fun scheduleMidnight(context: Context, fromMidnightRun: Boolean) {
        val delay = untilNextDay(ZonedDateTime.now())
        val request = OneTimeWorkRequestBuilder<RefreshWorker>()
            .setInitialDelay(delay.toMillis(), TimeUnit.MILLISECONDS)
            .setConstraints(online)
            .setInputData(workDataOf(RefreshWorker.MIDNIGHT to true))
            .build()
        val policy = if (fromMidnightRun) ExistingWorkPolicy.APPEND_OR_REPLACE else ExistingWorkPolicy.KEEP
        WorkManager.getInstance(context).enqueueUniqueWork(AT_MIDNIGHT, policy, request)
    }
}
