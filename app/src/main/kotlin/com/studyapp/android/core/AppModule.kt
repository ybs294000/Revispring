package com.studyapp.android.core
import android.content.Context
import androidx.room.Room
import com.studyapp.android.data.StudyDatabase
import com.studyapp.android.data.MIGRATION_1_2
import com.studyapp.android.data.MIGRATION_2_3
import com.studyapp.android.data.MIGRATION_5_6
import com.studyapp.android.data.MIGRATION_4_5
import com.studyapp.android.data.MIGRATION_3_4
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Singleton
@Module @InstallIn(SingletonComponent::class) object AppModule {
    @Provides @Singleton fun database(@ApplicationContext context: Context): StudyDatabase =
        Room.databaseBuilder(context, StudyDatabase::class.java, "studyapp.db").addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6).build()
    @Provides @Singleton fun backupDocuments(@ApplicationContext context: Context): com.studyapp.android.data.BackupDocuments = com.studyapp.android.data.SafBackupDocuments(context)
    @Provides @Singleton @javax.inject.Named("backup-control") fun backupControlStore(@ApplicationContext context: Context): androidx.datastore.core.DataStore<androidx.datastore.preferences.core.Preferences> =
        androidx.datastore.preferences.core.PreferenceDataStoreFactory.create { java.io.File(context.filesDir, "datastore/automatic-backup-control.preferences_pb") }
}
