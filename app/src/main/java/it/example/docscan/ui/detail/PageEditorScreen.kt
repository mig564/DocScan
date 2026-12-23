package it.example.docscan.ui.detail

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.RotateRight
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import it.example.docscan.R
import it.example.docscan.data.PageEntry
import it.example.docscan.ui.AppMenu
import it.example.docscan.ui.BarIcon
import it.example.docscan.ui.ConfirmDialog
import it.example.docscan.ui.PageEditUi
import it.example.docscan.ui.theme.Accent
import it.example.docscan.ui.theme.CornerMedium
import it.example.docscan.ui.theme.DangerText
import it.example.docscan.ui.theme.OnAccent
import it.example.docscan.ui.theme.OnSurface
import it.example.docscan.ui.theme.OnSurfaceFaint
import it.example.docscan.ui.theme.OnSurfaceMid
import it.example.docscan.ui.theme.OnSurfaceStrong
import it.example.docscan.ui.theme.OnSurfaceVariant
import it.example.docscan.ui.theme.OutlineSoft
import it.example.docscan.ui.theme.Surface
import it.example.docscan.ui.theme.SurfaceContainer
import it.example.docscan.ui.theme.SurfaceDim
import it.example.docscan.ui.theme.TextBody
import it.example.docscan.ui.theme.TextLabel
import it.example.docscan.ui.theme.TextMeta
import it.example.docscan.ui.theme.TextSubtitle

private val ActionsHeight = 76.dp

/**
 * Griglia di miniature da selezionare; tenendone premuta una la si trascina. Non si
 * scrive niente finché non si preme "Fatto".
 */
@Composable
fun PageEditorScreen(
    ui: PageEditUi,
    toast: String?,
    loadThumb: suspend (PageEntry) -> Bitmap?,
    onToggle: (Int) -> Unit,
    onMoveTo: (Int, Int) -> Unit,
    onMove: (Int) -> Unit,
    onRotate: () -> Unit,
    onRetake: () -> Unit,
    onDelete: () -> Unit,
    onAdd: () -> Unit,
    onDone: () -> Unit,
    onClose: () -> Unit,
    onCancelDiscard: () -> Unit,
    onDiscard: () -> Unit,
) {
    val edit = ui.edit
    BackHandler { onClose() }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().background(Surface)) {
            EditorTopBar(ui, onClose, onDone)

            Column(
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .background(SurfaceDim)
                    .verticalScroll(rememberScrollState())
                    .padding(20.dp),
            ) {
                if (!edit.isCard) {
                    Text(stringResource(R.string.edit_hint), fontSize = TextLabel, color = OnSurfaceMid)
                    Spacer(Modifier.height(14.dp))
                }
                PageGrid(ui, loadThumb, onToggle, onMoveTo, onAdd)
            }

            EditorActions(ui, onRotate, onRetake, onMove, onDelete)
        }
        if (toast != null) Toast(toast, Modifier.align(Alignment.BottomCenter).padding(bottom = ActionsHeight))
    }

    if (ui.confirmDiscard) {
        ConfirmDialog(
            title = stringResource(R.string.discard_changes),
            message = stringResource(R.string.discard_changes_body),
            confirmLabel = stringResource(R.string.discard),
            onConfirm = onDiscard,
            onDismiss = onCancelDiscard,
        )
    }
}

@Composable
private fun EditorTopBar(ui: PageEditUi, onClose: () -> Unit, onDone: () -> Unit) {
    val edit = ui.edit
    Row(
        modifier = Modifier.fillMaxWidth().height(60.dp).padding(start = 8.dp, end = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        BarIcon(Icons.Default.Close, stringResource(R.string.close_editor), onClose, enabled = !ui.saving)
        Column(Modifier.weight(1f)) {
            Text(
                stringResource(R.string.edit_pages),
                fontSize = TextSubtitle,
                fontWeight = FontWeight.Medium,
                color = OnSurface,
            )
            Text(
                pluralStringResource(
                    R.plurals.edit_selected, edit.selected.size, edit.selected.size, edit.entries.size,
                ),
                fontSize = TextLabel,
                color = OnSurfaceVariant,
            )
        }
        Box(
            modifier = Modifier
                .heightIn(min = 48.dp)
                .clip(CornerMedium)
                .clickable(enabled = !ui.saving, onClick = onDone),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                stringResource(if (ui.saving) R.string.saving_pages else R.string.edit_done),
                fontSize = TextBody,
                fontWeight = FontWeight.Medium,
                color = OnAccent,
                modifier = Modifier
                    .clip(CornerMedium)
                    .background(if (ui.saving) OnSurfaceFaint else Accent)
                    .padding(horizontal = 18.dp, vertical = 10.dp),
            )
        }
    }
    Box(Modifier.fillMaxWidth().height(1.dp).background(OutlineSoft))
}

/** Barra in fondo. Per una tessera c'è solo "Rifai", perché fronte e retro restano al loro posto. */
@Composable
private fun EditorActions(
    ui: PageEditUi,
    onRotate: () -> Unit,
    onRetake: () -> Unit,
    onMove: (Int) -> Unit,
    onDelete: () -> Unit,
) {
    val edit = ui.edit
    val idle = !ui.saving
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(ActionsHeight)
            .background(SurfaceContainer),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (!edit.isCard) {
            BottomAction(
                Icons.AutoMirrored.Filled.RotateRight,
                stringResource(R.string.rotate),
                idle && edit.canRotate,
                OnSurfaceStrong,
                onRotate,
                Modifier.weight(1f),
            )
        }
        BottomAction(
            Icons.Default.CameraAlt,
            stringResource(R.string.retake),
            idle && edit.canRetake,
            OnSurfaceStrong,
            onRetake,
            Modifier.weight(1f),
        )
        if (!edit.isCard) {
            Box(Modifier.weight(1f)) {
                var open by remember { mutableStateOf(false) }
                BottomAction(
                    Icons.Default.SwapHoriz,
                    stringResource(R.string.move_pages),
                    idle && edit.canReorder,
                    OnSurfaceStrong,
                    { open = true },
                    Modifier.fillMaxWidth(),
                )
                AppMenu(expanded = open, onDismiss = { open = false }) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.move_left), fontSize = TextBody, color = OnSurface) },
                        leadingIcon = { Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, null, tint = OnSurfaceMid) },
                        onClick = { open = false; onMove(-1) },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.move_right), fontSize = TextBody, color = OnSurface) },
                        leadingIcon = { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = OnSurfaceMid) },
                        onClick = { open = false; onMove(1) },
                    )
                }
            }
            BottomAction(
                Icons.Default.Delete,
                stringResource(R.string.delete),
                idle && edit.selected.isNotEmpty(),
                DangerText,
                onDelete,
                Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun BottomAction(
    icon: ImageVector,
    label: String,
    enabled: Boolean,
    color: Color,
    onClick: () -> Unit,
    modifier: Modifier,
) {
    Column(
        modifier = modifier
            .height(ActionsHeight)
            .clickable(enabled = enabled, onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        val tint = if (enabled) color else OnSurfaceFaint
        Icon(icon, null, Modifier.size(22.dp), tint)
        Text(label, fontSize = TextMeta, color = tint, modifier = Modifier.padding(top = 5.dp))
    }
}
