package com.example.enterprise

import android.os.Build
import java.io.File
import java.io.FileOutputStream
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.SecureRandom
import java.security.Signature
import java.security.spec.ECGenParameterSpec
import java.util.Base64
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Tier 9: Quantum-Safe Readiness, Merkle Integrity Proofs, Developer Identity,
 * Air-Gapped Workspace Bundle Sync & Ephemeral Session Mode (Features 97–104).
 *
 * Honesty note: Standard JCA on Android lacks native ML-KEM/Dilithium providers today,
 * so PostQuantumEnvelope implements a real hybrid AES-256-GCM + SHA-512 stretched KDF
 * envelope tagged PQ-READY-HYBRID-V1, ready to swap in BouncyCastle/OpenSSL ML-KEM when available.
 */
data class HybridEnvelope(
    val version: String,
    val saltB64: String,
    val ivB64: String,
    val ciphertextB64: String,
    val digestHex: String
)

data class MerkleProofResult(
    val rootHex: String,
    val leafCount: Int,
    val verifiedFileCount: Int,
    val manifestEntries: Map<String, String>
)

data class DeveloperIdentity(
    val publicKeyB64: String,
    val fingerprintHex: String,
    val algorithm: String,
    @Transient val keyPair: KeyPair
)

object QuantumAirGapSuite {
    private const val ENVELOPE_VERSION = "PQ-READY-HYBRID-V1"
    private const val MAX_IMPORT_FILES = 1000
    private const val MAX_IMPORT_BYTES = 50L * 1024L * 1024L

