package com.project1.psira.crypto

/**
 * Visual obfuscation layer: maps Base64 characters to APL/geometric Unicode symbols.
 * Provides traffic padding to prevent metadata analysis.
 * This is applied ON TOP of AES encryption — it makes ciphertext look alien.
 */
object PsiraCipher {
    // English Base64 to Alien Geometric/APL mapping
    private val alienMap = mapOf(
        'A' to '⍙', 'B' to '⍢', 'C' to '⍣', 'D' to '⍤', 'E' to '⍥', 'F' to '⍦',
        'G' to '⍧', 'H' to '⍨', 'I' to '⍩', 'J' to '⍪', 'K' to '⍫', 'L' to '⍬',
        'M' to '⍭', 'N' to '⍮', 'O' to '⍯', 'P' to '⍰', 'Q' to '⍱', 'R' to '⍲',
        'S' to '⍳', 'T' to '⍴', 'U' to '⍵', 'V' to '⍶', 'W' to '⍷', 'X' to '⍸',
        'Y' to '⍹', 'Z' to '⍺',
        'a' to '⎈', 'b' to '⎉', 'c' to '⎊', 'd' to '⎋', 'e' to '⎌', 'f' to '⎍',
        'g' to '⎎', 'h' to '⎏', 'i' to '⎐', 'j' to '⎑', 'k' to '⎒', 'l' to '⎓',
        'm' to '⎔', 'n' to '⎕', 'o' to '⎖', 'p' to '⎗', 'q' to '⎘', 'r' to '⎙',
        's' to '⎚', 't' to '⎛', 'u' to '⎜', 'v' to '⎝', 'w' to '⎞', 'x' to '⎟',
        'y' to '⎠', 'z' to '⎡',
        '0' to '▖', '1' to '▗', '2' to '▘', '3' to '▙', '4' to '▚', '5' to '▛',
        '6' to '▜', '7' to '▝', '8' to '▞', '9' to '▟',
        '+' to '✦', '/' to '✧', '=' to '⬡'
    )

    private val reverseMap = alienMap.entries.associate { (k, v) -> v to k }

    fun toAlien(base64: String): String {
        return base64.map { c -> alienMap[c] ?: c }.joinToString("")
    }

    fun toBase64(alien: String): String {
        return alien.map { c -> reverseMap[c] ?: c }.joinToString("")
    }

    private val paddingChars = alienMap.values.toList()

    /** Pads the payload to a fixed size to prevent metadata traffic analysis */
    fun padPayload(alien: String, targetSize: Int = 512): String {
        if (alien.length >= targetSize) return alien

        val delimiter = "■"
        val padLength = targetSize - alien.length - delimiter.length
        if (padLength <= 0) return alien

        val padding = (1..padLength).map { paddingChars.random() }.joinToString("")
        return alien + delimiter + padding
    }

    fun unpadPayload(paddedAlien: String): String {
        val delimiterIndex = paddedAlien.indexOf("■")
        if (delimiterIndex != -1) {
            return paddedAlien.substring(0, delimiterIndex)
        }
        return paddedAlien
    }
}
