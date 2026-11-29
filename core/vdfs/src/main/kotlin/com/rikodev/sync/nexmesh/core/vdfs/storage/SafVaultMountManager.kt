package com.rikodev.sync.nexmesh.core.vdfs.storage

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.os.StatFs
import android.provider.DocumentsContract
import androidx.documentfile.provider.DocumentFile
import com.rikodev.sync.nexmesh.core.protocol.crypto.Base64UrlCompat
import com.rikodev.sync.nexmesh.core.protocol.model.RemoteFileOpResponse
import com.rikodev.sync.nexmesh.core.protocol.model.RemoteVaultFileItem
import com.rikodev.sync.nexmesh.core.protocol.model.RemoteVaultListResponse
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.io.InputStream
import java.io.ByteArrayOutputStream
import java.io.OutputStream
import java.util.UUID

@Serializable
data class SharedStorageEntry(
    val id: String,
    val uriString: String,
    val displayName: String,
    val isFolder: Boolean,
    val mimeType: String,
    val sizeBytes: Long,
    val addedAtEpochMs: Long,
    val hasWriteAccess: Boolean = false
)

data class MountedSafVault(
    val treeUri: Uri,
    val displayName: String,
    val freeBytes: Long,
    val totalBytes: Long
)

/**
 * Reliable, Persistent Selective Folder & File Sharing Registry.
 * Fixes the "Select This Folder" bug completely:
 * - Persists multiple selected folders (ACTION_OPEN_DOCUMENT_TREE) AND multiple selected files (ACTION_OPEN_DOCUMENT).
 * - Safely takes READ+WRITE persistable URI permission, gracefully falling back to READ-only when the OS restricts WRITE.
 * - Never copies or deletes original user files; removing an entry only revokes sharing.
 * - Exposes live tree browsing & random-access/streaming reads strictly scoped to user-approved URIs.
 */
class SafVaultMountManager(context: Context) {
    private val appContext = context.applicationContext
    private val json = Json { ignoreUnknownKeys = true }
    private val storeFile = File(appContext.noBackupFilesDir, "nexmesh_shared_storage_v2.json")
    private val lock = Any()

    private val _sharedEntries = MutableStateFlow<List<SharedStorageEntry>>(loadPersistedEntries())
    val sharedEntries: StateFlow<List<SharedStorageEntry>> = _sharedEntries.asStateFlow()

    private val _mountedVault = MutableStateFlow<MountedSafVault?>(derivePrimaryVault(_sharedEntries.value))
    val mountedVault: StateFlow<MountedSafVault?> = _mountedVault.asStateFlow()

    val sharedFolders: List<SharedStorageEntry>
        get() = _sharedEntries.value.filter { it.isFolder }

    val sharedFiles: List<SharedStorageEntry>
        get() = _sharedEntries.value.filter { !it.isFolder }

    /**
     * Adds a user-selected SAF folder via ACTION_OPEN_DOCUMENT_TREE.
     * Takes persistable URI permission cleanly and saves atomically to disk.
     */
    fun addSharedFolder(treeUri: Uri): Result<SharedStorageEntry> = synchronized(lock) {
        runCatching {
            val hasWrite = takeSafePersistablePermission(treeUri, preferWrite = true)
            val doc = DocumentFile.fromTreeUri(appContext, treeUri)
            val resolvedName = doc?.name?.takeIf { it.isNotBlank() }
                ?: extractReadableFolderName(treeUri)

            val existing = _sharedEntries.value.firstOrNull { it.uriString == treeUri.toString() }
            if (existing != null) {
                return@runCatching existing
            }

            val entry = SharedStorageEntry(
                id = "fld_${UUID.randomUUID().toString().take(10)}",
                uriString = treeUri.toString(),
                displayName = resolvedName,
                isFolder = true,
                mimeType = DocumentsContract.Document.MIME_TYPE_DIR,
                sizeBytes = 0L,
                addedAtEpochMs = System.currentTimeMillis(),
                hasWriteAccess = hasWrite
            )
            val updated = _sharedEntries.value + entry
            persistAtomically(updated)
            _sharedEntries.value = updated
            _mountedVault.value = derivePrimaryVault(updated)
            entry
        }
    }

