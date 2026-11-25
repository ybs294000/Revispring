package com.studyapp.android.core
import android.content.Context
import androidx.room.Room
import com.studyapp.android.data.StudyDatabase
import com.studyapp.android.data.MIGRATION_1_2
import com.studyapp.android.data.MIGRATION_2_3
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
        Room.databaseBuilder(context, StudyDatabase::class.java, "studyapp.db").addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5).build()
}
