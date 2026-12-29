package com.buildplan.preview.care

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import com.buildplan.preview.MainActivity
import com.buildplan.preview.R
import com.buildplan.preview.progress.HouseId
import com.buildplan.preview.photos.PhotoStore
import java.io.File
import java.io.IOException
import java.time.LocalDate
import java.time.LocalTime
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * The reminders as they will be said, worded ahead and lying where the job finds them without opening a house. Drawn
 * anew from the inspections and the bills whenever either changes; on another phone, when the house is first opened.
 */
object CareReminders {
    private const val DIR = "reminders"
    private const val TOLD = "care_told"
    private const val CHANNEL = "care"
    private const val JOB = 1433
    private const val EVERY_MS = 6L * 60 * 60 * 1000
    /** Nobody is woken for a chimney. */
    private val HOURS = 8..20
    private val JSON = Json { ignoreUnknownKeys = true }

    @Serializable private data class Stored(val key: String, val title: String, val text: String, val from: String, val until: String)
    @Serializable private data class StoredList(val reminders: List<Stored>)

    private fun dir(context: Context) = File(context.noBackupFilesDir, DIR)

    fun write(context: Context, house: HouseId, list: List<CareReminder>) {
        val file = File(dir(context), "${PhotoStore.folderName(house.value)}.json")
        if (list.isEmpty()) file.delete()
        else writeWhole(file, JSON.encodeToString(StoredList.serializer(), StoredList(list.map { Stored(it.key, it.title, it.text, it.from.toString(), it.until.toString()) })))
        schedule(context, any = dir(context).listFiles().orEmpty().any { it.name.endsWith(".json") })
    }

    private fun schedule(context: Context, any: Boolean) {
        val jobs = context.getSystemService(JobScheduler::class.java) ?: return
        if (!any) return jobs.cancel(JOB)
        if (jobs.getPendingJob(JOB) != null) return
        jobs.schedule(JobInfo.Builder(JOB, ComponentName(context, CareJob::class.java)).setPeriodic(EVERY_MS).setPersisted(true).build())
    }

    fun allowed(context: Context): Boolean = context.getSystemService(NotificationManager::class.java)?.areNotificationsEnabled() == true &&
        (Build.VERSION.SDK_INT < 33 || context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED)

    /** Says what is due and has not been said. Nothing is marked as said while the phone may not say it. */
    fun tell(context: Context, today: LocalDate = LocalDate.now(), hour: Int = LocalTime.now().hour): Int {
        if (hour !in HOURS || !allowed(context)) return 0
        val all = dir(context).listFiles().orEmpty().filter { it.name.endsWith(".json") }.flatMap(::read)
        val prefs = context.getSharedPreferences(TOLD, Context.MODE_PRIVATE)
        val told = prefs.getStringSet(TOLD, emptySet()).orEmpty()
        val due = all.filter { it.due(today) && it.key !in told }
        val manager = context.getSystemService(NotificationManager::class.java) ?: return 0
        if (due.isNotEmpty()) manager.createNotificationChannel(NotificationChannel(CHANNEL, context.getString(R.string.care_title), NotificationManager.IMPORTANCE_DEFAULT))
        val open = PendingIntent.getActivity(context, 0, Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        for (r in due) manager.notify(r.key.hashCode(), Notification.Builder(context, CHANNEL).setSmallIcon(R.drawable.care_mark).setContentTitle(r.title).setContentText(r.text)
            .setStyle(Notification.BigTextStyle().bigText(r.text)).setContentIntent(open).setAutoCancel(true).build())
        // Only what may still come is remembered as said.
        val known = all.mapTo(HashSet()) { it.key }
        val next = told.filterTo(HashSet()) { it in known }.apply { due.forEach { add(it.key) } }
        if (next != told) prefs.edit().putStringSet(TOLD, next).commit()
        return due.size
    }

    private fun read(file: File): List<CareReminder> = try {
        JSON.decodeFromString(StoredList.serializer(), file.readText()).reminders.map { CareReminder(it.key, it.title, it.text, LocalDate.parse(it.from), LocalDate.parse(it.until)) }
    } catch (_: IOException) {
        emptyList()
    } catch (_: IllegalArgumentException) {
        emptyList()
    } catch (_: java.time.format.DateTimeParseException) {
        emptyList()
    }
}

/** A few times a day the phone looks whether an inspection or the end of a warranty is near. No network, no waiting. */
class CareJob : JobService() {
    override fun onStartJob(params: JobParameters): Boolean {
        Thread {
            try { CareReminders.tell(applicationContext) } finally { jobFinished(params, false) }
        }.start()
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean = false
}
