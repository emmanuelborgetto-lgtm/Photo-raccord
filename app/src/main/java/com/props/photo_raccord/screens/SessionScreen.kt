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
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.props.photo_raccord.AppDatabase
import com.props.photo_raccord.PlexMono
import com.props.photo_raccord.utils.StorageStatus
import com.props.photo_raccord.utils.checkStorageAccess
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SessionScreen(
    projet: String, sequence: String, decor: String,
    onSequenceChange: (String) -> Unit, onDecorChange: (String) -> Unit,
    onStartCamera: () -> Unit, onOpenGallery: () -> Unit, onBackToProjects: () -> Unit,
    onOpenSettings: () -> Unit
) {
    val context = LocalContext.current
    val photoDao = remember { AppDatabase.getDatabase(context).photoDao() }
    val decorsExistants by photoDao.getDistinctDecorsParProjet(projet).collectAsState(initial = emptyList())
    // Suggestions filtrées (et non plus simplement réordonnées comme avant) : la liste reste
    // toujours courte, ne recouvre jamais le champ de texte, et n'utilise aucun popup — donc
    // aucun risque de faire perdre le focus du champ (et donc de fermer le clavier).
    val filteredDecors = remember(decor, decorsExistants) {
        if (decor.isBlank()) decorsExistants.take(8)
        else decorsExistants.filter { it.contains(decor, ignoreCase = true) }.take(8)
    }

    // Vérification du dossier de stockage dès l'ouverture de cet écran, qui est le premier
    // écran significatif affiché après un redémarrage de l'application (projet déjà
    // sélectionné). Permet de prévenir avant même d'ouvrir l'appareil photo.
    var storageStatus by remember { mutableStateOf<StorageStatus>(StorageStatus.Default) }
    LaunchedEffect(Unit) {
        val prefs = context.getSharedPreferences("photo_raccord_prefs", Context.MODE_PRIVATE)
        val customTreeUri = prefs.getString("storage_tree_uri", null)
        storageStatus = withContext(Dispatchers.IO) { checkStorageAccess(context, customTreeUri) }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .safeDrawingPadding()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // En-tête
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

        // Champ Séquence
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

        // Champ Décor + suggestions sous forme de chips (pas de popup, jamais de recouvrement,
        // clavier stable même quand la liste des décors existants est longue)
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

            if (filteredDecors.isNotEmpty()) {
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    items(filteredDecors) { item ->
                        SuggestionChip(
                            onClick = { onDecorChange(item) },
                            label = { Text(item, fontFamily = PlexMono) }
                        )
                    }
                }
            }
        }

        // Boutons d'action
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
    }
}