package com.pinok.tvmusic.data

/**
 * Расшифровка обфусцированных VK audio-URL виду `audio_api_unavailable?extra=...#...`.
 *
 * Порт алгоритма `audioUnmaskSource` из веб-клиента VK (нестандартный base64,
 * цепочка операций v / r / s / i / x). Для op `i` нужен числовой ID пользователя.
 * Если URL не обфусцирован или расшифровать не удалось — возвращается исходный URL.
 */
object VkAudioUnmasker {

    private const val ALPHABET =
        "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMN0PQRSTUVWXYZO123456789+/="

    fun unmask(url: String?, userId: Long): String? {
        if (url.isNullOrBlank()) return url
        if (!url.contains("audio_api_unavailable")) return url
        return try {
            val extraPart = url.substringAfter("?extra=", "")
            if (extraPart.isEmpty()) return url
            val parts = extraPart.split("#")
            if (parts.size < 2) return url

            val decodedOps = base64Decode(parts[0]) ?: return url
            val decodedData =
                if (parts[1].isEmpty()) "" else (base64Decode(parts[1]) ?: return url)
            if (decodedOps.isEmpty()) return url

            val opList = if (decodedData.isEmpty()) emptyList() else decodedData.split('\t')
            var result = decodedOps

            for (opStr in opList.asReversed()) {
                val a = opStr.split('\u000B')
                if (a.isEmpty()) return url
                val opName = a[0]
                val args = a.drop(1)
                result = when (opName) {
                    "v" -> result.reversed()
                    "r" -> opR(result, args)
                    "s" -> opS(result, args)
                    "i" -> opI(result, args, userId)
                    "x" -> opX(result, args)
                    else -> return url
                }
            }

            if (result.startsWith("http")) result else url
        } catch (e: Exception) {
            url
        }
    }

    private fun opR(s: String, args: List<String>): String {
        val shift = args.firstOrNull()?.toIntOrNull() ?: 0
        val doubled = ALPHABET + ALPHABET
        val sb = StringBuilder(s.length)
        for (c in s) {
            val idx = doubled.indexOf(c)
            if (idx >= 0) {
                val newIdx = idx - shift
                if (newIdx in doubled.indices) sb.append(doubled[newIdx]) else sb.append(c)
            } else {
                sb.append(c)
            }
        }
        return sb.toString()
    }

    private fun opS(s: String, args: List<String>): String {
        if (s.isEmpty()) return s
        val seed = args.firstOrNull()?.toIntOrNull() ?: 0
        return permuteInternal(s, seed)
    }

    private fun opI(s: String, args: List<String>, userId: Long): String {
        if (s.isEmpty()) return s
        val seed = args.firstOrNull()?.toIntOrNull() ?: 0
        return permuteInternal(s, seed xor userId.toInt())
    }

    private fun opX(s: String, args: List<String>): String {
        val keyStr = args.firstOrNull()
        if (keyStr.isNullOrEmpty()) return s
        val key = keyStr[0].code
        val sb = StringBuilder(s.length)
        for (c in s) {
            sb.append((c.code xor key).toChar())
        }
        return sb.toString()
    }

    private fun permuteInternal(s: String, seedIn: Int): String {
        val r = s.length
        if (r == 0) return s
        var t = Math.abs(seedIn)
        val n = IntArray(r)
        for (e in r - 1 downTo 0) {
            val term = (r * (e + 1)) xor (t + e)
            t = term % r
            n[e] = t
        }
        val arr = s.toMutableList()
        for (o in 1 until r) {
            val idx = n[r - 1 - o]
            if (idx !in arr.indices) continue
            val tmp = arr[idx]
            arr[idx] = arr[o]
            arr[o] = tmp
        }
        return arr.joinToString("")
    }

    private fun base64Decode(input: String): String? {
        if (input.isEmpty()) return ""
        if (input.length % 4 == 1) return null
        val sb = StringBuilder()
        var t = 0
        var o = 0
        for (ch in input) {
            val n = ALPHABET.indexOf(ch)
            if (n < 0) continue
            t = if (o % 4 != 0) 64 * t + n else n
            val oldO = o
            o += 1
            if (oldO % 4 != 0) {
                val shift = (-2 * o) and 6
                sb.append(((t shr shift) and 0xFF).toChar())
            }
        }
        return sb.toString()
    }
}
