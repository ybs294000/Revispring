package com.studyapp.android

import android.content.Context
import android.content.ContextWrapper
import androidx.media3.common.MediaItem
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.studyapp.android.data.*
import com.studyapp.android.features.audio.AudioMediaResolver
import com.studyapp.engine.*
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.Assert.*
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class) class AudioBundleStorageTest {
    @Test fun portableAudioBundleRestoresBytesBookmarksPlaylistAndPlayablePrivatePath(): Unit = runBlocking {
        val real=ApplicationProvider.getApplicationContext<Context>();val root=File(real.cacheDir,"audio-bundle-${newId()}");require(root.mkdir())
        fun context(name: String): Context {val files=File(root,name);require(files.mkdir());return object: ContextWrapper(real){override fun getFilesDir()=files}}
        val source=context("source");val destination=context("destination")
        val sourceDb=Room.inMemoryDatabaseBuilder(real,StudyDatabase::class.java).build();val targetDb=Room.inMemoryDatabaseBuilder(real,StudyDatabase::class.java).build()
        var exported: File?=null
        try {
            val repository=StudyRepository(sourceDb);val workspace=WorkspaceRepository(sourceDb,repository);repository.save(Subject("subject","Science"));repository.save(Chapter("unit","subject","Cells"))
            val storage=AttachmentStorage(source);val bytes=AudioFixture.wav();val asset=storage.import(bytes.inputStream(),"Lecture.wav",AttachmentKind.AUDIO)
            val track=AudioNote("track","subject","unit","Lecture",asset.id,listOf(AudioBookmark("bookmark",1000,"Definition")),1500,"Recall membrane transport")
            workspace.addAudio(asset,track);workspace.savePlaylist(AudioPlaylist("playlist","subject","unit","Commute",listOf(track.id)),null)
            val original=repository.snapshot();val sourceBundles=BundleFiles(source,ImageStorage(source),storage)
            exported=sourceBundles.export(original);val targetStorage=AttachmentStorage(destination);val targetBundles=BundleFiles(destination,ImageStorage(destination),targetStorage)
            assertEquals(1,targetBundles.referenceWarnings(original).size);assertTrue(sourceBundles.referenceWarnings(original).isEmpty())
            exported.inputStream().use {targetBundles.preview(it).use {candidate ->
                assertEquals(original,candidate.pack);assertEquals(listOf(asset),candidate.attachments);assertArrayEquals(bytes,candidate.attachment(asset.id).readBytes())
                targetBundles.publishImages(candidate);assertTrue(targetBundles.referenceWarnings(original).isEmpty())
                val aliased=original.copy(workspace=original.workspace.copy(attachments=listOf(asset.copy(name="Copied file.wav"))));assertTrue(targetBundles.referenceWarnings(aliased).isEmpty())
                val restored=StudyRepository(targetDb);restored.import(aliased);assertEquals(aliased,restored.snapshot())
                val item=AudioMediaResolver(restored,targetStorage).resolve(listOf(MediaItem.Builder().setMediaId(track.id).build())).single()
                assertEquals("file",item.localConfiguration!!.uri.scheme);assertArrayEquals(bytes,File(item.localConfiguration!!.uri.path!!).readBytes())
            }}
        } finally {sourceDb.close();targetDb.close();exported?.delete();require(root.canonicalFile.parentFile==real.cacheDir.canonicalFile);root.deleteRecursively()}
    }
}
