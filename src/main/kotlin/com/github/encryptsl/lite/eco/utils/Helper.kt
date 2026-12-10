@file:Suppress("DEPRECATION")
package com.github.encryptsl.lite.eco.utils

import com.github.encryptsl.lite.eco.LiteEco
import com.github.encryptsl.lite.eco.api.objects.ModernText
import com.github.encryptsl.lite.eco.common.database.entity.TransactionContextEntity
import com.github.encryptsl.lite.eco.common.database.entity.UserEntity
import com.github.encryptsl.lite.eco.common.extensions.convertInstant
import com.github.encryptsl.lite.eco.common.extensions.positionIndexed
import com.github.encryptsl.lite.eco.common.manager.monolog.MonologFilter
import com.github.encryptsl.lite.eco.common.manager.monolog.MonologPageResult
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.yield
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver
import net.milkbowl.vault.economy.Economy
import org.bukkit.Bukkit
import org.bukkit.OfflinePlayer
import org.bukkit.entity.Player
import org.incendo.cloud.paper.util.sender.Source
import java.lang.Runnable
import java.math.BigDecimal
import java.util.*
import kotlin.coroutines.cancellation.CancellationException
import kotlin.system.measureTimeMillis

class Helper(private val liteEco: LiteEco) {

    suspend fun validateLog(filter: MonologFilter, page: Int): MonologPageResult {
        val pageSize = 10
        val (logs, totalPages) = liteEco.loggerModel.getLogPage(filter, page, pageSize)

        return MonologPageResult(
            components = logs.map { it.toComponent("messages.monolog.formatting") },
            totalPages = totalPages
        )
    }

    fun getTopBalancesFormatted(currency: String): List<Component> {
        return liteEco.api.getTopBalance(currency).toList().positionIndexed { index, pair ->
                liteEco.locale.translation("messages.balance.top_format", TagResolver.resolver(
                    Placeholder.parsed("position", index.toString()),
                    Placeholder.parsed("player", pair.first),
                    Placeholder.parsed("money", liteEco.currencyImpl.fullFormatting(pair.second, currency)),
                    Placeholder.parsed("currency", liteEco.currencyImpl.currencyModularNameConvert(currency, pair.second))
                ))
        }
    }

    fun getComponentBal(user: UserEntity, currency: String): TagResolver {
        return TagResolver.resolver(
            Placeholder.parsed("target", user.userName),
            Placeholder.parsed("money", liteEco.currencyImpl.fullFormatting(user.money, currency)),
            Placeholder.parsed("currency", liteEco.currencyImpl.currencyModularNameConvert(currency, user.money))
        )
    }

    internal fun TransactionContextEntity.toComponent(translation: String): Component {
        val locale = LiteEco.instance.locale
        val formatter = LiteEco.instance.currencyImpl

        val difference = newBalance.subtract(previousBalance)

        val diffStatus = difference.compareTo(BigDecimal.ZERO)
        val diffPrefix = if (diffStatus >= 0) "+" else "-"
        val diffColor = if (diffStatus >= 0) "<green>" else "<red>"

        val symbols = when(type.name.uppercase()) {
            "DEPOSIT" -> "<green>➕</green>"
            "WITHDRAW" -> "<red>➖</red>"
            "TRANSFER" -> "<yellow>⇄</yellow>"
            "SET" -> "<blue><b>=</b></blue>"
            else -> "•"
        }

        val hoverWithSymbols = "<hover:show_text:'${type.name}'>$symbols</hover>"

        val formattedDiff = formatter.fullFormatting(difference.abs(), currency)

        return locale.translation(translation, TagResolver.resolver(
            Placeholder.parsed("symbol", hoverWithSymbols),
            Placeholder.unparsed("action", type.name),
            Placeholder.unparsed("sender", sender),
            Placeholder.unparsed("target", target),
            Placeholder.unparsed("currency", currency),
            Placeholder.unparsed("previous_balance", formatter.fullFormatting(previousBalance, currency)),
            Placeholder.unparsed("new_balance", formatter.fullFormatting(newBalance, currency)),
            Placeholder.parsed("diff", "$diffColor$diffPrefix$formattedDiff"),
            Placeholder.unparsed("timestamp", convertInstant(timestamp))
        ))
    }

    internal fun executeStressTest(player: Player, amount: Double, iterations: Int) {
        try {
            val vault = Bukkit.getServicesManager().getRegistration(Economy::class.java)?.provider

            player.sendMessage(ModernText.miniModernText("<gray>Starting stress-test: <yellow>$iterations</yellow> iterations...</gray>"))

            val task = Runnable {
                val startTime = System.currentTimeMillis()

                for (i in 1..iterations) {
                    val t1 = Thread { vault?.depositPlayer(player, amount) }
                    val t2 = Thread { vault?.withdrawPlayer(player, amount) }

                    t1.start()
                    t2.start()

                    t1.join()
                    t2.join()
                }

                val duration = System.currentTimeMillis() - startTime

                player.sendMessage(ModernText.miniModernText("<green>Stress-test finished in <yellow>${duration}ms</yellow>.</green>"))
                player.sendMessage(ModernText.miniModernText("<gray>Balance should be the same as at the start.</gray>"))
                player.sendMessage(ModernText.miniModernText("<gray>Current balance: <yellow>${vault?.getBalance(player)}</yellow></gray>"))
            }

            liteEco.schedulerHelper.runAsyncNow(task)
        } catch (e: Exception) {
            liteEco.logger.error(e.message, e)
        }
    }

