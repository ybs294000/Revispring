package com.studyapp.android

import android.content.Context
import android.content.ContextWrapper
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.studyapp.android.data.*
import com.studyapp.engine.*
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.Assert.*
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class) class LargeLibraryStorageTest {
    @Test fun tenThousandCardsReopenEditWithoutProgressResetAndPortableBackupRoundTrips(): Unit = runBlocking {
        val app = ApplicationProvider.getApplicationContext<Context>()
        val root = File(app.cacheDir,"large-library-${newId()}").apply { mkdirs() }
        val context = object : ContextWrapper(app) { override fun getFilesDir() = root; override fun getCacheDir() = root }
        val databaseName = "benchmark-${newId()}.db"
        var db = Room.databaseBuilder(app,StudyDatabase::class.java,databaseName).build()
        val times = linkedMapOf<String,Long>()
        suspend fun <T> timed(label: String, block: suspend () -> T): T { val start=System.nanoTime(); return block().also { times[label]=(System.nanoTime()-start)/1000000 } }
        try {
            val cards = List(10_000) { Flashcard("card$it","Recall topic $it: " + "medical learning ".repeat(5),"Explanation $it " + "structured answer ".repeat(10)) }
            val deck = Deck("deck","subject",title = "Large study deck",cards = cards)
            val states = cards.map { LearningState(it.id,deck.id,LearningKind.FLASHCARD,1000) }
            val pack = StudyPack(subjects = listOf(Subject("subject","Medicine")),decks = listOf(deck),learningStates = states)
            timed("importMs") { StudyRepository(db).import(pack) }
            db.close(); db=Room.databaseBuilder(app,StudyDatabase::class.java,databaseName).build()
            val repository = StudyRepository(db)
            val reopened = timed("reopenSnapshotMs") { repository.snapshot() }
            assertEquals(pack.decks,reopened.decks); assertEquals(states.toSet(),reopened.learningStates.toSet())
            timed("editPreservingProgressMs") { ContentRepository(db,repository).save(deck.copy(title = "Renamed"),2000) }
            val edited = repository.snapshot(); assertEquals(states.toSet(),edited.learningStates.toSet())
            val images = ImageStorage(context); val bundles=BundleFiles(context,images)
            val file = timed("backupMs") { bundles.export(edited) }
            try { timed("backupReadbackMs") { file.inputStream().use { input -> bundles.preview(input).use { assertEquals(edited,it.pack) } } } } finally { file.delete() }
            timed("cleanupMs") { StorageMaintenance(db,repository,images,com.studyapp.android.features.ai.AiJobStore(context)).clean() }
            assertEquals(cards,repository.snapshot().decks.single().cards)
            val json = "{\"cards\":10000,\"api\":${android.os.Build.VERSION.SDK_INT},\"timingsMs\":${times.entries.joinToString(prefix="{",postfix="}") { "\"${it.key}\":${it.value}" }}}"
            androidx.test.platform.io.PlatformTestStorageRegistry.getInstance().openOutputFile("large-library.json").use { it.write(json.toByteArray()) }
            android.util.Log.i("RevispringBenchmark",json)
        } finally { db.close(); app.deleteDatabase(databaseName); root.deleteRecursively() }
    }
}
