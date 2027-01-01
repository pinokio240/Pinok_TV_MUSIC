package re.pinok.feature.calls

/**
 * Совместимость с PinoK_1: интерфейс, который реализует ExchangeAuthRepository.
 * Полная версия в PinoK_1 (feature/calls CallsDependencies.kt).
 */
interface CallsAuth {
    fun userId(): Long
    fun remixsid(): String?
    fun buildVkCookieHeader(): String
}
