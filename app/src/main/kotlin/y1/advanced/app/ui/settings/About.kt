package y1.advanced.app.ui.settings

import y1.advanced.app.R
import y1.advanced.app.ui.components.Caption
import y1.advanced.app.ui.components.PageTitle
import y1.advanced.app.ui.components.headerBand
import y1.advanced.app.ui.theme.AdvancedTheme
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal enum class Licence(val label: String, val asset: String) {
    Gpl3("GPL-3.0", "licenses/gpl-3.0.txt"),
    Apache2("Apache-2.0", "licenses/apache-2.0.txt")
}

internal const val Disclaimer = "Independent app. Not made, endorsed or supported by Nisplay. " +
    "Nisplay and Y1 are trademarks of their owner."

internal const val PrivacyText = "No accounts, ads or tracking, and no internet access. Your drills, trainings, " +
    "history and photos stay on this phone. Bluetooth is used only to talk to your Y1."

internal const val RiskText = "A ball machine can injure people. You use this app at your own risk, without warranty."

private const val Libraries = "AndroidX, Compose, Kotlin, Reorderable"

/** Settings › About: the app's version, disclaimer, privacy and safety notes, and licences. */
@Composable
fun About(back: () -> Unit, openLicence: (String) -> Unit) {
    val context = LocalContext.current
    val version = remember {
        runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull().orEmpty()
    }
    AboutContent(version, back) { openLicence(it.name) }
}

