package com.studyapp.android.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import java.io.InputStream
import java.io.OutputStream

interface BackupDocuments {
    fun retain(folder: Uri)
    fun granted(folder: String): Boolean
    fun create(folder: String, name: String): Uri
    fun read(uri: Uri): InputStream
    fun write(uri: Uri): OutputStream
    fun delete(uri: Uri): Boolean
}
/** SAF is the sole production file boundary. Ownership is tracked by exact created URIs. */
class SafBackupDocuments(private val context: Context) : BackupDocuments {
    override fun retain(folder: Uri) {
        require(folder.scheme == "content" && DocumentsContract.isTreeUri(folder) && folder.toString().length <= 8192)
        context.contentResolver.takePersistableUriPermission(folder, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
    }
    override fun granted(folder: String) = context.contentResolver.persistedUriPermissions.any { it.uri.toString() == folder && it.isReadPermission && it.isWritePermission }
    override fun create(folder: String, name: String): Uri {
        val tree = Uri.parse(folder)
        val parent = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
        val created = requireNotNull(DocumentsContract.createDocument(context.contentResolver, parent, "application/zip", name)) { "Could not create backup file" }
        require(created.scheme == "content" && created.authority == tree.authority && DocumentsContract.isTreeUri(created) && DocumentsContract.getTreeDocumentId(created) == DocumentsContract.getTreeDocumentId(tree) && created.toString().length <= 8192) { "The provider returned a file outside the selected tree" }
        return created
    }
    override fun read(uri: Uri) = requireNotNull(context.contentResolver.openInputStream(uri)) { "Could not read backup" }
    override fun write(uri: Uri) = requireNotNull(context.contentResolver.openOutputStream(uri, "wt")) { "Could not write backup" }
    override fun delete(uri: Uri) = DocumentsContract.deleteDocument(context.contentResolver, uri)
}
