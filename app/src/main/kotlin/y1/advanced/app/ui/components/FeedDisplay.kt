package y1.advanced.app.ui.components

import y1.advanced.app.data.SecondsUnit
import y1.advanced.app.machine.ProgramLevels
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf

internal val LocalFeedSeconds = compositionLocalOf { false }

@Composable
internal fun feedText(feed: Int) = if (LocalFeedSeconds.current) "${ProgramLevels.seconds(feed)}$SecondsUnit" else "$feed"