@Composable
private fun AboutContent(version: String, back: () -> Unit, openLicence: (Licence) -> Unit) {
    val scroll = rememberScrollState()
    val colors = MaterialTheme.colorScheme
    Column(Modifier.fillMaxSize()) {
        PageTitle("About", back, modifier = Modifier.headerBand(scroll.canScrollBackward))
        Column(Modifier.weight(1f).verticalScroll(scroll).padding(bottom = 24.dp)) {
            Row(Modifier.padding(start = 20.dp, end = 20.dp, top = 16.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                AppIcon()
                Column {
                    Text("Y1 Advanced", style = MaterialTheme.typography.titleLarge)
                    if (version.isNotEmpty()) Caption("Version $version")
                }
            }
            Caption(Disclaimer, Modifier.padding(start = 20.dp, end = 20.dp, top = 16.dp))
            AboutText("Privacy", PrivacyText)
            AboutText("Safety", RiskText)
            SettingsGroup("Licences") {
                SettingsRow(Icons.Outlined.Description, colors.onSurfaceVariant, "Y1 Advanced",
                    { openLicence(Licence.Gpl3) }, value = Licence.Gpl3.label)
                HorizontalDivider(Modifier.padding(start = 60.dp), color = colors.outlineVariant)
                SettingsRow(Icons.Outlined.Description, colors.onSurfaceVariant, "Libraries",
                    { openLicence(Licence.Apache2) }, detail = Libraries, value = Licence.Apache2.label)
            }
        }
    }
}

@Composable
private fun AppIcon() {
    val shape = MaterialTheme.shapes.medium
    // Adaptive icon layers are 108 dp with a 72 dp safe zone. Draw them at 1.5 times the box and clip them.
    Box(Modifier.size(56.dp).clip(shape).border(1.dp, MaterialTheme.colorScheme.outlineVariant, shape),
        contentAlignment = Alignment.Center) {
        Image(painterResource(R.drawable.advanced_icon_background), null, Modifier.requiredSize(84.dp))
        Image(painterResource(R.drawable.advanced_icon_foreground), null, Modifier.requiredSize(84.dp))
    }
}

@Composable
private fun AboutText(title: String, text: String) {
    SettingsGroup(title) {
        Text(text, Modifier.padding(horizontal = 20.dp, vertical = 14.dp), style = MaterialTheme.typography.bodyMedium)
    }
}

internal sealed interface LicenceBlock {
    data class Heading(val text: String) : LicenceBlock
    data class Paragraph(val lead: String?, val text: String, val item: Boolean) : LicenceBlock
}

private val SectionTitle = Regex("""\d+\.\s[A-Z].{0,80}\.""")
private val SectionLead = Regex("""^(\d+\.\s[A-Z][^.]{0,60}\.)\s+(.+)$""")
private val ItemStart = Regex("""^\(?[a-z0-9]\)\s""")

// The licence files break lines at about 72 characters. Join the lines of each paragraph so the phone wraps the text
// itself.
internal fun licenceBlocks(text: String): List<LicenceBlock> = text.split(Regex("""\n\s*\n""")).mapNotNull { chunk ->
    val lines = chunk.lines().filter { it.isNotBlank() }
    if (lines.isEmpty()) return@mapNotNull null
    val joined = lines.joinToString(" ") { it.trim() }.replace(Regex(" {2,}"), " ")
    val centred = lines.all { it.length - it.trimStart().length >= 12 && it.trim().length < 50 }
    when {
        centred -> LicenceBlock.Heading(lines.joinToString("\n") { it.trim() })
        lines.size == 1 && SectionTitle.matches(joined) -> LicenceBlock.Heading(joined)
        else -> {
            val lead = SectionLead.find(joined)
            LicenceBlock.Paragraph(lead?.groupValues?.get(1), lead?.groupValues?.get(2) ?: joined, ItemStart.containsMatchIn(joined))
        }
    }
}

@Composable
fun LicenceText(name: String, back: () -> Unit) {
    val licence = Licence.entries.firstOrNull { it.name == name } ?: Licence.Gpl3
    val context = LocalContext.current
    val blocks by produceState(emptyList<LicenceBlock>(), licence) {
        value = withContext(Dispatchers.IO) {
            licenceBlocks(context.assets.open(licence.asset).bufferedReader().use { it.readText() })
        }
    }
    LicenceContent(licence.label, blocks, back)
}

@Composable
private fun LicenceContent(title: String, blocks: List<LicenceBlock>, back: () -> Unit) {
    val list = rememberLazyListState()
    val type = MaterialTheme.typography
    val colors = MaterialTheme.colorScheme
    Column(Modifier.fillMaxSize()) {
        PageTitle(title, back, modifier = Modifier.headerBand(list.canScrollBackward))
        LazyColumn(Modifier.weight(1f).fillMaxWidth().background(colors.surface), list,
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 32.dp)) {
            items(blocks) { block ->
                when (block) {
                    is LicenceBlock.Heading ->
                        Text(block.text, Modifier.padding(top = 24.dp, bottom = 2.dp), style = type.titleMedium)
                    is LicenceBlock.Paragraph -> Text(
                        buildAnnotatedString {
                            block.lead?.let { withStyle(type.titleSmall.toSpanStyle()) { append(it) }; append(' ') }
                            append(block.text)
                        },
                        Modifier.padding(top = 12.dp, start = if (block.item) 16.dp else 0.dp),
                        style = type.bodyMedium, color = colors.onSurface
                    )
                }
            }
        }
    }
}

@Preview(showBackground = true, widthDp = 410, heightDp = 860)
@Composable
private fun AboutPreview() = AdvancedTheme {
    Surface(color = MaterialTheme.colorScheme.background) { AboutContent("1.0.0", {}, {}) }
}

@Preview(showBackground = true, widthDp = 410, heightDp = 860)
@Composable
private fun LicencePreview() = AdvancedTheme {
    Surface(color = MaterialTheme.colorScheme.background) {
        LicenceContent("Apache-2.0", licenceBlocks("""
                                 Apache License
                           Version 2.0, January 2004

   1. Definitions.

      "License" shall mean the terms and conditions for use, reproduction,
      and distribution as defined by Sections 1 through 9 of this document.

   2. Grant of Copyright License. Subject to the terms and conditions of
      this License, each Contributor hereby grants to You a perpetual.

      (a) You must give any other recipients of the Work or
          Derivative Works a copy of this License; and
        """.trimIndent().prependIndent(" ")), {})
    }
}
