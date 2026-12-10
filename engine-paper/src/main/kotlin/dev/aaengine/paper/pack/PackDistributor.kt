package dev.aaengine.paper.pack

import dev.aaengine.core.config.PackDistribution
import dev.aaengine.core.config.PackSettings
import dev.aaengine.core.log.EngineLog
import dev.aaengine.core.log.LogCategory
import dev.aaengine.core.net.PublicHttpsUrl
import dev.aaengine.pack.PackCache
import net.kyori.adventure.resource.ResourcePackInfo
import net.kyori.adventure.resource.ResourcePackRequest
import net.kyori.adventure.text.Component
import org.bukkit.entity.Player
import org.bukkit.event.EventHandler
import org.bukkit.event.EventPriority
import org.bukkit.event.Listener
import org.bukkit.event.player.PlayerJoinEvent
import org.bukkit.plugin.Plugin
import java.time.Duration
import java.util.UUID
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CompletionException
import java.util.concurrent.Executor
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Distribution `external` (§17, WP2d minimal) : au join, envoie l'URL HTTPS configurée avec le SHA-1 du
 * pack **annoncé** (`/aaengine pack publish`, jamais un simple build), via `ResourcePackRequest`. Aucun serveur HTTP intégré :
 * l'administrateur publie lui-même `cache/pack/aaengine-pack.zip` à cette URL.
 *
 * L'URL est revérifiée ([PublicHttpsUrl]) après substitution de `{sha1}` ; en cas de doute, rien n'est envoyé.
 * L'évènement de join s'exécute sur l'ordonnanceur du joueur (Folia) : l'envoi y est fait directement.
 */
class PackDistributor(
    private val settings: PackSettings,
    private val packs: () -> PackCache.Published?,
    private val log: EngineLog,
) : Listener {
    private val warnedMissing = AtomicBoolean(false)

    val enabled: Boolean
        get() = settings.distribution == PackDistribution.EXTERNAL && settings.url != null

    /** Vrai si le client doit accepter le pack pour rester connecté (`pack.required`). */
    val required: Boolean
        get() = settings.required

    @EventHandler(priority = EventPriority.MONITOR)
    fun onJoin(event: PlayerJoinEvent) {
        send(event.player)
    }

    /** Demande construite pour le pack courant, ou `null` si la distribution est inactive ou impossible. */
    fun request(): ResourcePackRequest? {
        if (!enabled) return null
        val pack = packs()
        if (pack == null) {
            if (warnedMissing.compareAndSet(false, true)) {
                log.warn(
                    LogCategory.PACK,
                    "Distribution external : aucun pack publié, rien n'est envoyé (/aaengine pack build, téléversement, /aaengine pack publish).",
                )
            }
            return null
        }
        val url = PackSettings.expandUrl(settings.url ?: return null, pack.sha1)
        val check = PublicHttpsUrl.check(url, settings.allowPrivateHosts)
        val uri = check.uri
        if (uri == null) {
            log.error(LogCategory.SECURITY, "URL du pack refusée après substitution (${check.reason}) : rien n'est envoyé.")
            return null
        }
        val info = ResourcePackInfo.resourcePackInfo(PACK_ID, uri, pack.sha1)
        val builder =
            ResourcePackRequest
                .resourcePackRequest()
                .packs(info)
                .required(settings.required)
                .replace(false)
        settings.prompt?.let { builder.prompt(Component.text(it)) }
        return builder.build()
    }

    /**
     * Résolution DNS de l'hôte configuré sur [executor] (jamais le thread principal) : un simple
     * avertissement si une adresse privée ou locale revient. Rien n'est bloqué (le client résout lui-même).
     * `InetAddress.getAllByName` n'a pas de délai propre : passé [timeout], un avertissement est journalisé et le
     * futur se termine avec une liste vide (la résolution, si elle finit plus tard, journalise quand même son bilan).
     * [executor] doit être distinct de celui du pack, pour qu'un DNS lent ne retarde ni le pack ni ses commandes.
     */
    fun checkDns(
        executor: Executor,
        timeout: Duration = DNS_TIMEOUT,
    ): CompletableFuture<List<String>> {
        if (!enabled || settings.allowPrivateHosts) return CompletableFuture.completedFuture(emptyList())
        val host =
            PublicHttpsUrl.check(PackSettings.expandUrl(settings.url ?: "", "0".repeat(40))).uri?.host
                ?: return CompletableFuture.completedFuture(emptyList())
        return CompletableFuture
            .supplyAsync({
                PublicHttpsUrl.privateAddresses(host).also { found ->
                    if (found.isNotEmpty()) {
                        log.warn(
                            LogCategory.SECURITY,
                            "L'hôte du pack $host résout vers des adresses non publiques : ${found.joinToString(", ")}",
                        )
                    }
                }
            }, executor)
            .orTimeout(timeout.toMillis(), TimeUnit.MILLISECONDS)
            .handle { found, error ->
                val cause = (error as? CompletionException)?.cause ?: error
                when {
                    error == null -> found
                    cause is TimeoutException -> {
                        log.warn(
                            LogCategory.SECURITY,
                            "Résolution DNS de $host sans réponse après ${timeout.toSeconds()} s : vérification abandonnée (consultative).",
                        )
                        emptyList()
                    }
                    else -> throw CompletionException(error)
                }
            }
    }

    fun send(player: Player) {
        val request = request() ?: return
        player.sendResourcePacks(request)
    }

    /**
     * Renvoie le pack courant aux joueurs déjà connectés (après `/aaengine pack publish`), chacun sur son propre
     * ordonnanceur (Folia) comme l'envoi du join. Renvoie le nombre de joueurs planifiés ; 0 si la distribution
     * est inactive. Un joueur parti entre-temps est ignoré.
     */
    fun resendToOnline(
        plugin: Plugin,
        deliver: (Player) -> Unit = ::send,
    ): Int {
        if (!enabled || !plugin.isEnabled) return 0
        var scheduled = 0
        for (player in plugin.server.onlinePlayers) {
            try {
                // Retired nul : si le joueur disparaît avant l'exécution, rien n'est envoyé.
                player.scheduler.run(plugin, { _ -> deliver(player) }, null)
                scheduled++
            } catch (_: RuntimeException) {
                // Plugin désactivé entre-temps : plus rien à envoyer.
            }
        }
        return scheduled
    }

    companion object {
        /** Délai maximal de la vérification DNS consultative avant avertissement. */
        @JvmField
        val DNS_TIMEOUT: Duration = Duration.ofSeconds(10)

        /** Identifiant stable du pack AAEngine côté client : un nouvel envoi remplace le précédent. */
        @JvmField
        val PACK_ID: UUID = UUID.nameUUIDFromBytes("dev.aaengine:resource-pack".toByteArray(Charsets.UTF_8))
    }
}

// Developped by AzurHOSTS.com and powered by AzurWare.fr.
