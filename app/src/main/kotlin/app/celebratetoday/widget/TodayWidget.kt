package app.celebratetoday.widget

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.ColorFilter
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.Action
import androidx.glance.action.actionStartActivity
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionParametersOf
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.appWidgetBackground
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.lazy.LazyColumn
import androidx.glance.appwidget.lazy.items
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.updateAll
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextAlign
import androidx.glance.text.TextStyle
import app.celebratetoday.R
import app.celebratetoday.core.TodayEvent
import app.celebratetoday.data.Store
import app.celebratetoday.data.Updates
import app.celebratetoday.data.WidgetState
import app.celebratetoday.settings.SettingsActivity
import com.google.androidbrowserhelper.trusted.LauncherActivity
import kotlinx.coroutines.flow.first
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

class TodayWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val store = Store(context)
        val initial = store.state.first()
        provideContent {
            val state by store.state.collectAsState(initial)
            GlanceTheme { Body(state) }
        }
    }
}

class TodayWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget = TodayWidget()

    override fun onEnabled(context: Context) {
        super.onEnabled(context)
        Updates.start(context)
        Updates.refreshNow(context)
    }

    override fun onUpdate(
        context: Context,
        appWidgetManager: android.appwidget.AppWidgetManager,
        appWidgetIds: IntArray,
    ) {
        super.onUpdate(context, appWidgetManager, appWidgetIds)
        // Also runs after a reboot or an app update: make sure the schedule is in place.
        Updates.start(context)
    }

    override fun onDisabled(context: Context) {
        super.onDisabled(context)
        Updates.stop(context)
    }
}

/** Page the widget a day back or forward (or, with 0, back to today). */
class PageAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val today = LocalDate.now(ZoneId.systemDefault())
        val target = Store(context).pageBy(parameters[STEP] ?: 0, today, System.currentTimeMillis())
        // Show the day at once ("Loading…"); the fetch runs in the background, which can't be
        // held up by a slow connection the way this callback would be.
        TodayWidget().updateAll(context)
        if (target != null) Updates.refreshBrowsedNow(context)
    }

    companion object {
        val STEP = ActionParameters.Key<Int>("step")
    }
}

class RefreshAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        Updates.refreshNow(context)
    }
}

/**
 * Open a celebratetoday.app page in the app (the Trusted Web Activity). Only pages on the
 * site itself: anything else opens the day page instead.
 */
fun openInApp(context: Context, url: String?): Action {
    val home = context.getString(R.string.launch_url)
    val host = Uri.parse(home).host
    val target = url?.let(Uri::parse)?.takeIf { it.scheme == "https" && it.host == host }
        ?: Uri.parse(home)
    return actionStartActivity(Intent(Intent.ACTION_VIEW, target).setClass(context, LauncherActivity::class.java))
}

