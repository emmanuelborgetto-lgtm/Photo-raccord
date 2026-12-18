/*
 * Photoraccord
 * Copyright (C) 2026 Emmanuel Borgetto
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */

package com.props.photo_raccord.screens

import android.content.ClipData
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.items          // pour LazyRow (BatchEditPhotoDialog, EditPhotoDialog)
import androidx.compose.foundation.lazy.grid.items     // pour LazyVerticalGrid (grille des photos)
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.ArrowDropUp
import androidx.compose.material.icons.filled.BrokenImage
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckBox
import androidx.compose.material.icons.filled.CheckBoxOutlineBlank
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.FileProvider
import androidx.core.net.toUri
import androidx.lifecycle.viewmodel.compose.viewModel
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.props.photo_raccord.AppDatabase
import com.props.photo_raccord.BarlowCondensed
import com.props.photo_raccord.PlexMono
import com.props.photo_raccord.PhotoEntity
import com.props.photo_raccord.utils.deletePhotoFile
import com.props.photo_raccord.utils.importAndProcessPhoto
import com.props.photo_raccord.utils.updatePhotoBanner
import com.props.photo_raccord.viewmodel.GalleryViewModel
import com.props.photo_raccord.viewmodel.GalleryViewModelFactory
import com.props.photo_raccord.viewmodel.SortOption
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import androidx.compose.material.icons.filled.Crop
import com.props.photo_raccord.utils.CropQuad
import com.props.photo_raccord.utils.cropPhotoWithPerspective
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import com.props.photo_raccord.utils.formatTagsForDisplay
import com.props.photo_raccord.utils.parseStoredTags
import com.props.photo_raccord.utils.parseTags
import com.props.photo_raccord.utils.serializeTags
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.ui.draw.rotate
import com.props.photo_raccord.utils.stripAccents

