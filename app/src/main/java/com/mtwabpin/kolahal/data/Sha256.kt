// REVIEWED: no
package com.mtwabpin.kolahal.data

import java.security.MessageDigest

/**
 * The SHA-256 of [bytes] as 64 lowercase hex digits, the form checksums are written in: a shared
 * script's in the script list, an APK's signer.
 */
fun sha256Hex(bytes: ByteArray): String =
    MessageDigest.getInstance("SHA-256").digest(bytes).let { digest ->
        // By hand: a plugin can have hundreds of files, and format() takes longer than the digest of a small one.
        buildString(2 * digest.size) { for (b in digest) append(HEX[b.toInt() shr 4 and 15]).append(HEX[b.toInt() and 15]) }
    }

private const val HEX = "0123456789abcdef"
