package com.project1.psira.crypto

import java.awt.Color
import java.awt.image.BufferedImage

/**
 * LSB Steganography engine for desktop.
 *
 * Hides arbitrary byte data inside an image using Least Significant Bit encoding
 * across the R, G, B channels (3 bits per pixel).
 *
 * Wire-compatible with the Android StegoHelper: same signature, same encoding.
 */
object StegoHelper {
    // High-entropy signature to identify PsiRa stego containers
    private val SIGNATURE = byteArrayOf(0xA7.toByte(), 0x3F.toByte(), 0x91.toByte(), 0x5E.toByte())
    private val LEGACY_SIGNATURE = byteArrayOf(0x50, 0x53, 0x52, 0x41) // "PSRA" legacy

    /**
     * Conceals [secretBytes] inside [sourceImage].
     * Returns a new BufferedImage with the hidden message, or null if too small.
     */
    fun conceal(sourceImage: BufferedImage, secretBytes: ByteArray): BufferedImage? {
        val width = sourceImage.width
        val height = sourceImage.height

        val len = secretBytes.size
        val header = ByteArray(8)
        System.arraycopy(SIGNATURE, 0, header, 0, 4)
        header[4] = (len shr 24).toByte()
        header[5] = (len shr 16).toByte()
        header[6] = (len shr 8).toByte()
        header[7] = len.toByte()

        val fullPayload = header + secretBytes
        val totalBitsNeeded = fullPayload.size * 8
        val maxBits = width * height * 3

        if (totalBitsNeeded > maxBits) return null

        val workingImage = BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB)
        workingImage.graphics.drawImage(sourceImage, 0, 0, null)

        for (bitIndex in 0 until totalBitsNeeded) {
            val bytePos = bitIndex / 8
            val bitPos = 7 - (bitIndex % 8)
            val bit = (fullPayload[bytePos].toInt() shr bitPos) and 1

            val pixelIndex = bitIndex / 3
            val channel = bitIndex % 3
            val x = pixelIndex % width
            val y = pixelIndex / width

            val pixel = workingImage.getRGB(x, y)
            val a = (pixel shr 24) and 0xFF
            var r = (pixel shr 16) and 0xFF
            var g = (pixel shr 8) and 0xFF
            var b = pixel and 0xFF

            when (channel) {
                0 -> r = (r and 0xFE) or bit
                1 -> g = (g and 0xFE) or bit
                2 -> b = (b and 0xFE) or bit
            }

            workingImage.setRGB(x, y, (a shl 24) or (r shl 16) or (g shl 8) or b)
        }

        return workingImage
    }

    /**
     * Extracts hidden bytes from [stegoImage].
     * Returns null if no valid signature is found.
     */
    fun extract(stegoImage: BufferedImage): ByteArray? {
        val width = stegoImage.width
        val height = stegoImage.height

        val maxBits = width * height * 3
        val headerSize = 8
        val headerBits = headerSize * 8

        if (maxBits < headerBits) return null

        val headerBytes = ByteArray(headerSize)

        for (bitIndex in 0 until headerBits) {
            val pixelIndex = bitIndex / 3
            val channel = bitIndex % 3
            val x = pixelIndex % width
            val y = pixelIndex / width

            val pixel = stegoImage.getRGB(x, y)
            val bit = when (channel) {
                0 -> (pixel shr 16) and 1
                1 -> (pixel shr 8) and 1
                else -> pixel and 1
            }

            val bytePos = bitIndex / 8
            val bitPos = 7 - (bitIndex % 8)
            headerBytes[bytePos] = (headerBytes[bytePos].toInt() or (bit shl bitPos)).toByte()
        }

        val matchesCurrent = (0 until 4).all { headerBytes[it] == SIGNATURE[it] }
        val matchesLegacy = (0 until 4).all { headerBytes[it] == LEGACY_SIGNATURE[it] }
        if (!matchesCurrent && !matchesLegacy) return null

        val len = ((headerBytes[4].toInt() and 0xFF) shl 24) or
                  ((headerBytes[5].toInt() and 0xFF) shl 16) or
                  ((headerBytes[6].toInt() and 0xFF) shl 8) or
                  (headerBytes[7].toInt() and 0xFF)

        if (len <= 0 || (headerSize + len) * 8 > maxBits) return null

        val totalBitsNeeded = (headerSize + len) * 8
        val fullPayload = ByteArray(headerSize + len)
        System.arraycopy(headerBytes, 0, fullPayload, 0, headerSize)

        for (bitIndex in headerBits until totalBitsNeeded) {
            val pixelIndex = bitIndex / 3
            val channel = bitIndex % 3
            val x = pixelIndex % width
            val y = pixelIndex / width

            val pixel = stegoImage.getRGB(x, y)
            val bit = when (channel) {
                0 -> (pixel shr 16) and 1
                1 -> (pixel shr 8) and 1
                else -> pixel and 1
            }

            val bytePos = bitIndex / 8
            val bitPos = 7 - (bitIndex % 8)
            fullPayload[bytePos] = (fullPayload[bytePos].toInt() or (bit shl bitPos)).toByte()
        }

        val result = ByteArray(len)
        System.arraycopy(fullPayload, headerSize, result, 0, len)
        return result
    }
}
