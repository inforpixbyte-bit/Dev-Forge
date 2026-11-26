package com.example.data.remote

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import com.example.data.local.AppDatabase
import com.example.data.local.CachedFileEntity
import com.example.data.local.CachedPackageEntity
import com.example.model.PackageArtifact
import com.example.model.PackageEcosystem
import com.example.model.WorkspaceFileItem
import com.example.security.CryptoVault
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

data class SearchBatchResult(
    val packages: List<PackageArtifact>,
    val fromOfflineCache: Boolean,
    val statusMessage: String
)

class PackageSearchRepository(
    private val context: Context,
    private val db: AppDatabase = AppDatabase.getInstance(context)
) {
    private val packageDao = db.packageCacheDao()
    private val fileDao = db.fileCacheDao()

    fun observeCachedPackages(): Flow<List<PackageArtifact>> =
        packageDao.observeAll().map { entities -> entities.map { it.toDomain() } }

    fun observeWorkspaceFiles(): Flow<List<WorkspaceFileItem>> =
        fileDao.observeFiles().map { entities -> entities.map { it.toDomain() } }

    suspend fun searchPackages(
        query: String,
        ecosystemFilter: PackageEcosystem? = null
    ): SearchBatchResult = withContext(Dispatchers.IO) {
        val trimmed = query.trim().ifBlank { "compose" }
        val now = System.currentTimeMillis()
        val liveResults = mutableListOf<PackageArtifact>()

        try {
            coroutineScope {
                val mavenDeferred = if (ecosystemFilter == null || ecosystemFilter == PackageEcosystem.MAVEN) {
                    async { fetchMaven(trimmed, now) }
                } else null
                val npmDeferred = if (ecosystemFilter == null || ecosystemFilter == PackageEcosystem.NPM) {
                    async { fetchNpm(trimmed, now) }
                } else null
                val ghDeferred = if (ecosystemFilter == null || ecosystemFilter == PackageEcosystem.GITHUB) {
                    async { fetchGithub(trimmed, now) }
                } else null

                mavenDeferred?.await()?.let { liveResults.addAll(it) }
                npmDeferred?.await()?.let { liveResults.addAll(it) }
                ghDeferred?.await()?.let { liveResults.addAll(it) }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // Fall through to Room cache check
        }

        if (liveResults.isNotEmpty()) {
            val existingPinned = packageDao.searchOffline(trimmed)
                .filter { it.pinned }
                .map { it.id }
                .toSet()
            val merged = liveResults.map { pkg ->
                pkg.copy(pinned = pkg.id in existingPinned)
            }
            packageDao.upsertAll(merged.map { CachedPackageEntity.fromDomain(it) })
            SearchBatchResult(
                packages = merged,
                fromOfflineCache = false,
                statusMessage = "Synced ${merged.size} live packages & cached offline"
            )
        } else {
            val offline = packageDao.searchOffline(trimmed).map { it.toDomain() }
                .filter { ecosystemFilter == null || it.ecosystem == ecosystemFilter }
            SearchBatchResult(
                packages = offline,
                fromOfflineCache = true,
                statusMessage = if (offline.isNotEmpty()) {
                    "Offline mode: ${offline.size} cached packages loaded"
                } else {
                    "No live registry response or local cache hits for \"$trimmed\""
                }
            )
        }
    }

    suspend fun togglePin(packageId: String, pinned: Boolean) = withContext(Dispatchers.IO) {
        packageDao.setPinned(packageId, pinned)
    }

    suspend fun cacheAiPackages(items: List<PackageArtifact>) = withContext(Dispatchers.IO) {
        packageDao.upsertAll(items.map { CachedPackageEntity.fromDomain(it) })
    }

    private suspend fun fetchMaven(query: String, timestamp: Long): List<PackageArtifact> {
        return try {
            val resp = RegistryNetworkClient.mavenApi.searchArtifacts(query)
            resp.response?.docs.orEmpty().map { doc ->
                val coord = "${doc.group}:${doc.artifact}"
                PackageArtifact(
                    id = "maven:$coord",
                    ecosystem = PackageEcosystem.MAVEN,
                    name = doc.artifact,
                    groupOrOwner = doc.group,
                    latestVersion = doc.latestVersion.ifBlank { "1.0.0" },
                    license = "Apache-2.0 / OSS",
                    description = "Maven Central artifact ($coord) packaged as .${doc.p}",
                    popularityLabel = "Maven Central",
                    downloadUrl = "https://repo1.maven.org/maven2/${doc.group.replace('.', '/')}/${doc.artifact}/${doc.latestVersion}/${doc.artifact}-${doc.latestVersion}.${doc.p}",
                    checksumSha256 = CryptoVault.sha256("$coord:${doc.latestVersion}").take(16),
                    cachedAtMillis = timestamp
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            emptyList()
        }
    }

    private suspend fun fetchNpm(query: String, timestamp: Long): List<PackageArtifact> {
        return try {
            val resp = RegistryNetworkClient.npmApi.searchPackages(query)
            resp.objects.mapNotNull { obj ->
                val pkg = obj.pkg ?: return@mapNotNull null
                PackageArtifact(
                    id = "npm:${pkg.name}",
                    ecosystem = PackageEcosystem.NPM,
                    name = pkg.name,
                    groupOrOwner = pkg.publisher?.username ?: "npm",
                    latestVersion = pkg.version.ifBlank { "latest" },
                    license = "MIT / OSS",
                    description = pkg.description.orEmpty().ifBlank { "JavaScript / TypeScript package on npm" },
                    popularityLabel = "npm Registry",
                    downloadUrl = pkg.links?.npm ?: "https://www.npmjs.com/package/${pkg.name}",
                    checksumSha256 = CryptoVault.sha256("npm:${pkg.name}:${pkg.version}").take(16),
                    cachedAtMillis = timestamp
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            emptyList()
        }
    }

    private suspend fun fetchGithub(query: String, timestamp: Long): List<PackageArtifact> {
        return try {
            val resp = RegistryNetworkClient.githubApi.searchRepositories(query)
            resp.items.map { repo ->
                PackageArtifact(
                    id = "gh:${repo.fullName}",
                    ecosystem = PackageEcosystem.GITHUB,
                    name = repo.name,
                    groupOrOwner = repo.fullName.substringBefore('/'),
                    latestVersion = repo.defaultBranch,
                    license = repo.license?.spdxId ?: "OSS",
                    description = repo.description.orEmpty().ifBlank { "Open-source repository (${repo.language ?: "Multi-lang"})" },
                    popularityLabel = "${repo.stars} stars",
                    downloadUrl = repo.htmlUrl,
                    checksumSha256 = CryptoVault.sha256("gh:${repo.fullName}:${repo.stars}").take(16),
                    cachedAtMillis = timestamp
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            emptyList()
        }
    }

    suspend fun importSafFile(uri: Uri): Result<WorkspaceFileItem> = withContext(Dispatchers.IO) {
        try {
            val resolver = context.contentResolver
            var displayName = "imported_file.txt"
            resolver.query(uri, null, null, null, null)?.use { cursor ->
                val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (cursor.moveToFirst() && nameIndex >= 0) {
                    displayName = cursor.getString(nameIndex) ?: displayName
                }
            }
            val text = resolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                ?: return@withContext Result.failure(IllegalStateException("Unable to open selected file"))
            val trimmedText = text.take(100_000)
            val entity = CachedFileEntity(
                id = "saf_${CryptoVault.sha256(uri.toString()).take(12)}",
                name = displayName,
                relativePath = uri.lastPathSegment ?: displayName,
                content = trimmedText,
                sha256 = CryptoVault.sha256(trimmedText).take(16),
                sourceType = "LOCAL_SAF",
                updatedAtMillis = System.currentTimeMillis()
            )
            fileDao.upsert(entity)
            Result.success(entity.toDomain())
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun importSafDirectory(treeUri: Uri): Result<List<WorkspaceFileItem>> = withContext(Dispatchers.IO) {
        try {
            val resolver = context.contentResolver
            val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(
                treeUri,
                DocumentsContract.getTreeDocumentId(treeUri)
            )
            val imported = mutableListOf<CachedFileEntity>()
            resolver.query(
                childrenUri,
                arrayOf(
                    DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                    DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                    DocumentsContract.Document.COLUMN_MIME_TYPE
                ),
                null,
                null,
                null
            )?.use { cursor ->
                val idIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                val nameIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                val mimeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
                while (cursor.moveToNext() && imported.size < 15) {
                    val docId = cursor.getString(idIdx) ?: continue
                    val name = cursor.getString(nameIdx) ?: continue
                    val mime = cursor.getString(mimeIdx) ?: ""
                    if (mime == DocumentsContract.Document.MIME_TYPE_DIR) continue
                    val isTextLike = mime.startsWith("text/") ||
                        name.endsWith(".kt") || name.endsWith(".kts") ||
                        name.endsWith(".json") || name.endsWith(".html") ||
                        name.endsWith(".md") || name.endsWith(".xml") ||
                        name.endsWith(".js") || name.endsWith(".ts") ||
                        name.endsWith(".yaml") || name.endsWith(".yml") ||
                        name.endsWith(".txt")
                    if (!isTextLike) continue
                    val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
                    val content = resolver.openInputStream(docUri)?.bufferedReader()?.use {
                        it.readText().take(60_000)
                    } ?: continue
                    imported.add(
                        CachedFileEntity(
                            id = "dir_${CryptoVault.sha256(docId).take(12)}",
                            name = name,
                            relativePath = "/$name",
                            content = content,
                            sha256 = CryptoVault.sha256(content).take(16),
                            sourceType = "LOCAL_SAF",
                            updatedAtMillis = System.currentTimeMillis()
                        )
                    )
                }
            }
            if (imported.isNotEmpty()) {
                fileDao.upsertAll(imported)
            }
            Result.success(imported.map { it.toDomain() })
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun saveWorkspaceFile(name: String, content: String, sourceType: String = "CLOUD_SYNC"): WorkspaceFileItem =
        withContext(Dispatchers.IO) {
            val entity = CachedFileEntity(
                id = "file_${CryptoVault.sha256(name).take(12)}",
                name = name,
                relativePath = "/$name",
                content = content,
                sha256 = CryptoVault.sha256(content).take(16),
                sourceType = sourceType,
                updatedAtMillis = System.currentTimeMillis()
            )
            fileDao.upsert(entity)
            entity.toDomain()
        }

    suspend fun deleteWorkspaceFile(fileId: String) = withContext(Dispatchers.IO) {
        fileDao.deleteById(fileId)
    }

    suspend fun exportToSafUri(uri: Uri, content: String): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            context.contentResolver.openOutputStream(uri)?.bufferedWriter()?.use { writer ->
                writer.write(content)
            } ?: return@withContext Result.failure(IllegalStateException("Could not open export target"))
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}
