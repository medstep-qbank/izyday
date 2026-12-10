package app.izyday.data

import android.content.Context
import androidx.work.*
import app.izyday.core.BishkekTime
import java.io.IOException
import java.time.Duration
import java.time.Instant

/**
 * Еженедельное обновление: разовая задача на ближайший понедельник 00:00 по Бишкеку.
 * Если в это время нет интернета — WorkManager запустит её, как только сеть появится.
 * После успеха планируется следующий понедельник.
 */
class SyncWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = try {
        runCatching { Repo.get(applicationContext).pingDaily() } // студенты, которые смотрят только виджет, тоже считаются
        Repo.get(applicationContext).sync()
        // APPEND_OR_REPLACE: если задачу запустили досрочно, следующая с тем же именем встанет в очередь, а не потеряется
        schedule(applicationContext, policy = ExistingWorkPolicy.APPEND_OR_REPLACE)
        Result.success()
    } catch (e: IOException) {
        Result.retry()
    }

    companion object {
        /** Идемпотентно: у каждого понедельника своё уникальное имя, повторный вызов ничего не дублирует. */
        fun schedule(context: Context, now: Instant = Instant.now(), policy: ExistingWorkPolicy = ExistingWorkPolicy.KEEP) {
            val target = BishkekTime.nextMondayMidnight(now)
            val request = OneTimeWorkRequestBuilder<SyncWorker>()
                .setInitialDelay(Duration.between(now, target))
                .setConstraints(Constraints(requiredNetworkType = NetworkType.CONNECTED))
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork("weekly-sync-$target", policy, request)
        }
    }
}
