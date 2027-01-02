package com.buildplan.preview.care

import android.content.Context
import com.buildplan.ios.Phone
import com.buildplan.preview.progress.HouseId
import java.time.LocalDate
import platform.Foundation.NSDateComponents
import platform.UserNotifications.*

/** The reminders, left with the phone ahead: it says each one at nine in the morning of its first day, whether or not the app runs. */
object CareReminders {
    private const val TOLD = "care_told"
    private const val HOUR = 9
    fun allowed(context: Context) = Phone.allows(android.Manifest.permission.POST_NOTIFICATIONS)
    fun write(context: Context, house: HouseId, list: List<CareReminder>) {
        val center = UNUserNotificationCenter.currentNotificationCenter()
        val prefs = context.getSharedPreferences(TOLD, Context.MODE_PRIVATE)
        val before = prefs.getStringSet(house.value, emptySet()).orEmpty().associate { it.substringBefore(' ') to LocalDate.parse(it.substringAfter(' ')) }
        val today = LocalDate.now()
        // One whose morning has come was said; it is not said again while it stands.
        val told = before.filterValues { !it.isAfter(today) }
        center.removePendingNotificationRequestsWithIdentifiers(before.keys.filter { it !in told })
        val next = HashMap<String, LocalDate>()
        for (r in list) {
            val id = r.key.replace(' ', '_')
            told[id]?.let { next[id] = it; continue }
            val day = if (r.from.isAfter(today)) r.from else today.plusDays(1)
            if (day.isAfter(r.until)) continue
            val at = NSDateComponents().apply { year = day.year.toLong(); month = day.monthValue.toLong(); this.day = day.dayOfMonth.toLong(); hour = HOUR.toLong() }
            val words = UNMutableNotificationContent().apply { setTitle(r.title); setBody(r.text); setSound(UNNotificationSound.defaultSound) }
            center.addNotificationRequest(UNNotificationRequest.requestWithIdentifier(id, words, UNCalendarNotificationTrigger.triggerWithDateMatchingComponents(at, false)), null)
            next[id] = day
        }
        prefs.edit().putStringSet(house.value, next.mapTo(HashSet()) { "${it.key} ${it.value}" }).apply()
    }
}
