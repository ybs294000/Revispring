package com.studyapp.android

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.studyapp.android.data.StorageUsageRepository
import com.studyapp.engine.newId
import org.junit.Test
import org.junit.Assert.*
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class) class StorageUsageTest {
    @Test fun sizesCountActualBytesWithoutFollowingAliasesOrDeletingContent(){
        val context=ApplicationProvider.getApplicationContext<Context>();val root=File(context.cacheDir,"usage-${newId()}").apply {check(mkdir())}
        val outside=File(context.cacheDir,"usage-outside-${newId()}").apply {writeBytes(ByteArray(999))}
        try{
            File(root,"one").writeBytes(ByteArray(17));File(root,"folder").mkdir();File(root,"folder/two").writeBytes(ByteArray(23))
            val sizes=StorageUsageRepository(context).scan("Fixture",listOf(root));assertTrue(sizes.complete);assertEquals(40L,sizes.bytes);assertEquals(2,sizes.files)
            java.nio.file.Files.createSymbolicLink(File(root,"escape").toPath(),outside.toPath())
            val safe=StorageUsageRepository(context).scan("Fixture",listOf(root));assertFalse(safe.complete);assertEquals(40L,safe.bytes);assertEquals(999L,outside.length());assertEquals(17L,File(root,"one").length())
            assertFalse(StorageUsageRepository(context).scan("Bounded",listOf(root),limit=1).complete)
        }finally{check(root.canonicalFile.parentFile==context.cacheDir.canonicalFile);root.deleteRecursively();check(outside.canonicalFile.parentFile==context.cacheDir.canonicalFile);outside.delete()}
    }
}
