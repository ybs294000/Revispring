package com.studyapp.android.core

import android.content.Context
import androidx.work.*
import com.studyapp.android.data.PlayBilling
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent

@EntryPoint @InstallIn(SingletonComponent::class) interface PurchaseDependencies { fun billing(): PlayBilling }
class PurchaseConfirmationWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val billing = EntryPointAccessors.fromApplication(applicationContext, PurchaseDependencies::class.java).billing()
        return if (billing.refresh()) Result.success() else Result.retry()
    }
}
