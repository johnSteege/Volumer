package com.johndsteege.volumer

import android.content.Context
import android.content.Intent
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters

class BedtimeWorker(
    private val context: Context,
    params: WorkerParameters
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val serviceIntent = Intent(context, BedtimeService::class.java)
        context.startForegroundService(serviceIntent)

        return Result.success()
    }

}