    fun executeStressShutdownTest(sender: Source, accountCount: Int) {
        val startMsg = ModernText.miniModernText("<yellow>[LiteEco Debug] Preparing $accountCount test accounts directly in database...</yellow>")
        sender.source().sendMessage(startMsg)
        liteEco.logger.info(startMsg)

        val generatedAccounts = Collections.synchronizedMap(mutableMapOf<UUID, BigDecimal>())
        val currency = liteEco.currencyImpl.defaultCurrency()
        val random = kotlin.random.Random

        liteEco.pluginScope.launch {
            val preparationTime = measureTimeMillis {
                (0 until accountCount).chunked(50).forEach { batch ->
                    batch.forEach { index ->
                        val testUuid = UUID.randomUUID()
                        val testUsername = "TestPlayer_$index"
                        val randomAmount = BigDecimal(random.nextInt(1, 10_000))

                        liteEco.accountRepository.createPlayerAccount(testUsername, testUuid, currency, randomAmount)
                        generatedAccounts[testUuid] = randomAmount
                    }
                    yield()
                }
            }

            val injectedMsg = ModernText.miniModernText("<yellow>[LiteEco Debug] Injected $accountCount accounts in ${preparationTime}ms. Verifying database balances...</yellow>")
            sender.source().sendMessage(injectedMsg)
            liteEco.logger.info(injectedMsg)

            var dbMismatches = 0
            val verificationTime = measureTimeMillis {
                generatedAccounts.forEach { (uuid, expectedAmount) ->
                    val actualDbAmount = liteEco.accountRepository.getBalance(uuid, currency)
                    if (actualDbAmount.compareTo(expectedAmount) != 0) dbMismatches++
                }
            }

            if (dbMismatches == 0) {
                val passMsg = ModernText.miniModernText("<green>[LiteEco Debug] PASSED: Verified all $accountCount database accounts in ${verificationTime}ms (prep: ${preparationTime}ms).</green>")
                sender.source().sendMessage(passMsg)
                liteEco.logger.info(passMsg)
            } else {
                val failMsg = ModernText.miniModernText("<red>[LiteEco Debug] FAILED: Mismatches: $dbMismatches / $accountCount!</red>")
                sender.source().sendMessage(failMsg)
                liteEco.logger.warn(failMsg)
            }
        }
    }

    fun executeDupeTest(
        sender: Source,
        sourceUuid: UUID,
        sourceName: String,
        target: OfflinePlayer,
        amount: BigDecimal,
        requestsCount: Int,
        currency: String
    ) {
        val targetUuid = target.uniqueId
        val targetName = target.name ?: "Unknown"

        val startMsg = ModernText.miniModernText("<yellow>[LiteEco DupeTest] Starting $requestsCount parallel transfers: $amount $currency from $sourceName -> $targetName...</yellow>")
        sender.source().sendMessage(startMsg)
        liteEco.logger.info(startMsg)

        liteEco.pluginScope.launch {
            val initialSourceBal = liteEco.api.getBalance(sourceUuid, currency)
            val initialTargetBal = liteEco.api.getBalance(targetUuid, currency)
            val results = Collections.synchronizedList(mutableListOf<Boolean>())

            val executionTime = measureTimeMillis {
                supervisorScope {
                    (1..requestsCount).map {
                        async {
                            try {
                                val success = liteEco.api.transfer(sourceUuid, targetUuid, currency, amount)
                                results.add(success)
                            } catch (e: Exception) {
                                if (e !is CancellationException) {
                                    liteEco.logger.error("DupeTest request failed with exception: ${e.message}", e)
                                }
                                results.add(false)
                            }
                        }
                    }.awaitAll()
                }
            }

            val successCount = results.count { it }
            val failCount = results.count { !it }
            val finalSourceBal = liteEco.api.getBalance(sourceUuid, currency)
            val finalTargetBal = liteEco.api.getBalance(targetUuid, currency)

            val expectedTransferredTotal = amount.multiply(BigDecimal.valueOf(successCount.toLong()))
            val actualSourceDeduction = initialSourceBal.subtract(finalSourceBal)
            val actualTargetAddition = finalTargetBal.subtract(initialTargetBal)

            val isBalanceCorrect = actualSourceDeduction.compareTo(expectedTransferredTotal) == 0
                    && actualTargetAddition.compareTo(expectedTransferredTotal) == 0

            val summaryComponent = ModernText.miniModernText("<yellow>[LiteEco DupeTest] Finished in ${executionTime}ms. (Success: <green>$successCount</green> | Rejected: <red>$failCount</red>)</yellow>")
            val sourceBalComponent = ModernText.miniModernText("<gray>- Source balance ($sourceName): $initialSourceBal -> $finalSourceBal (Diff: $actualSourceDeduction)</gray>")
            val targetBalComponent = ModernText.miniModernText("<gray>- Target balance ($targetName): $initialTargetBal -> $finalTargetBal (Diff: +$actualTargetAddition)</gray>")

            sender.source().sendMessage(summaryComponent)
            sender.source().sendMessage(sourceBalComponent)
            sender.source().sendMessage(targetBalComponent)

            if (isBalanceCorrect && finalSourceBal >= BigDecimal.ZERO) {
                val passComponent = ModernText.miniModernText("<green>[LiteEco DupeTest] PASSED: Lock held successfully! No money duplicated or overdrawn.</green>")
                sender.source().sendMessage(passComponent)
                liteEco.logger.info(passComponent)
            } else {
                val failComponent = ModernText.miniModernText("<red>[LiteEco DupeTest] FAILED: Race condition / Dupe detected! Total expected transferred: $expectedTransferredTotal</red>")
                sender.source().sendMessage(failComponent)
                liteEco.logger.warn(failComponent)
            }
        }
    }
}