package com.upcpocket.app.ui.home

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlin.reflect.KProperty
import androidx.lifecycle.ViewModel
import java.time.YearMonth

/** Independent observable branches prevent a suspended read from replacing other sources. */
internal class HomeOverviewStateHolder(initial: HomeOverviewState) {
    private var balance by mutableStateOf(initial)
    private var monthly by mutableStateOf(initial)
    private var power by mutableStateOf(initial)
    private var todo by mutableStateOf(initial)

    var state: HomeOverviewState
        get() = balance.copy(
            monthlySummary = monthly.monthlySummary,
            monthlyBinding = monthly.monthlyBinding,
            monthlyLoaded = monthly.monthlyLoaded,
            monthlyNoBinding = monthly.monthlyNoBinding,
            monthlyClearPending = monthly.monthlyClearPending,
            monthlyReadFailed = monthly.monthlyReadFailed,
            hasPower = power.hasPower,
            powerSnapshot = power.powerSnapshot,
            powerCacheReadState = power.powerCacheReadState,
            powerHasTarget = power.powerHasTarget,
            hasTodo = todo.hasTodo,
            todoTasks = todo.todoTasks,
            todoReadFailed = todo.todoReadFailed,
        )
        set(value) {
            balance = balance.copy(bindingStatus = value.bindingStatus, balanceSnapshot = value.balanceSnapshot,
                balanceLoaded = value.balanceLoaded, balanceReadFailed = value.balanceReadFailed,
                balanceClearPending = value.balanceClearPending)
            monthly = monthly.copy(monthlySummary = value.monthlySummary, monthlyBinding = value.monthlyBinding,
                monthlyLoaded = value.monthlyLoaded, monthlyNoBinding = value.monthlyNoBinding,
                monthlyClearPending = value.monthlyClearPending, monthlyReadFailed = value.monthlyReadFailed)
            power = power.copy(powerSnapshot = value.powerSnapshot, powerCacheReadState = value.powerCacheReadState,
                powerHasTarget = value.powerHasTarget)
            todo = todo.copy(todoTasks = value.todoTasks, todoReadFailed = value.todoReadFailed)
        }

    operator fun getValue(thisRef: Any?, property: KProperty<*>): HomeOverviewState = state
    operator fun setValue(thisRef: Any?, property: KProperty<*>, value: HomeOverviewState) { state = value }

    fun resetMonth() {
        monthly = monthly.copy(monthlySummary = null, monthlyBinding = null, monthlyLoaded = false,
            monthlyNoBinding = false, monthlyClearPending = false, monthlyReadFailed = false)
    }
}

/** Activity-scoped memory, deliberately absent from SavedState and all persistent storage. */
class HomeOverviewMemory : ViewModel() {
    private var cardKey: Any? = null
    private var powerKey: Any? = null
    private var todoKey: Any? = null
    private var monthKey: YearMonth? = null
    private var holder: HomeOverviewStateHolder? = null

    internal fun obtain(card: Any?, power: Any?, todo: Any?, month: YearMonth, initial: HomeOverviewState): HomeOverviewStateHolder {
        if (holder == null || cardKey !== card || powerKey !== power || todoKey !== todo) {
            cardKey = card; powerKey = power; todoKey = todo; monthKey = month
            holder = HomeOverviewStateHolder(initial)
        } else if (monthKey != month) {
            monthKey = month
            holder?.resetMonth()
        }
        return checkNotNull(holder)
    }
}
