package com.studyapp.android.data

import android.app.Activity
import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Free/beta source set: no Play SDK dependency, store connection, receipt cache or payment. */
@Singleton class PlayBilling @Inject constructor(@ApplicationContext context: Context) {
    private val mutable = MutableStateFlow(BillingState())
    val state: StateFlow<BillingState> = mutable.asStateFlow()
    suspend fun refresh(): Boolean = true
    fun refreshAsync() { }
    fun purchase(activity: Activity) { }
    suspend fun restoreOfflineAccess() { }
    fun requireTools() { check(state.value.unlocked) }
}