@Composable
private fun Body(state: WidgetState) {
    val context = LocalContext.current
    val size = LocalSize.current
    val compact = size.height < 120.dp
    // Header icons are 36dp each: drop the less important ones before the date runs out of room.
    val showPaging = size.width >= 150.dp
    val showSettings = !compact && size.width >= 220.dp
    val showSource = size.width >= 280.dp
    val day = LocalDate.now(ZoneId.systemDefault())
    val browseDate = state.browseDate?.takeUnless { it.isEqual(day) }
    val today = if (browseDate != null) {
        state.browse?.takeIf { it.isFor(browseDate) }
    } else {
        state.today?.takeIf { it.isFor(day) }
    }
    val label = today?.label
        ?: (browseDate ?: day).format(DateTimeFormatter.ofPattern("d MMMM", Locale.getDefault()))
    fun page(step: Int) = actionRunCallback<PageAction>(actionParametersOf(PageAction.STEP to step))
    val refresh = actionRunCallback<RefreshAction>()

    Column(
        modifier = GlanceModifier
            .fillMaxSize()
            .appWidgetBackground()
            .background(GlanceTheme.colors.widgetBackground)
            .cornerRadius(16.dp)
            .padding(horizontal = 12.dp, vertical = 8.dp),
    ) {
        Row(modifier = GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            if (showPaging) {
                Icon(R.drawable.ic_chevron_left, context.getString(R.string.widget_previous_day), page(-1))
            }
            Text(
                text = label,
                maxLines = 1,
                style = TextStyle(
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp,
                    color = GlanceTheme.colors.onSurface,
                ),
                modifier = GlanceModifier.defaultWeight()
                    // Paged away from today, the date takes you back; otherwise it opens the day.
                    .clickable(if (browseDate != null) page(0) else openInApp(context, today?.url)),
            )
            if (showPaging) {
                Icon(R.drawable.ic_chevron_right, context.getString(R.string.widget_next_day), page(1))
            }
            if (showSettings) {
                Icon(R.drawable.ic_tune, context.getString(R.string.widget_settings), actionStartActivity<SettingsActivity>())
            }
            Icon(R.drawable.ic_refresh, context.getString(R.string.widget_refresh), refresh)
        }
        when {
            today == null && browseDate != null && state.browseError != null -> Message(context.getString(R.string.widget_error), refresh)
            today == null && browseDate != null -> Message(context.getString(R.string.widget_loading_day), refresh)
            today == null && state.today != null -> Message(context.getString(R.string.widget_updating), refresh)
            today == null && state.error != null -> Message(context.getString(R.string.widget_error), refresh)
            today == null -> Message(context.getString(R.string.widget_loading), refresh)
            today.events.isEmpty() -> Message(
                context.getString(if (browseDate != null) R.string.widget_empty_day else R.string.widget_empty),
                openInApp(context, today.url),
            )
            else -> LazyColumn {
                items(today.events, itemId = { it.id }) { event -> EventRow(event, if (showSource) today.sourceOf(event) else null, compact) }
            }
        }
    }
}

@Composable
private fun Icon(res: Int, description: String, onClick: Action) {
    Image(
        provider = ImageProvider(res),
        contentDescription = description,
        colorFilter = ColorFilter.tint(GlanceTheme.colors.onSurfaceVariant),
        modifier = GlanceModifier.size(36.dp).padding(6.dp).clickable(onClick),
    )
}

@Composable
private fun Message(text: String, onClick: Action) {
    Text(
        text = text,
        style = TextStyle(fontSize = 13.sp, color = GlanceTheme.colors.onSurfaceVariant),
        modifier = GlanceModifier.fillMaxWidth().padding(vertical = 8.dp).clickable(onClick),
    )
}

@Composable
private fun EventRow(event: TodayEvent, source: String?, compact: Boolean) {
    val context = LocalContext.current
    Row(
        modifier = GlanceModifier.fillMaxWidth().padding(vertical = 4.dp).clickable(openInApp(context, event.url)),
        verticalAlignment = Alignment.Top,
    ) {
        Text(
            text = event.emoji ?: "•",
            style = TextStyle(fontSize = 18.sp, color = GlanceTheme.colors.onSurface),
            modifier = GlanceModifier.width(30.dp),
        )
        Column(modifier = GlanceModifier.defaultWeight()) {
            Row(modifier = GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
                Text(
                    text = event.name,
                    maxLines = if (compact) 1 else 2,
                    style = TextStyle(
                        fontWeight = FontWeight.Medium,
                        fontSize = 14.sp,
                        color = GlanceTheme.colors.onSurface,
                    ),
                    modifier = GlanceModifier.defaultWeight(),
                )
                // Which calendar it comes from, muted, at the end of the title line.
                if (source != null) {
                    Text(
                        text = source,
                        maxLines = 1,
                        style = TextStyle(
                            fontSize = 11.sp,
                            color = GlanceTheme.colors.onSurfaceVariant,
                            textAlign = TextAlign.End,
                        ),
                        modifier = GlanceModifier.width(90.dp).padding(start = 6.dp, top = 2.dp),
                    )
                }
            }
            val description = event.description
            if (!compact && !description.isNullOrBlank()) {
                Text(
                    text = description,
                    style = TextStyle(fontSize = 12.sp, color = GlanceTheme.colors.onSurfaceVariant),
                )
            }
        }
    }
}
