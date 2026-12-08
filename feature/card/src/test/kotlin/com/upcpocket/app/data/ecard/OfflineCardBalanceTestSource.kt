package com.upcpocket.app.data.ecard

import com.upcpocket.app.account.api.SchoolAccountStudentIdentityReader
import kotlinx.serialization.json.*

/** Entirely local test source: these fixture fields are not the school wire protocol. */
internal fun offlineBalanceRepository(
    store: DirectCardBalanceStore,
    account: SchoolAccountStudentIdentityReader,
    clock: () -> Long = System::currentTimeMillis,
    afterCacheRead: suspend () -> Unit = {},
    afterBlockingCacheRead: () -> Unit = {},
    beforeCacheReadPublish: () -> Unit = {},
    prepareForCacheRead: (suspend (CardBalanceBinding) -> Unit)? = null,
    beforeStoreSave: () -> Unit = {},
    beforeMonthlyStoreSave: () -> Unit = {},
    afterMonthlyStoreSave: () -> Unit = {},
    afterBalanceSampleAppend: () -> Unit = {},
    beforeMonthlySyncLock: () -> Unit = {},
    onFailClosed: () -> Unit = {},
    request: suspend (String) -> String = { error("offline test has no source") },
): DirectCardBalanceRepository = DirectCardBalanceRepository(
    store = store, account = account, clock = clock,
    afterCacheRead = afterCacheRead, afterBlockingCacheRead = afterBlockingCacheRead,
    beforeCacheReadPublish = beforeCacheReadPublish, prepareForCacheRead = prepareForCacheRead,
    beforeStoreSave = beforeStoreSave, beforeMonthlyStoreSave = beforeMonthlyStoreSave,
    afterMonthlyStoreSave = afterMonthlyStoreSave, afterBalanceSampleAppend = afterBalanceSampleAppend,
    beforeMonthlySyncLock = beforeMonthlySyncLock, onFailClosed = onFailClosed,
    typedSnapshotReader = { binding, now ->
        val raw = try { request(binding.studentId) } catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (e: CampusCardException) { throw e }
            catch (_: Exception) { throw CampusCardException("local source unavailable", DirectCardBalanceFailureKind.NETWORK) }
        try {
            val root = Json.parseToJsonElement(raw).jsonObject
            require(root.getValue("fixtureStatus").jsonPrimitive.content == "0")
            val value = root.getValue("fixtureItems").jsonArray.single().jsonObject
            require(value.getValue("fixtureStudentId").jsonPrimitive.content == binding.studentId)
            DirectCardSnapshot(binding.accountId.value, binding.studentId, binding.credentialGeneration.value,
                value.getValue("fixtureBalance").jsonPrimitive.content.toLong(),
                value.getValue("fixtureTransition").jsonPrimitive.content.toLong(), now)
        } catch (_: Exception) { throw CampusCardException("local snapshot invalid", DirectCardBalanceFailureKind.SCHEMA) }
    },
)
