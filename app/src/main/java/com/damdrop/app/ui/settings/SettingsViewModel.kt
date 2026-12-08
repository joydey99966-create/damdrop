package com.damdrop.app.ui.settings

import android.app.Application
import android.content.Context
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.damdrop.app.Constants
import com.damdrop.app.Prefs
import com.damdrop.app.data.BackupRepository
import com.damdrop.app.data.BlockedCouponCode
import com.damdrop.app.data.ImportMode
import com.damdrop.app.data.ImportResult
import com.damdrop.app.data.ProductRepository
import com.damdrop.app.data.SaleCalendar
import com.damdrop.app.data.SaleEvent
import com.damdrop.app.worker.WorkScheduler
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.ZoneId

data class SettingsUiState(
    val language: String = "system",
    val theme: String = "system",
    val themeScheduleStart: Int = Constants.DEFAULT_THEME_SCHEDULE_START,
    val themeScheduleEnd: Int = Constants.DEFAULT_THEME_SCHEDULE_END,
    val defaultInterval: Int = 15,
    val defaultThresholdPercent: Double = 3.0,
    val defaultThresholdAbsolute: Double = 50.0,
    val alertsEnabled: Boolean = true,
    val clipboardEnabled: Boolean = true,
    val saleRemindersEnabled: Boolean = true,
    val weeklyDigestEnabled: Boolean = true,
    val batteryExemptionAsked: Boolean = false,
    val saleEvents: List<SaleEvent> = emptyList(),
    /** Next enabled sale event + days until it (null when none). */
    val nextSale: Pair<SaleEvent, Int>? = null,
    val trackingCount: Int = 0,
    /** Blocked coupon codes (audit #10 B5 — the unblock UI lives here). */
    val blockedCodes: List<BlockedCouponCode> = emptyList(),
)

/**
 * Settings ViewModel (Phase C — v1 had no Settings ViewModel; the screen
 * read Prefs directly).
 *
 * Owns the sale-calendar seeding: the built-in events
 * ([SaleCalendar.defaultEvents], stable ids 1–10) are inserted once when
 * the table is empty. Insert is REPLACE with stable ids, so re-seeding
 * is idempotent — no other screen seeds them (verified: the screens pack
 * never calls defaultEvents).
 *
 * Sale reminders: toggling them on enqueues one-time work for each
 * enabled event (3 days before, 1 day before, sale day, 10:00 local).
 * The DailyWorker is the standing scheduler; this only covers the
 * enable-toggle moment. Toggling off sets the pref; already-enqueued
 * one-time work is left to fire once (WorkManager has no bulk cancel
 * for these unique names — the worker itself checks the pref).
 */
class SettingsViewModel(app: Application) : AndroidViewModel(app) {

    private val repository = ProductRepository.getInstance(app)
    private val _state = MutableStateFlow(SettingsUiState())
    val state: StateFlow<SettingsUiState> = _state.asStateFlow()

    init {
        refresh()
        viewModelScope.launch {
            val events = repository.getSaleEvents()
            if (events.isEmpty()) {
                SaleCalendar.defaultEvents().forEach { repository.saveSaleEvent(it) }
            } else {
                // F5: correct built-in rows seeded by an older app with the
                // old Eid 2026 dates. Only built-ins with the old day change;
                // user-edited rows and all other events are left untouched.
                SaleCalendar.correctOldEidDates(events).forEach { corrected ->
                    val original = events.first { it.id == corrected.id }
                    if (corrected != original) repository.saveSaleEvent(corrected)
                }
            }
            refreshSaleEvents()
        }
    }

    fun refresh() {
        val context = getApplication<Application>()
        _state.update {
            it.copy(
                language = Prefs.language(context),
                theme = Prefs.theme(context),
                themeScheduleStart = Prefs.themeScheduleStart(context),
                themeScheduleEnd = Prefs.themeScheduleEnd(context),
                defaultInterval = Prefs.defaultInterval(context),
                defaultThresholdPercent = Prefs.defaultThresholdPercent(context),
                defaultThresholdAbsolute = Prefs.defaultThresholdAbsolute(context),
                alertsEnabled = Prefs.alertsEnabled(context),
                clipboardEnabled = Prefs.clipboardEnabled(context),
                saleRemindersEnabled = Prefs.saleRemindersEnabled(context),
                weeklyDigestEnabled = Prefs.weeklyDigestEnabled(context),
                batteryExemptionAsked = Prefs.batteryExemptionAsked(context),
            )
        }
        refreshSaleEvents()
        refreshBlockedCodes()
        viewModelScope.launch {
            val tracking = repository.getAllProductsOnce().count { p -> p.status == Constants.STATUS_TRACKING }
            _state.update { it.copy(trackingCount = tracking) }
        }
    }

    private fun refreshBlockedCodes() {
        viewModelScope.launch {
            val blocked = runCatching { repository.getBlockedCouponCodes() }.getOrNull() ?: emptyList()
            _state.update { it.copy(blockedCodes = blocked) }
        }
    }

