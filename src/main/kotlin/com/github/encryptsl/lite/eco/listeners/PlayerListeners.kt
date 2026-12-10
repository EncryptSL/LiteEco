package com.github.encryptsl.lite.eco.listeners

import com.github.encryptsl.lite.eco.LiteEco
import com.github.encryptsl.lite.eco.api.objects.ModernText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.bukkit.event.EventHandler
import org.bukkit.event.EventPriority
import org.bukkit.event.Listener
import org.bukkit.event.player.AsyncPlayerPreLoginEvent

class PlayerListeners(
    private val liteEco: LiteEco
) : Listener {

    @EventHandler(priority = EventPriority.HIGH)
    fun onPreLogin(event: AsyncPlayerPreLoginEvent) {
        if (event.loginResult != AsyncPlayerPreLoginEvent.Result.ALLOWED) return

        val uuid = event.uniqueId
        val username = event.name

        try {
            runBlocking(Dispatchers.IO) {
                liteEco.accountManager.createOrUpdateAndCache(uuid, username)
            }
        } catch (e: Exception) {
            liteEco.logger.error("Failed to load or create account for $username ($uuid): ${e.message}", e)

            event.disallow(
                AsyncPlayerPreLoginEvent.Result.KICK_OTHER,
                ModernText.miniModernText("<red>Error while loading or creating your economy account.</red>")
            )
        }
    }
}