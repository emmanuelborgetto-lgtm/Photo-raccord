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
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.compose.material3.Typography

// Définition des familles de polices
val BarlowCondensed = FontFamily(
    Font(R.font.barlow_condensed_regular, FontWeight.Normal),
    Font(R.font.barlow_condensed_semibold, FontWeight.SemiBold),
    Font(R.font.barlow_condensed_bold, FontWeight.Bold)
)

val PlexMono = FontFamily(
    Font(R.font.ibm_plex_mono_regular, FontWeight.Normal),
    Font(R.font.ibm_plex_mono_medium, FontWeight.Medium),
    Font(R.font.ibm_plex_mono_bold, FontWeight.Bold)
)

@Composable
fun PhotoRaccordTheme(
    context: Context,
    theme: String = "DEFAULT",
    content: @Composable () -> Unit
) {
    // Appliquer les polices directement via MaterialTheme
    MaterialTheme(
        colorScheme = com.props.photo_raccord.utils.getColorScheme(theme, context),
        typography = Typography(
            titleMedium = TextStyle(
                fontFamily = BarlowCondensed,
                fontWeight = FontWeight.SemiBold,
                fontSize = 16.sp
            ),
            bodySmall = TextStyle(
                fontFamily = PlexMono,
                fontSize = 12.sp
            ),
            labelSmall = TextStyle(
                fontFamily = PlexMono,
                fontSize = 8.sp
            ),
            labelLarge = TextStyle(
                fontFamily = PlexMono,
                fontWeight = FontWeight.Medium,
                fontSize = 14.sp
            ),
            // Pour les grands titres
            titleLarge = TextStyle(
                fontFamily = BarlowCondensed,
                fontSize = 32.sp,
                fontWeight = FontWeight.Bold,
            ),
            // Pour le texte standard
            bodyLarge = TextStyle(
                fontFamily = BarlowCondensed,
                fontWeight = FontWeight.Normal,
                fontSize = 16.sp
            ),
            // Alignée sur bodyLarge : sans cette entrée, ce style retombait sur la police par
            // défaut de Material3 au lieu de BarlowCondensed (ex : "Continuité & raccords
            // visuels", "Dossier actuel : ..." dans les Paramètres).
            bodyMedium = TextStyle(
                fontFamily = BarlowCondensed,
                fontWeight = FontWeight.Normal,
                fontSize = 14.sp
            )
        ),
        content = content
    )
}