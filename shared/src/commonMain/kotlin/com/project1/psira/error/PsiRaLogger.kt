package com.project1.psira.error

/**
 * Privacy-safe logger facade that redacts keys, tokens, and sensitive fields
 * before emitting diagnostics.
 */
object PsiRaLogger {
    var sink: (level: String, tag: String, message: String) -> Unit = { level, tag, message ->
        println("[$level][$tag] $message")
    }

    private val sensitivePattern = Regex(
        pattern = "(?i)(token|secret|key|password|pin|passphrase|auth|bearer)\\s*[:=]\\s*[^\\s,;]+",
    )

    fun redact(input: String): String {
        return sensitivePattern.replace(input) { matchResult ->
            val prefix = matchResult.value.substringBefore('=').substringBefore(':')
            "$prefix=[REDACTED]"
        }
    }

    fun info(tag: String, message: String) {
        sink("INFO", tag, redact(message))
    }

    fun warn(tag: String, message: String, error: PsiRaError? = null) {
        val suffix = error?.let { " | code=${it.code} cause=${it.causeMessage ?: "none"}" } ?: ""
        sink("WARN", tag, redact(message + suffix))
    }

    fun error(tag: String, error: PsiRaError, context: String = "") {
        val ctx = if (context.isNotBlank()) "$context | " else ""
        sink("ERROR", tag, redact("${ctx}code=${error.code} title=${error.title} cause=${error.causeMessage ?: "none"}"))
    }
}