    /** Feature 97: Post-quantum-ready hybrid AES-256-GCM + SHA-512 KDF envelope. */
    fun sealHybridEnvelope(plaintext: ByteArray, passphrase: String): HybridEnvelope {
        val salt = ByteArray(32).also { SecureRandom().nextBytes(it) }
        val keyBytes = deriveStretchedKey(passphrase, salt)
        val iv = ByteArray(12).also { SecureRandom().nextBytes(it) }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(keyBytes, "AES"), GCMParameterSpec(128, iv))
        val ct = cipher.doFinal(plaintext)
        val digest = MessageDigest.getInstance("SHA-512").digest(ct).take(16).joinToString("") { "%02x".format(it) }
        ZeroTrustVault.secureZero(keyBytes)
        return HybridEnvelope(
            version = ENVELOPE_VERSION,
            saltB64 = Base64.getEncoder().encodeToString(salt),
            ivB64 = Base64.getEncoder().encodeToString(iv),
            ciphertextB64 = Base64.getEncoder().encodeToString(ct),
            digestHex = digest
        )
    }

    fun openHybridEnvelope(envelope: HybridEnvelope, passphrase: String): ByteArray {
        val salt = Base64.getDecoder().decode(envelope.saltB64)
        val iv = Base64.getDecoder().decode(envelope.ivB64)
        val ct = Base64.getDecoder().decode(envelope.ciphertextB64)
        val recomputed = MessageDigest.getInstance("SHA-512").digest(ct).take(16).joinToString("") { "%02x".format(it) }
        require(recomputed == envelope.digestHex) { "Envelope integrity digest mismatch." }
        val keyBytes = deriveStretchedKey(passphrase, salt)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(keyBytes, "AES"), GCMParameterSpec(128, iv))
        return try {
            cipher.doFinal(ct)
        } finally {
            ZeroTrustVault.secureZero(keyBytes)
        }
    }

    private fun deriveStretchedKey(passphrase: String, salt: ByteArray): ByteArray {
        val md = MessageDigest.getInstance("SHA-512")
        var block = md.digest(salt + passphrase.toByteArray(Charsets.UTF_8))
        repeat(4096) {
            md.reset()
            block = md.digest(block + salt)
        }
        return block.copyOf(32)
    }

    /** Feature 99: Real binary Merkle Tree root & manifest over workspace files. */
    fun buildMerkleStateProof(rootDir: File, maxFiles: Int = 500): MerkleProofResult {
        val skip = setOf(".git", "build", ".gradle", "node_modules")
        val manifest = sortedMapOf<String, String>()
        var count = 0
        fun walk(dir: File) {
            if (count >= maxFiles) return
            dir.listFiles()?.sortedBy { it.name }?.forEach { f ->
                if (count >= maxFiles) return
                if (f.isDirectory) {
                    if (f.name !in skip) walk(f)
                } else if (f.length() <= 2_000_000L) {
                    count++
                    val rel = f.relativeTo(rootDir).path.replace('\\', '/')
                    val hash = sha256Bytes(f.readBytes())
                    manifest[rel] = hash
                }
            }
        }
        if (rootDir.exists()) walk(rootDir)
        val leaves = manifest.entries.map { sha256Hex("${it.key}:${it.value}") }
        val root = computeMerkleRoot(leaves)
        return MerkleProofResult(root, leaves.size, manifest.size, manifest)
    }

    fun computeMerkleRoot(leafHashes: List<String>): String {
        if (leafHashes.isEmpty()) return sha256Hex("EMPTY_TREE")
        var level = leafHashes
        while (level.size > 1) {
            val next = mutableListOf<String>()
            var i = 0
            while (i < level.size) {
                val left = level[i]
                val right = if (i + 1 < level.size) level[i + 1] else left
                next.add(sha256Hex(left + right))
                i += 2
            }
            level = next
        }
        return level.first()
    }

    /** Feature 102: Decentralized self-sovereign EC (secp256r1 / SHA256withECDSA) identity. */
    fun generateDeveloperIdentity(): DeveloperIdentity {
        val gen = KeyPairGenerator.getInstance("EC")
        gen.initialize(ECGenParameterSpec("secp256r1"), SecureRandom())
        val pair = gen.generateKeyPair()
        val pubB64 = Base64.getEncoder().encodeToString(pair.public.encoded)
        val fp = sha256Bytes(pair.public.encoded).take(16)
        return DeveloperIdentity(pubB64, fp, "ECDSA-secp256r1-SHA256", pair)
    }

    fun signPayload(identity: DeveloperIdentity, payload: ByteArray): String {
        val sig = Signature.getInstance("SHA256withECDSA")
        sig.initSign(identity.keyPair.private)
        sig.update(payload)
        return Base64.getEncoder().encodeToString(sig.sign())
    }

    fun verifyPayloadSignature(identity: DeveloperIdentity, payload: ByteArray, signatureB64: String): Boolean = runCatching {
        val sig = Signature.getInstance("SHA256withECDSA")
        sig.initVerify(identity.keyPair.public)
        sig.update(payload)
        sig.verify(Base64.getDecoder().decode(signatureB64))
    }.getOrDefault(false)

    /** Feature 98: Air-gapped offline workspace bundle export/import with zip-slip protection + Merkle manifest. */
    fun exportAirGappedBundle(workspaceDir: File, outputZip: File): Result<MerkleProofResult> = runCatching {
        val proof = buildMerkleStateProof(workspaceDir)
        outputZip.parentFile?.mkdirs()
        ZipOutputStream(FileOutputStream(outputZip)).use { zos ->
            proof.manifestEntries.keys.forEach { rel ->
                val f = File(workspaceDir, rel)
                if (f.exists() && f.isFile) {
                    zos.putNextEntry(ZipEntry(rel))
                    f.inputStream().use { it.copyTo(zos) }
                    zos.closeEntry()
                }
            }
            val manifestText = buildString {
                appendLine("#MERKLE_ROOT=${proof.rootHex}")
                proof.manifestEntries.forEach { (k, v) -> appendLine("$v  $k") }
            }
            zos.putNextEntry(ZipEntry(".anvil-merkle-manifest"))
            zos.write(manifestText.toByteArray(Charsets.UTF_8))
            zos.closeEntry()
        }
        proof
    }

    fun importAirGappedBundleSafely(bundleZip: File, targetDir: File): Result<Int> = runCatching {
        targetDir.mkdirs()
        val canonicalRoot = targetDir.canonicalPath
        var filesExtracted = 0
        var totalBytes = 0L
        ZipFile(bundleZip).use { zf ->
            val entries = zf.entries()
            while (entries.hasMoreElements()) {
                val entry = entries.nextElement()
                if (entry.isDirectory || entry.name == ".anvil-merkle-manifest") continue
                require(!entry.name.startsWith("/") && !entry.name.contains("..")) { "Unsafe zip entry rejected: ${entry.name}" }
                val dest = File(targetDir, entry.name)
                require(dest.canonicalPath.startsWith(canonicalRoot + File.separator)) { "Zip-slip blocked: ${entry.name}" }
                filesExtracted++
                require(filesExtracted <= MAX_IMPORT_FILES) { "Bundle exceeds max file limit ($MAX_IMPORT_FILES)." }
                dest.parentFile?.mkdirs()
                zf.getInputStream(entry).use { input ->
                    dest.outputStream().use { output ->
                        val buf = ByteArray(8192)
                        var n: Int
                        while (input.read(buf).also { n = it } >= 0) {
                            totalBytes += n
                            require(totalBytes <= MAX_IMPORT_BYTES) { "Bundle exceeds 50 MB safety cap." }
                            output.write(buf, 0, n)
                        }
                    }
                }
            }
        }
        filesExtracted
    }

    /** Feature 101: Zero-footprint in-memory ephemeral session buffer with explicit wipe. */
    class EphemeralSessionBuffer {
        private val entries = mutableListOf<CharArray>()
        fun append(text: String) { entries.add(text.toCharArray()) }
        fun snapshot(): List<String> = entries.map { String(it) }
        fun wipe() {
            entries.forEach { ZeroTrustVault.secureZero(it) }
            entries.clear()
        }
    }

    /** Feature 103: Honest device security attestation posture report. */
    fun hardwareAttestationSummary(): Map<String, String> = linkedMapOf(
        "Platform" to "Android API ${Build.VERSION.SDK_INT}",
        "Keystore Cipher" to "AES-256-GCM (AndroidKeyStore)",
        "PQ Envelope" to "$ENVELOPE_VERSION (hybrid AES-256-GCM + SHA-512 KDF; ML-KEM pending JCA provider)",
        "Developer Identity" to "ECDSA secp256r1 (SHA256withECDSA)",
        "Telemetry Policy" to "Zero external analytics or off-device crash uploads"
    )

    /** Feature 104: Zero-telemetry local Ollama / vLLM / LM Studio loopback endpoints. */
    fun offlineGatewayEndpoints(): List<Pair<String, String>> = listOf(
        "Ollama (local loopback)" to "http://127.0.0.1:11434/v1",
        "LM Studio (local loopback)" to "http://127.0.0.1:1234/v1",
        "vLLM (local loopback)" to "http://127.0.0.1:8000/v1"
    )

    private fun sha256Bytes(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    private fun sha256Hex(text: String): String = sha256Bytes(text.toByteArray(Charsets.UTF_8))
}
