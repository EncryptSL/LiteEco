package com.github.encryptsl.lite.eco.api.economy

import com.github.encryptsl.lite.eco.LiteEco
import com.github.encryptsl.lite.eco.api.interfaces.LiteEconomyAPI
import com.github.encryptsl.lite.eco.common.database.entity.UserEntity
import com.github.encryptsl.lite.eco.common.database.models.AccountRepository
import com.github.encryptsl.lite.eco.common.extensions.io
import com.github.encryptsl.lite.eco.common.migrator.entity.PlayerBalances
import java.math.BigDecimal
import java.util.*

class LiteEcoEconomy : LiteEconomyAPI {

    val accountRepository: AccountRepository by lazy { AccountRepository() }

    override fun batchInsert(importData: List<Triple<UUID, String, BigDecimal>>, currency: String) {
        accountRepository.batchInsert(importData, currency)
    }

    override fun transfer(
        sender: UUID,
        receiver: UUID,
        currency: String,
        amount: BigDecimal
    ): Boolean {
        if (amount <= BigDecimal.ZERO || sender == receiver) return false

        val senderBalance = accountRepository.getBalance(sender, currency)
        if (senderBalance < amount) return false

        accountRepository.withdraw(sender, currency, amount)

        return try {
            accountRepository.deposit(receiver, currency, amount)
            true
        } catch (_: Exception) {
            try {
                accountRepository.deposit(sender, currency, amount)
            } catch (_: Exception) {
            }
            false
        }
    }

    override fun getTopBalance(currency: String): Map<String, BigDecimal> {
        val currencyData = LiteEco.instance.baseConfig.economy.currencies[currency.lowercase()]
        val topSettings = currencyData?.topBalances

        val isFilteringEnabled = topSettings?.filtering ?: false
        val blackList = if (isFilteringEnabled) topSettings.blacklist else emptyList()
        val combinedList = blackList.toSet().plus(setOf("NULL", "CONSOLE", "SERVER"))

        return accountRepository.getTopBalance(currency)
            .mapValues { e -> e.value.money }
            .filterKeys { name ->
                combinedList.none { it.equals(name, ignoreCase = true) }
            }
            .toList()
            .sortedByDescending { (_, balance) -> balance }
            .toMap()
    }

    override fun getUUIDNameMap(currency: String): MutableMap<UUID, String> {
        return accountRepository.getUUIDNameMap(currency)
    }

    override suspend fun createOrUpdateAccount(
        uuid: UUID,
        username: String,
        currency: String,
        value: BigDecimal,
    ): Boolean {
        val user = accountRepository.getUserByUUID(uuid, currency)
        return if (user != null) {
            if (user.userName != username) {
                accountRepository.updatePlayerName(uuid, username, currency)
            }
            false
        } else {
            accountRepository.createPlayerAccount(username, uuid, currency, value)
            true
        }
    }

    override suspend fun delete(uuid: UUID, currency: String): Boolean {
        val exist = accountRepository.getExistPlayerAccount(uuid, currency)

        return if (exist) {
            accountRepository.deletePlayerAccount(uuid, currency)
            true
        } else {
            false
        }
    }

    override suspend fun getUserByUUID(uuid: UUID, currency: String): UserEntity? {
        return accountRepository.getUserByUUID(uuid, currency)
    }

    override suspend fun withdraw(uuid: UUID, currency: String, amount: BigDecimal) {
        return accountRepository.withdraw(uuid, currency, amount)
    }

    override suspend fun deposit(uuid: UUID, currency: String, amount: BigDecimal) {
        accountRepository.deposit(uuid, currency, amount)
    }

    override suspend fun set(uuid: UUID, currency: String, amount: BigDecimal) {
        accountRepository.set(uuid, currency, amount)
    }

    override suspend fun getBalance(uuid: UUID, currency: String): BigDecimal {
        return accountRepository.getBalance(uuid, currency)
    }

    override suspend fun has(uuid: UUID, currency: String, amount: BigDecimal): Boolean {
        return accountRepository.getBalance(uuid, currency) >= amount
    }

    override suspend fun purgeAccounts(currency: String): Int = io {
        accountRepository.purgeAccounts(currency)
    }

    override suspend fun purgeTestAccounts(): Int = io {
        accountRepository.purgeTestAccounts()
    }

    override suspend fun purgeInvalidAccounts(currency: String): Int = io {
        accountRepository.purgeInvalidAccounts(currency)
    }

    override suspend fun purgeDefaultAccounts(currency: String, defaultValue: BigDecimal): Int = io {
        accountRepository.purgeDefaultAccounts(defaultValue, currency)
    }

    override suspend fun getBalancesForCurrency(currency: String): List<PlayerBalances.PlayerBalance> {
        val cleanCurrency = currency.lowercase()
        val dbBalances = accountRepository.getBalancesForCurrency(cleanCurrency)

        return dbBalances.map { it }
    }
}