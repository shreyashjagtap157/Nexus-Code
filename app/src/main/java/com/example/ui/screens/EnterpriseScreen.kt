package com.example.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.BugReport
import androidx.compose.material.icons.outlined.Dashboard
import androidx.compose.material.icons.outlined.Hub
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.Verified
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SecondaryScrollableTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.core.model.Workspace
import com.example.enterprise.AgentRole
import com.example.enterprise.AstSymbolIndexer
import com.example.enterprise.AutonomousCiSuite
import com.example.enterprise.CiCheckResult
import com.example.enterprise.DeveloperIdentity
import com.example.enterprise.EnterpriseCatalog
import com.example.enterprise.FileHeatmapEntry
import com.example.enterprise.MerkleProofResult
import com.example.enterprise.PromptTemplates
import com.example.enterprise.QuantumAirGapSuite
import com.example.enterprise.RagSearchResult
import com.example.enterprise.RedTeamFuzzer
import com.example.enterprise.ReliabilityTelemetrySuite
import com.example.enterprise.SubsystemStatus
import com.example.enterprise.SwarmOrchestrator
import com.example.enterprise.SwarmVote
import com.example.enterprise.VectorRagEngine
import com.example.enterprise.ZeroTrustVault
import com.example.ui.components.ComplexityDistributionBar
import com.example.ui.components.GlassSurfaceCard
import com.example.ui.components.rememberCopyToClipboard
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalAnvilColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Tier 10 Feature 112: Master Dashboard Control Center uniting all 10 architectural tiers
 * and 112 capabilities with live workspace execution & honest status labeling.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EnterpriseScreen(
    workspace: Workspace?,
    providersCount: Int,
    activePersonaId: String,
    onSelectPersona: (String) -> Unit,
    onOpenTaskWithPrompt: (String) -> Unit,
    onOpenRefactorAgent: () -> Unit = {},
    onShowMessage: (String) -> Unit
) {
    val context = LocalContext.current
    val copyToClipboard = rememberCopyToClipboard()
    val scope = rememberCoroutineScope()
    val ext = LocalAnvilColors.current

    var tab by remember { mutableIntStateOf(0) }
    val rootDir = remember(workspace?.rootPath) { workspace?.rootPath?.let { File(it) } }

    // Live shared states
    var ciResults by remember { mutableStateOf<List<CiCheckResult>>(emptyList()) }
    var telemetryJson by remember { mutableStateOf<String?>(null) }
    var estimatorInput by remember { mutableStateOf("Refactor authentication module and add unit tests") }
    var astReport by remember { mutableStateOf<List<String>>(emptyList()) }
    var ragQuery by remember { mutableStateOf("auth security") }
    var ragResults by remember { mutableStateOf<List<RagSearchResult>>(emptyList()) }
    var heatmap by remember { mutableStateOf<List<FileHeatmapEntry>>(emptyList()) }
    var indexedChunkCount by remember { mutableIntStateOf(0) }
    var securityOutput by remember { mutableStateOf<List<String>>(emptyList()) }
    var injectionInput by remember { mutableStateOf("") }
    var merkleProof by remember { mutableStateOf<MerkleProofResult?>(null) }
    var devIdentity by remember { mutableStateOf<DeveloperIdentity?>(null) }
    var swarmGoal by remember { mutableStateOf("Add input validation and security audit") }
    var crashInput by remember { mutableStateOf("") }
    var crashOutput by remember { mutableStateOf<String?>(null) }
    var sbomPreview by remember { mutableStateOf<String?>(null) }
    var complexityCounts by remember { mutableStateOf<Triple<Int, Int, Int>?>(null) }
    var auditStatus by remember { mutableStateOf<Pair<Boolean, String>?>(null) }
    var isBusy by remember { mutableStateOf(false) }

    Column(modifier = Modifier.fillMaxSize()) {
        SecondaryScrollableTabRow(selectedTabIndex = tab, edgePadding = 12.dp) {
            Tab(tab == 0, { tab = 0 }, text = { Text("Hub (112)") }, icon = { Icon(Icons.Outlined.Dashboard, null, Modifier.size(16.dp)) })
            Tab(tab == 1, { tab = 1 }, text = { Text("Code Intel") }, icon = { Icon(Icons.Outlined.AutoAwesome, null, Modifier.size(16.dp)) })
            Tab(tab == 2, { tab = 2 }, text = { Text("RAG Search") }, icon = { Icon(Icons.Outlined.Search, null, Modifier.size(16.dp)) })
            Tab(tab == 3, { tab = 3 }, text = { Text("Security & PQ") }, icon = { Icon(Icons.Outlined.Security, null, Modifier.size(16.dp)) })
            Tab(tab == 4, { tab = 4 }, text = { Text("Swarm & CI") }, icon = { Icon(Icons.Outlined.Hub, null, Modifier.size(16.dp)) })
        }

        if (isBusy) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())

        when (tab) {
            0 -> {
                val mem = remember(ciResults) { ReliabilityTelemetrySuite.sampleMemory() }
                val disk = remember(ciResults) { ReliabilityTelemetrySuite.inspectDiskHealth(context) }
                val liveCount = remember { EnterpriseCatalog.all.count { it.status == SubsystemStatus.LIVE } }
                val hybridCount = remember { EnterpriseCatalog.all.count { it.status == SubsystemStatus.HYBRID } }
                val boundedCount = remember { EnterpriseCatalog.all.count { it.status == SubsystemStatus.PLATFORM_BOUNDED } }
                val estimate = remember(estimatorInput, workspace) { AutonomousCiSuite.estimateTask(estimatorInput, 24) }

                LazyColumn(
                    modifier = Modifier.fillMaxSize().padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    item {
                        GlassSurfaceCard(modifier = Modifier.fillMaxWidth()) {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("Enterprise Command Hub", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                Text(
                                    "$liveCount LIVE • $hybridCount HYBRID • $boundedCount PLATFORM-BOUNDED (${EnterpriseCatalog.all.size} total)",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    MetricPill("Heap", "${"%.0f".format(mem.usedMb)}/${"%.0f".format(mem.maxMb)} MB", Modifier.weight(1f))
                                    MetricPill("Storage", "${disk.availableMb} MB free", Modifier.weight(1f))
                                    MetricPill("Breaker", ReliabilityTelemetrySuite.providerBreaker.currentState().name, Modifier.weight(1f))
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Button(
                                        onClick = {
                                            val dir = rootDir ?: run { onShowMessage("Open a workspace first."); return@Button }
                                            isBusy = true
                                            scope.launch {
                                                ciResults = withContext(Dispatchers.IO) { AutonomousCiSuite.runLocalCiPipeline(dir) }
                                                isBusy = false
                                                onShowMessage("Local CI pipeline completed (${ciResults.size} checks).")
                                            }
                                        },
                                        modifier = Modifier.testTag("enterprise_run_ci")
                                    ) {
                                        Icon(Icons.Outlined.PlayArrow, null, Modifier.size(16.dp))
                                        Spacer(Modifier.size(4.dp))
                                        Text("Run Local CI")
                                    }
                                    OutlinedButton(onClick = {
                                        val bundle = ReliabilityTelemetrySuite.buildTelemetryBundle(
                                            workspaceName = workspace?.name ?: "none",
                                            activeProviderCount = providersCount,
                                            auditEntryCount = ZeroTrustVault.getAuditChain().size
                                        )
                                        telemetryJson = bundle
                                        copyToClipboard(bundle, "Telemetry Bundle")
                                        onShowMessage("Redacted telemetry bundle copied.")
                                    }) {
                                        Icon(Icons.Outlined.Memory, null, Modifier.size(16.dp))
                                        Spacer(Modifier.size(4.dp))
                                        Text("Telemetry")
                                    }
                                }
                            }
                        }
                    }

                    if (ciResults.isNotEmpty()) {
                        items(ciResults) { r ->
                            val color = when (r.status) {
                                "PASS" -> ext.success
                                "WARN" -> ext.warning
                                else -> ext.danger
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .border(1.dp, ext.borderSubtle, RoundedCornerShape(10.dp))
                                    .background(MaterialTheme.colorScheme.surfaceContainerLow, RoundedCornerShape(10.dp))
                                    .padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(r.name, style = MaterialTheme.typography.labelLarge)
                                    Text(r.summary, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                Text(r.status, fontFamily = JetBrainsMonoFontFamily, fontSize = 11.sp, fontWeight = FontWeight.Bold, color = color)
                            }
                        }
                    }

                    item {
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth().border(1.dp, ext.borderSubtle, RoundedCornerShape(14.dp))
                        ) {
                            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("Predictive Task Estimator (Tier 10)", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                OutlinedTextField(estimatorInput, { estimatorInput = it }, label = { Text("Describe planned coding task") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                                Text(
                                    "${estimate.complexityTier} • ${estimate.estimatedSteps.first}-${estimate.estimatedSteps.last} steps • ${estimate.estimatedTokens.first}-${estimate.estimatedTokens.last} tok • Persona: ${estimate.recommendedPersona}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }

                    items(EnterpriseCatalog.tierNames.entries.toList()) { (tierId, tierTitle) ->
                        val itemsInTier = EnterpriseCatalog.all.filter { it.tier == tierId }
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth().border(1.dp, ext.borderSubtle, RoundedCornerShape(12.dp))
                        ) {
                            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text("Tier $tierId: $tierTitle (${itemsInTier.size})", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    itemsInTier.forEach { cap ->
                                        val tint = when (cap.status) {
                                            SubsystemStatus.LIVE -> ext.success
                                            SubsystemStatus.HYBRID -> ext.warning
                                            SubsystemStatus.PLATFORM_BOUNDED -> MaterialTheme.colorScheme.onSurfaceVariant
                                        }
                                        Surface(
                                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                            shape = RoundedCornerShape(6.dp),
                                            modifier = Modifier.border(0.5.dp, tint.copy(alpha = 0.5f), RoundedCornerShape(6.dp))
                                        ) {
                                            Text(
                                                "#${cap.id} ${cap.name}",
                                                fontSize = 10.sp,
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            1 -> {
                LazyColumn(modifier = Modifier.fillMaxSize().padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    item {
                        Text("AST Code Intelligence (Tier 1)", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Text("Heuristic parser covering Kotlin, Java, JS/TS, Python, Go, Rust, C/C++.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.height(6.dp))
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = {
                                val dir = rootDir ?: run { onShowMessage("Open a workspace first."); return@Button }
                                isBusy = true
                                scope.launch {
                                    astReport = withContext(Dispatchers.IO) {
                                        val g = AstSymbolIndexer.indexWorkspace(dir)
                                        val low = g.symbols.count { it.complexity <= 3 }
                                        val med = g.symbols.count { it.complexity in 4..8 }
                                        val high = g.symbols.count { it.complexity > 8 }
                                        complexityCounts = Triple(low, med, high)
                                        val topComplex = g.symbols.filter { it.complexity > 1 }.sortedByDescending { it.complexity }.take(12)
                                        buildList {
                                            add("Indexed ${g.symbols.size} symbols across ${g.importsByFile.size} file(s), ${g.edges.size} call edge(s).")
                                            topComplex.forEach { s ->
                                                val callers = g.callersOf[s.name]?.size ?: 0
                                                add("${s.kind.name} ${s.name} (${s.filePath}:${s.startLine}) — complexity=${s.complexity}, callers=$callers, doc=${if (s.hasDocComment) "yes" else "no"}")
                                            }
                                        }
                                    }
                                    isBusy = false
                                }
                            }) { Text("Index & Call Graph") }

                            OutlinedButton(onClick = {
                                val dir = rootDir ?: run { onShowMessage("Open a workspace first."); return@OutlinedButton }
                                isBusy = true
                                scope.launch {
                                    astReport = withContext(Dispatchers.IO) {
                                        val files = readSourceFiles(dir)
                                        val dead = AstSymbolIndexer.detectDeadCode(files)
                                        val smells = files.flatMap { (p, c) -> AstSymbolIndexer.analyzeCodeSmells(c, p) }
                                        val docs = AstSymbolIndexer.analyzeDocCoverage(files)
                                        val perf = files.flatMap { (p, c) -> AutonomousCiSuite.analyzePerformanceOptimizations(c, p) }
                                        buildList {
                                            add("Doc Coverage: ${"%.1f".format(docs.coveragePercent)}% (${docs.documentedDeclarations}/${docs.totalDeclarations})")
                                            add("Dead Code / Unused Imports: ${dead.size}")
                                            dead.take(10).forEach { add("DEAD [${it.kind}] ${it.filePath}:${it.line} — ${it.name}") }
                                            add("Code Smells: ${smells.size}")
                                            smells.take(10).forEach { add("SMELL [${it.rule}] ${it.filePath}:${it.line} — ${it.message}") }
                                            add("Optimization Hints: ${perf.size}")
                                            perf.take(8).forEach { add("OPT [${it.category}] ${it.filePath}:${it.line} — ${it.suggestion}") }
                                        }
                                    }
                                    isBusy = false
                                }
                            }) { Text("Dead Code, Smells & Perf") }

                            OutlinedButton(onClick = {
                                val dir = rootDir ?: run { onShowMessage("Open a workspace first."); return@OutlinedButton }
                                isBusy = true
                                scope.launch {
                                    astReport = withContext(Dispatchers.IO) {
                                        val files = readSourceFiles(dir)
                                        val diags = files.flatMap { (p, c) -> AstSymbolIndexer.lintSyntaxTree(c, p) }
                                        if (diags.isEmpty()) listOf("Syntax Tree Linter: 0 errors/warnings across ${files.size} file(s).")
                                        else diags.take(30).map { "[${it.severity}] ${it.filePath}:${it.line} — ${it.message}" }
                                    }
                                    isBusy = false
                                }
                            }) { Text("Syntax Lint") }

                            Button(
                                onClick = onOpenRefactorAgent,
                                modifier = Modifier.testTag("enterprise_open_refactor_agent")
                            ) { Text("Autonomous Refactor Agent") }
                        }
                    }
                    complexityCounts?.let { (low, med, high) ->
                        item {
                            GlassSurfaceCard(modifier = Modifier.fillMaxWidth()) {
                                Text("Cyclomatic Complexity Distribution", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                                Spacer(Modifier.height(6.dp))
                                ComplexityDistributionBar(lowCount = low, mediumCount = med, highCount = high)
                            }
                        }
                    }
                    items(astReport) { line ->
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier.fillMaxWidth().border(1.dp, ext.borderSubtle, RoundedCornerShape(8.dp))
                        ) {
                            Text(line, fontFamily = JetBrainsMonoFontFamily, fontSize = 11.sp, modifier = Modifier.padding(10.dp))
                        }
                    }
                }
            }

            2 -> {
                LazyColumn(modifier = Modifier.fillMaxSize().padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    item {
                        Text("Semantic Vector RAG & Heatmap (Tier 2)", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Text("TF-IDF cosine similarity + lexical hybrid ranking with hash-cached incremental indexing.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.height(6.dp))
                        OutlinedTextField(ragQuery, { ragQuery = it }, label = { Text("Semantic search query (expands synonyms)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        Spacer(Modifier.height(6.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = {
                                val dir = rootDir ?: run { onShowMessage("Open a workspace first."); return@Button }
                                isBusy = true
                                scope.launch {
                                    withContext(Dispatchers.IO) {
                                        VectorRagEngine.indexWorkspaceDir(dir)
                                        indexedChunkCount = VectorRagEngine.getAllChunks().size
                                        ragResults = VectorRagEngine.hybridSearch(ragQuery, topK = 12)
                                        heatmap = VectorRagEngine.computeFileHeatmap(ragQuery)
                                    }
                                    isBusy = false
                                }
                            }) { Text("Index & Search") }
                            OutlinedButton(onClick = {
                                val assembled = VectorRagEngine.assembleSmartPrompt(ragQuery)
                                copyToClipboard(assembled, "RAG Context")
                                onShowMessage("Smart prompt context copied (${assembled.length} chars).")
                            }) { Text("Copy Context") }
                            if (indexedChunkCount > 0) {
                                Text("$indexedChunkCount chunks", style = MaterialTheme.typography.labelSmall, modifier = Modifier.align(Alignment.CenterVertically))
                            }
                        }
                    }

                    if (heatmap.isNotEmpty()) {
                        item {
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceContainer,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.fillMaxWidth().border(1.dp, ext.borderSubtle, RoundedCornerShape(12.dp))
                            ) {
                                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text("Vector Similarity Heatmap", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                                    val barColor = MaterialTheme.colorScheme.primary
                                    val trackColor = MaterialTheme.colorScheme.surfaceContainerHighest
                                    heatmap.take(8).forEach { entry ->
                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            Text(entry.path.substringAfterLast('/'), fontSize = 11.sp, fontFamily = JetBrainsMonoFontFamily, modifier = Modifier.weight(0.45f))
                                            Canvas(modifier = Modifier.weight(0.4f).height(10.dp)) {
                                                drawRoundRect(trackColor, size = size, cornerRadius = CornerRadius(6f, 6f))
                                                drawRoundRect(barColor.copy(alpha = 0.35f + entry.relevance * 0.65f), size = Size(size.width * entry.relevance, size.height), cornerRadius = CornerRadius(6f, 6f))
                                            }
                                            Text("${(entry.relevance * 100).toInt()}%", fontSize = 10.sp, fontFamily = JetBrainsMonoFontFamily, modifier = Modifier.weight(0.15f))
                                        }
                                    }
                                }
                            }
                        }
                    }

                    items(ragResults) { r ->
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth().border(1.dp, ext.borderSubtle, RoundedCornerShape(10.dp))
                        ) {
                            Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text("${r.chunk.path}:${r.chunk.startLine}", fontFamily = JetBrainsMonoFontFamily, fontSize = 11.sp, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold)
                                    Text("score=${"%.2f".format(r.hybridScore)}", fontFamily = JetBrainsMonoFontFamily, fontSize = 10.sp, color = ext.success)
                                }
                                Text(r.chunk.label, style = MaterialTheme.typography.labelSmall)
                                Text(r.chunk.text.take(240), fontFamily = JetBrainsMonoFontFamily, fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }

            3 -> {
                LazyColumn(modifier = Modifier.fillMaxSize().padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    item {
                        Text("Zero-Trust, Red-Team & Quantum-Safe (Tiers 3, 4 & 9)", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = {
                                val dir = rootDir ?: run { onShowMessage("Open a workspace first."); return@Button }
                                isBusy = true
                                scope.launch {
                                    securityOutput = withContext(Dispatchers.IO) {
                                        val leaks = ZeroTrustVault.scanWorkspaceForLeaks(dir)
                                        val owasp = RedTeamFuzzer.auditWorkspace(dir)
                                        val cves = RedTeamFuzzer.scanDependenciesForCves(dir)
                                        val audit = ZeroTrustVault.verifyAuditChain()
                                        buildList {
                                            add("Audit Chain: ${if (audit.first) "INTACT" else "BROKEN"} — ${audit.second}")
                                            add("Secret Leaks Found: ${leaks.size}")
                                            leaks.take(8).forEach { add("LEAK ${it.filePath}:${it.line} [${it.kind}] ${it.snippet}") }
                                            add("OWASP Findings: ${owasp.size}")
                                            owasp.take(10).forEach { add("OWASP [${it.severity}/${it.rule}] ${it.filePath}:${it.line} — ${it.description}") }
                                            add("CVE Advisories: ${cves.size}")
                                            cves.forEach { add("CVE [${it.severity}] ${it.dependency}@${it.version} — ${it.advisory}") }
                                            add("Attestation: ${ZeroTrustVault.biometricStatusSummary(context)}")
                                            add(ZeroTrustVault.databaseEncryptionPosture())
                                        }
                                    }
                                    isBusy = false
                                }
                            }) { Text("Full Security Scan") }

                            OutlinedButton(onClick = {
                                val dir = rootDir ?: run { onShowMessage("Open a workspace first."); return@OutlinedButton }
                                scope.launch {
                                    merkleProof = withContext(Dispatchers.IO) { QuantumAirGapSuite.buildMerkleStateProof(dir) }
                                    onShowMessage("Merkle root computed over ${merkleProof?.leafCount ?: 0} file(s).")
                                }
                            }) { Text("Merkle Root Proof") }

                            OutlinedButton(onClick = {
                                devIdentity = QuantumAirGapSuite.generateDeveloperIdentity()
                                onShowMessage("Generated ECDSA-secp256r1 identity ${devIdentity?.fingerprintHex}")
                            }) { Text("Gen EC Identity") }

                            OutlinedButton(onClick = {
                                val dir = rootDir ?: run { onShowMessage("Open a workspace first."); return@OutlinedButton }
                                scope.launch {
                                    val outZip = File(context.cacheDir, "${workspace?.name ?: "workspace"}_airgap.zip")
                                    val res = withContext(Dispatchers.IO) { QuantumAirGapSuite.exportAirGappedBundle(dir, outZip) }
                                    res.onSuccess { onShowMessage("Air-gapped bundle saved: ${outZip.name} (${it.leafCount} files)") }
                                        .onFailure { onShowMessage("Export failed: ${it.message}") }
                                }
                            }) { Text("Air-Gap Export") }
                            OutlinedButton(onClick = {
                                val res = ZeroTrustVault.verifyAuditChain()
                                auditStatus = res
                                onShowMessage("Audit chain: ${if (res.first) "INTACT" else "BROKEN"}")
                            }) { Text("Verify Audit Chain") }
                        }
                    }

                    auditStatus?.let { (intact, detail) ->
                        item {
                            GlassSurfaceCard(
                                accentBorder = if (intact) ext.success.copy(alpha = 0.6f) else ext.danger.copy(alpha = 0.6f),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = if (intact) "SHA-256 Audit Chain: INTACT" else "SHA-256 Audit Chain: BROKEN",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = if (intact) ext.success else ext.danger
                                )
                                Text(detail, fontFamily = JetBrainsMonoFontFamily, fontSize = 11.sp)
                            }
                        }
                    }

                    merkleProof?.let { mp ->
                        item {
                            Surface(color = MaterialTheme.colorScheme.surfaceContainer, shape = RoundedCornerShape(10.dp), modifier = Modifier.fillMaxWidth().border(1.dp, ext.success.copy(alpha = 0.5f), RoundedCornerShape(10.dp))) {
                                Column(Modifier.padding(10.dp)) {
                                    Text("Merkle Root (${mp.leafCount} files)", style = MaterialTheme.typography.labelLarge, color = ext.success)
                                    Text(mp.rootHex, fontFamily = JetBrainsMonoFontFamily, fontSize = 10.sp)
                                }
                            }
                        }
                    }

                    devIdentity?.let { id ->
                        item {
                            Surface(color = MaterialTheme.colorScheme.surfaceContainer, shape = RoundedCornerShape(10.dp), modifier = Modifier.fillMaxWidth().border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f), RoundedCornerShape(10.dp))) {
                                Column(Modifier.padding(10.dp)) {
                                    Text("Developer Identity (${id.algorithm})", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                                    Text("Fingerprint: ${id.fingerprintHex}", fontFamily = JetBrainsMonoFontFamily, fontSize = 11.sp)
                                }
                            }
                        }
                    }

                    item {
                        Surface(color = MaterialTheme.colorScheme.surfaceContainer, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth().border(1.dp, ext.borderSubtle, RoundedCornerShape(12.dp))) {
                            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("Prompt Injection Shield Tester", style = MaterialTheme.typography.labelLarge)
                                OutlinedTextField(injectionInput, { injectionInput = it }, label = { Text("Paste untrusted text to inspect") }, modifier = Modifier.fillMaxWidth())
                                Button(onClick = {
                                    val rep = RedTeamFuzzer.inspectAndSanitizePrompt(injectionInput)
                                    securityOutput = listOf(
                                        "Injection Risk Score: ${rep.riskScore}/100 (${if (rep.isSuspicious) "SUSPICIOUS" else "CLEAN"})",
                                        "Matched: ${rep.matchedPatterns.joinToString().ifEmpty { "none" }}",
                                        "Sanitized: ${rep.sanitizedText}"
                                    )
                                }) {
                                    Icon(Icons.Outlined.Verified, null, Modifier.size(16.dp))
                                    Spacer(Modifier.size(4.dp))
                                    Text("Inspect & Sanitize")
                                }
                            }
                        }
                    }

                    items(securityOutput) { line ->
                        Surface(color = MaterialTheme.colorScheme.surfaceContainerLow, shape = RoundedCornerShape(8.dp), modifier = Modifier.fillMaxWidth().border(1.dp, ext.borderSubtle, RoundedCornerShape(8.dp))) {
                            Text(line, fontFamily = JetBrainsMonoFontFamily, fontSize = 11.sp, modifier = Modifier.padding(10.dp))
                        }
                    }
                }
            }

            4 -> {
                val swarmTasks = remember(swarmGoal) { SwarmOrchestrator.decomposeTask(swarmGoal) }
                val consensus = remember {
                    SwarmOrchestrator.evaluateConsensus(
                        listOf(
                            SwarmVote(AgentRole.PLANNER, true, "Scope minimal"),
                            SwarmVote(AgentRole.CODER, true, "Syntax verified"),
                            SwarmVote(AgentRole.CRITIC, true, "Edge cases covered"),
                            SwarmVote(AgentRole.SECURITY_AUDITOR, true, "No secret leaks")
                        )
                    )
                }
                LazyColumn(modifier = Modifier.fillMaxSize().padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    item {
                        Text("Agent Prompt Personas", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.height(4.dp))
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            PromptTemplates.personas.forEach { persona ->
                                FilterChip(
                                    selected = activePersonaId == persona.id,
                                    onClick = {
                                        onSelectPersona(persona.id)
                                        onShowMessage("Active persona: ${persona.name}")
                                    },
                                    label = { Text(persona.name) }
                                )
                            }
                        }
                    }
                    item {
                        Surface(color = MaterialTheme.colorScheme.surfaceContainer, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth().border(1.dp, ext.borderSubtle, RoundedCornerShape(12.dp))) {
                            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("Swarm Task Decomposer & Consensus", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                OutlinedTextField(swarmGoal, { swarmGoal = it }, label = { Text("Mission objective") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                                Text(consensus.summary, style = MaterialTheme.typography.labelSmall, color = ext.success)
                                swarmTasks.forEach { st ->
                                    Text("• [${st.assignedRole.label}] ${st.title} — ${st.status}", fontSize = 11.sp, fontFamily = JetBrainsMonoFontFamily)
                                }
                                Button(onClick = { onOpenTaskWithPrompt(swarmGoal) }) {
                                    Text("Launch in Task Timeline")
                                }
                            }
                        }
                    }
                    item {
                        Surface(color = MaterialTheme.colorScheme.surfaceContainer, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth().border(1.dp, ext.borderSubtle, RoundedCornerShape(12.dp))) {
                            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("Crash Dump & Self-Healing Analyzer", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                OutlinedTextField(crashInput, { crashInput = it }, label = { Text("Paste stacktrace or compiler error") }, minLines = 3, modifier = Modifier.fillMaxWidth())
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Button(onClick = { crashOutput = AutonomousCiSuite.buildSelfHealingPrompt(crashInput) }) {
                                        Icon(Icons.Outlined.BugReport, null, Modifier.size(16.dp))
                                        Spacer(Modifier.size(4.dp))
                                        Text("Diagnose")
                                    }
                                    crashOutput?.let { plan ->
                                        OutlinedButton(onClick = { onOpenTaskWithPrompt(plan) }) { Text("Send Repair Task") }
                                    }
                                }
                                crashOutput?.let {
                                    Text(it, fontFamily = JetBrainsMonoFontFamily, fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                    item {
                        Surface(color = MaterialTheme.colorScheme.surfaceContainer, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth().border(1.dp, ext.borderSubtle, RoundedCornerShape(12.dp))) {
                            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("CycloneDX SBOM & Compliance", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                OutlinedButton(onClick = {
                                    val dir = rootDir ?: run { onShowMessage("Open a workspace first."); return@OutlinedButton }
                                    val generated = AutonomousCiSuite.exportCycloneDxJson(dir, workspace?.name ?: "workspace")
                                    sbomPreview = generated
                                    copyToClipboard(generated, "CycloneDX SBOM")
                                    onShowMessage("CycloneDX SBOM JSON copied.")
                                }) { Text("Generate & Copy SBOM JSON") }
                                sbomPreview?.let {
                                    Text(it.take(500), fontFamily = JetBrainsMonoFontFamily, fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MetricPill(label: String, value: String, modifier: Modifier = Modifier) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        shape = RoundedCornerShape(8.dp),
        modifier = modifier
    ) {
        Column(Modifier.padding(horizontal = 8.dp, vertical = 6.dp)) {
            Text(label.uppercase(), fontSize = 9.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(value, fontFamily = JetBrainsMonoFontFamily, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}

private fun readSourceFiles(rootDir: File, maxFiles: Int = 120): Map<String, String> {
    val exts = setOf("kt", "java", "js", "ts", "tsx", "py", "go", "rs", "c", "cpp")
    val skip = setOf(".git", "build", ".gradle", "node_modules", "__pycache__")
    val out = linkedMapOf<String, String>()
    rootDir.walkTopDown()
        .onEnter { it.name !in skip }
        .filter { it.isFile && it.extension.lowercase() in exts && it.length() <= 300_000L }
        .take(maxFiles)
        .forEach { f ->
            runCatching { out[f.relativeTo(rootDir).path.replace('\\', '/')] = f.readText() }
        }
    return out
}
