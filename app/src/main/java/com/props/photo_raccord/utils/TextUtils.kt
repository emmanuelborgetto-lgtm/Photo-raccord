/*
 * Photoraccord
 * Copyright (C) 2026 Emmanuel Borgetto
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */
package com.props.photo_raccord.utils

import java.text.Normalizer
import java.util.Locale

const val MAX_TAG_LENGTH = 30
const val MAX_TAGS_PER_PHOTO = 10

/**
 * Retire les accents (diacritiques) d'une chaîne : « Véhicule » → « Vehicule ».
 *
 * Utilise la normalisation NFD (décomposition canonique) suivie du retrait des
 * marques combinantes (`\p{Mn}`), qui couvre tous les accents latins classiques
 * (aigu, grave, circonflexe, tréma, tilde, cédille, etc.).
 *
 * Ne traite PAS les ligatures (`ß`, `æ`, `œ`) ni les lettres barrées (`ø`), qui
 * n'ont pas de décomposition NFD. Volontairement, pour ne pas embarquer de tables
 * de translittération plus lourdes.
 *
 * Ne modifie ni la casse ni la longueur logique pour les chaînes sans accent
 * (cas majoritaire : renvoie la chaîne telle quelle, sans allocation).
 */
fun stripAccents(input: String): String {
    if (input.isEmpty()) return input
    val decomposed = Normalizer.normalize(input, Normalizer.Form.NFD)
    // Si la décomposition n'a rien produit de plus, pas d'accent : retour direct.
    if (decomposed.length == input.length) return input
    return decomposed.replace(Regex("\\p{Mn}+"), "")
}

/**
 * Normalise une chaîne saisie par l'utilisateur (tags séparés par espaces et/ou virgules)
 * en une liste de tags propres :
 * - split sur [,\s]+
 * - trim et filtrage des vides
 * - chaque tag tronqué à [MAX_TAG_LENGTH] caractères
 * - déduplication insensible à la casse ET aux accents (la casse/les accents de la
 *   première occurrence sont conservés)
 * - plafonné à [MAX_TAGS_PER_PHOTO] tags (les suivants sont ignorés silencieusement)
 *
 * L'ordre de saisie est conservé.
 */
/**
 * Normalise une chaîne saisie par l'utilisateur (tags séparés par espaces et/ou virgules)
 * en une liste de tags propres :
 * - split sur [,\s]+
 * - trim et filtrage des vides
 * - chaque tag tronqué à [MAX_TAG_LENGTH] caractères
 * - déduplication insensible à la casse ET aux accents
 * - en cas d'équivalents, le premier ACCENTUÉ gagne (la casse et les accents de la
 *   version retenue sont conservés tels quels) ; à défaut d'accentué, le premier
 *   arrivé (Q8 : première casse conservée)
 * - plafonné à [MAX_TAGS_PER_PHOTO] tags (les suivants sont ignorés silencieusement)
 *
 * L'ordre de saisie est conservé (position du premier arrivé pour chaque clé).
 */
fun parseTags(input: String): List<String> {
    if (input.isBlank()) return emptyList()
    val raw = input.split(Regex("[,\\s]+")).map { it.trim() }.filter { it.isNotEmpty() }

    // Clé de dédup (sans accents, minuscule) → index dans `result`.
    val indexByKey = mutableMapOf<String, Int>()
    val result = mutableListOf<String>()

    for (token in raw) {
        val truncated = token.take(MAX_TAG_LENGTH)
        val key = stripAccents(truncated).lowercase(Locale.ROOT)
        val existingIdx = indexByKey[key]
        if (existingIdx == null) {
            if (result.size >= MAX_TAGS_PER_PHOTO) break
            indexByKey[key] = result.size
            result.add(truncated)
        } else {
            // Équivalent déjà présent : si le nouveau est accentué et que l'ancien ne
            // l'était pas, on remplace en place (position conservée, casse+accents du
            // nouveau). Sinon on ignore.
            val previous = result[existingIdx]
            val previousAccented = previous != stripAccents(previous)
            val newAccented = truncated != stripAccents(truncated)
            if (newAccented && !previousAccented) {
                result[existingIdx] = truncated
            }
        }
    }
    return result
}

/** Formate une liste de tags pour stockage en base : CSV sans espace. */
fun serializeTags(tags: List<String>): String = tags.joinToString(",")

/** Parse la colonne `tags` telle que stockée en base en liste de tags. */
fun parseStoredTags(stored: String): List<String> {
    if (stored.isBlank()) return emptyList()
    return stored.split(",").map { it.trim() }.filter { it.isNotEmpty() }
}

/** Formate une liste de tags pour affichage dans un champ : virgule + espace. */
fun formatTagsForDisplay(tags: List<String>): String = tags.joinToString(", ")