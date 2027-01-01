package re.pinok

/**
 * Совместимость с PinoK_1: перенесённый код авторизации обращается к re.pinok.BuildConfig.
 * Значения взяты из PinoK_1 app/build.gradle.kts без изменений.
 */
object BuildConfig {
    const val VK_CLIENT_ID = "2274003"
    const val VK_CLIENT_SECRET = "hHbZxrka2uZ6jB1inYsH"
    const val VK_API_VERSION = "5.289"
    const val VK_API_HOST = "https://api.vk.ru"
    const val VK_OAUTH_HOST = "https://oauth.vk.com"
    const val VK_ID_HOST = "https://id.vk.com"
    const val VK_WEB_CLIENT_ID = "6287487"
    const val VK_WEB_MOBILE_CLIENT_ID = "7879029"
}
