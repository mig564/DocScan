package it.example.docscan.ui.review

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import it.example.docscan.R
import it.example.docscan.data.Folder as DocFolder
import it.example.docscan.ui.BackButton
import it.example.docscan.ui.BottomSheet
import it.example.docscan.ui.ExportStage
import it.example.docscan.ui.PendingScan
import it.example.docscan.ui.folderName
import it.example.docscan.ui.pendingPageLabel
import it.example.docscan.ui.theme.CornerMedium
import it.example.docscan.ui.theme.CornerSmall
import it.example.docscan.ui.theme.Accent
import it.example.docscan.ui.theme.OnSurface
import it.example.docscan.ui.theme.OnSurfaceFaint
import it.example.docscan.ui.theme.OnSurfaceVariant
import it.example.docscan.ui.theme.OutlineDashed
import it.example.docscan.ui.theme.SurfaceContainer
import it.example.docscan.ui.theme.TextBody
import it.example.docscan.ui.theme.TextLabel
import it.example.docscan.ui.theme.TextTitle

/** Pannello di salvataggio: destinazione, cartella, avanzamento. */
@Composable
internal fun ExportSheet(
    pending: PendingScan,
    stage: ExportStage,
    folders: List<DocFolder>,
    onShowFolders: () -> Unit,
    onBackToDestinations: () -> Unit,
    onSaveToFolder: (DocFolder) -> Unit,
    onExportExternal: () -> Unit,
    onDismiss: () -> Unit,
) {
    BottomSheet(
        onDismiss = onDismiss,
        dismissible = stage != ExportStage.BUSY,
        // Dalla scelta della cartella il back torna alle destinazioni invece di
        // chiudere: è un passo dentro il pannello, non un'uscita, e infatti non
        // ha bisogno di animazione perché il pannello resta dov'è.
        onBack = if (stage == ExportStage.FOLDERS) onBackToDestinations else null,
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 24.dp),
    ) {
        // Altezza minima comune alle tre fasi, così il pannello non salta
        // passando da "dove salvo" a "quale cartella" a "sto salvando".
        Column(Modifier.heightIn(min = 248.dp)) {
            when (stage) {
                ExportStage.DESTINATIONS -> {
                    Text(stringResource(R.string.save_sheet_title, pendingPageLabel(pending.pageCount, pending.scanMode.isTwoSided)), fontSize = TextTitle, color = OnSurface)
                    Text(
                        stringResource(R.string.save_sheet_subtitle),
                        fontSize = TextLabel,
                        color = OnSurfaceVariant,
                        modifier = Modifier.padding(bottom = 16.dp),
                    )
                    DestinationRow(
                        icon = Icons.Default.Folder,
                        label = stringResource(R.string.dest_archive),
                        sub = stringResource(R.string.dest_archive_desc),
                        onClick = onShowFolders,
                    )
                    Spacer(Modifier.height(8.dp))
                    DestinationRow(
                        icon = Icons.Default.Download,
                        label = stringResource(R.string.dest_external),
                        sub = stringResource(R.string.dest_external_desc),
                        onClick = onExportExternal,
                    )
                    Text(
                        stringResource(R.string.save_sheet_note),
                        fontSize = TextLabel,
                        color = OnSurfaceVariant,
                        modifier = Modifier.padding(top = 14.dp),
                    )
                }

                ExportStage.FOLDERS -> {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        BackButton(
                            onClick = onBackToDestinations,
                            size = 38.dp,
                            iconSize = 21.dp,
                        )
                        Spacer(Modifier.width(10.dp))
                        Column {
                            Text(stringResource(R.string.choose_folder), fontSize = TextTitle, color = OnSurface)
                            Text(stringResource(R.string.choose_folder_subtitle), fontSize = TextLabel, color = OnSurfaceVariant)
                        }
                    }
                    Column(
                        modifier = Modifier
                            .heightIn(max = 186.dp)
                            .verticalScroll(rememberScrollState())
                            .padding(top = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        folders.forEach { folder ->
                            DestinationRow(
                                icon = Icons.Default.Folder,
                                label = folderName(folder),
                                sub = stringResource(R.string.on_phone),
                                onClick = { onSaveToFolder(folder) },
                            )
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(56.dp)
                                .clip(CornerMedium)
                                .border(1.dp, OutlineDashed, CornerMedium)
                                .padding(horizontal = 16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                        ) {
                            Icon(Icons.Default.CreateNewFolder, null, Modifier.size(22.dp), Accent)
                            Text(stringResource(R.string.folders_from_archive), fontSize = TextBody, color = OnSurfaceFaint)
                        }
                    }
                }

                ExportStage.BUSY -> {
                    Text(stringResource(R.string.saving), fontSize = TextTitle, color = OnSurface)
                    Text(
                        "${pending.fileName}.pdf · ${pendingPageLabel(pending.pageCount, pending.scanMode.isTwoSided)}",
                        fontSize = TextLabel,
                        color = OnSurfaceVariant,
                        modifier = Modifier.padding(bottom = 20.dp),
                    )
                    LinearProgressIndicator(
                        modifier = Modifier.fillMaxWidth().height(6.dp).clip(CornerSmall),
                        color = Accent,
                    )
                    Spacer(Modifier.height(26.dp))
                }

                ExportStage.CLOSED -> Unit
            }
        }
    }
}

/** Riga di una destinazione o di una cartella. */
@Composable
private fun DestinationRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    sub: String,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(58.dp)
            .clip(CornerMedium)
            .background(SurfaceContainer)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Icon(icon, null, Modifier.size(22.dp), Accent)
        Column(Modifier.weight(1f)) {
            Text(label, fontSize = TextBody, fontWeight = FontWeight.Medium, color = OnSurface)
            Text(sub, fontSize = TextLabel, color = OnSurfaceVariant)
        }
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, Modifier.size(19.dp), OnSurfaceFaint)
    }
}
