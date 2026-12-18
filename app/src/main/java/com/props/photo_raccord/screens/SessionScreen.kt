/*
 * Photoraccord
 * Copyright (C) 2026 Emmanuel Borgetto
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <https://www.gnu.org/licenses/>.
 */
package com.props.photo_raccord.screens

import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.props.photo_raccord.AppDatabase
import com.props.photo_raccord.BarlowCondensed
import com.props.photo_raccord.DecorCount
import com.props.photo_raccord.PlexMono
import com.props.photo_raccord.PhotoEntity
import com.props.photo_raccord.utils.StorageStatus
import com.props.photo_raccord.utils.checkStorageAccess
import com.props.photo_raccord.utils.updatePhotoBanner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardType
import com.props.photo_raccord.utils.stripAccents

@Composable
fun SessionScreen(
    projet: String, sequence: String, decor: String,
    prise: Int?,
    onSequenceChange: (String) -> Unit, onDecorChange: (String) -> Unit,
    onPriseChange: (Int?) -> Unit,
    onStartCamera: () -> Unit, onOpenGallery: () -> Unit, onBackToProjects: () -> Unit,
    onOpenSettings: () -> Unit
) {
    val context = LocalContext.current
    val photoDao = remember { AppDatabase.getDatabase(context).photoDao() }
    val scope = rememberCoroutineScope()

    val decorsExistants by photoDao.getDistinctDecorsParProjet(projet).collectAsState(initial = emptyList())
    val decorCounts by photoDao.getDecorCountsParProjet(projet).collectAsState(initial = emptyList())

    // Reset auto de la prise quand la séquence change. On garde une trace de la séquence
// « précédente » initialisée à la valeur courante : ainsi un simple retour caméra → session
// (recomposition du composable) ne redéclenche pas le reset, seuls les vrais changements
// de séquence le font.
    var previousSequence by remember { mutableStateOf(sequence) }
    LaunchedEffect(sequence) {
        if (sequence != previousSequence) {
            onPriseChange(null)
            previousSequence = sequence
        }
    }

    // Suggestions de décors filtrées par la saisie en cours, insensiblement à la casse
    // ET aux accents (« ete » propose « Été »).
    val filteredDecors = remember(decor, decorsExistants) {
        if (decor.isBlank()) decorsExistants.take(8)
        else {
            val stripped = stripAccents(decor)
            decorsExistants.filter {
                stripAccents(it).contains(stripped, ignoreCase = true)
            }.take(8)
        }
    }

    // --- État de la gestion des décors ---
    var showDecorManagement by remember { mutableStateOf(false) }
    var renameDecorOld by remember { mutableStateOf<String?>(null) }
    var renameProgress by remember { mutableStateOf<Pair<Int, Int>?>(null) }

    // Vérification du dossier de stockage dès l'ouverture de cet écran
    var storageStatus by remember { mutableStateOf<StorageStatus>(StorageStatus.Default) }
    LaunchedEffect(Unit) {
        val prefs = context.getSharedPreferences("photo_raccord_prefs", Context.MODE_PRIVATE)
        val customTreeUri = prefs.getString("storage_tree_uri", null)
        storageStatus = withContext(Dispatchers.IO) { checkStorageAccess(context, customTreeUri) }
    }

    /** Applique un renommage (ou une fusion) de décor sur toutes les photos du projet. */
    fun applyDecorRename(oldDecor: String, newDecor: String) {
        scope.launch {
            val photos = photoDao.getPhotosByProjetAndDecor(projet, oldDecor)
            val total = photos.size
            var done = 0
            var errors = 0
            val updatedPhotos = mutableListOf<PhotoEntity>()

            withContext(Dispatchers.Main) { renameProgress = 0 to total }

            withContext(Dispatchers.IO) {
                photos.forEach { photo ->
                    val success = updatePhotoBanner(
                        context,
                        photo.uri,
                        photo.projet,
                        photo.sequence,
                        newDecor,
                        photo.date,
                        photo.prise
                    )
                    if (success) {
                        updatedPhotos.add(photo.copy(decor = newDecor))
                    } else {
                        errors++
                    }
                    done++
                    withContext(Dispatchers.Main) { renameProgress = done to total }
                }
                if (updatedPhotos.isNotEmpty()) {
                    photoDao.updatePhotos(updatedPhotos)
                }
            }

            withContext(Dispatchers.Main) {
                renameProgress = null
                val message = buildString {
                    append("${updatedPhotos.size}/$total photo(s) mise(s) à jour")
                    if (errors > 0) append(" — $errors erreur(s)")
                }
                Toast.makeText(context, message, Toast.LENGTH_LONG).show()
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .safeDrawingPadding()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // --- En-tête ---
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.Start,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                IconButton(onClick = onBackToProjects) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Changer de projet")
                }
                Column {
                    Text(
                        text = projet.uppercase(),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.titleLarge,
                    )
                }
            }
        }

        HorizontalDivider()

        if (storageStatus is StorageStatus.PermissionLost || storageStatus is StorageStatus.FolderMissing) {
            Surface(
                color = MaterialTheme.colorScheme.errorContainer,
                shape = MaterialTheme.shapes.small,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        "Dossier de stockage inaccessible",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = onOpenSettings) {
                        Text("Paramètres", fontFamily = PlexMono)
                    }
                }
            }
        }

        // --- Champ Séquence ---
        OutlinedTextField(
            value = sequence,
            onValueChange = onSequenceChange,
            label = { Text("SÉQUENCE", fontFamily = PlexMono) },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            trailingIcon = {
                if (sequence.isNotEmpty()) {
                    IconButton(onClick = { onSequenceChange("") }) {
                        Icon(Icons.Default.Close, contentDescription = "Effacer")
                    }
                }
            }
        )

        // --- Champ Décor + suggestions + bouton Gérer ---
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = decor,
                onValueChange = onDecorChange,
                label = { Text("DÉCOR", fontFamily = PlexMono) },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                trailingIcon = {
                    if (decor.isNotEmpty()) {
                        IconButton(onClick = { onDecorChange("") }) {
                            Icon(Icons.Default.Close, contentDescription = "Effacer")
                        }
                    }
                }
            )

            // La LazyRow s'affiche dès qu'il y a des décors dans le projet, même si le filtre