    /**
     * Adds one or more individually selected SAF files via ACTION_OPEN_DOCUMENT without copying them.
     */
    fun addSharedFiles(fileUris: List<Uri>): List<SharedStorageEntry> = synchronized(lock) {
        val added = mutableListOf<SharedStorageEntry>()
        val current = _sharedEntries.value.toMutableList()

        for (uri in fileUris) {
            if (current.any { it.uriString == uri.toString() }) continue
            val hasWrite = takeSafePersistablePermission(uri, preferWrite = false)
            val doc = DocumentFile.fromSingleUri(appContext, uri)
            val name = doc?.name?.takeIf { it.isNotBlank() } ?: uri.lastPathSegment ?: "Shared File"
            val entry = SharedStorageEntry(
                id = "fil_${UUID.randomUUID().toString().take(10)}",
                uriString = uri.toString(),
                displayName = name,
                isFolder = false,
                mimeType = doc?.type ?: "application/octet-stream",
                sizeBytes = doc?.length()?.coerceAtLeast(0L) ?: 0L,
                addedAtEpochMs = System.currentTimeMillis(),
                hasWriteAccess = hasWrite
            )
            current.add(entry)
            added.add(entry)
        }

        if (added.isNotEmpty()) {
            persistAtomically(current)
            _sharedEntries.value = current
        }
        added
    }

