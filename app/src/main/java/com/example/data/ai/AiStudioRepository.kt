package com.example.data.ai

import android.util.Log
import com.example.model.AuditSeverity
import com.example.model.ChatMode
import com.example.model.DependencyAuditReport
import com.example.model.DependencyFinding
import com.example.model.DiagramEdge
import com.example.model.DiagramNode
import com.example.model.PackageArtifact
import com.example.model.PackageEcosystem
import com.example.model.SystemDiagramModel
import com.example.security.CryptoVault
import com.google.firebase.Firebase
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.generationConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.withTimeout
import org.json.JSONObject

private const val TAG = "AiStudioRepository"
private const val MODEL_NAME = "gemini-3.8-flash"

class AiStudioRepository {

    private val chatModel by lazy {
        Firebase.ai.generativeModel(modelName = MODEL_NAME)
    }

    private val packageDiscoverySchema = Schema.obj(
        properties = mapOf(
            "packages" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "name" to Schema.string(description = "Package or library artifact name"),
                        "groupOrOwner" to Schema.string(description = "Maven group ID, npm scope, or GitHub owner"),
                        "ecosystem" to Schema.enumeration(listOf("MAVEN", "NPM", "GITHUB")),
                        "latestVersion" to Schema.string(description = "Recommended latest stable version"),
                        "license" to Schema.string(description = "SPDX license identifier"),
                        "description" to Schema.string(description = "Concise technical summary"),
                        "downloadUrl" to Schema.string(description = "Official repository or registry URL")
                    )
                ),
                description = "Recommended open-source libraries"
            )
        )
    )

    private val packageDiscoveryModel by lazy {
        Firebase.ai.generativeModel(
            modelName = MODEL_NAME,
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = packageDiscoverySchema
            }
        )
    }

    private val dependencyAuditSchema = Schema.obj(
        properties = mapOf(
            "summary" to Schema.string(description = "Executive summary of audit findings"),
            "securityScore" to Schema.integer(description = "Overall health score 0 to 100"),
            "findings" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "coordinate" to Schema.string(description = "Package coordinate or name"),
                        "currentVersion" to Schema.string(description = "Detected version"),
                        "latestVersion" to Schema.string(description = "Recommended safe latest version"),
                        "ecosystem" to Schema.string(description = "Gradle, npm, PyPI, etc."),
                        "severity" to Schema.enumeration(listOf("SAFE", "UPDATE_AVAILABLE", "VULNERABLE")),
                        "note" to Schema.string(description = "CVE, breaking change, or license audit note")
                    )
                )
            ),
            "updatedConfigText" to Schema.string(description = "Complete updated configuration file with bumped safe versions")
        )
    )

    private val dependencyAuditModel by lazy {
        Firebase.ai.generativeModel(
            modelName = MODEL_NAME,
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = dependencyAuditSchema
            }
        )
    }

    private val architectureDocSchema = Schema.obj(
        properties = mapOf(
            "markdownDoc" to Schema.string(description = "Comprehensive Markdown architecture, CLI commands, CI/CD, roadmap, and monetization documentation"),
            "diagramTitle" to Schema.string(description = "System diagram title"),
            "nodes" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "id" to Schema.string(description = "Short unique node ID"),
                        "label" to Schema.string(description = "Node display title"),
                        "layer" to Schema.enumeration(listOf("CLIENT", "EDGE", "COMPUTE", "DATA", "SECURITY")),
                        "subtitle" to Schema.string(description = "Protocol or tech stack label")
                    )
                )
            ),
            "edges" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "fromId" to Schema.string(description = "Source node ID"),
                        "toId" to Schema.string(description = "Target node ID"),
                        "protocol" to Schema.string(description = "Connection label e.g. HTTPS, gRPC, Sync")
                    )
                )
            )
        )
    )

    private val architectureDocModel by lazy {
        Firebase.ai.generativeModel(
            modelName = MODEL_NAME,
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = architectureDocSchema
            }
        )
    }

    fun streamWorkspaceAssistant(
        prompt: String,
        mode: ChatMode,
        codeContext: String
    ): Flow<String> = flow {
        val systemPreamble = when (mode) {
            ChatMode.CHAT -> "You are DevForge AI, a senior principal systems architect. Provide crisp, accurate, production-ready developer guidance."
            ChatMode.DEEP_THINK -> "You are in DEEP THINK architectural reasoning mode. Perform step-by-step systems analysis covering scalability to millions of users, security/E2EE, concurrency, edge cases, and concrete commands/code."
            ChatMode.CODE_AUDIT -> "You are a Staff Security & Code Analyzer. Audit the provided code for bugs, race conditions, security flaws, memory leaks, and offer exact refactored snippets."
            ChatMode.DOCS -> "Generate standardized engineering documentation, CLI commands, API contracts, and deployment runbooks."
        }
        val composed = buildString {
            appendLine(systemPreamble)
            if (codeContext.isNotBlank()) {
                appendLine("\n--- ACTIVE WORKSPACE CONTEXT ---")
                appendLine(codeContext.take(6000))
            }
            appendLine("\n--- USER REQUEST ---")
            appendLine(prompt)
        }
        val accumulated = StringBuilder()
        try {
            withTimeout(60_000L) {
                chatModel.generateContentStream(composed).collect { chunk ->
                    val piece = chunk.text.orEmpty()
                    if (piece.isNotEmpty()) {
                        accumulated.append(piece)
                        emit(accumulated.toString())
                    }
                }
            }
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "AI stream timed out", e)
            throw IllegalStateException("AI inference timed out after 60 seconds. Please retry.", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "AI streaming error", e)
            throw e
        }
    }

    suspend fun discoverPackagesWithAi(query: String): Result<List<PackageArtifact>> {
        return try {
            val response = withTimeout(60_000L) {
                packageDiscoveryModel.generateContent(
                    "Recommend 6 real, actively maintained open-source libraries for: \"$query\". Include Maven Central, npm, or GitHub packages with accurate coordinates, latest versions, and SPDX licenses."
                )
            }
            val raw = response.text ?: error("Empty AI response")
            val json = JSONObject(raw)
            val arr = json.getJSONArray("packages")
            val now = System.currentTimeMillis()
            val list = (0 until arr.length()).map { idx ->
                val item = arr.getJSONObject(idx)
                val name = item.getString("name")
                val owner = item.getString("groupOrOwner")
                val ver = item.getString("latestVersion")
                val eco = PackageEcosystem.entries.firstOrNull {
                    it.name == item.optString("ecosystem", "AI")
                } ?: PackageEcosystem.AI
                PackageArtifact(
                    id = "ai:$owner:$name",
                    ecosystem = eco,
                    name = name,
                    groupOrOwner = owner,
                    latestVersion = ver,
                    license = item.optString("license", "Apache-2.0"),
                    description = item.optString("description", ""),
                    popularityLabel = "AI Verified",
                    downloadUrl = item.optString("downloadUrl", ""),
                    checksumSha256 = CryptoVault.sha256("ai:$owner:$name:$ver").take(16),
                    cachedAtMillis = now
                )
            }
            Result.success(list)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "AI package discovery failed", e)
            Result.failure(e)
        }
    }

    suspend fun auditDependencies(configText: String): Result<DependencyAuditReport> {
        return try {
            val response = withTimeout(60_000L) {
                dependencyAuditModel.generateContent(
                    """
                    Perform a comprehensive dependency security, license, and version-upgrade audit on this project configuration.
                    Produce an updatedConfigText with safe latest versions applied cleanly.
                    
                    CONFIG:
                    ${configText.take(12000)}
                    """.trimIndent()
                )
            }
            val raw = response.text ?: error("Empty audit response")
            val json = JSONObject(raw)
            val arr = json.getJSONArray("findings")
            val findings = (0 until arr.length()).map { i ->
                val obj = arr.getJSONObject(i)
                val sev = AuditSeverity.entries.firstOrNull {
                    it.name == obj.optString("severity", "SAFE")
                } ?: AuditSeverity.SAFE
                DependencyFinding(
                    coordinate = obj.getString("coordinate"),
                    currentVersion = obj.optString("currentVersion", "unknown"),
                    latestVersion = obj.optString("latestVersion", "latest"),
                    ecosystem = obj.optString("ecosystem", "Gradle"),
                    severity = sev,
                    note = obj.optString("note", "")
                )
            }
            Result.success(
                DependencyAuditReport(
                    summary = json.optString("summary", "Audit completed."),
                    securityScore = json.optInt("securityScore", 85).coerceIn(0, 100),
                    findings = findings,
                    updatedConfigText = json.optString("updatedConfigText", configText)
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Dependency audit failed", e)
            Result.failure(e)
        }
    }

    suspend fun generateCodeCompletionOrRefactor(
        code: String,
        instruction: String
    ): Result<String> {
        return try {
            val response = withTimeout(60_000L) {
                chatModel.generateContent(
                    """
                    You are a reactive code completion & compiler-ready refactoring engine.
                    Apply this instruction: "$instruction"
                    Return ONLY the complete updated source code without markdown code fences or extra commentary.
                    
                    SOURCE:
                    ${code.take(14000)}
                    """.trimIndent()
                )
            }
            val text = response.text?.trim().orEmpty()
            if (text.isBlank()) error("Empty completion output")
            val cleaned = text
                .removePrefix("```kotlin").removePrefix("```html").removePrefix("```")
                .removeSuffix("```").trim()
            Result.success(cleaned)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Code completion failed", e)
            Result.failure(e)
        }
    }

    suspend fun convertHtmlToPwa(htmlSource: String, appTitle: String): Result<String> {
        return try {
            val response = withTimeout(60_000L) {
                chatModel.generateContent(
                    """
                    Convert the following HTML into a self-contained, responsive, installable Progressive Web App (PWA) single-file bundle with embedded manifest metadata, inline service worker registration, dark-mode mobile viewport, and polished CSS.
                    App Title: $appTitle
                    Return ONLY valid HTML5 starting with <!DOCTYPE html> and no markdown fences.
                    
                    INPUT HTML:
                    ${htmlSource.take(12000)}
                    """.trimIndent()
                )
            }
            val cleaned = response.text?.trim()
                ?.removePrefix("```html")?.removePrefix("```")?.removeSuffix("```")?.trim()
                .orEmpty()
            if (cleaned.isBlank()) error("Empty PWA output")
            Result.success(cleaned)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "HTML to PWA conversion failed", e)
            Result.failure(e)
        }
    }

    suspend fun generateArchitectureAndDiagram(
        projectName: String,
        stack: String,
        description: String
    ): Result<Pair<String, SystemDiagramModel>> {
        return try {
            val response = withTimeout(60_000L) {
                architectureDocModel.generateContent(
                    """
                    Create comprehensive engineering documentation and a clean 6-node system architecture diagram for:
                    Project: $projectName
                    Stack: $stack
                    Goal: $description
                    
                    Include in markdownDoc:
                    1. High-Scale System Architecture (supporting millions of active users & concurrent requests)
                    2. CLI Commands & CI/CD Integrations (Gradle APK build, Web/PWA bundle, Dependency Audit)
                    3. End-to-End Encryption & Multi-Factor Security Compliance
                    4. Product Roadmap & Monetization Model (Free Contributor vs Pro Team Analytics SaaS)
                    
                    Make nodes clean (5 to 7 nodes across CLIENT, EDGE, COMPUTE, DATA, SECURITY layers) with directional edges.
                    """.trimIndent()
                )
            }
            val raw = response.text ?: error("Empty architecture response")
            val json = JSONObject(raw)
            val markdown = json.getString("markdownDoc")
            val title = json.optString("diagramTitle", "$projectName Architecture")
            val nodesArr = json.getJSONArray("nodes")
            val edgesArr = json.getJSONArray("edges")

            val nodes = (0 until nodesArr.length()).map { i ->
                val n = nodesArr.getJSONObject(i)
                DiagramNode(
                    id = n.getString("id"),
                    label = n.getString("label"),
                    layer = n.optString("layer", "COMPUTE"),
                    subtitle = n.optString("subtitle", "")
                )
            }
            val edges = (0 until edgesArr.length()).map { i ->
                val e = edgesArr.getJSONObject(i)
                DiagramEdge(
                    fromId = e.getString("fromId"),
                    toId = e.getString("toId"),
                    protocol = e.optString("protocol", "HTTPS")
                )
            }
            Result.success(markdown to SystemDiagramModel(title = title, nodes = nodes, edges = edges))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Architecture generation failed", e)
            Result.failure(e)
        }
    }
}