@Composable
fun GalleryScreen(projet: String, onClose: () -> Unit) {
    val context = LocalContext.current
    val photoDao = remember { AppDatabase.getDatabase(context).photoDao() }
    val factory = remember { GalleryViewModelFactory(photoDao) }
    val viewModel: GalleryViewModel = viewModel(factory = factory)

    LaunchedEffect(projet) {
        viewModel.initProjet(projet)
    }

    val groupedPhotos by viewModel.groupedPhotosWithIndex.collectAsState()
    val filteredSortedIndexedPhotos by viewModel.filteredSortedIndexedPhotos.collectAsState()
    val decorsExistants by viewModel.decorsExistants.collectAsState()
    val searchQuery by viewModel.searchQuery.collectAsState()
    val sortOption by viewModel.sortOption.collectAsState()

    val sortStates = remember {
        mutableStateOf(mapOf("date" to false, "sequence" to false, "decor" to false))
    }

    fun handleSortClick(sortType: String) {
        val newState = !(sortStates.value[sortType] ?: false)
        sortStates.value = sortStates.value.toMutableMap().apply { put(sortType, newState) }
        viewModel.sortOption.value = when (sortType) {
            "date" -> if (newState) SortOption.DATE_ASC else SortOption.DATE_DESC
            "sequence" -> if (newState) SortOption.SEQUENCE_ASC else SortOption.SEQUENCE_DESC
            "decor" -> if (newState) SortOption.DECOR_ASC else SortOption.DECOR_DESC
            else -> SortOption.DATE_DESC
        }
    }

    // État sélection multiple
    var selectedPhotoIds by remember { mutableStateOf<Set<Long>>(emptySet()) }
    var showBatchEditDialog by remember { mutableStateOf(false) }
    var showBatchDeleteConfirm by remember { mutableStateOf(false) }
    var batchProgress by remember { mutableStateOf<Pair<Int, Int>?>(null) }

    // Groupes repliés (clé = chaîne d'en-tête telle qu'exposée par groupedPhotosWithIndex).
    // Pur état d'UI : non persisté, perdu en quittant l'écran galerie.
    var collapsedGroups by remember { mutableStateOf<Set<String>>(emptySet()) }
    var lastSearchQuery by remember { mutableStateOf("") }

    // On déplie automatiquement tous les groupes quand l'utilisateur commence une nouvelle
    // recherche (transition vide → non vide). Si l'utilisateur replie un groupe manuellement
    // pendant une recherche en cours, on respecte son choix : pas de redéploiement à chaque
    // frappe.
    LaunchedEffect(searchQuery) {
        if (lastSearchQuery.isBlank() && searchQuery.isNotBlank()) {
            collapsedGroups = emptySet()
        }
        lastSearchQuery = searchQuery
    }

    val selectionMode = selectedPhotoIds.isNotEmpty()
    val visibleIds = remember(filteredSortedIndexedPhotos) {
        filteredSortedIndexedPhotos.map { it.second.id }.toSet()
    }
    val allVisibleSelected = remember(selectedPhotoIds, visibleIds) {
        visibleIds.isNotEmpty() && selectedPhotoIds.containsAll(visibleIds)
    }

    // Back : quitte le mode sélection (prioritaire sur le BackHandler d'AppNavigation, car
    // enregistré après lui dans la hiérarchie de composition).
    if (selectionMode) {
        BackHandler { selectedPhotoIds = emptySet() }
    }

    // État ancien (fullscreen)
    var selectedPhotoId by remember { mutableStateOf<Long?>(null) }

    // Version par photo, incrémentée quand le fichier image est modifié sur place
    // (bandeau ou recadrage). Sert de clé de cache Coil pour forcer le rechargement
    // de la vignette ET de l'image plein écran, sans changer l'URI stockée en base.
    var photoVersions by remember { mutableStateOf<Map<Long, Int>>(emptyMap()) }
    fun bumpPhotoVersion(photoId: Long) {
        photoVersions = photoVersions + (photoId to ((photoVersions[photoId] ?: 0) + 1))
    }
    var importedSourceUri by remember { mutableStateOf<Uri?>(null) }
    var showImportDialog by remember { mutableStateOf(false) }
    var importError by remember { mutableStateOf<String?>(null) }

    val snapshotPhotoList = remember(filteredSortedIndexedPhotos) {
        filteredSortedIndexedPhotos.map { it.second }
    }

    val scope = rememberCoroutineScope()

    val imagePickerLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            importedSourceUri = uri
            showImportDialog = true
        }
    }

    // --- Actions groupées ---

    fun applyBatchEdit(newSequence: String?, newDecor: String?) {
        val ids = selectedPhotoIds.toList()
        if (ids.isEmpty()) return
        scope.launch(Dispatchers.IO) {
            val photos = photoDao.getPhotosByIds(ids)
            batchProgress = 0 to photos.size
            var errors = 0
            val updatedPhotos = mutableListOf<PhotoEntity>()
            photos.forEachIndexed { index, photo ->
                try {
                    val updated = photo.copy(
                        sequence = newSequence ?: photo.sequence,
                        decor = newDecor ?: photo.decor
                    )
                    if (updated != photo) {
                        updatePhotoBanner(
                            context, updated.uri, updated.projet,
                            updated.sequence, updated.decor, updated.date,
                            updated.prise
                        )
                        updatedPhotos.add(updated)
                    }
                } catch (e: Exception) {
                    android.util.Log.e("GalleryScreen", "Erreur MAJ photo ${photo.id}", e)
                    errors++
                }
                batchProgress = (index + 1) to photos.size
            }
            if (updatedPhotos.isNotEmpty()) photoDao.updatePhotos(updatedPhotos)
            withContext(Dispatchers.Main) {
                batchProgress = null
                selectedPhotoIds = emptySet()
                if (errors > 0) {
                    android.widget.Toast.makeText(
                        context, "$errors erreur(s) lors de la mise à jour",
                        android.widget.Toast.LENGTH_LONG
                    ).show()
                }
            }
        }
    }

    fun applyBatchDelete() {
        val ids = selectedPhotoIds.toList()
        if (ids.isEmpty()) return
        scope.launch(Dispatchers.IO) {
            val photos = photoDao.getPhotosByIds(ids)
            photos.forEach { deletePhotoFile(context, it) }
            photoDao.deletePhotos(photos)
            withContext(Dispatchers.Main) {
                selectedPhotoIds = emptySet()
                android.widget.Toast.makeText(
                    context, "${photos.size} photo(s) supprimée(s)",
                    android.widget.Toast.LENGTH_SHORT
                ).show()
            }
        }
    }

    fun shareMultiplePhotos() {
        val ids = selectedPhotoIds.toList()
        if (ids.isEmpty()) return
        scope.launch(Dispatchers.IO) {
            val photos = photoDao.getPhotosByIds(ids)
            val uris = photos.mapNotNull { photo ->
                try {
                    val sourceUri = photo.uri.toUri()
                    if (sourceUri.scheme == "file") {
                        FileProvider.getUriForFile(
                            context,
                            "${context.packageName}.fileprovider",
                            File(sourceUri.path!!)
                        )
                    } else sourceUri
                } catch (e: Exception) {
                    android.util.Log.e("GalleryScreen", "URI partage ${photo.id}", e)
                    null
                }
            }
            withContext(Dispatchers.Main) {
                if (uris.isEmpty()) {
                    android.widget.Toast.makeText(
                        context, "Impossible de partager les photos sélectionnées",
                        android.widget.Toast.LENGTH_SHORT
                    ).show()
                    return@withContext
                }
                try {
                    val intent = Intent(Intent.ACTION_SEND_MULTIPLE).apply {
                        type = "image/jpeg"
                        putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(uris))
                        clipData = ClipData.newUri(context.contentResolver, "Photos", uris.first()).apply {
                            uris.drop(1).forEach { addItem(ClipData.Item(it)) }
                        }
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    context.startActivity(
                        Intent.createChooser(intent, "Partager ${uris.size} photo(s)")
                    )
                } catch (e: Exception) {
                    android.widget.Toast.makeText(
                        context, "Impossible de partager : ${e.message}",
                        android.widget.Toast.LENGTH_LONG
                    ).show()
                }
            }
        }
    }

    // --- UI ---

    Box(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier.fillMaxSize().safeDrawingPadding()
        ) {
            CenterAlignedTopAppBar(
                navigationIcon = {
                    IconButton(onClick = {
                        if (selectionMode) selectedPhotoIds = emptySet() else onClose()
                    }) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            if (selectionMode) "Annuler la sélection" else "Retour"
                        )
                    }
                },
                title = {
                    if (selectionMode) {
                        Text(
                            "${selectedPhotoIds.size} sélectionnée${if (selectedPhotoIds.size > 1) "s" else ""}",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.titleLarge
                        )
                    } else {
                        Text(
                            projet.uppercase(),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.titleLarge
                        )
                    }
                },
                actions = {
                    if (selectionMode) {
                        IconButton(onClick = {
                            selectedPhotoIds =
                                if (allVisibleSelected) selectedPhotoIds - visibleIds
                                else selectedPhotoIds + visibleIds
                        }) {
                            Icon(
                                if (allVisibleSelected) Icons.Default.CheckBox else Icons.Default.CheckBoxOutlineBlank,
                                contentDescription = if (allVisibleSelected) "Tout désélectionner" else "Tout sélectionner"
                            )
                        }
                        IconButton(onClick = { showBatchEditDialog = true }) {
                            Icon(Icons.Default.Edit, "Modifier la sélection")
                        }
                        IconButton(onClick = { shareMultiplePhotos() }) {
                            Icon(Icons.Default.Share, "Partager la sélection")
                        }
                        IconButton(onClick = { showBatchDeleteConfirm = true }) {
                            Icon(Icons.Default.Delete, "Supprimer la sélection")
                        }
                    } else {
                        IconButton(onClick = { imagePickerLauncher.launch(arrayOf("image/*")) }) {
                            Icon(Icons.Default.Add, "Importer une photo")
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                    titleContentColor = MaterialTheme.colorScheme.onSurface
                ),
                modifier = Modifier.fillMaxWidth()
            )

            Column(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)
            ) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { viewModel.searchQuery.value = it },
                    modifier = Modifier.fillMaxWidth(),
                    placeholder = { Text("Rechercher...", fontFamily = PlexMono) },
                    leadingIcon = { Icon(Icons.Default.Search, "Rechercher") },
                    trailingIcon = {
                        if (searchQuery.isNotEmpty()) {
                            IconButton(onClick = { viewModel.searchQuery.value = "" }) {
                                Icon(Icons.Default.Close, "Effacer la recherche")
                            }
                        }
                    },
                    singleLine = true,
                    shape = MaterialTheme.shapes.medium
                )
                Spacer(Modifier.height(8.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SortButton(
                        "Date",
                        sortOption == SortOption.DATE_ASC || sortOption == SortOption.DATE_DESC,
                        sortStates.value["date"] ?: false,
                        { handleSortClick("date") },
                        Modifier.weight(1f)
                    )
                    SortButton(
                        "Séquence",
                        sortOption == SortOption.SEQUENCE_ASC || sortOption == SortOption.SEQUENCE_DESC,
                        sortStates.value["sequence"] ?: false,
                        { handleSortClick("sequence") },
                        Modifier.weight(1f)
                    )
                    SortButton(
                        "Décors",
                        sortOption == SortOption.DECOR_ASC || sortOption == SortOption.DECOR_DESC,
                        sortStates.value["decor"] ?: false,
                        { handleSortClick("decor") },
                        Modifier.weight(1f)
                    )
                }
            }

            Spacer(Modifier.height(4.dp))

            val gridState = rememberLazyGridState()

            if (filteredSortedIndexedPhotos.isEmpty()) {
                Box(
                    modifier = Modifier.fillMaxSize().weight(1f).padding(16.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        if (snapshotPhotoList.isEmpty()) "Aucune photo enregistrée pour ce projet."
                        else "Aucune photo ne correspond à votre recherche.",
                        fontFamily = PlexMono
                    )
                }
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(2),
                    state = gridState,
                    modifier = Modifier.weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(8.dp)
                ) {
                    groupedPhotos.forEach { [header, indexedPhotosInGroup] ->
                        val isCollapsed = header in collapsedGroups
                        val selectionCountInGroup = if (isCollapsed) {
                            indexedPhotosInGroup.count { it.second.id in selectedPhotoIds }
                        } else 0

                        item(
                            key = "header_$header",
                            span = { GridItemSpan(maxLineSpan) }
                        ) {
                            // Rotation animée du chevron : 0° déplié, −90° replié (pointe vers la droite)
                            val chevronRotation by animateFloatAsState(
                                targetValue = if (isCollapsed) -90f else 0f,
                                animationSpec = tween(durationMillis = 200),
                                label = "chevronRotation"
                            )
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        collapsedGroups = if (isCollapsed) {
                                            collapsedGroups - header
                                        } else {
                                            collapsedGroups + header
                                        }
                                    }
                                    .padding(top = 12.dp, bottom = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    Icons.Default.KeyboardArrowDown,
                                    contentDescription = if (isCollapsed) "Déplier $header" else "Replier $header",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier
                                        .size(24.dp)
                                        .rotate(chevronRotation)
                                )
                                Spacer(Modifier.width(4.dp))
                                Text(
                                    header,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.primary,
                                    fontFamily = PlexMono,
                                    fontWeight = FontWeight.Bold
                                )
                                Spacer(Modifier.width(8.dp))
                                HorizontalDivider(
                                    modifier = Modifier.weight(1f),
                                    color = MaterialTheme.colorScheme.outlineVariant
                                )
                                Spacer(Modifier.width(8.dp))
                                // Pastille de sélection sur en-tête replié : informe que des
                                // photos sélectionnées sont cachées dans ce groupe.
                                if (isCollapsed && selectionCountInGroup > 0) {
                                    Surface(
                                        shape = CircleShape,
                                        color = MaterialTheme.colorScheme.primary
                                    ) {
                                        Text(
                                            selectionCountInGroup.toString(),
                                            color = MaterialTheme.colorScheme.onPrimary,
                                            style = MaterialTheme.typography.labelSmall,
                                            fontFamily = PlexMono,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                        )
                                    }
                                    Spacer(Modifier.width(8.dp))
                                }
                                Text(
                                    if (indexedPhotosInGroup.size > 1) "${indexedPhotosInGroup.size} photos"
                                    else "1 photo",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    fontFamily = PlexMono
                                )
                            }
                        }

                        if (!isCollapsed) {
                            items(indexedPhotosInGroup, key = { it.second.id }) { pair ->
                                PhotoCard(
                                    photo = pair.second,
                                    version = photoVersions[pair.second.id] ?: 0,
                                    sortOption = sortOption,
                                    isSelected = pair.second.id in selectedPhotoIds,
                                    onClick = {
                                        if (selectionMode) {
                                            selectedPhotoIds =
                                                if (pair.second.id in selectedPhotoIds)
                                                    selectedPhotoIds - pair.second.id
                                                else
                                                    selectedPhotoIds + pair.second.id
                                        } else {
                                            selectedPhotoId = pair.second.id
                                        }
                                    },
                                    onLongClick = {
                                        selectedPhotoIds = if (!selectionMode) {
                                            setOf(pair.second.id)
                                        } else {
                                            selectedPhotoIds + pair.second.id
                                        }
                                    },
                                    modifier = Modifier.animateItem()
                                )
                            }
                        }
                    }
                }
            }
        }

        // Fullscreen (inchangé, hors mode sélection)
        selectedPhotoId?.let { id ->
            val startIndex = snapshotPhotoList.indexOfFirst { it.id == id }.let { if (it >= 0) it else 0 }
            if (snapshotPhotoList.isNotEmpty()) {
                FullScreenImageDialog(
                    photos = snapshotPhotoList,
                    initialIndex = startIndex,
                    existingDecors = decorsExistants,
                    versionFor = { photoVersions[it.id] ?: 0 },
                    onUpdatePhoto = { original, updatedPhoto ->
                        scope.launch(Dispatchers.IO) {
                            // Le bandeau dépend de séquence/décor/prise (et de la date, non modifiable).
                            // Les tags ne sont pas dans le bandeau : si seuls les tags ont changé,
                            // on évite la réécriture du fichier et l'écriture EXIF qui va avec.
                            val fileNeedsRewrite =
                                original.sequence != updatedPhoto.sequence ||
                                        original.decor != updatedPhoto.decor ||
                                        original.prise != updatedPhoto.prise
                            if (fileNeedsRewrite) {
                                updatePhotoBanner(
                                    context, updatedPhoto.uri, updatedPhoto.projet,
                                    updatedPhoto.sequence, updatedPhoto.decor, updatedPhoto.date,
                                    updatedPhoto.prise
                                )
                            }
                            photoDao.update(updatedPhoto)
                            withContext(Dispatchers.Main) {
                                if (fileNeedsRewrite) bumpPhotoVersion(updatedPhoto.id)
                            }
                        }
                    },
                    onCropPhoto = { photo, quad, rotationSteps ->
                        scope.launch(Dispatchers.IO) {
                            val ok = cropPhotoWithPerspective(
                                context, photo.uri, photo.projet,
                                photo.sequence, photo.decor, photo.date,
                                photo.prise,
                                quad, rotationSteps
                            )
                            withContext(Dispatchers.Main) {
                                if (ok) {
                                    bumpPhotoVersion(photo.id)
                                } else {
                                    android.widget.Toast.makeText(
                                        context, "Échec du recadrage",
                                        android.widget.Toast.LENGTH_LONG
                                    ).show()
                                }
                            }
                        }
                    },
                    onDeletePhoto = { photoToDelete ->
                        scope.launch(Dispatchers.IO) {
                            deletePhotoFile(context, photoToDelete)
                            photoDao.deletePhotos(listOf(photoToDelete))
                        }
                    },
                    onDismiss = { selectedPhotoId = null }
                )
            } else {
                selectedPhotoId = null
            }
        }
    }

    // --- Dialogues batch ---

    if (showBatchEditDialog) {
        BatchEditPhotoDialog(
            count = selectedPhotoIds.size,
            existingDecors = decorsExistants,
            onConfirm = { newSeq, newDecor ->
                showBatchEditDialog = false
                applyBatchEdit(newSeq, newDecor)
            },
            onDismiss = { showBatchEditDialog = false }
        )
    }

    if (showBatchDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showBatchDeleteConfirm = false },
            title = { Text("Supprimer les photos ?") },
            text = {
                Text(
                    "Supprimer définitivement ${selectedPhotoIds.size} photo${if (selectedPhotoIds.size > 1) "s" else ""} ? " +
                            "Les fichiers image seront également supprimés. Cette action est irréversible."
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    showBatchDeleteConfirm = false
                    applyBatchDelete()
                }) { Text("Supprimer", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { showBatchDeleteConfirm = false }) { Text("Annuler") }
            }
        )
    }

    batchProgress?.let { [current, total] ->
        AlertDialog(
            onDismissRequest = { /* non annulable */ },
            properties = DialogProperties(
                dismissOnBackPress = false,
                dismissOnClickOutside = false
            ),
            title = { Text("Mise à jour en cours", fontFamily = BarlowCondensed, fontWeight = FontWeight.SemiBold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("$current / $total photo${if (total > 1) "s" else ""}", fontFamily = PlexMono)
                    LinearProgressIndicator(
                        progress = { current.toFloat() / total.coerceAtLeast(1) },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {}
        )
    }

    if (showImportDialog && importedSourceUri != null) {
        EditPhotoDialog(
            photo = PhotoEntity(uri = importedSourceUri.toString(), projet = projet, sequence = "", decor = "", date = ""),
            existingDecors = decorsExistants,
            title = "Importer la photo",
            onConfirm = { sequence, decor, prise, tags ->
                showImportDialog = false
                val source = importedSourceUri
                importedSourceUri = null
                if (source != null) {
                    scope.launch(Dispatchers.IO) {
                        try {
                            val [uriString, date] = importAndProcessPhoto(context, source, projet, sequence, decor, prise)
                            photoDao.insert(PhotoEntity(
                                uri = uriString, projet = projet,
                                sequence = sequence, decor = decor,
                                date = date, prise = prise,
                                tags = tags
                            ))
                        } catch (e: Exception) {
                            importError = e.message ?: "Impossible d'importer la photo"
                        }
                    }
                }
            },
            onDismiss = { showImportDialog = false; importedSourceUri = null }
        )
    }

    importError?.let { message ->
        AlertDialog(
            onDismissRequest = { importError = null },
            title = { Text("Import impossible") },
            text = { Text(message) },
            confirmButton = { TextButton(onClick = { importError = null }) { Text("OK") } }
        )
    }
}

@Composable
private fun SortButton(
    label: String,
    isActive: Boolean,
    isAscending: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val containerColor = if (isActive) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant
    val contentColor = if (isActive) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant

    Surface(onClick = onClick, modifier = modifier, shape = MaterialTheme.shapes.small, color = containerColor, contentColor = contentColor) {
        Row(
            modifier = Modifier.padding(vertical = 6.dp, horizontal = 4.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(label.uppercase(), style = MaterialTheme.typography.labelMedium, fontFamily = PlexMono, color = contentColor, maxLines = 1)
            Icon(
                if (isAscending) Icons.Default.ArrowDropUp else Icons.Default.ArrowDropDown,
                if (isAscending) "Croissant" else "Décroissant",
                tint = contentColor
            )
        }
    }
}

@Composable
private fun PhotoCard(
    photo: PhotoEntity,
    version: Int,
    sortOption: SortOption,
    isSelected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val cardHeight = 190.dp
    val bannerHeight = 28.dp

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(cardHeight)
            .then(
                if (isSelected) {
                    Modifier.border(3.dp, MaterialTheme.colorScheme.primary, MaterialTheme.shapes.medium)
                } else Modifier
            )
    ) {
        Card(
            modifier = Modifier
                .fillMaxSize()
                .combinedClickable(onClick = onClick, onLongClick = onLongClick)
                .semantics {
                    contentDescription = "Photo ${photo.sequence} ${photo.decor}" +
                            if (isSelected) " (sélectionnée)" else ""
                },
            elevation = CardDefaults.cardElevation(defaultElevation = 4.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
            shape = MaterialTheme.shapes.medium
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                AsyncImage(
                    model = ImageRequest.Builder(LocalContext.current)
                        .data(photo.uri)
                        .size(300)
                        .crossfade(true)
                        .memoryCacheKey("${photo.uri}#v$version")
                        .diskCacheKey("${photo.uri}#v$version")
                        .build(),
                    contentDescription = "Raccord ${photo.sequence}",
                    error = rememberVectorPainter(Icons.Default.BrokenImage),
                    modifier = Modifier.fillMaxWidth().height(cardHeight - bannerHeight).clipToBounds(),
                    contentScale = ContentScale.Crop
                )

                // Badge sélection en haut à droite
                if (isSelected) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(6.dp)
                            .size(26.dp)
                            .background(MaterialTheme.colorScheme.primary, CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            Icons.Default.Check,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }

                Box(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth()
                        .height(bannerHeight)
                        .background(MaterialTheme.colorScheme.primaryContainer)
                        .padding(horizontal = 8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    when (sortOption) {
                        SortOption.DATE_DESC, SortOption.DATE_ASC -> {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    "Seq : ${photo.sequence}",
                                    style = MaterialTheme.typography.bodySmall,
                                    fontFamily = BarlowCondensed,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    photo.decor,
                                    style = MaterialTheme.typography.bodySmall,
                                    fontFamily = BarlowCondensed,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    textAlign = TextAlign.End,
                                    modifier = Modifier.padding(start = 4.dp)
                                )
                            }
                        }
                        SortOption.SEQUENCE_ASC, SortOption.SEQUENCE_DESC -> {
                            Text(
                                "Décor : ${photo.decor}",
                                style = MaterialTheme.typography.bodySmall,
                                fontFamily = BarlowCondensed,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                textAlign = TextAlign.Center
                            )
                        }
                        SortOption.DECOR_ASC, SortOption.DECOR_DESC -> {
                            Text(
                                "Seq : ${photo.sequence}",
                                style = MaterialTheme.typography.bodySmall,
                                fontFamily = BarlowCondensed,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BatchEditPhotoDialog(
    count: Int,
    existingDecors: List<String>,
    onConfirm: (newSequence: String?, newDecor: String?) -> Unit,
    onDismiss: () -> Unit
) {
    var sequence by remember { mutableStateOf("") }
    var decor by remember { mutableStateOf("") }

    val filteredDecors = remember(decor, existingDecors) {
        if (decor.isBlank()) existingDecors.take(8)
        else {
            val stripped = stripAccents(decor)
            existingDecors.filter {
                stripAccents(it).contains(stripped, ignoreCase = true)
            }.take(8)
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                "Modifier $count photo${if (count > 1) "s" else ""}",
                fontFamily = BarlowCondensed,
                fontWeight = FontWeight.SemiBold
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    "Laissez un champ vide pour ne pas modifier cette valeur.",
                    style = MaterialTheme.typography.bodySmall,
                    fontFamily = PlexMono
                )
                OutlinedTextField(
                    value = sequence,
                    onValueChange = { sequence = it },
                    label = { Text("Séquence (optionnel)", fontFamily = PlexMono) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = decor,
                    onValueChange = { decor = it },
                    label = { Text("Décor (optionnel)", fontFamily = PlexMono) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                if (filteredDecors.isNotEmpty()) {
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        items(filteredDecors) { item ->
                            SuggestionChip(
                                onClick = { decor = item },
                                label = { Text(item, fontFamily = PlexMono) }
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    onConfirm(
                        sequence.takeIf { it.isNotBlank() },
                        decor.takeIf { it.isNotBlank() }
                    )
                },
                enabled = sequence.isNotBlank() || decor.isNotBlank()
            ) { Text("Appliquer", fontFamily = PlexMono) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Annuler") }
        }
    )
}

@Composable
private fun FullScreenImageDialog(
    photos: List<PhotoEntity>,
    initialIndex: Int,
    existingDecors: List<String>,
    versionFor: (PhotoEntity) -> Int,
    onUpdatePhoto: (original: PhotoEntity, updated: PhotoEntity) -> Unit,
    onCropPhoto: (PhotoEntity, CropQuad, Int) -> Unit,
    onDeletePhoto: (PhotoEntity) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val pagerState = rememberPagerState(initialPage = initialIndex, pageCount = { photos.size })
    var isZoomedIn by remember { mutableStateOf(false) }
    var showEditDialog by remember { mutableStateOf(false) }
    var showCropDialog by remember { mutableStateOf(false) }

    LaunchedEffect(photos.size) { if (photos.isEmpty()) onDismiss() }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {
            HorizontalPager(
                state = pagerState,
                userScrollEnabled = !isZoomedIn,
                modifier = Modifier.fillMaxSize()
            ) { page ->
                if (page < photos.size) {
                    ZoomableImage(
                        photo = photos[page],
                        version = versionFor(photos[page]),
                        isCurrentPage = page == pagerState.currentPage,
                        onZoomChanged = { zoomed -> if (page == pagerState.currentPage) isZoomedIn = zoomed }
                    )
                }
            }

            Box(modifier = Modifier.fillMaxSize().padding(16.dp).safeDrawingPadding()) {
                var fabExpanded by remember { mutableStateOf(false) }
                if (fabExpanded) {
                    Box(modifier = Modifier.fillMaxSize().clickable { fabExpanded = false })
                }

                FloatingActionButton(
                    onClick = onDismiss,
                    containerColor = MaterialTheme.colorScheme.surfaceVariant,
                    contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.align(Alignment.TopStart)
                ) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Fermer") }

                Box(modifier = Modifier.align(Alignment.TopEnd), contentAlignment = Alignment.TopEnd) {
                    Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        FloatingActionButton(
                            onClick = { fabExpanded = !fabExpanded },
                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                        ) {
                            Icon(if (fabExpanded) Icons.Default.Close else Icons.Default.MoreVert, "Menu")
                        }
                        AnimatedVisibility(
                            visible = fabExpanded,
                            enter = fadeIn() + expandVertically(expandFrom = Alignment.Top),
                            exit = fadeOut() + shrinkVertically(shrinkTowards = Alignment.Top)
                        ) {
                            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                FabMenuItem("Recadrer", Icons.Default.Crop, false) { fabExpanded = false; showCropDialog = true }
                                FabMenuItem("Éditer", Icons.Default.Edit, false) { fabExpanded = false; showEditDialog = true }
                                FabMenuItem("Partager", Icons.Default.Share, false) {
                                    fabExpanded = false
                                    if (pagerState.currentPage < photos.size) sharePhoto(context, photos[pagerState.currentPage])
                                }
                                FabMenuItem("Supprimer", Icons.Default.Delete, true) {
                                    fabExpanded = false
                                    if (pagerState.currentPage < photos.size) onDeletePhoto(photos[pagerState.currentPage])
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showCropDialog && pagerState.currentPage < photos.size) {
        val currentPhoto = photos[pagerState.currentPage]
        PerspectiveCropDialog(
            photo = currentPhoto,
            onApply = { quad, rotationSteps ->
                showCropDialog = false
                onCropPhoto(currentPhoto, quad, rotationSteps)
            },
            onDismiss = { showCropDialog = false }
        )
    }


    if (showEditDialog && pagerState.currentPage < photos.size) {
        val currentPhoto = photos[pagerState.currentPage]
        EditPhotoDialog(
            photo = currentPhoto,
            existingDecors = existingDecors,
            onConfirm = { newSeq, newDecor, newPrise, newTags ->
                showEditDialog = false
                onUpdatePhoto(
                    currentPhoto,
                    currentPhoto.copy(
                        sequence = newSeq,
                        decor = newDecor,
                        prise = newPrise,
                        tags = newTags
                    )
                )
            },
            onDismiss = { showEditDialog = false }
        )
    }
}

private fun sharePhoto(context: android.content.Context, photo: PhotoEntity) {
    try {
        val sourceUri = photo.uri.toUri()
        val shareUri = if (sourceUri.scheme == "file") {
            FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", File(sourceUri.path!!))
        } else sourceUri

        context.startActivity(
            Intent.createChooser(
                Intent(Intent.ACTION_SEND).apply {
                    type = "image/jpeg"
                    putExtra(Intent.EXTRA_STREAM, shareUri)
                    clipData = ClipData.newRawUri("PhotoRaccord", shareUri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                },
                "Partager"
            )
        )
    } catch (e: Exception) {
        android.widget.Toast.makeText(context, "Impossible de partager cette photo : ${e.message}", android.widget.Toast.LENGTH_LONG).show()
    }
}

@Composable
private fun EditPhotoDialog(
    photo: PhotoEntity,
    existingDecors: List<String>,
    title: String = "Éditer les informations",
    onConfirm: (sequence: String, decor: String, prise: Int?, tags: String) -> Unit,
    onDismiss: () -> Unit
) {
    var sequence by remember { mutableStateOf(photo.sequence) }
    var decor by remember { mutableStateOf(photo.decor) }
    var priseText by remember { mutableStateOf(photo.prise?.toString() ?: "") }
    // Préremplissage avec ", " pour la lisibilité (les tags stockés sont au format CSV sans espace).
    var tagsText by remember {
        mutableStateOf(formatTagsForDisplay(parseStoredTags(photo.tags)))
    }

    val filteredDecors = remember(decor, existingDecors) {
        if (decor.isBlank()) existingDecors.take(8)
        else {
            val stripped = stripAccents(decor)
            existingDecors.filter {
                stripAccents(it).contains(stripped, ignoreCase = true)
            }.take(8)
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title, fontFamily = BarlowCondensed, fontWeight = FontWeight.SemiBold) },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.verticalScroll(rememberScrollState())
            ) {
                OutlinedTextField(
                    value = sequence,
                    onValueChange = { sequence = it },
                    label = { Text("Séquence", fontFamily = PlexMono) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = decor,
                    onValueChange = { decor = it },
                    label = { Text("Décor", fontFamily = PlexMono) },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )
                if (filteredDecors.isNotEmpty()) {
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        items(filteredDecors) { item ->
                            SuggestionChip(
                                onClick = { decor = item },
                                label = { Text(item, fontFamily = PlexMono) }
                            )
                        }
                    }
                }
                OutlinedTextField(
                    value = priseText,
                    onValueChange = { value -> priseText = value.filter { it.isDigit() }.take(6) },
                    label = { Text("Prise (optionnel)", fontFamily = PlexMono) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = tagsText,
                    onValueChange = { tagsText = it },
                    label = { Text("Tags", fontFamily = PlexMono) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    // Normalisation : split sur [,\s]+, trim, tronque 30 car., dédup casse-insensible, cap 10.
                    val cleanTags = serializeTags(parseTags(tagsText))
                    onConfirm(sequence, decor, priseText.trim().toIntOrNull(), cleanTags)
                },
                enabled = sequence.isNotBlank() && decor.isNotBlank()
            ) { Text("Enregistrer", fontFamily = PlexMono) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Annuler") } }
    )
}

@Composable
private fun FabMenuItem(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    destructive: Boolean,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = MaterialTheme.shapes.medium,
        color = if (destructive) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.surfaceVariant,
        contentColor = if (destructive) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSurfaceVariant,
        shadowElevation = 4.dp
    ) {
        Row(
            Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
            Arrangement.spacedBy(8.dp),
            Alignment.CenterVertically
        ) {
            Text(label, fontFamily = PlexMono)
            Icon(icon, contentDescription = label)
        }
    }
}

@Composable
private fun ZoomableImage(
    photo: PhotoEntity,
    version: Int,
    isCurrentPage: Boolean,
    onZoomChanged: (Boolean) -> Unit
) {
    var scale by remember(photo.uri) { mutableFloatStateOf(1f) }
    var offset by remember(photo.uri) { mutableStateOf(Offset.Zero) }
    var containerSize by remember(photo.uri) { mutableStateOf(IntSize.Zero) }

    LaunchedEffect(scale) { onZoomChanged(scale > 1f) }

    AsyncImage(
        model = ImageRequest.Builder(LocalContext.current)
            .data(photo.uri)
            .size(coil.size.Size.ORIGINAL)
            .memoryCacheKey("${photo.uri}#v$version")
            .diskCacheKey("${photo.uri}#v$version")
            .build(),
        contentDescription = null,
        error = rememberVectorPainter(Icons.Default.BrokenImage),
        contentScale = ContentScale.Fit,
        modifier = Modifier
            .fillMaxSize()
            .onSizeChanged { containerSize = it }
            .pointerInput(isCurrentPage) {
                detectTapGestures(onDoubleTap = {
                    if (scale > 1f) {
                        scale = 1f
                        offset = Offset.Zero
                    } else {
                        scale = 2.5f
                    }
                })
            }
            .pointerInput(isCurrentPage) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    do {
                        val event = awaitPointerEvent()
                        val pressedPointers = event.changes.count { it.pressed }
                        if (scale <= 1f && pressedPointers < 2) continue
                        val zoom = event.calculateZoom()
                        val pan = event.calculatePan()
                        scale = (scale * zoom).coerceIn(1f, 15f)
                        if (scale <= 1f) {
                            scale = 1f
                            offset = Offset.Zero
                        } else {
                            val maxX = (containerSize.width * (scale - 1f)) / 2f
                            val maxY = (containerSize.height * (scale - 1f)) / 2f
                            offset += pan
                            offset = Offset(
                                offset.x.coerceIn(-maxX, maxX),
                                offset.y.coerceIn(-maxY, maxY)
                            )
                        }
                        event.changes.forEach { it.consume() }
                    } while (event.changes.any { it.pressed })
                }
            }
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                translationX = offset.x
                translationY = offset.y
            }
    )
}