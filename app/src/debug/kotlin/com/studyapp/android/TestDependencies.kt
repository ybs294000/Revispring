package com.studyapp.android
import com.studyapp.android.data.StudyDatabase
import com.studyapp.android.data.StudyRepository
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
@EntryPoint @InstallIn(SingletonComponent::class) interface TestDependencies {
    fun ai():com.studyapp.android.features.ai.AiRepository
    fun aiVault():com.studyapp.android.features.ai.AiKeyVault
    fun aiStore():com.studyapp.android.features.ai.AiJobStore
    fun aiTransport():com.studyapp.android.features.ai.AiTransport
    fun editors():com.studyapp.android.data.AuthoringDraftController
    fun recorder(): com.studyapp.android.features.audio.AudioRecorder
    fun audio(): com.studyapp.android.features.audio.AudioPlayback
    fun attachments(): com.studyapp.android.data.AttachmentStorage
    fun workspace(): com.studyapp.android.data.WorkspaceRepository
    fun audioCheckpoint(): com.studyapp.android.features.audio.AudioPlaybackStore
    fun audioResolver(): com.studyapp.android.features.audio.AudioMediaResolver
    fun database(): StudyDatabase
    fun content(): com.studyapp.android.data.ContentRepository
    fun repository(): StudyRepository
}
