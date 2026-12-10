package dev.aaengine.api.event

import org.bukkit.event.Event
import org.bukkit.event.HandlerList

/**
 * Émis par le thread qui désactive le plugin (thread principal sur Paper ; sous Folia, celui qui exécute la
 * désactivation, pas nécessairement une région de jeu) juste avant que l'API ne soit retirée : les consommateurs
 * doivent lâcher leurs références et repasser en état « absent ».
 *
 * Un handler ne doit pas toucher directement des entités ou des mondes d'autres régions sous Folia.
 */
class AAEngineContentUnloadingEvent : Event() {
    override fun getHandlers(): HandlerList = HANDLERS

    companion object {
        private val HANDLERS = HandlerList()

        @JvmStatic
        fun getHandlerList(): HandlerList = HANDLERS
    }
}