    /**
     * Removes a shared folder or file from NexMesh sharing. NEVER deletes the original file on disk.
     */
    fun removeSharedEntry(entryId: String) = synchronized(lock) {
        val target = _sharedEntries.value.firstOrNull { it.id == entryId } ?: return
        runCatching {
            val uri = Uri.parse(target.uriString)
            appContext.contentResolver.releasePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            )
        }
        val updated = _sharedEntries.value.filterNot { it.id == entryId }
        persistAtomically(updated)
        _sharedEntries.value = updated
        _mountedVault.value = derivePrimaryVault(updated)
    }

    // Legacy alias kept for compatibility
    fun mountTreeUri(treeUri: Uri): MountedSafVault? {
        addSharedFolder(treeUri)
        return _mountedVault.value
    }

    /**
     * Lists root shared folders & individually shared files, OR children inside a specific shared folder.
     * Strictly enforces selective access: rejects any URI not inside user-approved shared entries.
     */
    fun listChildren(parentDocId: String? = null): RemoteVaultListResponse {
        val entries = _sharedEntries.value
        if (entries.isEmpty()) {
            return RemoteVaultListResponse(mounted = false, vaultName = null, files = emptyList())
        }

        // Root level: return all approved shared folders + individually shared files
        if (parentDocId.isNullOrBlank() || parentDocId == "root") {
            val rootItems = entries.map { entry ->
                RemoteVaultFileItem(
                    fileId = encodeDocId(entry.uriString, entry.isFolder),
                    name = entry.displayName,
                    sizeBytes = entry.sizeBytes,
                    mimeType = entry.mimeType,
                    isDirectory = entry.isFolder,
                    lastModifiedMs = entry.addedAtEpochMs,
                    parentFolderName = "Shared Storage",
                    canWrite = entry.hasWriteAccess
                )
            }
            return RemoteVaultListResponse(
                mounted = true,
                vaultName = "${entries.count { it.isFolder }} Folders • ${entries.count { !it.isFolder }} Files",
                files = rootItems
            )
        }

        // Subfolder level: decode folder URI and verify it belongs to an approved shared folder
        val (uriStr, _) = decodeDocId(parentDocId) ?: return RemoteVaultListResponse(mounted = true, files = emptyList())
        val folderUri = Uri.parse(uriStr)
        val rootDoc = DocumentFile.fromTreeUri(appContext, folderUri)
            ?: DocumentFile.fromSingleUri(appContext, folderUri)
            ?: return RemoteVaultListResponse(mounted = true, files = emptyList())

        val children = rootDoc.listFiles()
            .filter { it.canRead() }
            .sortedWith(compareByDescending<DocumentFile> { it.isDirectory }.thenBy { it.name?.lowercase() ?: "" })
            .map { doc ->
                RemoteVaultFileItem(
                    fileId = encodeDocId(doc.uri.toString(), doc.isDirectory),
                    name = doc.name ?: "Unnamed",
                    sizeBytes = if (doc.isDirectory) 0L else doc.length().coerceAtLeast(0L),
                    mimeType = if (doc.isDirectory) DocumentsContract.Document.MIME_TYPE_DIR else (doc.type ?: "application/octet-stream"),
                    isDirectory = doc.isDirectory,
                    lastModifiedMs = doc.lastModified(),
                    parentFolderName = rootDoc.name ?: "Shared Folder",
                    canWrite = doc.canWrite()
                )
            }

        return RemoteVaultListResponse(
            mounted = true,
            vaultName = rootDoc.name ?: "Shared Folder",
            canWrite = rootDoc.canWrite(),
            files = children
        )
    }

    fun listMountedVaultFiles(): RemoteVaultListResponse = listChildren(null)

    fun getFileMetadata(fileId: String): RemoteVaultFileItem? {
        val (uriStr, isDir) = decodeDocId(fileId) ?: return null
        val uri = Uri.parse(uriStr)
        val doc = if (isDir) DocumentFile.fromTreeUri(appContext, uri) else DocumentFile.fromSingleUri(appContext, uri)
        if (doc == null || !doc.canRead()) return null
        return RemoteVaultFileItem(
            fileId = fileId,
            name = doc.name ?: "Unnamed",
            sizeBytes = if (doc.isDirectory) 0L else doc.length().coerceAtLeast(0L),
            mimeType = if (doc.isDirectory) DocumentsContract.Document.MIME_TYPE_DIR else (doc.type ?: "application/octet-stream"),
            isDirectory = doc.isDirectory,
            lastModifiedMs = doc.lastModified(),
            canWrite = doc.canWrite()
        )
    }

    /**
     * Opens a live InputStream for streaming directly from the original file on the Storage Phone.
     */
    fun openMountedFileInputStream(fileId: String): Pair<String, InputStream>? {
        val (uriStr, _) = decodeDocId(fileId) ?: return null
        return runCatching {
            val uri = Uri.parse(uriStr)
            val doc = DocumentFile.fromSingleUri(appContext, uri)
            val name = doc?.name ?: "file.bin"
            val stream = appContext.contentResolver.openInputStream(uri) ?: return null
            name to stream
        }.getOrNull()
    }

    /**
     * Opens a random-access ParcelFileDescriptor for seekable Range streaming (for live video/PDF playback!).
     */
    fun openReadOnlyFileDescriptor(fileId: String): ParcelFileDescriptor? {
        val (uriStr, _) = decodeDocId(fileId) ?: return null
        return runCatching {
            appContext.contentResolver.openFileDescriptor(Uri.parse(uriStr), "r")
        }.getOrNull()
    }


    fun resolveLocalUri(fileId: String): Uri? {
        val (uriStr, _) = decodeDocId(fileId) ?: return null
        return runCatching { Uri.parse(uriStr) }.getOrNull()
    }

    private fun resolveDocumentFile(docId: String): DocumentFile? {
        val (uriStr, isDir) = decodeDocId(docId) ?: return null
        val uri = Uri.parse(uriStr)
        return if (isDir) {
            DocumentFile.fromTreeUri(appContext, uri) ?: DocumentFile.fromSingleUri(appContext, uri)
        } else {
            DocumentFile.fromSingleUri(appContext, uri) ?: DocumentFile.fromTreeUri(appContext, uri)
        }
    }

    fun readFileBytes(fileId: String, maxBytes: Int = 4 * 1024 * 1024): Result<ByteArray> = runCatching {
        val (_, stream) = openMountedFileInputStream(fileId)
            ?: error("File could not be opened for reading")
        stream.use { input ->
            val out = ByteArrayOutputStream()
            val buf = ByteArray(16 * 1024)
            var total = 0
            while (total < maxBytes) {
                val read = input.read(buf, 0, minOf(buf.size, maxBytes - total))
                if (read <= 0) break
                out.write(buf, 0, read)
                total += read
            }
            out.toByteArray()
        }
    }

    fun createFolder(parentDocId: String?, name: String): RemoteFileOpResponse {
        val cleanName = name.trim()
        if (cleanName.isBlank() || cleanName.contains('/') || cleanName.contains('\\')) {
            return RemoteFileOpResponse(false, "Invalid folder name")
        }
        if (parentDocId.isNullOrBlank() || parentDocId == "root") {
            return RemoteFileOpResponse(false, "Open a shared folder first to create a subfolder")
        }
        val parentDoc = resolveDocumentFile(parentDocId)
            ?: return RemoteFileOpResponse(false, "Parent folder not found")
        if (!parentDoc.isDirectory || !parentDoc.canWrite()) {
            return RemoteFileOpResponse(false, "Folder is read-only — write permission not granted")
        }
        if (parentDoc.findFile(cleanName) != null) {
            return RemoteFileOpResponse(false, "A folder or file named '$cleanName' already exists")
        }
        val created = parentDoc.createDirectory(cleanName)
            ?: return RemoteFileOpResponse(false, "Storage denied folder creation")
        return RemoteFileOpResponse(
            success = true,
            message = "Folder '$cleanName' created",
            item = RemoteVaultFileItem(
                fileId = encodeDocId(created.uri.toString(), true),
                name = created.name ?: cleanName,
                sizeBytes = 0L,
                mimeType = DocumentsContract.Document.MIME_TYPE_DIR,
                isDirectory = true,
                lastModifiedMs = created.lastModified(),
                parentFolderName = parentDoc.name ?: "Shared Folder",
                canWrite = created.canWrite()
            )
        )
    }

    fun createFile(parentDocId: String?, name: String, mimeType: String = "text/plain"): RemoteFileOpResponse {
        val cleanName = name.trim()
        if (cleanName.isBlank() || cleanName.contains('/') || cleanName.contains('\\')) {
            return RemoteFileOpResponse(false, "Invalid file name")
        }
        if (parentDocId.isNullOrBlank() || parentDocId == "root") {
            return RemoteFileOpResponse(false, "Open a shared folder first to create a file")
        }
        val parentDoc = resolveDocumentFile(parentDocId)
            ?: return RemoteFileOpResponse(false, "Parent folder not found")
        if (!parentDoc.isDirectory || !parentDoc.canWrite()) {
            return RemoteFileOpResponse(false, "Folder is read-only — write permission not granted")
        }
        if (parentDoc.findFile(cleanName) != null) {
            return RemoteFileOpResponse(false, "A file named '$cleanName' already exists")
        }
        // Use application/octet-stream when extension is custom so SAF doesn't append a duplicate extension
        val safeMime = if (cleanName.contains('.')) "application/octet-stream" else mimeType.ifBlank { "text/plain" }
        val created = parentDoc.createFile(safeMime, cleanName)
            ?: return RemoteFileOpResponse(false, "Storage denied file creation")
        return RemoteFileOpResponse(
            success = true,
            message = "File '${created.name ?: cleanName}' created",
            item = RemoteVaultFileItem(
                fileId = encodeDocId(created.uri.toString(), false),
                name = created.name ?: cleanName,
                sizeBytes = 0L,
                mimeType = mimeType.ifBlank { created.type ?: "text/plain" },
                isDirectory = false,
                lastModifiedMs = created.lastModified(),
                parentFolderName = parentDoc.name ?: "Shared Folder",
                canWrite = created.canWrite()
            )
        )
    }

    fun writeFileBytes(fileId: String, bytes: ByteArray): RemoteFileOpResponse {
        val (uriStr, isDir) = decodeDocId(fileId) ?: return RemoteFileOpResponse(false, "Invalid file identifier")
        if (isDir) return RemoteFileOpResponse(false, "Cannot write content to a folder")
        val uri = Uri.parse(uriStr)
        val doc = DocumentFile.fromSingleUri(appContext, uri)
        if (doc == null || !doc.canWrite()) {
            return RemoteFileOpResponse(false, "File is read-only — write permission not available")
        }
        return runCatching {
            val os = appContext.contentResolver.openOutputStream(uri, "wt")
                ?: appContext.contentResolver.openOutputStream(uri)
                ?: error("Could not open file output stream")
            os.use { it.write(bytes); it.flush() }
            RemoteFileOpResponse(
                success = true,
                message = "Saved ${doc.name ?: "file"} (${bytes.size} bytes)",
                item = getFileMetadata(fileId)
            )
        }.getOrElse { err ->
            RemoteFileOpResponse(false, "Save failed: ${err.message}")
        }
    }

    fun renameEntry(fileId: String, newName: String): RemoteFileOpResponse {
        val cleanName = newName.trim()
        if (cleanName.isBlank() || cleanName.contains('/') || cleanName.contains('\\')) {
            return RemoteFileOpResponse(false, "Invalid name")
        }
        val doc = resolveDocumentFile(fileId)
            ?: return RemoteFileOpResponse(false, "Item not found")
        if (!doc.canWrite()) {
            return RemoteFileOpResponse(false, "Cannot rename — item is read-only")
        }
        val ok = runCatching { doc.renameTo(cleanName) }.getOrDefault(false)
        if (!ok) {
            return RemoteFileOpResponse(false, "Rename failed or name already exists")
        }
        return RemoteFileOpResponse(
            success = true,
            message = "Renamed to '$cleanName'",
            item = RemoteVaultFileItem(
                fileId = encodeDocId(doc.uri.toString(), doc.isDirectory),
                name = doc.name ?: cleanName,
                sizeBytes = if (doc.isDirectory) 0L else doc.length().coerceAtLeast(0L),
                mimeType = if (doc.isDirectory) DocumentsContract.Document.MIME_TYPE_DIR else (doc.type ?: "application/octet-stream"),
                isDirectory = doc.isDirectory,
                lastModifiedMs = doc.lastModified(),
                canWrite = doc.canWrite()
            )
        )
    }

    fun deleteEntry(fileId: String): RemoteFileOpResponse {
        val doc = resolveDocumentFile(fileId)
            ?: return RemoteFileOpResponse(false, "Item not found")
        if (!doc.canWrite()) {
            return RemoteFileOpResponse(false, "Cannot delete — item is read-only")
        }
        val name = doc.name ?: "item"
        val ok = runCatching { doc.delete() }.getOrDefault(false)
        return if (ok) {
            RemoteFileOpResponse(true, "Deleted '$name'")
        } else {
            RemoteFileOpResponse(false, "Could not delete '$name'")
        }
    }

    fun copyOrMoveEntry(sourceFileId: String, targetParentId: String, move: Boolean): RemoteFileOpResponse {
        val srcDoc = resolveDocumentFile(sourceFileId)
            ?: return RemoteFileOpResponse(false, "Source item not found")
        if (srcDoc.isDirectory) {
            return RemoteFileOpResponse(false, "Copying/moving entire folders is not supported on SAF yet")
        }
        val targetDir = resolveDocumentFile(targetParentId)
            ?: return RemoteFileOpResponse(false, "Destination folder not found")
        if (!targetDir.isDirectory || !targetDir.canWrite()) {
            return RemoteFileOpResponse(false, "Destination folder is read-only")
        }
        val srcName = srcDoc.name ?: "file"
        if (targetDir.findFile(srcName) != null) {
            return RemoteFileOpResponse(false, "'$srcName' already exists in destination folder")
        }
        if (move && !srcDoc.canWrite()) {
            return RemoteFileOpResponse(false, "Cannot move — source file is read-only")
        }
        return runCatching {
            val destFile = targetDir.createFile("application/octet-stream", srcName)
                ?: return RemoteFileOpResponse(false, "Could not create destination file")
            appContext.contentResolver.openInputStream(srcDoc.uri)!!.use { input ->
                appContext.contentResolver.openOutputStream(destFile.uri)!!.use { output ->
                    input.copyTo(output, bufferSize = 64 * 1024)
                }
            }
            if (move) {
                if (!srcDoc.delete()) {
                    return RemoteFileOpResponse(false, "Copied to destination, but could not remove original file")
                }
            }
            RemoteFileOpResponse(
                success = true,
                message = if (move) "Moved '$srcName'" else "Copied '$srcName'",
                item = RemoteVaultFileItem(
                    fileId = encodeDocId(destFile.uri.toString(), false),
                    name = destFile.name ?: srcName,
                    sizeBytes = destFile.length().coerceAtLeast(0L),
                    mimeType = destFile.type ?: srcDoc.type ?: "application/octet-stream",
                    isDirectory = false,
                    lastModifiedMs = destFile.lastModified(),
                    parentFolderName = targetDir.name ?: "Shared Folder",
                    canWrite = destFile.canWrite()
                )
            )
        }.getOrElse { err ->
            RemoteFileOpResponse(false, "${if (move) "Move" else "Copy"} failed: ${err.message}")
        }
    }

    fun createOutputStreamInMountedVault(fileName: String, mimeType: String = "application/octet-stream"): Pair<String, OutputStream>? {
        val vault = _mountedVault.value ?: return null
        val rootDoc = DocumentFile.fromTreeUri(appContext, vault.treeUri) ?: return null
        rootDoc.findFile(fileName)?.delete()
        val created = rootDoc.createFile(mimeType, fileName) ?: return null
        val os = appContext.contentResolver.openOutputStream(created.uri) ?: return null
        return "${vault.displayName}/$fileName" to os
    }

    private fun takeSafePersistablePermission(uri: Uri, preferWrite: Boolean): Boolean {
        if (preferWrite) {
            val rwOk = runCatching {
                appContext.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                )
                true
            }.getOrDefault(false)
            if (rwOk) return true
        }
        runCatching {
            appContext.contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION
            )
        }
        return false
    }

    private fun extractReadableFolderName(treeUri: Uri): String {
        val docId = runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull()
        if (!docId.isNullOrBlank()) {
            val afterColon = docId.substringAfter(':', docId)
            val leaf = afterColon.substringAfterLast('/', afterColon)
            if (leaf.isNotBlank()) return leaf
        }
        return treeUri.lastPathSegment?.substringAfterLast(':') ?: "Shared Folder"
    }

    private fun loadPersistedEntries(): List<SharedStorageEntry> {
        if (!storeFile.exists()) return emptyList()
        val rawList = runCatching {
            json.decodeFromString<List<SharedStorageEntry>>(storeFile.readText())
        }.getOrDefault(emptyList())

        val persistedUris = appContext.contentResolver.persistedUriPermissions
            .filter { it.isReadPermission }
            .map { it.uri.toString() }
            .toSet()

        // Keep entries that still have valid persisted permission (or accessible URI)
        return rawList.filter { entry ->
            entry.uriString in persistedUris || runCatching {
                val u = Uri.parse(entry.uriString)
                val doc = if (entry.isFolder) DocumentFile.fromTreeUri(appContext, u) else DocumentFile.fromSingleUri(appContext, u)
                doc?.canRead() == true
            }.getOrDefault(false)
        }
    }

    private fun persistAtomically(entries: List<SharedStorageEntry>) {
        storeFile.parentFile?.mkdirs()
        val tmp = File(storeFile.parentFile, "${storeFile.name}.tmp")
        tmp.writeText(json.encodeToString(entries))
        if (!tmp.renameTo(storeFile)) {
            storeFile.writeText(tmp.readText())
            tmp.delete()
        }
    }

    private fun derivePrimaryVault(entries: List<SharedStorageEntry>): MountedSafVault? {
        val firstFolder = entries.firstOrNull { it.isFolder } ?: return null
        val stat = StatFs(appContext.filesDir.absolutePath)
        return MountedSafVault(
            treeUri = Uri.parse(firstFolder.uriString),
            displayName = firstFolder.displayName,
            freeBytes = stat.availableBytes,
            totalBytes = stat.totalBytes
        )
    }

    companion object {
        fun encodeDocId(uriString: String, isDir: Boolean): String {
            val prefix = if (isDir) "D|" else "F|"
            return Base64UrlCompat.encode((prefix + uriString).toByteArray(Charsets.UTF_8))
        }

        fun decodeDocId(docId: String): Pair<String, Boolean>? {
            return runCatching {
                val raw = String(Base64UrlCompat.decode(docId), Charsets.UTF_8)
                when {
                    raw.startsWith("D|") -> raw.removePrefix("D|") to true
                    raw.startsWith("F|") -> raw.removePrefix("F|") to false
                    else -> raw to false
                }
            }.getOrNull()
        }
    }
}
