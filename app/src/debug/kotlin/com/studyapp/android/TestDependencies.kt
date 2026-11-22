package com.studyapp.android
import com.studyapp.android.data.StudyDatabase
import com.studyapp.android.data.StudyRepository
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
@EntryPoint @InstallIn(SingletonComponent::class) interface TestDependencies {
    fun database(): StudyDatabase
    fun content(): com.studyapp.android.data.ContentRepository
    fun repository(): StudyRepository
}
