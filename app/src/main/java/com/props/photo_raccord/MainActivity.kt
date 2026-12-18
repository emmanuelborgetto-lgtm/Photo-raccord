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

package com.props.photo_raccord

import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.edit
import com.props.photo_raccord.screens.CameraScreen
import com.props.photo_raccord.screens.GalleryScreen
import com.props.photo_raccord.screens.ProjectSelectionScreen
import com.props.photo_raccord.screens.Screen
import com.props.photo_raccord.screens.SessionScreen
import com.props.photo_raccord.screens.SettingsScreen
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { PhotoRaccordApp() }
    }
}

@Composable
fun PhotoRaccordApp() {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("photo_raccord_prefs", Context.MODE_PRIVATE) }
    var currentTheme by remember { mutableStateOf(prefs.getString("app_theme", "DEFAULT") ?: "DEFAULT") }

    PhotoRaccordTheme(context = context, theme = currentTheme) {
        Surface(modifier = Modifier.fillMaxSize().safeDrawingPadding()) {
            AppNavigation(onThemeChanged = { newTheme ->
                currentTheme = newTheme
                prefs.edit { putString("app_theme", newTheme) }
            })
        }
    }
}

@Composable
fun AppNavigation(onThemeChanged: (String) -> Unit) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("photo_raccord_prefs", Context.MODE_PRIVATE) }
    var projet by remember { mutableStateOf(prefs.getString("last_projet", "") ?: "") }
    var sequence by remember { mutableStateOf("") }
    var decor by remember { mutableStateOf("") }
    var prise by remember { mutableStateOf<Int?>(null) }
    var currentScreen by remember { mutableStateOf(if (projet.isNotBlank()) Screen.SESSION else Screen.PROJECT) }

    if (currentScreen != Screen.PROJECT) {
        BackHandler {
            currentScreen = when (currentScreen) {
                Screen.CAMERA, Screen.GALLERY -> Screen.SESSION
                Screen.SETTINGS, Screen.SESSION -> Screen.PROJECT
                else -> Screen.PROJECT
            }
        }
    }

    LaunchedEffect(projet) { prefs.edit { putString("last_projet", projet) } }

    // Le dernier projet ouvert est persisté de façon asynchrone (edit { } = apply(), pas de
    // garantie d'écriture immédiate sur disque). Si l'application est fermée juste après la
    // suppression de ce projet, ce préférence peut donc rester périmée au prochain lancement.
    // On vérifie une fois, au démarrage, que ce projet existe toujours avant d'ouvrir une
    // session dessus, plutôt que d'afficher silencieusement un projet fantôme.
    LaunchedEffect(Unit) {
        if (projet.isNotBlank()) {
            val photoDao = AppDatabase.getDatabase(context).photoDao()
            val exists = withContext(Dispatchers.IO) { photoDao.projetExiste(projet) }
            if (!exists) {
                projet = ""
                currentScreen = Screen.PROJECT
            }
        }
    }

    when (currentScreen) {
        Screen.PROJECT -> ProjectSelectionScreen(
            onProjectSelected = { selectedProjet ->
                projet = selectedProjet
                currentScreen = Screen.SESSION
            },
            onOpenSettings = { currentScreen = Screen.SETTINGS }
        )
        Screen.SESSION -> SessionScreen(
            projet = projet,
            sequence = sequence,
            decor = decor,
            prise = prise,
            onSequenceChange = { sequence = it },
            onDecorChange = { decor = it },
            onPriseChange = { prise = it },
            onStartCamera = { currentScreen = Screen.CAMERA },
            onOpenGallery = { currentScreen = Screen.GALLERY },
            onBackToProjects = { currentScreen = Screen.PROJECT },
            onOpenSettings = { currentScreen = Screen.SETTINGS }
        )
        Screen.CAMERA -> CameraScreen(
            projet = projet,
            sequence = sequence,
            decor = decor,
            prise = prise,
            onPriseChange = { prise = it },
            onClose = { currentScreen = Screen.SESSION }
        )
        Screen.GALLERY -> GalleryScreen(
            projet = projet,
            onClose = { currentScreen = Screen.SESSION }
        )
        Screen.SETTINGS -> SettingsScreen(
            onThemeChanged = onThemeChanged,
            onProjetRenamed = { oldName, newName -> if (projet == oldName) projet = newName },
            onProjetDeleted = { deletedProjet ->
                if (projet == deletedProjet) {
                    projet = ""
                }
                currentScreen = Screen.PROJECT
            },
            onClose = { currentScreen = Screen.PROJECT }
        )
    }
}