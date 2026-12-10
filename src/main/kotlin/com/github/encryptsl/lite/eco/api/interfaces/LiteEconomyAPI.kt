package com.github.encryptsl.lite.eco.api.interfaces

import com.github.encryptsl.lite.eco.common.database.entity.UserEntity
import com.github.encryptsl.lite.eco.common.migrator.entity.PlayerBalances
import java.math.BigDecimal
import java.util.*

/**
 * API interface for managing player economy accounts in LiteEco.
 *
 * This interface combines both suspendable (asynchronous, coroutine-friendly)
 * and synchronous methods (used mainly for Vault and other integrations).
 */
interface LiteEconomyAPI {

    /**
     * Creates or updates a player account.
     *
     * @param uuid UUID of the player
     * @param username the player's username
     * @param currency currency of the account
     * @param value initial balance value
     * @return true if a new account was created, false if the account already existed
     */
    suspend fun createOrUpdateAccount(
        uuid: UUID,
        username: String,
        currency: String = "dollars",
        value: BigDecimal,
    ): Boolean


    /**
     * Delete account
     * @param uuid UUID of player
     * @param currency currency of the account
     * @return true if account can be deleted
     */
    suspend fun delete(uuid: UUID, currency: String): Boolean

    /**
     * Retrieves the account entity associated with the given [uuid].
     *
     * @param uuid Unique identifier of the account owner.
     * @param currency currency of the account
     * @return The matching [UserEntity] if found, or `null` if no account exists for [uuid].
     */
    suspend fun getUserByUUID(uuid: UUID, currency: String): UserEntity?

    /**
     * Withdraws a specified [amount] in the given [currency] from the account identified by [uuid].
     *
     * @param uuid Unique identifier of the account owner.
     * @param currency Currency identifier or code to withdraw from.
     * @param amount Amount to withdraw; should be a positive value.
     */
    suspend fun withdraw(uuid: UUID, currency: String, amount: BigDecimal)

    /**
     * Deposits a specified [amount] in the given [currency] into the account identified by [uuid].
     *
     * @param uuid Unique identifier of the account owner.
     * @param currency Currency identifier or code to deposit into.
     * @param amount Amount to deposit; should be a positive value.
     */
    suspend fun deposit(uuid: UUID, currency: String, amount: BigDecimal)

    /**
     * Sets the account balance of [uuid] in the given [currency] directly to the specified [amount].
     *
     * @param uuid Unique identifier of the account owner.
     * @param currency Currency identifier or code to update.
     * @param amount Target balance value to assign to the account.
     */
    suspend fun set(uuid: UUID, currency: String, amount: BigDecimal)

    /**
     * Retrieves the current balance for [uuid] in the given [currency].
     *
     * @param uuid Unique identifier of the account owner.
     * @param currency Currency identifier or code to query.
     * @return Current account balance for the specified [currency].
     */
    suspend fun getBalance(uuid: UUID, currency: String): BigDecimal

    /**
     * Checks whether the account for [uuid] in the given [currency] has at least [amount].
     *
     * @param uuid Unique identifier of the account owner.
     * @param currency Currency identifier or code to check.
     * @param amount Minimum balance required to return `true`.
     * @return `true` if the account balance is greater than or equal to [amount], `false` otherwise.
     */
    suspend fun has(uuid: UUID, currency: String, amount: BigDecimal): Boolean

    /**
     * Deletes **all** player accounts for the specified currency.
     *
     * *Use with extreme caution!*
     *
     * @param currency The key or name of the currency whose accounts should be purged.
     * @return The total number of accounts deleted.
     */
    suspend fun purgeAccounts(currency: String): Int

    /**
     * Deletes **all** test accounts created by the `/eco debug stress-shutdown` command.
     *
     * @return The total number of test accounts deleted.
     */
    suspend fun purgeTestAccounts(): Int

    /**
     * Deletes accounts that hold the **default balance** for the specified currency.
     *
     * Typically used to clean up inactive or unused player accounts that have not made any transactions.
     *
     * @param currency The key or name of the currency the accounts belong to.
     * @param defaultValue The [BigDecimal] balance value considered as default.
     * @return The total number of default accounts deleted.
     */
    suspend fun purgeDefaultAccounts(currency: String, defaultValue: BigDecimal): Int

    /**
     * Deletes all invalid or corrupted accounts (e.g., missing essential fields or broken data).
     *
     * @param currency The key or name of the currency to scan for invalid entries.
     * @return The total number of invalid accounts deleted.
     */
    suspend fun purgeInvalidAccounts(currency: String): Int

    /**
     * Retrieves all player balances for the specified currency, merged with active in-memory cache states.
     *
     * This method fetches persistent records from the database in bulk and overlays any
     * unsaved balance modifications currently held in the memory cache for active player sessions.
     *
     * @param currency currency of the accounts (default "dollars")
     * @return a list of [PlayerBalances.PlayerBalance] containing up-to-date player balances
     */
    suspend fun getBalancesForCurrency(currency: String = "dollars"): List<PlayerBalances.PlayerBalance>


    /**
     * Performs a high-performance batch insertion or update of multiple accounts.
     * * This method is designed for large-scale data migrations (e.g., importing from other plugins).
     * It sends multiple records in a single SQL query, significantly reducing database latency.
     *
     * @param importData a list of [Triple] containing player UUID, username, and balance
     * @param currency currency name (default "dollars")
     */
    fun batchInsert(importData: List<Triple<UUID, String, BigDecimal>>, currency: String = "dollars")


    /**
     * Transfers [amount] from [sender] to [receiver] in the given [currency].
     *
     * @param sender Unique identifier of the account sending funds.
     * @param receiver Unique identifier of the account receiving funds.
     * @param currency Currency identifier or code used for the transfer.
     * @param amount Positive amount to transfer.
     * @return `true` if the transfer succeeded, `false` otherwise.
     */
    fun transfer(sender: UUID, receiver: UUID, currency: String, amount: BigDecimal): Boolean

    /**
     * Returns the top balances in the given currency.
     *
     * @param currency currency of the accounts
     * @return a map of playerName -> balance, sorted in descending order
     */
    fun getTopBalance(currency: String = "dollars"): Map<String, BigDecimal>

    /**
     * Returns a map of player UUIDs to usernames for the given currency.
     *
     * @param currency currency of the accounts
     * @return mutable map of UUID -> player name
     */
    fun getUUIDNameMap(currency: String = "dollars"): MutableMap<UUID, String>
}