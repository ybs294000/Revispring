package com.studyapp.android.data

import com.studyapp.android.BuildConfig
import com.studyapp.engine.ProAccess

data class BillingState(
    val access: ProAccess = if (BuildConfig.PRIVATE_BETA) ProAccess.PRIVATE_BETA else ProAccess.FREE,
    val price: String? = null,
    val busy: Boolean = false,
    val message: String? = null,
) {
    val unlocked: Boolean get() = !BuildConfig.BILLING_ENABLED || access.toolsAvailable
}
