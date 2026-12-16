package com.project1.psira

import java.security.MessageDigest

/**
 * Deterministic Safety Number fingerprint helper for verifying Hybrid PQC
 * identity keys (ECDH P-256 + ML-KEM-768) between two peers.
 *
 * Wire specification (shared with psiRa Web):
 * - Build bundleA = ecPubA || (pqcPubA ?: empty), bundleB = ecPubB || (pqcPubB ?: empty).
 * - Sort bundleA and bundleB lexicographically by unsigned bytes (minBundle <= maxBundle).
 * - H0 = SHA-256("psiRa-safety-v1" || minBundle || maxBundle)
 * - H1 = SHA-256(H0)
 * - Take 12 unsigned 32-bit big-endian integers from (H0 || H1)[0..47], each mod 100000, zero-padded to 5 digits.
 */
object SafetyNumberHelper {

    fun computeSafetyNumber(
        uidA: String,
        ecPubA: ByteArray,
        pqcPubA: ByteArray?,
        uidB: String,
        ecPubB: ByteArray,
        pqcPubB: ByteArray?
    ): String {
        val h0 = MessageDigest.getInstance("SHA-256").apply {
            updateOrdered(ecPubA, pqcPubA, ecPubB, pqcPubB)
        }.digest()
        val h1 = MessageDigest.getInstance("SHA-256").digest(h0)
        val combined = ByteArray(64)
        System.arraycopy(h0, 0, combined, 0, 32)
        System.arraycopy(h1, 0, combined, 32, 32)

        val groups = ArrayList<String>(12)
        for (i in 0 until 12) {
            val offset = i * 4
            val uint32 = ((combined[offset].toLong() and 0xFFL) shl 24) or
                ((combined[offset + 1].toLong() and 0xFFL) shl 16) or
                ((combined[offset + 2].toLong() and 0xFFL) shl 8) or
                (combined[offset + 3].toLong() and 0xFFL)
            val fiveDigits = (uint32 % 100_000L).toString().padStart(5, '0')
            groups.add(fiveDigits)
        }
        return groups.joinToString(" ")
    }

    fun computeHexFingerprint(
        uidA: String,
        ecPubA: ByteArray,
        pqcPubA: ByteArray?,
        uidB: String,
        ecPubB: ByteArray,
        pqcPubB: ByteArray?
    ): String {
        val digest = MessageDigest.getInstance("SHA-256").apply {
            updateOrdered(ecPubA, pqcPubA, ecPubB, pqcPubB)
        }.digest()
        return digest.joinToString("") { "%02X".format(it) }
    }

    private fun compareUnsignedBytes(a: ByteArray, b: ByteArray): Int {
        val minLen = minOf(a.size, b.size)
        for (i in 0 until minLen) {
            val diff = (a[i].toInt() and 0xFF) - (b[i].toInt() and 0xFF)
            if (diff != 0) return diff
        }
        return a.size - b.size
    }

    private fun MessageDigest.updateOrdered(
        ecPubA: ByteArray,
        pqcPubA: ByteArray?,
        ecPubB: ByteArray,
        pqcPubB: ByteArray?
    ) {
        val bundleA = if (pqcPubA != null) ecPubA + pqcPubA else ecPubA
        val bundleB = if (pqcPubB != null) ecPubB + pqcPubB else ecPubB
        val aFirst = compareUnsignedBytes(bundleA, bundleB) <= 0
        val first = if (aFirst) bundleA else bundleB
        val second = if (aFirst) bundleB else bundleA

        update("psiRa-safety-v1".toByteArray(Charsets.UTF_8))
        update(first)
        update(second)
    }
}
