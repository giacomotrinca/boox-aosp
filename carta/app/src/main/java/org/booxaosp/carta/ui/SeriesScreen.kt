package org.booxaosp.carta.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import org.booxaosp.carta.Desk
import org.booxaosp.carta.R
import org.booxaosp.carta.data.Item
import org.booxaosp.carta.data.Series
import org.booxaosp.carta.data.finished

/** The chapters of a comic, as a list: their covers would all be alike. It opens where one has arrived. */
@Composable
fun SeriesScreen(desk: Desk, series: Series) {
    var held by remember { mutableStateOf<Item?>(null) }
    BackHandler { if (held != null) held = null else desk.folder = null }

    BoxWithConstraints(Modifier.fillMaxSize().background(Look.Paper).statusBarsPadding().navigationBarsPadding()) {
        val columns = if (maxWidth > maxHeight) 3 else 2
        val rows = maxOf(1, ((maxHeight - 96.dp) / ROW).toInt())
        val size = columns * rows
        val pages = (series.chapters.size + size - 1) / size
        var at by remember(series.folder, series.at?.let { series.chapters[it].path }, size) { mutableIntStateOf((series.at ?: 0) / size) }
        val page = at.coerceIn(0, pages - 1)

        Row(Modifier.fillMaxSize()) {
            Strip {
                Tool(stringResource(R.string.back), onClick = { desk.folder = null }) { Glyph(Icons.Back) }
                if (pages > 1) {
                    Ruler(page, pages, stringResource(R.string.page), Modifier.weight(1f).fillMaxWidth().padding(vertical = 20.dp), vertical = true) { at = it }
                    Words("${page + 1}", Look.Number, Modifier.padding(bottom = 24.dp))
                }
            }
            Column(Modifier.weight(1f).padding(horizontal = Look.Edge).flick { at = (page + if (it) 1 else -1).coerceIn(0, pages - 1) }) {
                Row(Modifier.height(96.dp), Arrangement.spacedBy(36.dp), Alignment.CenterVertically) {
                    Words(series.title, Look.Title, Modifier.weight(1f))
                    Words(pluralStringResource(R.plurals.chapters, series.chapters.size, series.chapters.size), Look.Note)
                }
                Row(Modifier.fillMaxSize(), Arrangement.spacedBy(Look.Edge)) {
                    for (c in 0 until columns) Column(Modifier.weight(1f)) {
                        val from = page * size + c * rows
                        for (i in from until minOf(from + rows, series.chapters.size)) {
                            val chapter = series.chapters[i]
                            Chapter(chapter, i == series.at, { desk.open(chapter) }) { held = chapter }
                        }
                    }
                }
            }
        }
        Box(Modifier.padding(start = Look.Strip - Look.Line).imePadding()) { held?.let { About(desk, it) { held = null } } }
        Notices(desk)
    }
}

private val ROW = 72.dp

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Chapter(item: Item, here: Boolean, onOpen: () -> Unit, onHold: () -> Unit) = Column(
    Modifier.fillMaxWidth().height(ROW).semantics { selected = here }
        .combinedClickable(remember { MutableInteractionSource() }, null, onLongClick = onHold, onClick = onOpen),
) {
    Row(Modifier.weight(1f).fillMaxWidth().notch(here).padding(start = 32.dp), Arrangement.spacedBy(20.dp), Alignment.CenterVertically) {
        Words(item.title, if (here) Look.Strong else Look.Body, Modifier.weight(1f))
        if (item.finished) Words(stringResource(R.string.finished), Look.Note)
        else if (item.count > 0) Words(stringResource(R.string.page_of, item.page + 1, item.count), Look.Note)
    }
    Rule()
}
