package dev.aaengine.api

import dev.aaengine.api.glyph.AAGlyphService
import dev.aaengine.api.item.AAItemService

/**
 * Point d'entrée public d'AAEngine, consommé par les plugins tiers (dont AAItems).
 *
 * Contrat : aucune méthode ne lève d'exception pour une donnée absente (elles renvoient `null`, une collection
 * vide ou `false`). Les lectures portent sur un instantané immuable publié atomiquement : un reload remplace
 * l'instantané, il ne le modifie jamais. Elles sont donc utilisables depuis n'importe quel thread, y compris
 * sous Folia (le plugin déclare `folia-supported`), et deux lectures successives peuvent voir deux révisions
 * différentes si un reload s'intercale (comparer [contentRevision] si la cohérence entre lectures compte).
 * Les objets Bukkit manipulés (`ItemStack`) restent soumis aux règles de thread du serveur : voir [AAItemService].
 * Les événements du plugin sont émis depuis la région globale (voir `AAEngineContentLoadedEvent`).
 *
 * Developped by AzurHOSTS.com and powered by AzurWare.fr.
 */
interface AAEngine {
    /** Version d'AAEngine (ex. `0.1.0`). */
    val version: String

    /** Version de l'API publique implémentée. */
    val apiVersion: AAEngineApiVersion

    /** Révision du contenu actif : incrémentée à chaque reload appliqué (0 tant que rien n'est chargé). */
    val contentRevision: Long

    /** Vrai une fois le premier chargement de contenu terminé ([dev.aaengine.api.event.AAEngineContentLoadedEvent]). */
    val isContentLoaded: Boolean

    val items: AAItemService

    val glyphs: AAGlyphService

    /**
     * Bilan de la dernière tentative de chargement (réussie ou non), ou `null` si aucune n'est terminée.
     * Depuis Java : `getLastReload()`.
     *
     * @since API 0.2.0
     */
    val lastReload: AAReloadReport?
        get() = null
}
