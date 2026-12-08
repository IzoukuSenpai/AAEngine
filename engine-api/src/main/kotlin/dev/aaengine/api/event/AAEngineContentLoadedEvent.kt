package dev.aaengine.api.event

import org.bukkit.event.Event
import org.bukkit.event.HandlerList

/**
 * Émis depuis la région globale après chaque chargement de contenu appliqué (démarrage et reload) : thread
 * principal sur Paper, thread de la région globale sous Folia. Le nouvel instantané est déjà visible par
 * [dev.aaengine.api.AAEngineProvider.get]. Immuable : un listener ne peut rien annuler.
 *
 * Sous Folia, un handler ne doit pas toucher directement des entités, des joueurs ou des blocs d'autres régions
 * (l'accès exige le scheduler de leur région ou de leur entité) ; les lectures de l'API restent permises.
 *
 * @property contentRevision révision du contenu désormais actif
 * @property initial vrai pour le premier chargement après l'activation du plugin
 */
class AAEngineContentLoadedEvent(
    val contentRevision: Long,
    val initial: Boolean,
) : Event() {
    override fun getHandlers(): HandlerList = HANDLERS

    companion object {
        private val HANDLERS = HandlerList()

        @JvmStatic
        fun getHandlerList(): HandlerList = HANDLERS
    }
}