    /** Unblock one coupon code (audit #10 B5 — field plan §2.14 step). */
    fun unblockCouponCode(shop: String, code: String) {
        viewModelScope.launch {
            repository.unblockCouponCode(shop, code)
            refreshBlockedCodes()
        }
    }

    private fun refreshSaleEvents() {
        viewModelScope.launch {
            val events = repository.getSaleEvents()
            val now = System.currentTimeMillis()
            _state.update {
                it.copy(
                    saleEvents = events,
                    nextSale = SaleCalendar.nextEvent(events, now),
                )
            }
        }
    }

    fun setLanguage(value: String) {
        val context = getApplication<Application>()
        Prefs.setLanguage(context, value)
        _state.update { it.copy(language = value) }
    }

    fun setTheme(value: String) {
        val context = getApplication<Application>()
        Prefs.setTheme(context, value)
        _state.update { it.copy(theme = value) }
    }

    fun setThemeScheduleStart(minutes: Int) {
        val context = getApplication<Application>()
        Prefs.setThemeScheduleStart(context, minutes)
        _state.update { it.copy(themeScheduleStart = minutes) }
    }

    fun setThemeScheduleEnd(minutes: Int) {
        val context = getApplication<Application>()
        Prefs.setThemeScheduleEnd(context, minutes)
        _state.update { it.copy(themeScheduleEnd = minutes) }
    }

    fun setDefaultInterval(minutes: Int) {
        val context = getApplication<Application>()
        Prefs.setDefaultInterval(context, minutes)
        _state.update { it.copy(defaultInterval = minutes) }
    }

    fun setDefaultThresholdPercent(value: Double) {
        val context = getApplication<Application>()
        Prefs.setDefaultThresholdPercent(context, value)
        _state.update { it.copy(defaultThresholdPercent = value) }
    }

    fun setDefaultThresholdAbsolute(value: Double) {
        val context = getApplication<Application>()
        Prefs.setDefaultThresholdAbsolute(context, value)
        _state.update { it.copy(defaultThresholdAbsolute = value) }
    }

    fun setAlertsEnabled(value: Boolean) {
        val context = getApplication<Application>()
        Prefs.setAlertsEnabled(context, value)
        _state.update { it.copy(alertsEnabled = value) }
    }

    fun setClipboardEnabled(value: Boolean) {
        val context = getApplication<Application>()
        Prefs.setClipboardEnabled(context, value)
        _state.update { it.copy(clipboardEnabled = value) }
    }

    fun setWeeklyDigestEnabled(value: Boolean) {
        val context = getApplication<Application>()
        Prefs.setWeeklyDigestEnabled(context, value)
        _state.update { it.copy(weeklyDigestEnabled = value) }
    }

    fun setBatteryExemptionAsked(value: Boolean) {
        val context = getApplication<Application>()
        Prefs.setBatteryExemptionAsked(context, value)
        _state.update { it.copy(batteryExemptionAsked = value) }
    }

    fun setSaleRemindersEnabled(value: Boolean) {
        val context = getApplication<Application>()
        Prefs.setSaleRemindersEnabled(context, value)
        _state.update { it.copy(saleRemindersEnabled = value) }
        if (value) scheduleSaleReminders(context)
    }

    fun setSaleEventEnabled(event: SaleEvent, enabled: Boolean) {
        viewModelScope.launch {
            repository.updateSaleEvent(event.copy(enabled = enabled))
            refreshSaleEvents()
            if (enabled && Prefs.saleRemindersEnabled(getApplication())) {
                scheduleRemindersFor(getApplication(), event)
            }
        }
    }

    private fun scheduleSaleReminders(context: Context) {
        viewModelScope.launch {
            repository.getEnabledSaleEvents().forEach { scheduleRemindersFor(context, it) }
        }
    }

    /** 3 days before, 1 day before, sale day — 10:00 local, future only. */
    private fun scheduleRemindersFor(context: Context, event: SaleEvent) {
        val next = SaleCalendar.nextOccurrence(event, System.currentTimeMillis()) ?: return
        val zone = ZoneId.systemDefault()
        listOf(3L, 1L, 0L).forEach { daysBefore ->
            val at = next.minusDays(daysBefore).atTime(10, 0).atZone(zone)
                .toInstant().toEpochMilli()
            if (at > System.currentTimeMillis()) {
                WorkScheduler.enqueueSaleReminder(context.applicationContext, event.id, at)
            }
        }
    }

    /** JSON backup text (UTF-8). Caller writes it via SAF. */
    suspend fun exportJson(context: Context): String = BackupRepository.exportJson(context)

    /** CSV export text (UTF-8 BOM, export-only — import is JSON only). */
    suspend fun exportCsv(context: Context): String = BackupRepository.exportCsv(context)

    /** Import a JSON backup. Returns null on failure (old data untouched). */
    suspend fun importBackup(context: Context, uri: Uri, mode: ImportMode): ImportResult? =
        runCatching { BackupRepository.import(context, uri, mode) }.getOrNull()

    /** Today, for sale-event date display. */
    fun today(): LocalDate = LocalDate.now(ZoneId.systemDefault())
}
