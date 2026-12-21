package app.celebratetoday.settings

import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import androidx.core.net.toUri
import android.os.Bundle
import android.text.format.DateUtils
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.glance.appwidget.updateAll
import app.celebratetoday.R
import app.celebratetoday.core.LinkStatus
import app.celebratetoday.data.PendingLink
import app.celebratetoday.data.Store
import app.celebratetoday.data.Updates
import app.celebratetoday.data.WidgetState
import app.celebratetoday.data.api
import app.celebratetoday.widget.TodayWidget
import com.google.androidbrowserhelper.trusted.LauncherActivity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException

/**
 * The widget's settings: link this phone to an account (so the widget shows the calendars
 * subscribed to on /mytoday), unlink, refresh. Also the widget's configure screen, which is
 * optional: it accepts straight away, so backing out still adds the widget.
 */
class SettingsActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val widgetId = intent?.extras?.getInt(
            AppWidgetManager.EXTRA_APPWIDGET_ID,
            AppWidgetManager.INVALID_APPWIDGET_ID,
        ) ?: AppWidgetManager.INVALID_APPWIDGET_ID
        if (widgetId != AppWidgetManager.INVALID_APPWIDGET_ID) {
            setResult(RESULT_OK, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId))
        }
        enableEdgeToEdge()
        setContent {
            val dark = isSystemInDarkTheme()
            val colors = if (dark) {
                darkColorScheme(primary = Color(0xFFF7C948), onPrimary = Color(0xFF23263A))
            } else {
                lightColorScheme(
                    primary = Color(0xFFE8553E),
                    background = Color(0xFFFFF6E0),
                    surface = Color(0xFFFFF6E0),
                    onBackground = Color(0xFF23263A),
                    onSurface = Color(0xFF23263A),
                )
            }
            MaterialTheme(colorScheme = colors) {
                Surface(modifier = Modifier.fillMaxSize()) { Settings() }
            }
        }
    }
}

/** Open a celebratetoday.app page in the app, where the site's login session lives. */
fun openInApp(context: Context, url: String) {
    context.startActivity(
        Intent(Intent.ACTION_VIEW, url.toUri()).setClass(context, LauncherActivity::class.java),
    )
}

@Composable
private fun Settings() {
    val context = LocalContext.current
    val store = remember { Store(context) }
    val state by store.state.collectAsState(WidgetState())
    val pending by store.pending.collectAsState(null)
    val scope = rememberCoroutineScope()
    var problem by remember { mutableStateOf<String?>(null) }
    val base = stringResource(R.string.base_url)

    val link = pending
    if (link != null) {
        LaunchedEffect(link.code) { problem = waitForConfirmation(context, store, link) }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .safeDrawingPadding()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(stringResource(R.string.settings_title), style = MaterialTheme.typography.headlineSmall)

        Text(stringResource(R.string.settings_calendars), style = MaterialTheme.typography.titleMedium)
        when {
            link != null -> {
                Text(stringResource(R.string.settings_linking, link.code))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { openInApp(context, link.url) }) {
                        Text(stringResource(R.string.settings_reopen))
                    }
                    TextButton(onClick = { scope.launch { store.cancelLinking() } }) {
                        Text(stringResource(R.string.settings_cancel))
                    }
                }
            }
            state.linked -> {
                val account = state.account
                Text(
                    if (account != null) stringResource(R.string.settings_linked_as, account)
                    else stringResource(R.string.settings_linked),
                )
                Button(onClick = { openInApp(context, "$base/mytoday") }) {
                    Text(stringResource(R.string.settings_manage))
                }
                OutlinedButton(onClick = {
                    scope.launch {
                        store.unlink()
                        TodayWidget().updateAll(context)
                        Updates.refreshNow(context)
                    }
                }) { Text(stringResource(R.string.settings_unlink)) }
                Text(stringResource(R.string.settings_unlink_note), style = MaterialTheme.typography.bodySmall)
            }
            else -> {
                Text(stringResource(R.string.settings_official))
                Button(onClick = {
                    problem = null
                    scope.launch {
                        try {
                            val started = withContext(Dispatchers.IO) { api(context).startLink() }
                            store.startLinking(started, System.currentTimeMillis())
                            openInApp(context, started.url)
                        } catch (e: IOException) {
                            problem = context.getString(
                                R.string.settings_link_failed,
                                e.message ?: e.javaClass.simpleName,
                            )
                        }
                    }
                }) { Text(stringResource(R.string.settings_link)) }
            }
        }
        problem?.let { Text(it, color = MaterialTheme.colorScheme.error) }

        HorizontalDivider()

        Text(stringResource(R.string.settings_updates), style = MaterialTheme.typography.titleMedium)
        val fetchedAt = state.fetchedAt
        Text(
            if (fetchedAt != null) {
                stringResource(
                    R.string.settings_updated_at,
                    DateUtils.getRelativeTimeSpanString(fetchedAt).toString(),
                )
            } else {
                stringResource(R.string.settings_never_updated)
            },
        )
        state.error?.let { Text(stringResource(R.string.settings_last_error, it)) }
        Text(stringResource(R.string.settings_schedule), style = MaterialTheme.typography.bodySmall)
        OutlinedButton(onClick = { Updates.refreshNow(context) }) {
            Text(stringResource(R.string.settings_refresh))
        }

        HorizontalDivider()

        Button(
            onClick = {
                // A VIEW intent, not a bare launch: LauncherActivity finishes at once when it
                // isn't its task's root, which it never is when started from here.
                context.startActivity(
                    Intent(Intent.ACTION_VIEW, context.getString(R.string.launch_url).toUri())
                        .setClass(context, LauncherActivity::class.java),
                )
            },
            modifier = Modifier.fillMaxWidth(),
        ) { Text(stringResource(R.string.settings_open_app)) }
    }
}

/**
 * Poll the link code until someone confirms it in the browser (then keep the token and
 * refresh the widget) or it expires. Returns a message to show, or null.
 */
private suspend fun waitForConfirmation(context: Context, store: Store, link: PendingLink): String? {
    val api = api(context)
    while (true) {
        if (System.currentTimeMillis() > link.expiresAt) {
            store.cancelLinking()
            return context.getString(R.string.settings_expired)
        }
        val status = try {
            withContext(Dispatchers.IO) { api.linkStatus(link.code) }
        } catch (e: IOException) {
            null // offline for a moment: keep waiting
        }
        when (status) {
            LinkStatus.LINKED -> {
                val account = try {
                    withContext(Dispatchers.IO) { api.accountFor(link.token) }
                } catch (e: IOException) {
                    null
                }
                store.finishLinking(link.token, account)
                TodayWidget().updateAll(context)
                Updates.refreshNow(context)
                return null
            }
            LinkStatus.EXPIRED, LinkStatus.UNKNOWN -> {
                store.cancelLinking()
                return context.getString(R.string.settings_expired)
            }
            LinkStatus.PENDING, null -> delay(3_000)
        }
    }
}
