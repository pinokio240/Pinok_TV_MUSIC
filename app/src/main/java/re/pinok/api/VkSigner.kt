package re.pinok.api

/**
 * Совместимость с PinoK_1: ExchangeAuthRepository вызывает VkSigner.isWebToken()
 * для проверки формата токена. Метод взят из PinoK_1 VkSigner без изменений.
 */
object VkSigner {
    fun isWebToken(accessToken: String?): Boolean {
        if (accessToken.isNullOrBlank()) return false
        return accessToken.startsWith("vk1.a.")
    }
}