// courant n'en laisse passer aucun : le chip "Gérer" reste ainsi toujours accessible.
            if (decorCounts.isNotEmpty()) {
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    item(key = "__manage__") {
                        AssistChip(
                            onClick = { showDecorManagement = true },
                            label = {
                                Text("Gérer (${decorCounts.size})", fontFamily = PlexMono)
                            },
                            leadingIcon = {
                                Icon(
                                    Icons.Default.Edit,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        )
                    }
                    items(filteredDecors) { item ->
                        SuggestionChip(
                            onClick = { onDecorChange(item) },
                            label = { Text(item, fontFamily = PlexMono) }
                        )
                    }
                }
            }
        }

        // --- Boutons d'action ---
        Button(
            onClick = onStartCamera,
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp),
            enabled = sequence.isNotBlank() && decor.isNotBlank()
        ) {
            Text(
                text = "OUVRIR L'APPAREIL PHOTO",
                style = MaterialTheme.typography.labelLarge,
                fontFamily = PlexMono
            )
        }

        OutlinedButton(
            onClick = onOpenGallery,
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
        ) {
            Text(
                text = "VOIR LA GALERIE DU PROJET",
                style = MaterialTheme.typography.labelLarge,
                fontFamily = PlexMono
            )
        }

        // --- Champ Prise (optionnel, numérique) ---
        OutlinedTextField(
            value = prise?.toString() ?: "",
            onValueChange = { value ->
                val digitsOnly = value.filter { it.isDigit() }.take(6)
                onPriseChange(digitsOnly.toIntOrNull())
            },
            label = { Text("PRISE (optionnel)", fontFamily = PlexMono) },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            trailingIcon = {
                if (prise != null) {
                    IconButton(onClick = { onPriseChange(null) }) {
                        Icon(Icons.Default.Close, contentDescription = "Effacer la prise")
                    }
                }
            }
        )
    }

    // --- Dialogue : gestion des décors ---
    if (showDecorManagement) {
        DecorManagementDialog(
            projet = projet,
            decors = decorCounts,
            onRenameRequest = { oldDecor -> renameDecorOld = oldDecor },
            onDismiss = { showDecorManagement = false }
        )
    }

    // --- Dialogue : renommage d'un décor ---
    renameDecorOld?.let { oldDecor ->
        RenameDecorDialog(
            oldDecor = oldDecor,
            existingDecorsInProject = decorsExistants,
            onConfirm = { newDecor ->
                renameDecorOld = null
                applyDecorRename(oldDecor, newDecor)
            },
            onDismiss = { renameDecorOld = null }
        )
    }

    // --- Dialogue : progression (modal, non annulable) ---
    renameProgress?.let { [current, total] ->
        AlertDialog(
            onDismissRequest = { /* non annulable */ },
            properties = DialogProperties(
                dismissOnBackPress = false,
                dismissOnClickOutside = false
            ),
            title = {
                Text(
                    "Mise à jour en cours",
                    fontFamily = BarlowCondensed,
                    fontWeight = FontWeight.SemiBold
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "$current / $total photo${if (total > 1) "s" else ""}",
                        fontFamily = PlexMono
                    )
                    LinearProgressIndicator(
                        progress = { current.toFloat() / total.coerceAtLeast(1) },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {}
        )
    }
}

/** Liste les décors du projet avec leur nombre de photos. */
@Composable
private fun DecorManagementDialog(
    projet: String,
    decors: List<DecorCount>,
    onRenameRequest: (oldDecor: String) -> Unit,
    onDismiss: () -> Unit
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.92f)
                .fillMaxHeight(0.8f),
            shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.surface
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "DÉCORS DU PROJET",
                        style = MaterialTheme.typography.titleMedium,
                        fontFamily = BarlowCondensed,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, contentDescription = "Fermer")
                    }
                }
                Text(
                    projet.uppercase(),
                    style = MaterialTheme.typography.bodySmall,
                    fontFamily = PlexMono,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(12.dp))
                HorizontalDivider()
                Spacer(Modifier.height(8.dp))

                if (decors.isEmpty()) {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            "Aucun décor enregistré dans ce projet.",
                            fontFamily = PlexMono,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        items(decors, key = { it.decor }) { decorInfo ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    decorInfo.decor,
                                    style = MaterialTheme.typography.bodyLarge,
                                    fontFamily = BarlowCondensed,
                                    modifier = Modifier.weight(1f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    "${decorInfo.count} photo${if (decorInfo.count > 1) "s" else ""}",
                                    style = MaterialTheme.typography.bodySmall,
                                    fontFamily = PlexMono,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 8.dp)
                                )
                                IconButton(onClick = { onRenameRequest(decorInfo.decor) }) {
                                    Icon(
                                        Icons.Default.Edit,
                                        contentDescription = "Renommer ${decorInfo.decor}",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Dialogue de renommage d'un décor du projet courant, avec détection de conflit
 * en temps réel. Règles :
 * - Le nom saisi est trim() avant validation.
 * - Vide → bouton désactivé.
 * - Identique à l'ancien nom (après trim) → bouton désactivé (no-op).
 * - Conflit (un autre décor du même projet correspond insensiblement à la casse) →
 *   le bouton devient "Fusionner" et on renvoie la valeur EXISTANTE du décor
 *   (casse préservée). C'est l'existant qui prime lors d'une fusion.
 */
@Composable
private fun RenameDecorDialog(
    oldDecor: String,
    existingDecorsInProject: List<String>,
    onConfirm: (newDecor: String) -> Unit,
    onDismiss: () -> Unit
) {
    var newDecor by remember(oldDecor) { mutableStateOf(oldDecor) }
    val trimmedNew = newDecor.trim()

    val conflict: String? = remember(trimmedNew, existingDecorsInProject, oldDecor) {
        if (trimmedNew.isEmpty()) return@remember null
        val others = existingDecorsInProject.filter { it != oldDecor }
        // 1. Match exact (comportement inchangé)
        others.firstOrNull { it == trimmedNew }
            ?: run {
                // 2. Match insensible à la casse ET aux accents
                val strippedNew = stripAccents(trimmedNew)
                val matches = others.filter {
                    stripAccents(it.trim()).equals(strippedNew, ignoreCase = true)
                }
                if (matches.isEmpty()) null
                else {
                    // Fusion : « assumons que l'accent est la bonne orthographe ».
                    // Priorité : 1) un candidat existant accentué, 2) la saisie si accentuée,
                    // 3) à défaut le premier candidat existant (cohérent avec Q8 : première
                    // occurrence conservée pour casse/accents équivalents).
                    val accentedMatch = matches.firstOrNull { it != stripAccents(it) }
                    val userAccented = trimmedNew != strippedNew
                    when {
                        accentedMatch != null -> accentedMatch
                        userAccented -> trimmedNew
                        else -> matches.first()
                    }
                }
            }
    }

    val isNoOp = trimmedNew == oldDecor
    val isEmpty = trimmedNew.isEmpty()
    val canConfirm = !isEmpty && !isNoOp

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                "Renommer le décor",
                fontFamily = BarlowCondensed,
                fontWeight = FontWeight.SemiBold
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = newDecor,
                    onValueChange = { newDecor = it },
                    label = { Text("Nouveau nom", fontFamily = PlexMono) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                if (conflict != null) {
                    // « équivalent » plutôt que « nommé » : avec la détection accent-insensible,
                    // le décor existant peut avoir une orthographe légèrement différente
                    // (« Vehicule » existant vs « Véhicule » saisi) — on annonce le nom final.
                    Text(
                        "Un décor équivalent existe déjà dans ce projet. Les photos seront fusionnées sous le nom « $conflict ».",
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = PlexMono,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val target = conflict ?: trimmedNew
                    onConfirm(target)
                },
                enabled = canConfirm
            ) {
                Text(
                    if (conflict != null) "Fusionner" else "Renommer",
                    fontFamily = PlexMono
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Annuler") }
        }
    )
}