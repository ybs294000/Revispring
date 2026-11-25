package com.studyapp.android

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import androidx.core.content.FileProvider
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.rules.ActivityScenarioRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.studyapp.android.data.ImageStorage
import com.studyapp.android.features.app.AppViewModel
import com.studyapp.engine.*
import dagger.hilt.android.EntryPointAccessors
import java.io.ByteArrayOutputStream
import java.io.File
import kotlinx.coroutines.*
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class) class BundlePortabilityTest {
    @get:Rule val activity = ActivityScenarioRule(MainActivity::class.java)
    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private val deps get() = EntryPointAccessors.fromApplication(context, TestDependencies::class.java)
    private val images get() = ImageStorage(context)
    private lateinit var vm: AppViewModel
    private val subject = Subject("bundle-subject", "Biology")
    private val cleanup = mutableListOf<File>()
    @Before fun setup() {
        runBlocking(Dispatchers.IO) { deps.database().clearAllTables(); deps.repository().save(subject) }
        activity.scenario.onActivity { vm = ViewModelProvider(it)[AppViewModel::class.java] }
        runBlocking { withTimeout(15000) { while (!vm.state.value.loaded) delay(25) } }
    }
    @After fun teardown() { activity.scenario.onActivity { vm.cancelImport() }; cleanup.forEach { it.deleteRecursively() } }
    private fun uri(name: String): Uri {
        val file = File(context.cacheDir, "test-exports/$name").apply { parentFile!!.mkdirs(); writeBytes(byteArrayOf()) }
        cleanup += file
        return FileProvider.getUriForFile(context, "${context.packageName}.testfiles", file)
    }
    private fun image(): Pair<MediaAsset, ByteArray> {
        val bitmap = Bitmap.createBitmap(47, 29, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(android.graphics.Color.MAGENTA)
        val bytes = ByteArrayOutputStream().use { output -> bitmap.compress(Bitmap.CompressFormat.PNG, 100, output); bitmap.recycle(); output.toByteArray() }
        val asset = images.import(bytes.inputStream(), "lecture diagram.png")
        cleanup += images.readVerified(asset.id)!!.file.parentFile!!
        return asset to bytes
    }
    private fun action(expected: String, block: () -> Unit) {
        activity.scenario.onActivity { vm.message.value = null; block() }
        runBlocking { withTimeout(20000) { while (vm.message.value == null || vm.busy.value) delay(25) } }
        assertEquals(expected, vm.message.value)
    }
    private suspend fun preview(uri: Uri) {
        activity.scenario.onActivity { vm.message.value = null; vm.previewBundle(uri) }
        withTimeout(20000) { while (vm.busy.value) delay(25) }
        assertNull(vm.message.value); assertNotNull(vm.pendingImport.value)
    }
    @Test fun selectedNoteBundleRoundTripsOnlyRequiredParentsMediaAndOptInHistory() = runBlocking {
        val (asset, bytes) = image()
        deps.repository().save(Chapter("selected-unit", subject.id, "Cells"))
        val note = Note("selected-note", subject.id, "selected-unit", "Selected", "![Cell](media:${asset.id})", updatedAt = 1000)
        deps.content().save(note, 1000)
        deps.content().save(Note("private-note", subject.id, title = "Private", markdown = "Do not share"), 1000)
        deps.content().rate(note.id, Rating.GOOD, "Private response", false, null, "selected-event", Preferences(), 2000)
        val target = uri("selected-bundle.zip")
        action("Bundle exported") { vm.exportSelection(target, BundleSelection(collectionIds = setOf(note.id)), false) }
        val bundle = com.studyapp.android.data.BundleFiles(context, images)
        context.contentResolver.openInputStream(target)!!.use { input -> bundle.preview(input).use { candidate ->
            assertEquals(listOf(note), candidate.pack.notes)
            assertEquals(listOf("selected-unit"), candidate.pack.chapters.map { it.id })
            assertNull(candidate.pack.preferences); assertTrue(candidate.pack.learningEvents.isEmpty())
            assertTrue(candidate.pack.learningStates.isEmpty()); assertArrayEquals(bytes, candidate.image(asset.id).readBytes())
        } }
        action("Bundle exported") { vm.exportSelection(target, BundleSelection(collectionIds = setOf(note.id)), true) }
        deps.database().clearAllTables(); images.readVerified(asset.id)!!.file.parentFile!!.deleteRecursively()
        preview(target)
        assertEquals(1, vm.pendingImport.value!!.learningEvents.size)
        action("Import complete") { vm.confirmImport(false) }
        val restored = deps.repository().snapshot()
        assertEquals(listOf(note), restored.notes); assertEquals(1, restored.learningEvents.size)
        assertArrayEquals(bytes, images.readVerified(asset.id)!!.file.readBytes())
    }
    @Test fun staleSelectedScopeDoesNotOverwriteTheDestination() = runBlocking {
        val target = uri("stale-selected.zip")
        context.contentResolver.openOutputStream(target, "wt")!!.use { it.write("Keep this file".toByteArray()) }
        action("Selected content is unavailable; choose it again") { vm.exportSelection(target, BundleSelection(collectionIds = setOf("deleted-note")), false) }
        assertEquals("Keep this file", context.contentResolver.openInputStream(target)!!.bufferedReader().use { it.readText() })
    }
    @Test fun exportPreviewRecreationAndRestoreKeepNoteUnitReviewAndImageBytes() = runBlocking {
        val (asset, bytes) = image()
        deps.repository().save(Chapter("unit", subject.id, "Cells"))
        val note = Note("bundle-note", subject.id, "unit", "Lecture", "# Cells\n![Cell](media:${asset.id})\n\\(x^2\\)")
        deps.content().save(note, 1000)
        deps.content().rate(note.id, Rating.GOOD, "Read", false, null, "bundle-review", Preferences(), 2000)
        val before = deps.repository().snapshot()
        val target = uri("full-bundle.zip")
        action("Bundle exported") { vm.exportBundle(target) }
        deps.database().clearAllTables()
        images.readVerified(asset.id)!!.file.parentFile!!.deleteRecursively()
        preview(target)
        assertTrue(deps.repository().snapshot().notes.isEmpty())
        assertNull(images.readVerified(asset.id)) // previews do not publish media or DB records
        assertEquals(1, vm.pendingMediaCount.value)
        activity.scenario.recreate()
        assertEquals(note.id, vm.pendingImport.value!!.notes.single().id)
        action("Import complete") { vm.confirmImport(false) }
        assertEquals(before, deps.repository().snapshot())
        assertArrayEquals(bytes, images.readVerified(asset.id)!!.open().use { it.readBytes() })
    }
    @Test fun cancelAndConflictingPreviewLeaveExistingDataUnchanged() = runBlocking {
        val target = uri("plain-bundle.zip")
        action("Bundle exported") { vm.exportBundle(target) }
        preview(target)
        val before = deps.repository().snapshot()
        activity.scenario.onActivity { vm.cancelImport() }
        assertNull(vm.pendingImport.value); assertEquals(0, vm.pendingMediaCount.value)
        action("Choose a file first") { vm.confirmImport(false) }
        assertEquals(before, deps.repository().snapshot())
        preview(target)
        deps.repository().save(subject.copy(name = "Edited locally"))
        val edited = deps.repository().snapshot()
        action("Identifier conflict: ${subject.id}. Existing data was not changed.") { vm.confirmImport(false) }
        assertEquals(edited, deps.repository().snapshot()) // stale preview cannot overwrite an edit
        activity.scenario.onActivity { vm.message.value = null; vm.previewBundle(target) }
        withTimeout(20000) { while (vm.busy.value || vm.message.value == null) delay(25) }
        assertTrue(vm.message.value!!.startsWith("Identifier conflict:"))
        assertNull(vm.pendingImport.value)
        assertEquals(edited, deps.repository().snapshot())
    }
    @Test fun incorrectImageMetadataIsRejectedBeforePreviewOrPublication() = runBlocking {
        val (asset, bytes) = image()
        images.readVerified(asset.id)!!.file.parentFile!!.deleteRecursively()
        val pack = StudyPack(subjects = listOf(subject), notes = listOf(Note("note", subject.id, title = "Diagram", markdown = "![Cell](media:${asset.id})")))
        val target = uri("bad-image-metadata.zip")
        context.contentResolver.openOutputStream(target)!!.use { output ->
            StudyBundle.write(pack, listOf(asset.copy(width = asset.width + 1)), { bytes.inputStream() }, output)
        }
        val before = deps.repository().snapshot()
        action("Image metadata does not match its bytes") { vm.previewBundle(target) }
        assertNull(vm.pendingImport.value)
        assertNull(images.readVerified(asset.id))
        assertEquals(before, deps.repository().snapshot())
    }
    @Test fun obsidianMarkdownZipImportsUnitsLocalLinksAndActualImageBytes() = runBlocking {
        val (asset, bytes) = image()
        images.readVerified(asset.id)!!.file.parentFile!!.deleteRecursively()
        val target = uri("obsidian-notes.zip")
        context.contentResolver.openOutputStream(target)!!.use { output -> java.util.zip.ZipOutputStream(output).use { zip ->
            val files = mapOf(
                "Vault/Start.md" to "# Start\n![Diagram](assets/diagram%20100%25.png)\n[[Week/Cells|Read cells]]".toByteArray(),
                "Vault/Week/Cells.md" to "# Cells\n\\(x^2\\)".toByteArray(),
                "Vault/assets/diagram 100%.png" to bytes,
            )
            files.forEach { (name, data) -> zip.putNextEntry(java.util.zip.ZipEntry(name)); zip.write(data); zip.closeEntry() }
        } }
        activity.scenario.onActivity { vm.message.value = null; vm.previewMarkdownBundle(target, subject.id, null) }
        withTimeout(20000) { while (vm.busy.value) delay(25) }
        assertNull(vm.message.value)
        val preview = vm.pendingImport.value!!
        assertEquals(2, preview.notes.size)
        assertEquals("Week", preview.chapters.single().name)
        assertEquals(2, vm.importLocations.value.size)
        assertTrue(vm.importWarnings.value.isEmpty())
        assertTrue(deps.repository().snapshot().notes.isEmpty())
        assertNull(images.readVerified(asset.id))
        action("Import complete") { vm.confirmImport(false) }
        val saved = deps.repository().snapshot()
        val start = saved.notes.single { it.title == "Start" }
        val cells = saved.notes.single { it.title == "Cells" }
        assertTrue(start.markdown.contains("(note:${cells.id})"))
        assertTrue(start.markdown.contains("(media:${asset.id})"))
        assertArrayEquals(bytes, images.readVerified(asset.id)!!.open().use { it.readBytes() })
        assertEquals(saved.chapters.single().id, cells.chapterId)
    }
    @Test fun unsupportedAndMissingMarkdownAttachmentsAreListedBeforeCancel() = runBlocking {
        val target = uri("notion-notes.zip")
        context.contentResolver.openOutputStream(target)!!.use { output -> java.util.zip.ZipOutputStream(output).use { zip ->
            mapOf("Page 0123456789abcdef0123456789abcdef.md" to "# Page\n![Diagram](missing.png)", "database.csv" to "Name\nPage").forEach { (name, data) ->
                zip.putNextEntry(java.util.zip.ZipEntry(name)); zip.write(data.toByteArray()); zip.closeEntry()
            }
        } }
        activity.scenario.onActivity { vm.message.value = null; vm.previewMarkdownBundle(target, subject.id, null) }
        withTimeout(20000) { while (vm.busy.value) delay(25) }
        assertNull(vm.message.value)
        assertEquals("Page", vm.pendingImport.value!!.notes.single().title)
        assertTrue(vm.importWarnings.value.any { it.contains("database.csv") })
        assertTrue(vm.importWarnings.value.any { it.contains("missing.png") })
        activity.scenario.onActivity { vm.cancelImport() }
        assertNull(vm.pendingImport.value)
        assertTrue(deps.repository().snapshot().notes.isEmpty())
    }
    @Test fun backupRestoresDamagedImageBytesWithoutReplacingStudyRecords() = runBlocking {
        val (asset, bytes) = image()
        deps.content().save(Note("repair-note", subject.id, title = "Diagram", markdown = "![Cell](media:${asset.id})"), 1000)
        val before = deps.repository().snapshot()
        val target = uri("image-repair.zip")
        action("Bundle exported") { vm.exportBundle(target) }
        val content = images.readVerified(asset.id)!!.file
        content.writeBytes(byteArrayOf(0, 1, 2))
        assertNull(images.readVerified(asset.id))
        preview(target)
        assertNull(images.readVerified(asset.id))
        action("Import complete") { vm.confirmImport(false) }
        assertEquals(before, deps.repository().snapshot())
        assertArrayEquals(bytes, images.readVerified(asset.id)!!.open().use { it.readBytes() })
    }
    @Test fun markdownSvgBundleImportsExportsAndRestoresTheExactVectorBytes() = runBlocking {
        val bytes = "<svg xmlns=\"http://www.w3.org/2000/svg\" width=\"100\" height=\"60\"><circle cx=\"50\" cy=\"30\" r=\"20\" fill=\"blue\"/></svg>".toByteArray()
        val target = uri("vector-notes.zip")
        context.contentResolver.openOutputStream(target)!!.use { output -> java.util.zip.ZipOutputStream(output).use { zip ->
            for ((name, data) in mapOf("Page.md" to "# Vector\n![Vector](diagram.svg)".toByteArray(), "diagram.svg" to bytes)) {
                zip.putNextEntry(java.util.zip.ZipEntry(name)); zip.write(data); zip.closeEntry()
            }
        } }
        activity.scenario.onActivity { vm.message.value = null; vm.previewMarkdownBundle(target, subject.id, null) }
        withTimeout(20000) { while (vm.busy.value) delay(25) }
        assertNull(vm.message.value); assertTrue(vm.importWarnings.value.isEmpty())
        assertEquals(1, vm.pendingMediaCount.value)
        action("Import complete") { vm.confirmImport(false) }
        val pack = deps.repository().snapshot(); val id = StudyBundle.mediaIds(pack).single()
        cleanup += images.readVerified(id)!!.file.parentFile!!
        assertArrayEquals(bytes, images.readVerified(id)!!.file.readBytes())
        val exported = uri("vector-native.zip")
        action("Bundle exported") { vm.exportBundle(exported) }
        deps.database().clearAllTables(); images.readVerified(id)!!.file.parentFile!!.deleteRecursively()
        preview(exported)
        assertNull(images.readVerified(id))
        action("Import complete") { vm.confirmImport(false) }
        assertEquals(pack, deps.repository().snapshot())
        assertArrayEquals(bytes, images.readVerified(id)!!.file.readBytes())
    }
    @Test fun realAnkiPackageImportsRecreatesReimportsWithoutResetAndBacksUpOriginalsImagesAndHistory() = runBlocking {
        val target = uri("real-anki.apkg")
        context.contentResolver.openOutputStream(target)!!.use { output ->
            androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().context.assets.open("anki/modern-scheduled.apkg").use { it.copyTo(output) }
        }
        suspend fun previewAnki() {
            activity.scenario.onActivity { vm.message.value = null; vm.previewAnki(target, subject.id, null, true) }
            withTimeout(30000) { while (vm.busy.value) delay(25) }
            assertNull(vm.message.value); assertNotNull(vm.pendingImport.value)
        }
        previewAnki()
        assertEquals(13, vm.pendingImport.value!!.decks.sumOf { it.cards.size })
        assertEquals(2, vm.pendingMediaCount.value)
        assertTrue(vm.importWarnings.value.any { it.contains("pronunciation.wav") })
        assertTrue(deps.repository().snapshot().decks.isEmpty())
        activity.scenario.recreate()
        assertEquals(1, vm.pendingImport.value!!.ankiArchives.size)
        action("Import complete") { vm.confirmImport(false) }
        val imported = deps.repository().snapshot()
        val media = StudyBundle.mediaIds(imported).associateWith { id -> images.readVerified(id)!!.file.readBytes() }
        media.keys.forEach { cleanup += images.readVerified(it)!!.file.parentFile!! }
        assertEquals(8, imported.ankiArchives.single().notes.size)
        val fresh = imported.learningStates.first { it.repetitions == 0 }
        deps.content().rate(fresh.itemId, Rating.GOOD, "Native review", true, fresh.dueAt, "anki-native-review", Preferences(), System.currentTimeMillis() + 1000)
        val before = deps.repository().snapshot()
        previewAnki()
        action("Import complete") { vm.confirmImport(false) }
        assertEquals(before, deps.repository().snapshot())
        val backup = uri("anki-with-history.zip")
        action("Bundle exported") { vm.exportBundle(backup) }
        deps.database().clearAllTables(); media.keys.forEach { images.readVerified(it)!!.file.parentFile!!.deleteRecursively() }
        preview(backup)
        assertEquals(1, vm.pendingImport.value!!.ankiArchives.size)
        action("Import complete") { vm.confirmImport(false) }
        assertEquals(before, deps.repository().snapshot())
        media.forEach { (id, bytes) -> assertArrayEquals(bytes, images.readVerified(id)!!.file.readBytes()) }
    }
}
