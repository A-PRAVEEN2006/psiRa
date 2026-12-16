package com.project1.psira

import java.security.MessageDigest

/**
 * Deterministic Safety Number fingerprint helper for verifying Hybrid PQC
 * identity keys (ECDH P-256 + ML-KEM-768) between two peers.
 *
 * Wire specification (shared with psiRa Web):
 * - Sort parties lexicographically by UID (uidA <= uidB -> A first, else B first).
 * - H0 = SHA-256("psiRa-safety-v1" || firstEcPub || firstPqcPub || secondEcPub || secondPqcPub)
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
            updateOrdered(uidA, ecPubA, pqcPubA, uidB, ecPubB, pqcPubB)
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
            updateOrdered(uidA, ecPubA, pqcPubA, uidB, ecPubB, pqcPubB)
        }.digest()
        return digest.joinToString("") { "%02X".format(it) }
    }

    private fun MessageDigest.updateOrdered(
        uidA: String,
        ecPubA: ByteArray,
        pqcPubA: ByteArray?,
        uidB: String,
        ecPubB: ByteArray,
        pqcPubB: ByteArray?
    ) {
        val aFirst = uidA <= uidB
        val firstEc = if (aFirst) ecPubA else ecPubB
        val firstPqc = if (aFirst) pqcPubA else pqcPubB
        val secondEc = if (aFirst) ecPubB else ecPubA
        val secondPqc = if (aFirst) pqcPubB else pqcPubA

        update("psiRa-safety-v1".toByteArray(Charsets.UTF_8))
        update(firstEc)
        if (firstPqc != null) update(firstPqc)
        update(secondEc)
        if (secondPqc != null) update(secondPqc)
    }
}
